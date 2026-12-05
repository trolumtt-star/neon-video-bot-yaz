package com.neonvideobot.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Zamanlanmış Instagram paylaşımını baştan sona yapan erişilebilirlik servisi.
 * Sadece Neon Video Bot bir paylaşım görevi başlattığında iş yapar; diğer zamanlarda hiçbir şeye dokunmaz.
 *
 * Akış (ayrı bir iş parçacığında, sırayla):
 *  1) İnternet yoksa: internet panelinden / hızlı ayarlardan Wi-Fi veya mobil veriyi aç
 *  2) Instagram'ı videoyla aç → "İleri" → açıklama → "Paylaş" (bu adımlar olaylarla yürür: adimAt)
 *  3) Yükleme bitene kadar bekle (yükleme yazısı + telefonun gönderdiği veri miktarı)
 *  4) Ana ekrana dön, sadece BİZİM açtığımız interneti kapat, ekran kapalıyken başladıysa ekranı kilitle
 */
public class PaylasimErisimServisi extends AccessibilityService {
    static volatile PaylasimErisimServisi ornek;
    private static volatile Gorev gorev;

    private static final long GOREV_SURESI = 4 * 60 * 1000L;       // Instagram adımları 4 dk içinde bitmezse vazgeç
    private static final long YUKLEME_EN_FAZLA = 15 * 60 * 1000L;  // yükleme için en fazla bu kadar bekle

    private static final String[] ILERI = {"İleri", "Next", "Sonraki", "Devam", "Continue"};
    private static final String[] PAYLAS = {"Paylaş", "Share", "Şimdi paylaş", "Share now"};
    // "Bitti/Done" burada yok: kırpma ekranında basılırsa kırpılmış hâli onaylayabilir
    private static final String[] TAMAM = {"Tamam", "OK", "Şimdi değil", "Not now", "Anladım", "Got it",
            "Atla", "Skip", "İzin ver", "Allow"};
    private static final String[] ACIKLAMA_IPUCU = {"açıklama", "caption", "altyazı"};
    private static final String[] YUKLENIYOR = {"paylaşılıyor", "yükleniyor", "gönderiliyor", "tamamlanıyor",
            "işleniyor", "hazırlanıyor", "posting", "uploading", "sharing", "finishing", "processing"};

    // internet anahtarları (normalize edilmiş: küçük harf, i noktasız, tire düz)
    private static final String[] WIFI_AD = {"wi-fi", "wifi", "wlan", "kablosuz"};
    private static final String[] WIFI_ID = {"wifi_toggle", "wifi_switch", "wifi_tile"};
    private static final String[] MOBIL_AD = {"mobil veri", "mobile data", "hucresel veri", "hücresel veri", "cellular data", "mobil data"};
    private static final String[] MOBIL_ID = {"mobile_toggle", "mobile_data", "data_switch", "cell_toggle"};
    private static final String[] INTERNET_KUTU = {"internet"};
    private static final String[] KAPAT_ONAY = {"Kapat", "Turn off", "Tamam", "OK", "Devre dışı bırak", "Disable"};

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable adimR = this::adimAt;
    private final Runnable zamanAsimiR = () -> instagramBitti(false, "Instagram adımları zaman aşımına uğradı");

    static final class Gorev {
        final String uri, aciklama;
        final boolean ekranKapaliydi;
        final List<String> acilanlar = new ArrayList<>(); // sadece bizim açtığımız bağlantılar
        final CountDownLatch instagramBitti = new CountDownLatch(1);
        volatile boolean instagramAsamasi;
        volatile int instagramSonuc;   // 0 sürüyor, 1 paylaşıldı, -1 hata
        volatile String hata;
        boolean aciklamaYazildi;
        int ileriSayisi, paylasSayisi, tamamSayisi;
        long sonTik, ilkPaylas, aciklamaKayboldu;

