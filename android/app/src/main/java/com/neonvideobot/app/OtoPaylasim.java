package com.neonvideobot.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.ClipData;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.List;

/**
 * Zamanlanmış Instagram paylaşımı: ayarlar, paylaşım sırası, alarm kurma ve paylaşımı başlatma.
 * Sıra ve ayarlar SharedPreferences'ta JSON olarak tutulur (web tarafı köprüden okur/yazar).
 */
final class OtoPaylasim {
    static final String IG = "com.instagram.android";
    private static final String DOSYA = "oto_paylasim";
    private static final int ALARM_KODU = 4711;
    private static PowerManager.WakeLock ekranKilidi;
    private static volatile boolean uretimOncesiEkranKapali = false;

    private OtoPaylasim() { }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(DOSYA, Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ ayarlar
    static synchronized JSONObject ayar(Context c) {
        JSONObject o;
        try { o = new JSONObject(sp(c).getString("ayar", "{}")); } catch (Exception e) { o = new JSONObject(); }
        try {
            if (!o.has("acik")) o.put("acik", false);
            if (!o.has("saatler")) o.put("saatler", new JSONArray().put("19:00"));
            if (!o.has("otoEkle")) o.put("otoEkle", true);
            if (!o.has("uret")) o.put("uret", true);
            if (!o.has("internetAc")) o.put("internetAc", true);
            if (!o.has("internetTur")) o.put("internetTur", "mobil");
        } catch (Exception ignored) { }
        return o;
    }

    static synchronized void ayarKaydet(Context c, JSONObject yeni) {
        JSONObject o = ayar(c);
        try {
            if (yeni.has("acik")) o.put("acik", yeni.optBoolean("acik"));
            if (yeni.has("otoEkle")) o.put("otoEkle", yeni.optBoolean("otoEkle"));
            if (yeni.has("uret")) o.put("uret", yeni.optBoolean("uret"));
            if (yeni.has("internetAc")) o.put("internetAc", yeni.optBoolean("internetAc"));
            if (yeni.has("internetTur")) {
                String t = yeni.optString("internetTur");
                o.put("internetTur", "wifi".equals(t) || "ikisi".equals(t) ? t : "mobil");
            }
            if (yeni.has("saatler")) {
                JSONArray temiz = new JSONArray();
                JSONArray a = yeni.optJSONArray("saatler");
                if (a != null) for (int i = 0; i < a.length(); i++) {
                    int[] hm = saatCoz(a.optString(i));
                    if (hm != null) temiz.put(String.format(java.util.Locale.US, "%02d:%02d", hm[0], hm[1]));
                }
                o.put("saatler", temiz);
            }
        } catch (Exception ignored) { }
        sp(c).edit().putString("ayar", o.toString()).apply();
        planla(c);
    }

    /** Web tarafına gösterilecek durum: ayarlar + izinler + sıradaki saat. */
    static JSONObject durum(Context c) {
        JSONObject o = ayar(c);
        try {
            o.put("erisilebilirlik", erisilebilirlikAcik(c));
            o.put("yonetici", yoneticiAktif(c));
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            o.put("pil", pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()));
            o.put("instagram", instagramVar(c));
            o.put("internet", internetVar(c));
            o.put("sonraki", o.optBoolean("acik") ? sonrakiZaman(c) : 0);
            o.put("sonSonuc", sp(c).getString("sonSonuc", ""));
        } catch (Exception ignored) { }
        return o;
    }

