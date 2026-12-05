# 📱 Neon Video Bot

Telefonda tek tuşla **yapay zeka reklam videosu** üreten Android uygulaması.

Gemini her gün yeni bir senaryo yazar: iki esnaf sohbet ederken birinin telefonu çalar, telefonu
yapay zeka asistanı açar, sipariş/randevuyu alır; diğer esnaf "Nasıl ya?!" der ve panel gösterilir.
Uygulama sahneleri piksel sanat olarak çizer, Gemini ile iki kişilik Türkçe seslendirme yapar,
müzik ve efektleri ekler ve **1080x1920 MP4** olarak galeriye kaydeder (Reels / TikTok / Shorts).

## ⬇️ İndir
**[NeonVideoBot.apk (son sürüm)](../../releases/latest/download/NeonVideoBot.apk)**

## 🎬 Sinema 3D (yeni)
**Oluştur → 🎬 Sinema 3D** seç, videoyu kendi cümlelerinle anlat (ör. *"Çanakkale'de cephede savaşırken…"*)
ya da bir özel gün çipine dokun (10 Kasım, 18 Mart, 23 Nisan, 19 Mayıs, 30 Ağustos, 29 Ekim, Yılbaşı, Reklam).
- Gemini anahtarı varsa anlattığını sahne sahne plana çevirir: mekan, karakterler, eylemler, kamera, ışık, yazılar, alıntılar.
- Telefon videoyu **3D motorla** çizer: eli kolu ayağı ayrı hareket eden insanlar, dalgalanan bayraklar, 8 mekan
  (sokak, Anıtkabir, cephe, meydan, okul, sahil, tepe, siyah kart), duman/patlama/havai fişek/kar/yağmur.
- Müziği kendisi besteler (huzunlu ney ağıtı, destansı davul, neşeli marş, gergin, umut) ve efektleri ekler (siren, top, rüzgar, dalga, alkış…).
- Kod: `js/sinemaMotor.js` (3D motor + mekanlar), `js/sinemaPlan.js` (Gemini planı + şablonlar), `js/sinemaSes.js` (müzik/efekt sentezi).

## ⏰ Otomatik Instagram (zamanlanmış paylaşım)
**Ayarlar → Otomatik Instagram**: saat(ler) ekle, anahtarı aç. Her gün o saatlerde sıradaki video Instagram'a Reels olarak
açıklama + hashtaglerle kendiliğinden paylaşılır. Sırada video yoksa (istersen) önce bir video üretilir.
- **Erişilebilirlik** izni: Instagram'da İleri → açıklama → Paylaş adımlarını yapar. Sadece Instagram ekranlarını okur,
  sadece zamanlanmış paylaşım sırasında dokunur. Android 13+ ayar gri görünürse: Uygulama bilgisi → ⋮ → *Kısıtlanmış ayarlara izin ver*.
- **Cihaz yönetimi** izni: ekran kapalıyken paylaştıysa iş bitince ekranı tekrar kilitler (sadece "ekranı kilitle" yetkisi).
- **Pil kısıtlaması**: kaldır ki Android uygulamayı uyutup saati kaçırmasın.
- **İnternet kapalıysa**: Wi-Fi / mobil veriyi (seçtiğini) erişilebilirlikle İnternet panelinden ya da hızlı ayarlardan açar,
  video Instagram'a yüklenince (yükleme yazısı kaybolup veri gönderimi durunca) **sadece kendi açtığını** kapatır,
  ana ekrana döner ve ekran kapalıyken başladıysa ekranı kilitler. Yükleme 15 dk'yı geçerse interneti açık bırakır.
- Ekran kilidi PIN/desen ise telefon kilidi kendisi açamaz: o saatte telefon açık olmalı ya da kilit "Kaydırma/Yok" olmalı.
- Videolar sekmesinde her videonun durumu görünür (📅 sırada / ✓ Instagram'da / ✗ hata); *Otomatik sıraya al / Sıradan çıkar* ile elle yönet.
- Kod: `OtoPaylasim.java` (sıra + alarm), `PaylasimErisimServisi.java` (Instagram adımları), `UyandirEtkinligi.java` (ekranı açıp Instagram'ı başlatır), `YoneticiAlici.java`.
- Not: Instagram arayüzünü değiştirirse düğme adları değişebilir; o zaman `PaylasimErisimServisi` içindeki `ILERI / PAYLAS / TAMAM` listelerini güncelle.

## 🌙 Ekran kapalıyken üretim
Ekran kapanınca Android sayfadaki zamanlayıcıları dakikada bire kadar yavaşlatıyordu; üretim %70 civarında "takılıyordu".
Beklemeler artık yavaşlatılmayan bir Web Worker zamanlayıcısıyla yapılıyor (`web/js/zaman.js`). Ek güvence: üretim ekran
kapalıyken 60 sn ilerlemezse **gece modu** açılır (ekran en kısık, simsiyah, kilit ekranının üstünde); video bitince ekran
kendisi kilitlenir. Dokunursan karartma kalkar, üretim sürer.

## 🌡️ Isınma koruması
**Ayarlar → Isınma koruması** (varsayılan açık, sınır 41°C; seçim anında kaydedilir). Sadece senin sınırına bakar:
sınırın altında üretim **tam hızda** sürer. Sınır geçilince **soğutma modu**:
- tüm çizim ve video kodlama durur (işlemci/ekran kartı boşa çıkar), önizleme çizilmez
- ekran kapanır (cihaz yönetimi izni + "Soğuturken ekranı kapat" açıksa) ya da en kısığa iner, "ekran açık kalsın" bırakılır
- şarjdaysa uyarır (şarj en büyük ısı kaynaklarından)
- pil sıcaklığı sınırın 2°C altına inince kaldığı yerden tam hızla devam eder (en fazla 30 dk bekler)
- tek istisna: Android "kritik ısınma" (THERMAL_STATUS_CRITICAL) bildirirse sınırı beklemeden soğutur

## Kullanım
1. APK'yı kur, uygulamayı aç.
2. **Ayarlar** → Gemini API anahtarını yapıştır ([ücretsiz al](https://aistudio.google.com/apikey)) → Kaydet.
3. **Oluştur**: kaç video istediğini seç, büyük butona bas.
4. **Videolar**: izle, Instagram / TikTok / YouTube'a tek dokunuşla paylaş (açıklama + hashtag otomatik kopyalanır).

API anahtarı yokken uygulama hazır demo senaryolarla çalışır.

## Yapı
- `web/`: uygulamanın kendisi (HTML/JS). Senaryo, ses, piksel çizim ve MP4 kodlama burada.
  - `js/gemini.js`: senaryo (JSON şema) + çok konuşmacılı TTS
  - `js/piksel.js`: mekanlar (kafe, dükkan önü, sahil), karakterler
  - `js/sahne.js`: zaman çizelgesi, kamera, balonlar, telefon arayüzü, panel, kapanış
  - `js/ses.js`: replik bölme, efektler, müzik, miksaj
  - `js/kodla.js`: WebCodecs + MP4 paketleyici
- `android/`: WebView kabuğu (galeriye kaydetme, paylaşma).
- Her `main` push'unda GitHub Actions APK derler ve Releases'a koyar.