        Gorev(String uri, String aciklama, boolean ekranKapaliydi) {
            this.uri = uri;
            this.aciklama = aciklama == null ? "" : aciklama;
            this.ekranKapaliydi = ekranKapaliydi;
            this.aciklamaYazildi = this.aciklama.trim().isEmpty();
        }
    }

    private static final class Durdur extends Exception {
        Durdur(String m) { super(m); }
    }

    // ------------------------------------------------------------------ dışarıdan çağrılanlar
    static boolean gorevVar() { return gorev != null; }

    /** Paylaşımı başlatır; servis bağlı değilse false. */
    static boolean gorevBaslat(Context c, String uri, String aciklama, boolean ekranKapaliydi) {
        PaylasimErisimServisi s = ornek;
        if (s == null || gorev != null) return false;
        Gorev g = new Gorev(uri, aciklama, ekranKapaliydi);
        gorev = g;
        new Thread(() -> s.akis(g), "NeonPaylasim").start();
        return true;
    }

    /** Arka plandan ekran açmak için: erişilebilirlik servisi bağlıyken sistem buna izin verir. */
    static void etkinlikBaslat(Context c, Intent i) {
        Context k = ornek != null ? ornek : c;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { k.startActivity(i); } catch (Exception e) { OtoPaylasim.hata(c, "Ekran açılamadı"); }
    }

