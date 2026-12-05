package com.neonvideobot.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.app.admin.DevicePolicyManager;
import android.provider.Settings;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import androidx.webkit.WebViewAssetLoader;

import java.io.OutputStream;

public class MainActivity extends Activity {
    private static final String ADRES = "https://appassets.androidplatform.net/assets/index.html";
    static MainActivity ornek;
    private WebView web;
    private OutputStream akis;
    private Uri aktifUri;
    private TextToSpeech tts;
    private volatile int ttsDurum = 0; // 0 hazırlanıyor, 1 hazır, -1 yok
    private final ConcurrentHashMap<String, CountDownLatch> bekleyen = new ConcurrentHashMap<>();
    private static final Locale TR = new Locale("tr", "TR");
    static final String OTO_URET = "otoUret";
    private volatile String bekleyenKomut = null;
    // üretim bekçisi: JS her ilerlemede nabız atar; ekran kapalıyken nabız durursa gece modu açılır
    static volatile long sonNabiz = 0;
    static volatile boolean uretimSuruyor = false;
    private boolean geceModunda = false;
    private volatile boolean otoUretimde = false;
    private PowerManager.WakeLock geceKilidi;

    /**
     * Ekran kapalıyken Android uygulamanın içindeki zamanlamayı/çizimi yavaşlatıp üretimi durdurabiliyor.
     * Üretim takılınca: ekranı en kısık parlaklıkta, kilit ekranının üstünde siyah olarak açarız.
     * Uygulama görünür olunca üretim kaldığı yerden devam eder; bitince ekran tekrar kilitlenir.
     */
    @SuppressWarnings("deprecation")
    void geceModuAc() {
        if (!geceModunda) {
            geceModunda = true;
            setShowWhenLocked(true);
            setTurnScreenOn(true);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = 0.01f;
            getWindow().setAttributes(lp);
            if (web != null) web.evaluateJavascript("window.geceModu && window.geceModu(true)", null);
        }
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            if (geceKilidi == null) {
                geceKilidi = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "NeonVideoBot:gece");
                geceKilidi.setReferenceCounted(false);
            }
            geceKilidi.acquire(20_000); // ekranı yakar; sonra pencerenin KEEP_SCREEN_ON'u açık tutar
        }
        // başka uygulamaya geçildiyse öne getir
        PaylasimErisimServisi.etkinlikBaslat(this, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        sonNabiz = System.currentTimeMillis();
    }

    void geceModuKapat(boolean kilitle) {
        if (!geceModunda) return;
        geceModunda = false;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        if (!otoUretimde) { setShowWhenLocked(false); setTurnScreenOn(false); }
        if (web != null) web.evaluateJavascript("window.geceModu && window.geceModu(false)", null);
        if (geceKilidi != null && geceKilidi.isHeld()) geceKilidi.release();
        // ekranı biz açtık: üretim bitince tekrar kilitle (zamanlanmış paylaşım sürecekse o kilitler)
        if (kilitle && !otoUretimde) OtoPaylasim.ekraniKilitle(this);
    }

    void uretimiDurdur() {
        runOnUiThread(() -> web.evaluateJavascript("window.uretimiDurdur && window.uretimiDurdur()", null));
    }

    private void ttsBaslat() {
        tts = new TextToSpeech(getApplicationContext(), durum -> {
            if (durum == TextToSpeech.SUCCESS) {
                int r = tts.setLanguage(TR);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { bitir(id); }
                    @Override public void onError(String id) { bitir(id); }
                    @Override public void onError(String id, int kod) { bitir(id); }
                });
                ttsDurum = r >= 0 ? 1 : -1;
            } else {
                ttsDurum = -1;
            }
        });
    }

    private void bitir(String id) {
        CountDownLatch l = bekleyen.remove(id);
        if (l != null) l.countDown();
    }

    private boolean ttsBekle() {
        long son = System.currentTimeMillis() + 8000;
        while (ttsDurum == 0 && System.currentTimeMillis() < son) {
            try { Thread.sleep(50); } catch (InterruptedException e) { return false; }
        }
        return ttsDurum == 1;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ornek = this;
        UretimServisi.kanallar(this);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        ttsBaslat();
        web = new WebView(this);
        // ekran kapalıyken / arka plandayken de çizim yavaşlamasın
        web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        web.setBackgroundColor(Color.BLACK);
        setContentView(web);

        final WebViewAssetLoader yukleyici = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(true);
        ws.setTextZoom(100);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                return yukleyici.shouldInterceptRequest(req.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if ("appassets.androidplatform.net".equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Kopru(), "Android");
        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(ADRES);
        otoNiyet(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (otoNiyet(intent)) {
            web.evaluateJavascript("window.otoUret ? window.otoUret() : false", deger -> {
                if ("true".equals(deger)) bekleyenKomut = null;
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.evaluateJavascript("window.otoYenile && window.otoYenile()", null);
    }

    /** Zamanlanmış paylaşım "önce video üret" dediyse: kilit ekranının üstünde aç, üretimi başlat. */
    private boolean otoNiyet(Intent i) {
        if (i == null || !i.getBooleanExtra(OTO_URET, false)) return false;
        i.removeExtra(OTO_URET);
        otoUretimde = true;
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        bekleyenKomut = "uret";
        return true;
    }

    @Override
    protected void onDestroy() {
        if (ornek == this) ornek = null;
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.geriTusu ? window.geriTusu() : false", deger -> {
            if (!"true".equals(deger)) MainActivity.super.onBackPressed();
        });
    }

    /** JavaScript'ten çağrılan köprü: window.Android.* */
    private class Kopru {
        @JavascriptInterface
        public boolean dosyaBasla(String ad, String mime) {
            try {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Video.Media.DISPLAY_NAME, ad);
                cv.put(MediaStore.Video.Media.MIME_TYPE, mime == null || mime.isEmpty() ? "video/mp4" : mime);
                cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/NeonVideoBot");
                cv.put(MediaStore.Video.Media.IS_PENDING, 1);
                aktifUri = getContentResolver().insert(
                        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv);
                if (aktifUri == null) return false;
                akis = getContentResolver().openOutputStream(aktifUri);
                return akis != null;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean dosyaParca(String b64) {
            try {
                akis.write(Base64.decode(b64, Base64.DEFAULT));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public String dosyaBitir() {
            try {
                akis.flush();
                akis.close();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Video.Media.IS_PENDING, 0);
                getContentResolver().update(aktifUri, cv, null, null);
                return aktifUri.toString();
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean paylas(String uri, String metin, String paket) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("video/mp4");
                i.putExtra(Intent.EXTRA_STREAM, Uri.parse(uri));
                i.putExtra(Intent.EXTRA_TEXT, metin);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if (paket != null && !paket.isEmpty()) {
                    i.setPackage(paket);
                    startActivity(i);
                } else {
                    Intent secici = Intent.createChooser(i, "Videoyu paylaş");
                    secici.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(secici);
                }
                return true;
            } catch (ActivityNotFoundException e) {
                return false;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void kopyala(String metin) {
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("aciklama", metin));
            });
        }

        @JavascriptInterface
        public void ac(String adres) {
            runOnUiThread(() -> {
                try {
                    Uri u = Uri.parse(adres);
                    Intent i = new Intent(Intent.ACTION_VIEW);
                    if ("content".equals(u.getScheme())) {
                        i.setDataAndType(u, "video/*");
                        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } else {
                        i.setData(u);
                    }
                    startActivity(i);
                } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void sil(String adres) {
            try { getContentResolver().delete(Uri.parse(adres), null, null); } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void arkaPlanBasla() {
            sonNabiz = System.currentTimeMillis();
            uretimSuruyor = true;
            Intent i = new Intent(MainActivity.this, UretimServisi.class);
            try { startForegroundService(i); } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void bildirim(String metin, int yuzde) {
            UretimServisi.guncelle(MainActivity.this, metin, yuzde);
        }

        @JavascriptInterface
        public void arkaPlanBitir(String mesaj) {
            uretimSuruyor = false;
            runOnUiThread(() -> geceModuKapat(true));
            stopService(new Intent(MainActivity.this, UretimServisi.class));
            if (mesaj != null && !mesaj.isEmpty()) UretimServisi.bitti(MainActivity.this, mesaj);
        }

        @JavascriptInterface
        public String ttsSesler() {
            JSONArray a = new JSONArray();
            if (!ttsBekle()) return a.toString();
            try {
                java.util.Set<Voice> sesler = tts.getVoices();
                if (sesler != null) for (Voice v : sesler) {
                    if (v.getLocale() == null || !"tr".equals(v.getLocale().getLanguage())) continue;
                    boolean kurulu = v.getFeatures() == null || !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
                    if (!kurulu) continue;
                    JSONObject o = new JSONObject();
                    o.put("ad", v.getName());
                    o.put("yerel", !v.isNetworkConnectionRequired());
                    a.put(o);
                }
                if (a.length() == 0) {
                    JSONObject o = new JSONObject();
                    o.put("ad", "");
                    o.put("yerel", true);
                    a.put(o);
                }
            } catch (Exception ignored) { }
            return a.toString();
        }

        @JavascriptInterface
        public String tts(String metin, String ses, float perde, float hiz) {
            if (!ttsBekle()) return "";
            File f = new File(getCacheDir(), "tts_" + System.nanoTime() + ".wav");
            String id = UUID.randomUUID().toString();
            CountDownLatch l = new CountDownLatch(1);
            bekleyen.put(id, l);
            try {
                synchronized (MainActivity.this) {
                    boolean secildi = false;
                    if (ses != null && !ses.isEmpty()) {
                        java.util.Set<Voice> sesler = tts.getVoices();
                        if (sesler != null) for (Voice v : sesler) {
                            if (v.getName().equals(ses)) { tts.setVoice(v); secildi = true; break; }
                        }
                    }
                    if (!secildi) tts.setLanguage(TR);
                    tts.setPitch(perde);
                    tts.setSpeechRate(hiz);
                    Bundle b = new Bundle();
                    b.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, id);
                    if (tts.synthesizeToFile(metin, b, f, id) != TextToSpeech.SUCCESS) { bekleyen.remove(id); return ""; }
                    l.await(40, TimeUnit.SECONDS);
                }
                if (!f.exists() || f.length() < 100) return "";
                byte[] veri = Files.readAllBytes(f.toPath());
                return Base64.encodeToString(veri, Base64.NO_WRAP);
            } catch (Exception e) {
                return "";
            } finally {
                bekleyen.remove(id);
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }

        // ------------------------------------------------ otomatik Instagram paylaşımı
        @JavascriptInterface
        public String otoDurum() {
            JSONObject o = OtoPaylasim.durum(MainActivity.this);
            try { o.put("kuyruk", OtoPaylasim.kuyruk(MainActivity.this)); } catch (Exception ignored) { }
            return o.toString();
        }

        @JavascriptInterface
        public void otoAyarKaydet(String json) {
            try { OtoPaylasim.ayarKaydet(MainActivity.this, new JSONObject(json)); } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void otoEkle(String uri, String aciklama, String baslik, boolean elle) {
            OtoPaylasim.ekle(MainActivity.this, uri, aciklama, baslik, elle);
        }

        @JavascriptInterface
        public void otoCikar(String uri) {
            if (uri != null) OtoPaylasim.cikar(MainActivity.this, uri);
        }

        @JavascriptInterface
        public void otoSimdi() {
            runOnUiThread(() -> OtoPaylasim.baslat(MainActivity.this, true));
        }

        @JavascriptInterface
        public String bekleyenKomut() {
            String k = bekleyenKomut;
            bekleyenKomut = null;
            return k == null ? "" : k;
        }

        @JavascriptInterface
        public void otoUretimBitti(int adet) {
            runOnUiThread(() -> {
                otoUretimde = false;
                setShowWhenLocked(false);
                setTurnScreenOn(false);
                if (adet > 0) OtoPaylasim.baslat(MainActivity.this, false);
                else OtoPaylasim.hata(MainActivity.this, "Paylaşım için video üretilemedi");
            });
        }

        @JavascriptInterface
        public void izinAc(String hangi) {
            runOnUiThread(() -> {
                try {
                    Intent i;
                    if ("erisim".equals(hangi)) {
                        i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                    } else if ("kisitli".equals(hangi)) {
                        i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                    } else if ("yonetici".equals(hangi)) {
                        i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, OtoPaylasim.yoneticiAdi(MainActivity.this))
                                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                                        "Paylaşım için ekran kapalıyken açıldıysa, iş bitince ekranı tekrar kilitlemek için.");
                    } else if ("pil".equals(hangi)) {
                        i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()));
                    } else {
                        return;
                    }
                    startActivity(i);
                } catch (Exception e) {
                    try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { }
                }
            });
        }

        // ------------------------------------------------ üretim bekçisi
        @JavascriptInterface
        public void nabiz() { sonNabiz = System.currentTimeMillis(); }

        /** Gece modu ekranına dokunulunca: karartmayı kaldır (üretim sürer). */
        @JavascriptInterface
        public void geceModuBitir() { runOnUiThread(() -> geceModuKapat(false)); }

        // ------------------------------------------------ ısınma koruması
        /** {pil: pil sıcaklığı °C, termal: 0-6 (Android termal durumu), headroom: 0-1+ (yoksa -1)} */
        @JavascriptInterface
        public String isiDurum() {
            JSONObject o = new JSONObject();
            try {
                Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int t = b == null ? Integer.MIN_VALUE : b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                o.put("pil", t == Integer.MIN_VALUE ? 0 : t / 10.0);
                o.put("sarj", b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                o.put("termal", pm == null ? 0 : pm.getCurrentThermalStatus());
                double hr = -1;
                if (pm != null && Build.VERSION.SDK_INT >= 30) {
                    float h = pm.getThermalHeadroom(10);
                    if (!Float.isNaN(h)) hr = h;
                }
                o.put("headroom", hr);
            } catch (Exception ignored) { }
            return o.toString();
        }

        /**
         * Soğutma modu. bas=true: ekranı en kısığa indir, "ekran açık kalsın"ı bırak ve (istenirse, cihaz
         * yönetimi izni varsa) ekranı kapat. bas=false: eski hâline döndür. Dönüş: telefon şarjda mı.
         */
        @JavascriptInterface
        public boolean sogut(boolean bas, boolean ekraniKapat) {
            runOnUiThread(() -> {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = bas || geceModunda ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
                getWindow().setAttributes(lp);
                if (bas) {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    if (ekraniKapat && OtoPaylasim.ekranAcik(MainActivity.this)) OtoPaylasim.ekraniKilitle(MainActivity.this);
                } else if (uretimSuruyor) {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            });
            try {
                Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                return b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            } catch (Exception e) {
                return false;
            }
        }

        /** Soğuma molasında ekranı en kısık parlaklığa indirir (ekran da ısıtır). */
        @JavascriptInterface
        public void ekranKarart(boolean karart) {
            runOnUiThread(() -> {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = karart || geceModunda ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
                getWindow().setAttributes(lp);
            });
        }

        @JavascriptInterface
        public void ekranAcik(boolean acik) {
            runOnUiThread(() -> {
                if (acik) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
    }
}
