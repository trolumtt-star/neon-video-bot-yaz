package com.neonvideobot.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;

/**
 * Görünmez ara ekran: ekranı açar, (PIN'siz) kilidi kaldırır ve paylaşım görevini erişilebilirlik
 * servisine verir. Servis gerekirse interneti açar, Instagram'ı videoyla açar, yüklemeyi bekler,
 * açtığı interneti kapatır ve ekranı tekrar kilitler.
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

        if (!PaylasimErisimServisi.gorevBaslat(this, uriS, aciklama, ekranKapaliydi)) {
            OtoPaylasim.hata(this, "Erişilebilirlik servisi kapalı");
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
