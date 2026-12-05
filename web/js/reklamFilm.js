// REKLAM FİLMİ: işletmenin kendi işini anlatan sahne sahne reklam.
// 1) Gemini plan yazar: hazır mekan uyuyorsa onu seçer, uymuyorsa "ozel" sahne ister ve ne çizileceğini tarif eder.
// 2) Her "ozel" sahneyi Gemini ayrı bir çağrıda vektör (SVG) olarak çizer: arka plan + hareketli nesneler.
// 3) Her sahnede işletme sahibinin ağzından kısa anlatım (seslendirilir + altyazı).
import { MEKANLAR, KAMERALAR, TIPLER, EYLEMLER } from './sinemaMotor.js';
import { metinModelleri, modelTemizle } from './gemini.js';
import { HAREKETLER, OZEL_KAMERALAR } from './svgSahne.js';
import { RUHLAR } from './sinemaPlan.js';
import { liste, TIP_ACIKLAMA } from './uretec.js';
import { uyu } from './zaman.js';

const API = 'https://generativelanguage.googleapis.com/v1beta/models/';
const S = (t, e = {}) => ({ type: t, ...e });
const ZAMANLAR = ['safak', 'sabah', 'gun', 'aksam', 'gece', 'bulutlu'];
const HAZIR_MEKAN = MEKANLAR.filter(m => m !== 'anitkabir' && m !== 'cephe'); // reklamda anlamsız olanlar hariç

const PLAN_SEMA = S('OBJECT', {
  properties: {
    baslik: S('STRING'), aciklama: S('STRING'), muzik: S('STRING', { enum: RUHLAR }),
    sahneler: S('ARRAY', {
      items: S('OBJECT', {
        properties: {
          mekan: S('STRING', { enum: [...HAZIR_MEKAN, 'ozel'] }),
          cizim: S('STRING'), anlatim: S('STRING'), yazi: S('STRING'),
          zaman: S('STRING', { enum: ZAMANLAR }), kamera: S('STRING', { enum: [...new Set([...KAMERALAR, ...OZEL_KAMERALAR])] }),
          karakterler: S('ARRAY', { items: S('OBJECT', { properties: { tip: S('STRING', { enum: TIPLER }), eylem: S('STRING', { enum: EYLEMLER }), adet: S('INTEGER') }, required: ['tip', 'eylem', 'adet'] }) }),
        }, required: ['mekan', 'cizim', 'anlatim', 'yazi', 'zaman', 'kamera'],
      }),
    }),
    kapanis: S('OBJECT', { properties: { baslik: S('STRING'), alt: S('STRING'), anlatim: S('STRING') }, required: ['baslik', 'alt', 'anlatim'] }),
  }, required: ['baslik', 'aciklama', 'muzik', 'sahneler', 'kapanis'],
});

const CIZIM_SEMA = S('OBJECT', {
  properties: {
    arka: S('STRING'),
    katmanlar: S('ARRAY', {
      items: S('OBJECT', {
        properties: {
          ad: S('STRING'), svg: S('STRING'), x: S('NUMBER'), y: S('NUMBER'), genislik: S('NUMBER'),
          hareket: S('STRING', { enum: HAREKETLER }), dx: S('NUMBER'), dy: S('NUMBER'),
        }, required: ['ad', 'svg', 'x', 'y', 'genislik', 'hareket', 'dx', 'dy'],
      }),
    }),
  }, required: ['arka', 'katmanlar'],
});

function isletme(ayar) {
  const tip = TIP_ACIKLAMA[ayar.tip] ? ayar.tip : 'siparis';
  return `İŞLETME / MARKA: ${ayar.marka || '-'}${ayar.isletmeTuru ? ` (${ayar.isletmeTuru})` : ''}
NE SUNUYOR: ${ayar.urun || '-'}
ÜRÜNLER / HİZMETLER: ${liste(ayar.urunler).join(', ') || '-'}
ÖNE ÇIKANLAR (sadece bunları iddia et): ${liste(ayar.farklar).join(', ') || '-'}
MÜŞTERİ NASIL ALIR: ${TIP_ACIKLAMA[tip]}
REKLAMDA VURGULANACAK: ${ayar.vurgu || '-'}
HEDEF KİTLE: ${ayar.sektorler || '-'}
SLOGAN: ${ayar.slogan || '-'}  |  İLETİŞİM: ${ayar.iletisim || '-'}`;
}