    // ------------------------------------------------------------------ sıra
    static synchronized JSONArray kuyruk(Context c) {
        try { return new JSONArray(sp(c).getString("kuyruk", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    private static synchronized void kuyrukYaz(Context c, JSONArray a) {
        // çok büyümesin: en fazla 80 kayıt
        while (a.length() > 80) a.remove(0);
        sp(c).edit().putString("kuyruk", a.toString()).apply();
    }

    /** Yeni üretilen videoyu sıraya ekler. elle=true ise "otoEkle" kapalı olsa da ekler. */
    static synchronized void ekle(Context c, String uri, String aciklama, String baslik, boolean elle) {
        if (TextUtils.isEmpty(uri)) return;
        if (!elle && !ayar(c).optBoolean("otoEkle", true)) return;
        JSONArray a = kuyruk(c);
        try {
            for (int i = 0; i < a.length(); i++) {
                JSONObject v = a.getJSONObject(i);
                if (uri.equals(v.optString("uri"))) { v.put("durum", "bekliyor"); v.put("not", ""); kuyrukYaz(c, a); return; }
            }
            JSONObject v = new JSONObject();
            v.put("uri", uri);
            v.put("aciklama", aciklama == null ? "" : aciklama);
            v.put("baslik", baslik == null ? "" : baslik);
            v.put("durum", "bekliyor");
            v.put("eklendi", System.currentTimeMillis());
            a.put(v);
        } catch (Exception ignored) { }
        kuyrukYaz(c, a);
    }

    static synchronized void cikar(Context c, String uri) {
        JSONArray a = kuyruk(c), yeni = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject v = a.optJSONObject(i);
            if (v != null && !uri.equals(v.optString("uri"))) yeni.put(v);
        }
        kuyrukYaz(c, yeni);
    }

    static synchronized void sonucYaz(Context c, String uri, String durum, String not) {
        JSONArray a = kuyruk(c);
        try {
            for (int i = 0; i < a.length(); i++) {
                JSONObject v = a.getJSONObject(i);
                if (uri.equals(v.optString("uri"))) {
                    v.put("durum", durum);
                    v.put("not", not == null ? "" : not);
                    v.put("zaman", System.currentTimeMillis());
                }
            }
        } catch (Exception ignored) { }
        kuyrukYaz(c, a);
    }

    /** Sıradaki (en eski, bekleyen ve galeride hâlâ duran) video. */
    private static synchronized JSONObject siradaki(Context c) {
        JSONArray a = kuyruk(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject v = a.optJSONObject(i);
            if (v == null || !"bekliyor".equals(v.optString("durum"))) continue;
            if (!dosyaVar(c, v.optString("uri"))) {
                sonucYaz(c, v.optString("uri"), "hata", "Video galeride bulunamadı");
                continue;
            }
            return v;
        }
        return null;
    }

    private static boolean dosyaVar(Context c, String uri) {
        try (Cursor k = c.getContentResolver().query(Uri.parse(uri), new String[]{"_id"}, null, null, null)) {
            return k != null && k.moveToFirst();
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ alarm
    static int[] saatCoz(String s) {
        try {
            String[] p = s.trim().split(":");
            int h = Integer.parseInt(p[0].trim()), m = Integer.parseInt(p[1].trim());
            if (h < 0 || h > 23 || m < 0 || m > 59) return null;
            return new int[]{h, m};
        } catch (Exception e) {
            return null;
        }
    }

    static long sonrakiZaman(Context c) {
        JSONArray saatler = ayar(c).optJSONArray("saatler");
        if (saatler == null) return 0;
        long simdi = System.currentTimeMillis(), enYakin = 0;
        for (int i = 0; i < saatler.length(); i++) {
            int[] hm = saatCoz(saatler.optString(i));
            if (hm == null) continue;
            Calendar k = Calendar.getInstance();
            k.set(Calendar.HOUR_OF_DAY, hm[0]);
            k.set(Calendar.MINUTE, hm[1]);
            k.set(Calendar.SECOND, 0);
            k.set(Calendar.MILLISECOND, 0);
            if (k.getTimeInMillis() <= simdi + 1000) k.add(Calendar.DAY_OF_MONTH, 1);
            long t = k.getTimeInMillis();
            if (enYakin == 0 || t < enYakin) enYakin = t;
        }
        return enYakin;
    }

    private static PendingIntent alarmNiyeti(Context c) {
        Intent i = new Intent(c, PaylasimAlarmi.class).setAction(PaylasimAlarmi.ZAMAN);
        return PendingIntent.getBroadcast(c, ALARM_KODU, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Bir sonraki saate alarm kurar (kapalıysa alarmı iptal eder). */
    static void planla(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = alarmNiyeti(c);
        am.cancel(pi);
        if (!ayar(c).optBoolean("acik")) return;
        long t = sonrakiZaman(c);
        if (t == 0) return;
        boolean tam = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        try {
            if (tam) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
        }
    }

    // ------------------------------------------------------------------ izinler
    static ComponentName servisAdi(Context c) { return new ComponentName(c, PaylasimErisimServisi.class); }
    static ComponentName yoneticiAdi(Context c) { return new ComponentName(c, YoneticiAlici.class); }

    static boolean erisilebilirlikAcik(Context c) {
        String acik = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (acik == null) return false;
        ComponentName ben = servisAdi(c);
        for (String s : acik.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(s);
            if (ben.equals(cn)) return true;
        }
        return false;
    }

    static boolean yoneticiAktif(Context c) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isAdminActive(yoneticiAdi(c));
    }

    static boolean instagramVar(Context c) {
        try { c.getPackageManager().getPackageInfo(IG, 0); return true; } catch (Exception e) { return false; }
    }

    /** Gerçekten internete çıkabilen bir bağlantı var mı? */
    static boolean internetVar(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            NetworkCapabilities k = n == null ? null : cm.getNetworkCapabilities(n);
            return k != null && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return false;
        }
    }

    /** Videoyu Instagram'a veren paylaşım niyeti (tam uzunluk için gönderi hedefi öncelikli). */
    static Intent instagramNiyeti(Context c, String uriS, String aciklama) {
        Uri uri = Uri.parse(uriS);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("video/*");
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.putExtra(Intent.EXTRA_TEXT, aciklama == null ? "" : aciklama);
        i.setClipData(ClipData.newRawUri("video", uri));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        ComponentName hedef = instagramHedefi(c);
        if (hedef != null) i.setComponent(hedef);
        else i.setPackage(IG);
        return i;
    }

    /**
     * Instagram'ın paylaşım hedefini seç. Önce normal "gönderi" (Akış) hedefi: videoyu tam uzunluğuyla alır
     * ve Instagram video gönderilerini zaten Reels olarak yayınlar. Reels kamerası hedefi (Clips) videoyu
     * kameranın süre sınırına (15/30/60/90 sn) göre kırptığı için sadece yedek olarak kullanılır.
     */
    private static ComponentName instagramHedefi(Context c) {
        Intent sorgu = new Intent(Intent.ACTION_SEND).setType("video/*").setPackage(IG);
        List<ResolveInfo> l;
        try { l = c.getPackageManager().queryIntentActivities(sorgu, PackageManager.MATCH_DEFAULT_ONLY); }
        catch (Exception e) { return null; }
        if (l == null || l.isEmpty()) return null;
        ActivityInfo reels = null, akis = null;
        for (ResolveInfo r : l) {
            ActivityInfo a = r.activityInfo;
            if (a == null) continue;
            String ad = a.name.toLowerCase(java.util.Locale.ROOT);
            if (ad.contains("story") || ad.contains("direct") || ad.contains("thread")) continue;
            if (reels == null && (ad.contains("clips") || ad.contains("reel"))) reels = a;
            else if (akis == null && ad.endsWith(".sharehandleractivity")) akis = a;
        }
        ActivityInfo s = akis != null ? akis : reels;
        return s == null ? null : new ComponentName(s.packageName, s.name);
    }

    static void ekraniKilitle(Context c) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (dpm != null && dpm.isAdminActive(yoneticiAdi(c))) {
            try { dpm.lockNow(); } catch (Exception ignored) { }
        }
    }

    // ------------------------------------------------------------------ ekranı uyanık tut
    @SuppressWarnings("deprecation")
    static synchronized void uyandir(Context c, long sureMs) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (pm == null) return;
        if (ekranKilidi == null) {
            ekranKilidi = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "NeonVideoBot:paylasim");
            ekranKilidi.setReferenceCounted(false);
        }
        ekranKilidi.acquire(sureMs);
    }

    static synchronized void uyutmaBirak() {
        if (ekranKilidi != null && ekranKilidi.isHeld()) ekranKilidi.release();
    }

    static boolean ekranAcik(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isInteractive();
    }

    static void sonSonuc(Context c, String metin) {
        sp(c).edit().putString("sonSonuc", metin + " · " + java.text.DateFormat.getDateTimeInstance(
                java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(new java.util.Date())).apply();
    }

    static void hata(Context c, String metin) {
        sonSonuc(c, "✗ " + metin);
        uyutmaBirak();
        UretimServisi.bitti(c, "Instagram paylaşımı: " + metin);
    }

    // ------------------------------------------------------------------ akış
    /**
     * Zamanı gelince (ya da "Şimdi dene" ile) çağrılır.
     * uretebilir: sırada video yoksa önce bir video üretilsin mi (üretimden sonra tekrar çağrılırken false).
     */
    static void baslat(Context c, boolean uretebilir) {
        Context ac = c.getApplicationContext();
        if (!instagramVar(ac)) { hata(ac, "Instagram yüklü değil"); return; }
        if (!erisilebilirlikAcik(ac) || PaylasimErisimServisi.ornek == null) {
            hata(ac, "Erişilebilirlik izni kapalı. Uygulamada Ayarlar → Otomatik Instagram'dan aç.");
            return;
        }
        if (PaylasimErisimServisi.gorevVar()) return; // zaten bir paylaşım sürüyor
        // üretimden sonra çağrıldığında ekranı biz açmış olabiliriz: üretim öncesi durumu kullan
        boolean ekranKapaliydi = uretebilir ? !ekranAcik(ac) : uretimOncesiEkranKapali;
        JSONObject v = siradaki(ac);
        if (v == null) {
            if (uretebilir && ayar(ac).optBoolean("uret", true)) {
                uretimOncesiEkranKapali = ekranKapaliydi;
                uyandir(ac, 30 * 60 * 1000L);
                Intent i = new Intent(ac, MainActivity.class)
                        .putExtra(MainActivity.OTO_URET, true)
                        .putExtra(UyandirEtkinligi.EKRAN_KAPALIYDI, ekranKapaliydi)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                PaylasimErisimServisi.etkinlikBaslat(ac, i);
            } else {
                hata(ac, "Sırada paylaşılacak video yok");
            }
            return;
        }
        uyandir(ac, 10 * 60 * 1000L);
        Intent i = new Intent(ac, UyandirEtkinligi.class)
                .putExtra(UyandirEtkinligi.URI, v.optString("uri"))
                .putExtra(UyandirEtkinligi.ACIKLAMA, v.optString("aciklama"))
                .putExtra(UyandirEtkinligi.EKRAN_KAPALIYDI, ekranKapaliydi)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        PaylasimErisimServisi.etkinlikBaslat(ac, i);
    }
}
