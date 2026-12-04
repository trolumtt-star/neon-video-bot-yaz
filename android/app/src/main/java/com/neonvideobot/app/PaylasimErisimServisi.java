package com.neonvideobot.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Instagram'daki paylaşım adımlarını kullanıcı yerine yapan erişilebilirlik servisi.
 * Sadece Neon Video Bot bir paylaşım görevi başlattığında (zamanlanmış saatte) iş yapar;
 * diğer zamanlarda hiçbir şeye dokunmaz.
 *
 * Akış: video Instagram'da açılır → "İleri/Next" → açıklama alanına yazı → "Paylaş/Share".
 */
public class PaylasimErisimServisi extends AccessibilityService {
    static volatile PaylasimErisimServisi ornek;
    private static volatile Gorev gorev;

    private static final long GOREV_SURESI = 4 * 60 * 1000L;   // 4 dk içinde bitmezse vazgeç
    private static final long YUKLEME_BEKLE = 20 * 1000L;      // paylaştıktan sonra yükleme için ekran açık kalsın

    private static final String[] ILERI = {"İleri", "Next", "Sonraki", "Devam", "Continue"};
    private static final String[] PAYLAS = {"Paylaş", "Share", "Şimdi paylaş", "Share now"};
    // "Bitti/Done" burada yok: kırpma ekranında basılırsa kırpılmış hâli onaylayabilir
    private static final String[] TAMAM = {"Tamam", "OK", "Şimdi değil", "Not now", "Anladım", "Got it",
            "Atla", "Skip", "İzin ver", "Allow"};
    private static final String[] ACIKLAMA_IPUCU = {"açıklama", "caption", "altyazı"};

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable adimR = this::adimAt;
    private final Runnable zamanAsimiR = () -> { if (gorev != null) bitir(false, "Instagram adımları zaman aşımına uğradı"); };

    static final class Gorev {
        final String uri, aciklama;
        final boolean ekranKapaliydi;
        final long baslangic = System.currentTimeMillis();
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

    // ------------------------------------------------------------------ dışarıdan çağrılanlar
    static boolean gorevVar() { return gorev != null; }

    static void gorevBaslat(Context c, String uri, String aciklama, boolean ekranKapaliydi) {
        gorev = new Gorev(uri, aciklama, ekranKapaliydi);
        PaylasimErisimServisi s = ornek;
        if (s != null) {
            s.h.removeCallbacks(s.zamanAsimiR);
            s.h.postDelayed(s.zamanAsimiR, GOREV_SURESI);
            s.h.postDelayed(s.adimR, 2500);
        }
    }

    static void gorevIptal() { gorev = null; }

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
        if (gorev == null || e == null) return;
        CharSequence p = e.getPackageName();
        if (p == null || !OtoPaylasim.IG.contentEquals(p)) return;
        // olaylar sık gelir: ekran yatışsın diye kısa bekleyip tek adım at
        h.removeCallbacks(adimR);
        h.postDelayed(adimR, 700);
    }

    // ------------------------------------------------------------------ ana mantık
    private void adimAt() {
        Gorev g = gorev;
        if (g == null) return;
        long simdi = System.currentTimeMillis();
        AccessibilityNodeInfo kok = instagramKoku();
        if (kok == null) { tekrar(1500); return; }

        AccessibilityNodeInfo aciklamaAlani = aciklamaAlaniBul(kok, g.aciklama);

        // 3) paylaş tıklandıysa: açıklama ekranı kapandı mı?
        if (g.ilkPaylas > 0) {
            if (aciklamaAlani == null) {
                if (g.aciklamaKayboldu == 0) g.aciklamaKayboldu = simdi;
                if (simdi - g.aciklamaKayboldu > 3000) { bitir(true, null); return; }
            } else {
                g.aciklamaKayboldu = 0;
                // hâlâ paylaşım ekranındayız: belki onay penceresi çıktı ya da tık işlemedi
                if (tamamaBas(kok, g)) { tekrar(1500); return; }
                if (simdi - g.sonTik > 3000 && g.paylasSayisi < 3) {
                    AccessibilityNodeInfo pb = dugmeBul(kok, PAYLAS, "share_button", "share_footer");
                    if (pb != null && tikla(pb)) { g.paylasSayisi++; g.sonTik = simdi; }
                } else if (g.paylasSayisi >= 3 && simdi - g.sonTik > 15000) {
                    bitir(false, "Paylaş düğmesi çalışmadı");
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
        if (gorev != null) h.postDelayed(adimR, ms);
    }

    private void bitir(boolean basarili, String hata) {
        Gorev g = gorev;
        if (g == null) return;
        gorev = null;
        h.removeCallbacks(adimR);
        h.removeCallbacks(zamanAsimiR);
        if (basarili) {
            OtoPaylasim.sonucYaz(this, g.uri, "paylasildi", "");
            OtoPaylasim.sonSonuc(this, "✓ Paylaşıldı");
            UretimServisi.bitti(this, "Instagram'a paylaşıldı ✓");
        } else {
            OtoPaylasim.sonucYaz(this, g.uri, "hata", hata);
            OtoPaylasim.hata(this, hata == null ? "Bilinmeyen hata" : hata);
        }
        // yükleme bitsin diye biraz bekle, sonra ana ekrana dön ve gerekirse ekranı kilitle
        h.postDelayed(() -> {
            performGlobalAction(GLOBAL_ACTION_HOME);
            OtoPaylasim.uyutmaBirak();
            if (g.ekranKapaliydi) h.postDelayed(() -> OtoPaylasim.ekraniKilitle(this), 1200);
        }, basarili ? YUKLEME_BEKLE : 1500);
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