const PLAN_TALIMAT = (ayar, istem, varyant) => `Sen kısa dikey reklam filmleri (Instagram Reels) yazan bir yönetmensin. Aşağıdaki işletme için, işletme sahibinin KENDİ İŞİNİ ANLATTIĞI 25-45 saniyelik bir reklam filmi planı yaz.

${isletme(ayar)}
${istem ? `\nKULLANICININ İSTEĞİ (öncelikli): """${istem}"""` : ''}

SAHNELER (5-7 sahne):
- Her sahne işin gerçek bir anını göstersin (ör. nakliyeci: eşyaları paketleme, kamyona yükleme, otoyolda giden kamyon, yeni eve taşıma, mutlu müşteri). İlk sahne merak uyandırsın, son sahne sonucu/mutluluğu göstersin.
- mekan: Hazır mekanlardan biri sahneye GERÇEKTEN uyuyorsa onu seç: ${HAZIR_MEKAN.map(m => m).join(', ')} (sokak: şehir sokağı, meydan: kalabalık meydan, okul: okul bahçesi, sahil: deniz kenarı, tepe: yeşil tepe, siyah: düz siyah kart sadece yazı için). Uymuyorsa (ev içi, dükkan içi, kamyon, mutfak, klinik, atölye, otoyol…) "ozel" seç; bu sahne özel olarak çizilecek. Reklamların çoğu "ozel" sahnelerden oluşur.
- cizim: "ozel" sahnede ne çizileceğinin açık, görsel tarifi (ortam + 1-4 nesne/kişi + kim ne yapıyor + hareket yönü). Örn: "Evin önünde açık kasalı beyaz kamyon; iki taşıyıcı işçi kolilerle soldan kamyona doğru yürüyor; kaldırımda bir koltuk." Hazır mekanda kısa not yaz.
- anlatim: İşletme sahibinin ağzından seslendirilecek 1 cümle (en fazla 18 kelime, doğal konuşma Türkçesi, "biz" diliyle). Hepsi art arda okununca akıcı bir reklam metni olsun.
- yazi: ekranda büyük çıkacak kısa vurgu (en fazla 5 kelime) ya da boş.
- karakterler: sadece hazır mekanlarda (tip/eylem listesinden); ozel sahnede boş dizi.
- kamera: ozel sahnede ${OZEL_KAMERALAR.join(', ')}; hazır mekanda ${KAMERALAR.join(', ')}.
- UYDURMA rakam, ödül, indirim, garanti YAZMA; sadece verilen bilgileri kullan.
- muzik: işe uygun ruh hali (çoğunlukla neseli ya da umut).
- kapanis.baslik: slogan ya da kısa davet; kapanis.alt: iletişim bilgisi (yoksa boş); kapanis.anlatim: marka adını söyleyen kısa kapanış cümlesi.
- aciklama: Instagram açıklaması: 2-3 cümle + işletmeye uygun 6-10 Türkçe hashtag.
${ayar.ekTalimat ? '- EK TALİMAT: ' + ayar.ekTalimat : ''}
${varyant ? `- Bu ${varyant + 1}. versiyon: öncekilerden farklı sahneler ve farklı bir kurgu dene.` : ''}`;