    // ------------------------------------------------------------------ servis
    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        ornek = this;
        OtoPaylasim.planla(this);
    }

    @Override
    public void onDestroy() {
        if (ornek == this) ornek = null;
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (ornek == this) ornek = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() { }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        Gorev g = gorev;
        if (g == null || !g.instagramAsamasi || e == null) return;
        CharSequence p = e.getPackageName();
        if (p == null || !OtoPaylasim.IG.contentEquals(p)) return;
        // olaylar sık gelir: ekran yatışsın diye kısa bekleyip tek adım at
        h.removeCallbacks(adimR);
        h.postDelayed(adimR, 700);
    }

    // ------------------------------------------------------------------ baştan sona akış (arka iş parçacığı)
    private void akis(Gorev g) {
        boolean paylasildi = false, yuklemeBitti = true;
        String hata = null;
        try {
            // 1) internet
            if (!OtoPaylasim.internetVar(this)) {
                JSONObject a = OtoPaylasim.ayar(this);
                if (!a.optBoolean("internetAc", true)) throw new Durdur("İnternet yok (otomatik açma kapalı)");
                if (!internetiAc(g, a.optString("internetTur", "mobil"))) throw new Durdur("İnternet açılamadı");
            }
            // 2) Instagram
            g.instagramAsamasi = true;
            startActivity(OtoPaylasim.instagramNiyeti(this, g.uri, g.aciklama));
            h.post(() -> {
                h.removeCallbacks(zamanAsimiR);
                h.postDelayed(zamanAsimiR, GOREV_SURESI);
                h.postDelayed(adimR, 2500);
            });
            g.instagramBitti.await(GOREV_SURESI + 30_000, TimeUnit.MILLISECONDS);
            if (g.instagramSonuc != 1) throw new Durdur(g.hata != null ? g.hata : "Instagram adımları tamamlanamadı");
            paylasildi = true;
            OtoPaylasim.sonucYaz(this, g.uri, "paylasildi", "");
            // 3) yükleme
            yuklemeBitti = yuklemeyiBekle();
        } catch (Durdur e) {
            hata = e.getMessage();
        } catch (Exception e) {
            hata = "Beklenmeyen hata: " + e.getMessage();
        } finally {
            h.post(() -> { h.removeCallbacks(adimR); h.removeCallbacks(zamanAsimiR); });
            g.instagramAsamasi = false;
        }

        // 4) toparla
        performGlobalAction(GLOBAL_ACTION_HOME);
        uyu(1500);
        String ek = "";
        if (!g.acilanlar.isEmpty()) {
            if (yuklemeBitti) internetiKapat(g);
            else ek = " (yükleme uzun sürdü, internet açık bırakıldı)";
        }
        if (paylasildi) {
            OtoPaylasim.sonSonuc(this, "✓ Paylaşıldı" + ek);
            UretimServisi.bitti(this, "Instagram'a paylaşıldı ✓" + ek);
            OtoPaylasim.uyutmaBirak();
        } else {
            OtoPaylasim.sonucYaz(this, g.uri, "hata", hata);
            OtoPaylasim.hata(this, (hata == null ? "Bilinmeyen hata" : hata) + ek);
        }
        if (g.ekranKapaliydi) { uyu(1200); OtoPaylasim.ekraniKilitle(this); }
        gorev = null;
    }

    private static void uyu(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    // ------------------------------------------------------------------ yükleme bekleme
    /** Instagram'ın yükleme yazısı kaybolup telefonun gönderdiği veri durulunca true; süre dolarsa false. */
    private boolean yuklemeyiBekle() {
        long bas = System.currentTimeMillis();
        long son = TrafficStats.getTotalTxBytes();
        boolean olcum = son != TrafficStats.UNSUPPORTED;
        int sakin = 0;
        while (System.currentTimeMillis() - bas < YUKLEME_EN_FAZLA) {
            uyu(1000);
            long tx = TrafficStats.getTotalTxBytes();
            long hiz = olcum ? tx - son : 0; // bayt/sn
            son = tx;
            boolean yaziVar = yuklemeYazisiVar();
            if ((!olcum || hiz < 30_000) && !yaziVar) sakin++; else sakin = 0;
            long gecen = System.currentTimeMillis() - bas;
            if (gecen > (olcum ? 12_000 : 30_000) && sakin >= 8) return true;
        }
        return false;
    }

    private boolean yuklemeYazisiVar() {
        AccessibilityNodeInfo kok = instagramKoku();
        if (kok == null) return false;
        for (AccessibilityNodeInfo n : hepsi(kok)) {
            String t = (yazi(n.getText()) + " " + yazi(n.getContentDescription())).toLowerCase(new Locale("tr"));
            if (t.isEmpty()) continue;
            for (String y : YUKLENIYOR) if (t.contains(y)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ internet aç / kapat
    private boolean internetiAc(Gorev g, String tur) {
        List<String> sira = new ArrayList<>();
        if ("wifi".equals(tur)) sira.add("wifi");
        else if ("ikisi".equals(tur)) { sira.add("wifi"); sira.add("mobil"); }
        else sira.add("mobil");
        for (int k = 0; k < sira.size(); k++) {
            String t = sira.get(k);
            Boolean degisti = anahtar(t, true);
            if (Boolean.TRUE.equals(degisti)) g.acilanlar.add(t);
            if (internetBekle("wifi".equals(t) ? 25_000 : 45_000)) return true;
            // bu yoldan internet gelmedi: biz açtıysak ve başka seçenek varsa kapatıp ona geç
            if (Boolean.TRUE.equals(degisti) && k < sira.size() - 1) {
                anahtar(t, false);
                g.acilanlar.remove(t);
            }
        }
        return OtoPaylasim.internetVar(this);
    }

    private void internetiKapat(Gorev g) {
        for (String t : new ArrayList<>(g.acilanlar)) anahtar(t, false);
        g.acilanlar.clear();
    }

    private boolean internetBekle(long ms) {
        long son = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < son) {
            if (OtoPaylasim.internetVar(this)) return true;
            uyu(1000);
        }
        return false;
    }

    /**
     * Wi-Fi ("wifi") ya da mobil veriyi ("mobil") istenen duruma getirir.
     * TRUE: biz değiştirdik; FALSE: zaten öyleydi; null: anahtar bulunamadı.
     * Önce Android'in İnternet paneli, olmazsa hızlı ayarlar (bildirim perdesi) denenir.
     */
    private Boolean anahtar(String tur, boolean ac) {
        Boolean r = null;
        // 1) İnternet paneli (Android 10+)
        try {
            startActivity(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            uyu(1500);
            r = anahtarAyarla(tur, ac, 7000);
            if (r != null && !ac) onayla();
        } catch (Exception ignored) { }
        performGlobalAction(GLOBAL_ACTION_BACK);
        uyu(800);
        if (r != null) return r;

        // 2) Hızlı ayarlar
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
        uyu(1500);
        r = anahtarAyarla(tur, ac, 4000);
        if (r == null) {
            // bazı telefonlarda tek bir "İnternet" kutusu var, dokununca Wi-Fi/mobil veri penceresi açılır
            AccessibilityNodeInfo kutu = sistemDugmesi(INTERNET_KUTU, true);
            if (kutu != null && tikla(kutu)) {
                uyu(1500);
                r = anahtarAyarla(tur, ac, 5000);
            }
        }
        if (r != null && !ac) onayla();
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        else performGlobalAction(GLOBAL_ACTION_BACK);
        uyu(800);
        return r;
    }

    private Boolean anahtarAyarla(String tur, boolean ac, long ms) {
        long son = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < son) {
            AccessibilityNodeInfo sw = anahtarBul(tur);
            if (sw != null) {
                Boolean durum = acikMi(sw);
                if (durum != null && durum == ac) return Boolean.FALSE;
                tikla(sw);
                uyu(1500);
                AccessibilityNodeInfo yeni = anahtarBul(tur);
                Boolean d2 = yeni == null ? null : acikMi(yeni);
                if (d2 != null && d2 != ac) { tikla(yeni); uyu(1500); } // ilk dokunuş tutmadıysa bir kez daha
                return Boolean.TRUE;
            }
            uyu(500);
        }
        return null;
    }

    /** "Mobil veri kapatılsın mı?" gibi onay pencereleri. */
    private void onayla() {
        uyu(700);
        AccessibilityNodeInfo d = sistemDugmesi(KAPAT_ONAY, false);
        if (d != null) { tikla(d); uyu(800); }
    }

    private static String normal(CharSequence cs) {
        if (cs == null) return "";
        return cs.toString().toLowerCase(Locale.ROOT).replace("̇", "").replace('ı', 'i')
                .replace('‑', '-').replace('‐', '-').replace('‒', '-').replace('–', '-').trim();
    }

    private static boolean icerir(String metin, String[] anahtarlar) {
        if (metin.isEmpty()) return false;
        for (String a : anahtarlar) if (metin.contains(normal(a))) return true;
        return false;
    }

    private List<AccessibilityNodeInfo> sistemKokleri() {
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r == null || r.getPackageName() == null) continue;
                String p = r.getPackageName().toString();
                if (p.contains("systemui") || p.contains("settings")) l.add(r);
            }
        } catch (Exception ignored) { }
        AccessibilityNodeInfo a = getRootInActiveWindow();
        if (a != null && a.getPackageName() != null) {
            String p = a.getPackageName().toString();
            if ((p.contains("systemui") || p.contains("settings")) && !l.contains(a)) l.add(a);
        }
        return l;
    }

    /** Sistem pencerelerinde yazısı tutan düğme. kismi=true ise "içerir", değilse tam eşleşme. */
    private AccessibilityNodeInfo sistemDugmesi(String[] adlar, boolean kismi) {
        for (AccessibilityNodeInfo kok : sistemKokleri()) {
            for (AccessibilityNodeInfo n : hepsi(kok)) {
                if (!n.isEnabled()) continue;
                String t = normal(n.getText()), d = normal(n.getContentDescription());
                for (String a : adlar) {
                    String na = normal(a);
                    if (kismi ? (t.equals(na) || d.equals(na) || d.startsWith(na + ",") || t.startsWith(na + " "))
                              : (t.equals(na) || d.equals(na))) return n;
                }
            }
        }
        return null;
    }

    /** Wi-Fi / mobil veri anahtarını (switch ya da hızlı ayar kutusu) bulur. */
    private AccessibilityNodeInfo anahtarBul(String tur) {
        String[] adlar = "wifi".equals(tur) ? WIFI_AD : MOBIL_AD;
        String[] idler = "wifi".equals(tur) ? WIFI_ID : MOBIL_ID;
        for (AccessibilityNodeInfo kok : sistemKokleri()) {
            List<AccessibilityNodeInfo> tum = hepsi(kok);
            // önce kimlikten
            for (AccessibilityNodeInfo n : tum) {
                String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName().toLowerCase(Locale.ROOT);
                if (!id.isEmpty() && icerir(id, idler) && (n.isCheckable() || acikMi(n) != null)) return n;
            }
            // sonra yazıdan: etiketin satırındaki anahtar
            for (AccessibilityNodeInfo n : tum) {
                String t = normal(n.getText()) + " " + normal(n.getContentDescription());
                if (!icerir(t.trim(), adlar)) continue;
                if (n.isCheckable() || (n.isClickable() && acikMi(n) != null)) return n; // hızlı ayar kutusu
                AccessibilityNodeInfo sw = satirdakiAnahtar(n);
                if (sw != null) return sw;
            }
        }
        return null;
    }

    /** Etiketten yukarı çıkıp aynı satırdaki (dikeyde en yakın) işaretlenebilir öğeyi bulur. */
    private static AccessibilityNodeInfo satirdakiAnahtar(AccessibilityNodeInfo etiket) {
        Rect er = new Rect();
        etiket.getBoundsInScreen(er);
        AccessibilityNodeInfo ata = etiket.getParent();
        for (int seviye = 0; seviye < 4 && ata != null; seviye++) {
            AccessibilityNodeInfo enIyi = null;
            int enAz = Integer.MAX_VALUE;
            for (AccessibilityNodeInfo n : hepsi(ata)) {
                if (!n.isCheckable()) continue;
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                int fark = Math.abs(r.centerY() - er.centerY());
                if (fark < enAz) { enAz = fark; enIyi = n; }
            }
            if (enIyi != null && enAz < Math.max(160, er.height() * 2)) return enIyi;
            ata = ata.getParent();
        }
        return null;
    }

    /** Anahtar açık mı? Bilinmiyorsa null. */
    private static Boolean acikMi(AccessibilityNodeInfo n) {
        if (n.isCheckable()) return n.isChecked();
        String s = "";
        if (Build.VERSION.SDK_INT >= 30) s = normal(n.getStateDescription());
        if (s.isEmpty()) {
            String d = normal(n.getContentDescription());
            int v = d.lastIndexOf(',');
            s = v >= 0 ? d.substring(v + 1).trim() : "";
        }
        if (s.isEmpty()) return null;
        if (s.startsWith("kapal") || s.equals("off") || s.contains("devre dis") || s.contains("disabled")) return Boolean.FALSE;
        if (s.startsWith("acik") || s.startsWith("açik") || s.equals("on") || s.contains("bagli") || s.contains("bağli") || s.contains("connected") || s.contains("etkin")) return Boolean.TRUE;
        return null;
    }

    // ------------------------------------------------------------------ Instagram adımları (ana iş parçacığı)
    private void adimAt() {
        Gorev g = gorev;
        if (g == null || !g.instagramAsamasi || g.instagramSonuc != 0) return;
        long simdi = System.currentTimeMillis();
        AccessibilityNodeInfo kok = instagramKoku();
        if (kok == null) { tekrar(1500); return; }

        AccessibilityNodeInfo aciklamaAlani = aciklamaAlaniBul(kok, g.aciklama);

        // 3) paylaş tıklandıysa: açıklama ekranı kapandı mı?
        if (g.ilkPaylas > 0) {
            if (aciklamaAlani == null) {
                if (g.aciklamaKayboldu == 0) g.aciklamaKayboldu = simdi;
                if (simdi - g.aciklamaKayboldu > 3000) { instagramBitti(true, null); return; }
            } else {
                g.aciklamaKayboldu = 0;
                // hâlâ paylaşım ekranındayız: belki onay penceresi çıktı ya da tık işlemedi
                if (tamamaBas(kok, g)) { tekrar(1500); return; }
                if (simdi - g.sonTik > 3000 && g.paylasSayisi < 3) {
                    AccessibilityNodeInfo pb = dugmeBul(kok, PAYLAS, "share_button", "share_footer");
                    if (pb != null && tikla(pb)) { g.paylasSayisi++; g.sonTik = simdi; }
                } else if (g.paylasSayisi >= 3 && simdi - g.sonTik > 15000) {
                    instagramBitti(false, "Paylaş düğmesi çalışmadı");
                    return;
                }
            }
            tekrar(1500);
            return;
        }

        // 2) açıklama ekranı: yaz, sonra paylaş
        if (aciklamaAlani != null) {
            if (!g.aciklamaYazildi) {
                g.aciklamaYazildi = yaziYaz(aciklamaAlani, g.aciklama);
                g.sonTik = simdi;
                tekrar(1500);
                return;
            }
            // açıklama tam ekran editörde açıldıysa "Tamam/OK" ile kapat
            if (simdi - g.sonTik > 1200 && g.tamamSayisi < 4) {
                AccessibilityNodeInfo ok = dugmeBul(kok, new String[]{"Tamam", "OK", "Bitti", "Done"}, null, null);
                AccessibilityNodeInfo pb0 = dugmeBul(kok, PAYLAS, "share_button", "share_footer");
                if (ok != null && pb0 == null && tikla(ok)) { g.tamamSayisi++; g.sonTik = simdi; tekrar(1500); return; }
            }
            if (simdi - g.sonTik > 1200) {
                AccessibilityNodeInfo pb = dugmeBul(kok, PAYLAS, "share_button", "share_footer");
                if (pb != null && tikla(pb)) {
                    g.paylasSayisi = 1; g.ilkPaylas = simdi; g.sonTik = simdi;
                }
            }
            tekrar(1500);
            return;
        }

        // açılır pencereler (bilgilendirme, izin vb.)
        if (simdi - g.sonTik > 1200 && tamamaBas(kok, g)) { tekrar(1500); return; }

        // 1) düzenleyici ekranları: İleri
        if (simdi - g.sonTik > 1500 && g.ileriSayisi < 8) {
            AccessibilityNodeInfo ileri = dugmeBul(kok, ILERI, "next_button", "right_action_button");
            if (ileri != null && tikla(ileri)) { g.ileriSayisi++; g.sonTik = simdi; }
        }
        tekrar(1800);
    }

    private boolean tamamaBas(AccessibilityNodeInfo kok, Gorev g) {
        if (g.tamamSayisi >= 8) return false;
        AccessibilityNodeInfo d = dugmeBul(kok, TAMAM, null, null);
        if (d != null && tikla(d)) { g.tamamSayisi++; g.sonTik = System.currentTimeMillis(); return true; }
        return false;
    }

    private void tekrar(long ms) {
        h.removeCallbacks(adimR);
        Gorev g = gorev;
        if (g != null && g.instagramAsamasi && g.instagramSonuc == 0) h.postDelayed(adimR, ms);
    }

    /** Instagram adımları bitti (başarılı ya da değil): akış iş parçacığına haber ver. */
    private void instagramBitti(boolean basarili, String hata) {
        Gorev g = gorev;
        if (g == null || g.instagramSonuc != 0) return;
        h.removeCallbacks(adimR);
        h.removeCallbacks(zamanAsimiR);
        g.hata = hata;
        g.instagramSonuc = basarili ? 1 : -1;
        g.instagramBitti.countDown();
    }

    // ------------------------------------------------------------------ yardımcılar
    private AccessibilityNodeInfo instagramKoku() {
        AccessibilityNodeInfo k = getRootInActiveWindow();
        if (k != null && k.getPackageName() != null && OtoPaylasim.IG.contentEquals(k.getPackageName())) return k;
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && r.getPackageName() != null && OtoPaylasim.IG.contentEquals(r.getPackageName())) return r;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static List<AccessibilityNodeInfo> hepsi(AccessibilityNodeInfo kok) {
        List<AccessibilityNodeInfo> l = new ArrayList<>();
        ArrayList<AccessibilityNodeInfo> yigin = new ArrayList<>();
        yigin.add(kok);
        while (!yigin.isEmpty() && l.size() < 1500) {
            AccessibilityNodeInfo n = yigin.remove(yigin.size() - 1);
            if (n == null) continue;
            l.add(n);
            for (int i = n.getChildCount() - 1; i >= 0; i--) yigin.add(n.getChild(i));
        }
        return l;
    }

    private static String yazi(CharSequence s) { return s == null ? "" : s.toString().trim(); }

    private static boolean eslesir(AccessibilityNodeInfo n, String[] adlar) {
        String t = yazi(n.getText()), d = yazi(n.getContentDescription());
        for (String a : adlar) if (a.equalsIgnoreCase(t) || a.equalsIgnoreCase(d)) return true;
        return false;
    }

    private static boolean idIcerir(AccessibilityNodeInfo n, String a, String b) {
        String id = n.getViewIdResourceName();
        if (id == null) return false;
        id = id.toLowerCase(Locale.ROOT);
        return (a != null && id.contains(a)) || (b != null && id.contains(b));
    }

    /** Yazısı/açıklaması eşleşen ya da kimliği verilen parçayı içeren, etkin bir düğme bulur. */
    private static AccessibilityNodeInfo dugmeBul(AccessibilityNodeInfo kok, String[] adlar, String id1, String id2) {
        AccessibilityNodeInfo idIle = null;
        for (AccessibilityNodeInfo n : hepsi(kok)) {
            if (!n.isEnabled() || n.isEditable()) continue;
            if (eslesir(n, adlar)) return n;
            if (idIle == null && (id1 != null || id2 != null) && idIcerir(n, id1, id2) && n.isVisibleToUser()) idIle = n;
        }
        return idIle;
    }

    private static AccessibilityNodeInfo aciklamaAlaniBul(AccessibilityNodeInfo kok, String bizimMetin) {
        String bas = bizimMetin == null ? "" : bizimMetin.trim();
        if (bas.length() > 12) bas = bas.substring(0, 12);
        // arama kutusu vb. ile karışmasın diye sadece açıklama olduğu belli olan alanı kabul et
        for (AccessibilityNodeInfo n : hepsi(kok)) {
            if (!n.isEditable()) continue;
            String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName().toLowerCase(Locale.ROOT);
            String ipucu = (yazi(n.getHintText()) + " " + yazi(n.getText()) + " " + yazi(n.getContentDescription())).toLowerCase(new Locale("tr"));
            if (id.contains("caption")) return n;
            for (String s : ACIKLAMA_IPUCU) if (ipucu.contains(s)) return n;
            if (!bas.isEmpty() && yazi(n.getText()).contains(bas)) return n; // içine bizim yazımızı yazdığımız alan
        }
        return null;
    }

    private boolean yaziYaz(AccessibilityNodeInfo alan, String metin) {
        alan.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        alan.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, metin);
        boolean ok = alan.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        if (!ok) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("aciklama", metin));
                ok = alan.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            } catch (Exception ignored) { }
        }
        // yazının gerçekten girip girmediğine bak (Instagram bazen alanı yeniden çizer)
        alan.refresh();
        String simdiki = yazi(alan.getText());
        String ilk = metin.trim();
        if (ilk.length() > 12) ilk = ilk.substring(0, 12);
        return ok && (TextUtils.isEmpty(ilk) || simdiki.contains(ilk) || simdiki.length() > 0);
    }

    private boolean tikla(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo t = n;
        for (int i = 0; i < 6 && t != null; i++) {
            if (t.isClickable() && t.isEnabled()) {
                if (t.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                break;
            }
            t = t.getParent();
        }
        // tıklanabilir ebeveyn yoksa ekrana dokun
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (r.isEmpty()) return false;
        Path p = new Path();
        p.moveTo(r.exactCenterX(), r.exactCenterY());
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
        return dispatchGesture(g, null, null);
    }
}
