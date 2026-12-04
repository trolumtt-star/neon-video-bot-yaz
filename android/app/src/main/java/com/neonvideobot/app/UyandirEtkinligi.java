package com.neonvideobot.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;

import java.util.List;

/**
 * Görünmez ara ekran: ekranı açar, (PIN'siz) kilidi kaldırır, Instagram'ı videoyla açar
 * ve erişilebilirlik servisine "şimdi paylaş" görevini verir.
 */
public class UyandirEtkinligi extends Activity {
    static final String URI = "uri";
    static final String ACIKLAMA = "aciklama";
    static final String EKRAN_KAPALIYDI = "ekranKapaliydi";

    private boolean bitti = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null && km.isKeyguardLocked()) {
            km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() { devam(); }
                @Override public void onDismissError() { kilitHatasi(); }
                @Override public void onDismissCancelled() { kilitHatasi(); }
            });
        } else {
            devam();
        }
    }

    private void kilitHatasi() {
        if (bitti) return;
        bitti = true;
        String uri = getIntent().getStringExtra(URI);
        if (uri != null) OtoPaylasim.sonucYaz(this, uri, "bekliyor", "Ekran kilidi açılamadı");
        OtoPaylasim.hata(this, "Ekran kilidi (PIN/desen) açılamadı. Kilidi 'Yok' ya da 'Kaydırma' yap veya o saatte telefon açık olsun.");
        if (getIntent().getBooleanExtra(EKRAN_KAPALIYDI, false)) OtoPaylasim.ekraniKilitle(this);
        finish();
    }

    private void devam() {
        if (bitti) return;
        bitti = true;
        Intent gelen = getIntent();
        String uriS = gelen.getStringExtra(URI);
        String aciklama = gelen.getStringExtra(ACIKLAMA);
        boolean ekranKapaliydi = gelen.getBooleanExtra(EKRAN_KAPALIYDI, false);
        if (aciklama == null) aciklama = "";
        if (uriS == null) { finish(); return; }

        // yedek: açıklama panoda da dursun (yazma başarısız olursa yapıştırmak için)
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("aciklama", aciklama));
        } catch (Exception ignored) { }

        Uri uri = Uri.parse(uriS);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("video/*");
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.putExtra(Intent.EXTRA_TEXT, aciklama);
        i.setClipData(ClipData.newRawUri("video", uri));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        ComponentName hedef = reelsHedefi(i);
        if (hedef != null) i.setComponent(hedef);
        else i.setPackage(OtoPaylasim.IG);

        PaylasimErisimServisi.gorevBaslat(this, uriS, aciklama, ekranKapaliydi);
        try {
            startActivity(i);
        } catch (Exception e) {
            PaylasimErisimServisi.gorevIptal();
            OtoPaylasim.sonucYaz(this, uriS, "hata", "Instagram açılamadı");
            OtoPaylasim.hata(this, "Instagram açılamadı");
        }
        finish();
        overridePendingTransition(0, 0);
    }

    /**
     * Instagram'ın paylaşım hedefini seç. Önce normal "gönderi" (Akış) hedefi: videoyu tam uzunluğuyla alır
     * ve Instagram video gönderilerini zaten Reels olarak yayınlar. Reels kamerası hedefi (Clips) videoyu
     * kameranın süre sınırına (15/30/60/90 sn) göre kırptığı için sadece yedek olarak kullanılır.
     */
    private ComponentName reelsHedefi(Intent i) {
        Intent sorgu = new Intent(Intent.ACTION_SEND).setType("video/*").setPackage(OtoPaylasim.IG);
        List<ResolveInfo> l;
        try { l = getPackageManager().queryIntentActivities(sorgu, PackageManager.MATCH_DEFAULT_ONLY); }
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
}