const CIZIM_TALIMAT = (ayar, sh) => `Sen modern, sade ve renkli flat (düz) vektör illüstrasyonlar çizen bir illüstratörsün. Dikey reklam videosunun (1080x1920) bir sahnesini SVG kodu olarak çiz.

SAHNE: ${sh.cizim}
ZAMAN: ${sh.zaman || 'gun'}  |  İŞLETME: ${ayar.marka || ''}${ayar.isletmeTuru ? ` (${ayar.isletmeTuru})` : ''}

ÇIKTI:
1) arka: TAM EKRAN arka plan SVG'si, viewBox="0 0 1080 1920". Ortamın kendisi: gökyüzü/duvarlar, zemin/yol, sabit eşyalar, binalar. Derinlik için 2-3 katman, yumuşak gölgeler, gradyanlar. Sahnenin en önemli kısmı y=350..1500 arasında olsun; üst (0-300) ve alt (1550-1920) yazı/altyazı için sade kalsın. Hareket edecek nesneleri arka plana ÇİZME.
2) katmanlar: Hareket eden ya da öne çıkan 1-4 nesne (kamyon, koli, işçi, müşteri, ürün…). Her biri AYRI ve kendi viewBox'ı olan SVG, arka planı şeffaf, nesne viewBox'ı tam doldursun.
   - x, y: nesnenin ALT-ORTA noktasının (yere bastığı yer) sahnedeki konumu (0-1080, 0-1920). genislik: sahnedeki genişliği (px). Ölçekler gerçekçi olsun (insan ~220-300 px boyunda görünür, kamyon ~700 px genişlikte).
   - hareket: "sabit" | "kay" (dx,dy kadar düzgün kayar: araçlar) | "yuru" (dx,dy kadar yürür, hafif zıplar: insanlar, taşıyıcılar) | "zipla" (yerinde/dx boyunca zıplar) | "salla" (hafif sallanır) | "nabiz" (hafif büyüyüp küçülür: ürün vurgusu) | "don". dx, dy: sahne boyunca toplam yer değiştirme (px). Hareket sahnenin anlamına uysun (ör. kamyon dx=-900 ile soldan çıkar; işçi kamyona doğru dx=250).
   - Sırası: arkadan öne. Hareket eden nesneyi gittiği yöne bakacak şekilde çiz (sola gidiyorsa ön tarafı solda).
KURALLAR:
- İnsanlar sevimli, basit çizgi film karakterleri: yuvarlak kafa, saç, gövde, kollar, bacaklar, işe uygun kıyafet (iş tulumu, önlük, forma). Yüz: iki nokta göz, gülümseme.
- Renkler uyumlu ve canlı; ${ayar.palet === 'mor' ? 'mor-mavi' : ayar.palet === 'yesil' ? 'yeşil-mavi' : 'sıcak kırmızı-turuncu'} vurgular kullan.
- Yazı ÇİZME; sadece tabela/araç üstünde "${ayar.marka || ''}" yazabilirsin (text etiketi, font-family="sans-serif", kalın).
- Sadece şu etiketleri kullan: svg, g, defs, path, rect, circle, ellipse, polygon, polyline, line, text, linearGradient, radialGradient, stop. script, style, image, foreignObject, dış bağlantı ve animasyon YOK.
- arka en fazla ~9000 karakter, her katman en fazla ~4000 karakter. Kodu sıkı yaz (gereksiz boşluk yok).`;

/** JSON şemalı Gemini çağrısı: modelleri sırayla dener. */
async function geminiJson(ayar, metin, sema, durum, modeller, sicaklik = 1) {
  let son = null;
  for (const model of modeller) {
    for (let i = 0; i < 2; i++) {
      const r = await fetch(API + model + ':generateContent', {
        method: 'POST', headers: { 'Content-Type': 'application/json', 'x-goog-api-key': ayar.apiKey.trim() },
        body: JSON.stringify({ contents: [{ parts: [{ text: metin }] }], generationConfig: { responseMimeType: 'application/json', responseSchema: sema, temperature: sicaklik } }),
      });
      if (r.ok) {
        const j = await r.json();
        const txt = j.candidates?.[0]?.content?.parts?.map(p => p.text || '').join('') || '';
        try { if (txt) return JSON.parse(txt); } catch { }
        son = new Error(model + ': okunamayan cevap'); break;
      }
      let m = await r.text(); try { m = JSON.parse(m).error.message; } catch { }
      if ((r.status === 400 || r.status === 403) && /API key|API_KEY|permission/i.test(m)) throw new Error('API anahtarı geçersiz. Ayarlardan kontrol et.');
      son = new Error(`Gemini ${r.status} (${model}): ${m}`);
      if (r.status >= 500 && i === 0) { durum(`Gemini yoğun (${model}), tekrar deneniyor…`); await uyu(4000); continue; }
      if (r.status === 429) durum(`${model} kotası doldu, sıradaki model deneniyor…`);
      break;
    }
  }
  throw son || new Error('Gemini cevap vermedi');
}

