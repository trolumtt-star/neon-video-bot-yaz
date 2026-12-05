# 📱 Neon Video Bot

Telefonda tek tuşla **kendi işletmen için reklam videosu** üreten ücretsiz Android uygulaması.
Pastane, kuaför, diş kliniği, usta, kurs, otel… hangi işi yapıyorsan ona göre senaryo yazar, çizer,
seslendirir ve **1080x1920 MP4** olarak galeriye kaydeder (Reels / TikTok / Shorts).

**Nasıl bir video?** İki arkadaş sohbet eder; birinin derdi vardır (ör. *"Akşama misafir var, pasta lazım"*).
Diğeri senin markanı önerir, hemen ararlar, işletmen siparişi/randevuyu güler yüzle alır; arkadaş şaşırır,
telefonda markanın sayfası (öne çıkanlar + ürünler) gösterilir ve video senin logon, sloganın ve
"Hemen arayın" butonunla biter. Her videoda isimler, mekanlar, espriler ve kanca yazısı değişir.

## 🚀 Başlangıç
1. APK'yı indir ve kur (aşağıda).
2. İlk açılışta **işletmeni tanıt**: adı, ne iş yaptığın, ürünler/hizmetler, müşterinin nasıl aldığı
   (sipariş / randevu / rezervasyon / teklif / bilgi), öne çıkan özellikler, slogan, iletişim.
   Denemek için **🎲 Örnekle doldur**'a bas.
3. **Oluştur**'a bas. İnternet gerekmez.
4. İstersen **Ayarlar**'a ücretsiz bir **Gemini API anahtarı** ekle (Google AI Studio): senaryoları yapay zeka yazar,
   iki kişilik doğal Türkçe seslendirme yapılır. Anahtar sadece senin telefonunda saklanır, kimseyle paylaşılmaz.

Videolar sadece senin verdiğin bilgileri iddia eder; uydurma rakam, indirim ya da yorum yazmaz.
*Yapay zeka telefon asistanı* satan markalar için eski "telefonu yapay zeka açar" skeç tarzı
**Ayarlar → Skeç tarzı**'nda duruyor.

## 🎥 Reklam filmi (Gemini sahneleri yazar ve çizer)
**Oluştur → 🎥 Reklam filmi.** İşletme sahibinin kendi işini anlattığı 25-45 saniyelik film:
- Gemini, işletme bilgilerinden ve "reklamda ne vurgulansın" alanından (ya da o videoya yazdığın metinden) 5-7 sahnelik plan yazar.
  Örn. nakliyeci: paketleme → kamyona yükleme → otoyolda kamyon → yeni eve taşıma → mutlu müşteri.
- Hazır mekan uyuyorsa (sokak, meydan, sahil…) onu kullanır; uymuyorsa (ev içi, kamyon, dükkan, mutfak, atölye…)
  **sahneyi kendisi çizer**: arka plan + hareketli nesneler (kamyon kayar, işçi koliyle yürür, ürün nabız gibi atar).
- Her sahneyi işletme sahibinin ağzından anlatır (Gemini sesi ya da telefonun sesi), altyazı + müzik + marka kapanışı eklenir.
- Güvenlik: Gemini'nin yazdığı hiçbir kod çalıştırılmaz. Çizimler SVG olarak gelir, betik/dış bağlantı/gömülü içerik
  temizlenir ve sadece resim olarak çizilir (`js/svgSahne.js`). Plan ve çizim: `js/reklamFilm.js`.
- Gemini anahtarı yoksa hazır sahnelerle kısa tanıtım yapılır; ücretsiz anahtar yeterlidir (resim/video modeli kullanılmaz).

## ⬇️ İndir
**[NeonVideoBot.apk (son sürüm)](../../releases/latest/download/NeonVideoBot.apk)**

## 🎬 Sinema 3D (yeni)
**Oluştur → 🎬 Sinema 3D** seç, videoyu kendi cümlelerinle anlat (ör. *"Çanakkale'de cephede savaşırken…"*)
ya da bir özel gün çipine dokun (10 Kasım, 18 Mart, 23 Nisan, 19 Mayıs, 30 Ağustos, 29 Ekim, Yılbaşı, Reklam).
Filmin sonunda senin markan, sloganın ve butonun çıkar.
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