export async function reklamPlani(ayar, istem, varyant = 0, durum = () => { }) {
  durum('Reklam filmi planlanıyor (Gemini)…');
  return geminiJson(ayar, PLAN_TALIMAT(ayar, istem, varyant), PLAN_SEMA, durum, metinModelleri(ayar), 1);
}

/** Çizim için daha güçlü modeller önce (lite modeller SVG'de zayıf kalabiliyor). */
function cizimModelleri(ayar) {
  const hepsi = metinModelleri(ayar);
  const guclu = hepsi.filter(m => !/lite/.test(m));
  return [...new Set([...guclu, ...hepsi, modelTemizle(ayar.metinModeli)])];
}

export async function sahneCiz(ayar, sh, durum = () => { }) {
  return geminiJson(ayar, CIZIM_TALIMAT(ayar, sh), CIZIM_SEMA, durum, cizimModelleri(ayar), .8);
}

// ------------------------------------------------------------ internetsiz yedek (Gemini yoksa)
// Hazır mekanlarla, işletme bilgilerinden kısa bir tanıtım filmi.
export function reklamYerel(ayar, varyant = 0) {
  const marka = ayar.marka || 'Markamız';
  const urunler = liste(ayar.urunler), farklar = liste(ayar.farklar);
  const tur = (ayar.isletmeTuru || 'işletme').toLocaleLowerCase('tr-TR');
  const r = (a, i = 0) => a[(i + varyant) % Math.max(1, a.length)];
  const sh = (mekan, o) => ({ mekan, zaman: 'sabah', kamera: 'yaklas', karakterler: [], yazi: '', cizim: '', ...o });
  const K = (tip, eylem, adet) => ({ tip, eylem, adet });
  const sahneler = [
    sh('siyah', { yazi: marka, anlatim: `Merhaba, biz ${marka}.` }),
    sh('sokak', { zaman: 'sabah', karakterler: [K('isadami', 'yuru', 1), K('kadin', 'yuru', 1)], yazi: urunler[0] ? urunler[0] : tur, anlatim: ayar.urun || `${urunler.slice(0, 3).join(', ')} işinde yanınızdayız.` }),
  ];
  if (farklar[0]) sahneler.push(sh('meydan', { zaman: 'gun', kamera: 'yuksel', karakterler: [K('sivil', 'el_salla', 24)], yazi: farklar[0], anlatim: `${farklar.slice(0, 2).join(', ')}. Bizde işler böyle yürür.` }));
  if (urunler.length > 1) sahneler.push(sh('sahil', { zaman: 'aksam', kamera: r(['pan_sag', 'yaklas']), karakterler: [K('sivil', 'yuru', 2)], yazi: r(urunler, 1), anlatim: `${urunler.slice(0, 4).join(', ')}; ne lazımsa buradayız.` }));
  sahneler.push(sh('tepe', { zaman: 'aksam', kamera: 'yuksel', karakterler: [K('sivil', 'el_salla', 3)], yazi: ayar.cta || 'Hemen arayın', anlatim: ayar.cta ? `${ayar.cta}!` : 'Hemen arayın, gerisini bize bırakın.' }));
  return {
    baslik: `${marka} · ${ayar.slogan || tur}`.slice(0, 60), aciklama: `${marka}: ${ayar.urun || urunler.join(', ')}\n${ayar.slogan || ''}`,
    muzik: 'umut', sahneler,
    kapanis: { baslik: ayar.slogan || ayar.cta || '', alt: ayar.iletisim || '', anlatim: `${marka}. ${ayar.slogan || ''}` },
  };
}
