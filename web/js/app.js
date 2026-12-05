import { senaryoUret, seslendir, modelTemizle, METIN_MODELLERI } from './gemini.js';
import { HAZIR } from './yerel.js';
import { rastgeleSenaryo, genellestir } from './uretec.js';
import { metniCoz, metneCevir, BOS_SABLON } from './senaryoMetin.js';
import { telefonSesiVar, telefonlaSeslendir, telefonlaAnlat } from './sesTelefon.js';
import { uyu, bosluk } from './zaman.js';
import { planla, cizici, OW, OH, FPS } from './sahne.js';
import { miksle, muzik } from './ses.js';
import { kodla } from './kodla.js';
import { planGemini, planYerel, planHazirla, OZEL_GUNLER } from './sinemaPlan.js';
import { cizici as sinemaCizici, OW as SOW, OH as SOH, FPS as SFPS } from './sinemaMotor.js';
import { sinemaSesi, anlatimKaristir } from './sinemaSes.js';
import { reklamPlani, sahneCiz, reklamYerel } from './reklamFilm.js';
import { sahneHazirla } from './svgSahne.js';
import { anlatimSeslendir } from './gemini.js';

const $ = s => document.querySelector(s);
const A = window.Android || null;
const VARSAYILAN = {
  apiKey: '', marka: '', sinemaIstem: '',
  // işletme bilgileri (ilk açılıştaki kurulumda sorulur)
  isletmeTuru: '', urun: '', urunler: '', tip: 'siparis', farklar: '', vurgu: '',
  slogan: '', cta: 'Hemen arayın', iletisim: '', sektorler: '', hashtagler: '',
  skecTuru: 'genel', // 'asistan': yapay zeka telefon asistanı satanlar için (telefonu yapay zeka açar)
  ekTalimat: '', palet: 'kirmizi', aiSes: 'Zephyr', sesMotoru: 'telefon', muzik: true,
  metinModeli: 'gemini-3.5-flash-lite', sesModeli: 'gemini-2.5-flash-preview-tts', adet: 3, kaynak: 'otomatik', dongu: true,
  isiKoruma: true, isiSinir: '41', isiEkranKapat: true,
};
const oku = (k, v) => { try { return JSON.parse(localStorage.getItem(k)) ?? v; } catch { return v; } };
const yaz = (k, v) => { try { localStorage.setItem(k, JSON.stringify(v)); } catch { } };
let ayar = { ...VARSAYILAN, ...oku('nvb_ayar', {}) };
if (ayar.seslendirme === false && !oku('nvb_ayar', {}).sesMotoru) ayar.sesMotoru = 'kapali';
if (!ayar.v3) { ayar.kaynak = 'otomatik'; ayar.v3 = true; yaz('nvb_ayar', ayar); }
ayar.metinModeli = modelTemizle(ayar.metinModeli); if (!METIN_MODELLERI.includes(ayar.metinModeli)) ayar.metinModeli = 'gemini-3.5-flash-lite';
if (ayar.marka === 'Yankı AI') { ayar.marka = 'Dinlio AI'; yaz('nvb_ayar', ayar); }
// önceki sürümden gelen (telefon asistanı satan) kullanıcı: eski video tarzı korunsun, kurulum sorulmasın
{ const k = oku('nvb_ayar', {}); if (k.marka && !k.skecTuru) { ayar.skecTuru = /dinlio|yankı|asistan/i.test(k.marka + ' ' + (k.urun || '')) ? 'asistan' : 'genel'; ayar.kurulum = true; yaz('nvb_ayar', ayar); } }
let videolar = oku('nvb_videolar', []);
let kuyruk = oku('nvb_kuyruk', null);
const oturumBlob = new Map();
let calisiyor = false, iptalIstek = false, otoModu = false;

// ilk açılışta hazır örnekler kuyrukta olsun
if (!kuyruk) { kuyruk = []; if (ayar.skecTuru === 'asistan') HAZIR.forEach(m => kuyrugaEkle(m, false)); kaydetKuyruk(); }

function kuyrugaEkle(metin, kaydet = true) {
  const no = (oku('nvb_sayac', 0) || 0) + 1; yaz('nvb_sayac', no);
  const { senaryo, hatalar } = metniCoz(metin);
  const ciddi = hatalar.some(h => h.startsWith('En az'));
  kuyruk.push({ id: Date.now() + '_' + no, no, metin, durum: ciddi ? 'hatali' : 'bekliyor', baslik: senaryo.kanca || senaryo.baslik, mekan: senaryo.mekan });
  if (kaydet) kaydetKuyruk();
}
function kaydetKuyruk() { yaz('nvb_kuyruk', kuyruk); }
const siradakiSen = () => kuyruk.find(k => k.durum === 'bekliyor');

// ------------------------------------------------------------ arayüz
function toast(m, sure = 3200) {
  const t = $('#toast'); t.textContent = m; t.classList.add('goster');
  clearTimeout(toast._z); toast._z = setTimeout(() => t.classList.remove('goster'), sure);
}
function sayfaAc(ad) {
  document.querySelectorAll('nav button').forEach(x => x.classList.toggle('aktif', x.dataset.s === ad));
  document.querySelectorAll('.sayfa').forEach(s => s.classList.toggle('aktif', s.id === 's-' + ad));
  if (ad === 'videolar') listeCiz();
  if (ad === 'senaryolar') senListeCiz();
  if (ad === 'olustur') kaynakCiz();
  if (ad === 'ayarlar') { otoYukle(); otoCiz(); isiAyarCiz(); }
}
document.querySelectorAll('nav button').forEach(b => b.onclick = () => sayfaAc(b.dataset.s));
function apiDurum() {
  const d = $('#apiDurum');
  const tel = telefonSesiVar();
  const yazi = ayar.kaynak === 'film' ? (ayar.apiKey && navigator.onLine ? 'Reklam filmi · Gemini' : 'Reklam filmi · hazır sahneler') : ayar.kaynak === 'sinema' ? (ayar.apiKey && navigator.onLine ? 'Sinema · Gemini' : 'Sinema · şablon') : ayar.kaynak === 'otomatik' ? (navigator.onLine ? 'Otomatik' : 'İnternetsiz mod') : ayar.kaynak === 'gemini' ? (ayar.apiKey ? 'Gemini bağlı' : 'API yok') : (navigator.onLine ? 'Çevrimiçi' : 'İnternetsiz mod');
  d.className = 'durum ' + (ayar.kaynak === 'gemini' && !ayar.apiKey ? 'yok' : 'ok');
  d.querySelector('span').textContent = yazi + (ayar.sesMotoru === 'telefon' && !tel && A ? ' · ses yok' : '');
}
window.addEventListener('online', apiDurum); window.addEventListener('offline', apiDurum);
function adetCiz() {
  $('#adet').innerHTML = '';
  for (let i = 1; i <= 5; i++) {
    const b = document.createElement('button'); b.textContent = i;
    if (i === ayar.adet) b.classList.add('secili');
    b.onclick = () => { ayar.adet = i; yaz('nvb_ayar', ayar); adetCiz(); };
    $('#adet').appendChild(b);
  }
}
function kaynakCiz() {
  document.querySelectorAll('#kaynak button').forEach(b => {
    b.classList.toggle('secili', b.dataset.k === ayar.kaynak);
    b.onclick = () => { ayar.kaynak = b.dataset.k; yaz('nvb_ayar', ayar); kaynakCiz(); apiDurum(); };
  });
  $('#sinemaPanel').classList.toggle('goster', ayar.kaynak === 'sinema');
  $('#filmPanel').classList.toggle('goster', ayar.kaynak === 'film');
  if (ayar.kaynak === 'film') { $('#siradaki').innerHTML = ayar.apiKey ? `🎥 <b>${esc(ayar.marka || 'İşletmen')}</b> için işini anlatan reklam filmi: Gemini sahneleri yazar ve <b>çizer</b>, sen anlatırsın.` : '🎥 Gemini anahtarı olmadan hazır sahnelerle kısa tanıtım yapılır. Sahneleri Gemini\'nin çizmesi için Ayarlar\'a ücretsiz anahtar ekle.'; return; }
  if (ayar.kaynak === 'sinema') { $('#siradaki').innerHTML = '🎬 Yazdığın hikâyeyi <b>3D filme</b> çevirir: mekan, karakterler, kamera, müzik.'; return; }
  const s = siradakiSen();
  if (ayar.kaynak === 'otomatik') { $('#siradaki').innerHTML = '🎲 Her videoda yeni isimler, meslekler, konular ve mekanlar. <b>İnternet gerekmez.</b>'; return; }
  $('#siradaki').innerHTML = ayar.kaynak === 'kuyruk'
    ? (s ? `Sıradaki: <b>#${s.no}</b> ${esc(s.baslik || '')}` : (kuyruk.length ? 'Hepsi yapıldı. ' + (ayar.dongu ? 'Baştan başlayacak.' : 'Senaryolar sekmesinden yenisini ekle.') : 'Henüz senaryo yok, Senaryolar sekmesinden ekle.'))
    : (ayar.apiKey ? 'Gemini her video için yeni senaryo yazacak.' : 'Gemini için Ayarlar\'a API anahtarı ekle.');
}
const esc = t => String(t).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
const ALANLAR = ['apiKey', 'marka', 'isletmeTuru', 'urun', 'urunler', 'tip', 'farklar', 'vurgu', 'slogan', 'cta', 'iletisim', 'sektorler', 'hashtagler', 'skecTuru', 'ekTalimat', 'palet', 'aiSes', 'sesMotoru', 'metinModeli', 'sesModeli', 'isiSinir'];
function ayarDoldur() {
  ALANLAR.forEach(k => { const e = $('#' + k); if (e) e.value = ayar[k] ?? ''; });
  for (const k of ['muzik', 'dongu', 'isiKoruma', 'isiEkranKapat']) {
    const sw = $('#sw-' + k); if (!sw) continue;
    sw.classList.toggle('acik', !!ayar[k]);
    sw.onclick = () => { ayar[k] = !ayar[k]; sw.classList.toggle('acik', ayar[k]); yaz('nvb_ayar', ayar); kaynakCiz(); };
  }
}
$('#goster').onclick = () => { const i = $('#apiKey'); i.type = i.type === 'password' ? 'text' : 'password'; $('#goster').textContent = i.type === 'password' ? 'Göster' : 'Gizle'; };
$('#anahtarAl').onclick = e => { e.preventDefault(); disAc('https://aistudio.google.com/apikey'); };
$('#isiSinir').onchange = e => { ayar.isiSinir = e.target.value; yaz('nvb_ayar', ayar); toast(`✓ Isınma sınırı ${ayar.isiSinir}°C`); };
$('#kaydet').onclick = () => {
  ALANLAR.forEach(k => { const e = $('#' + k); if (e) ayar[k] = e.value.trim(); });
  if (!ayar.metinModeli) ayar.metinModeli = VARSAYILAN.metinModeli;
  if (!ayar.sesModeli) ayar.sesModeli = VARSAYILAN.sesModeli;
  yaz('nvb_ayar', ayar); apiDurum(); toast('✓ Ayarlar kaydedildi');
};
function disAc(u) { if (A) A.ac(u); else window.open(u, '_blank'); }

// ------------------------------------------------------------ senaryolar sekmesi
const MEKAN_AD = { kafe: '☕ Kafe', dukkan_onu: '🏪 Dükkan önü', sahil: '🌊 Sahil', araba: '🚗 Araba', yuruyus: '🚶 Yürüyüş', park: '🌳 Park', durak: '🚌 Durak', pazar: '🍅 Pazar', balik: '🎣 Balık' };
function senListeCiz() {
  const l = $('#senListe');
  if (!kuyruk.length) { l.innerHTML = '<div class="bosListe">Senaryo yok.<br>"+ Yeni yaz" ile başla ✍️</div>'; return; }
  const sira = siradakiSen();
  l.innerHTML = '';
  kuyruk.forEach((k, i) => {
    const e = document.createElement('div');
    e.className = 'sen' + (k.durum === 'yapildi' ? ' yapildi' : '') + (k === sira ? ' siradaki-sen' : '');
    const dur = k.durum === 'yapildi' ? '<span class="ok">✓ yapıldı</span>' : k.durum === 'hatali' ? '<span class="hata">hatalı</span>' : (k === sira ? '<span class="ok">▶ sıradaki</span>' : '<span>bekliyor</span>');
    e.innerHTML = `<div class="no">${i + 1}</div><div class="ic"><h4>${esc(k.baslik || 'Senaryo')}</h4>
      <div class="etk"><span>${MEKAN_AD[k.mekan] || ''}</span>${dur}</div>
      <div class="ek"><button data-e="duz">Düzenle</button><button data-e="yukari">↑</button><button data-e="asagi">↓</button>
      ${k.durum === 'yapildi' ? '<button data-e="tekrar">Tekrar yap</button>' : ''}<button data-e="sil">Sil</button></div></div>`;
    e.querySelectorAll('button').forEach(b => b.onclick = () => senEylem(i, b.dataset.e));
    l.appendChild(e);
  });
}
function senEylem(i, e) {
  const k = kuyruk[i];
  if (e === 'duz') editorAc(i);
  else if (e === 'sil') { if (confirm(`#${i + 1} silinsin mi?`)) { kuyruk.splice(i, 1); kaydetKuyruk(); senListeCiz(); } }
  else if (e === 'yukari' && i > 0) { [kuyruk[i - 1], kuyruk[i]] = [kuyruk[i], kuyruk[i - 1]]; kaydetKuyruk(); senListeCiz(); }
  else if (e === 'asagi' && i < kuyruk.length - 1) { [kuyruk[i + 1], kuyruk[i]] = [kuyruk[i], kuyruk[i + 1]]; kaydetKuyruk(); senListeCiz(); }
  else if (e === 'tekrar') { k.durum = 'bekliyor'; kaydetKuyruk(); senListeCiz(); }
}
let editorIndeks = -1;
function editorAc(i) {
  editorIndeks = i;
  $('#editorBaslik').textContent = i < 0 ? 'Yeni senaryo' : `Senaryo #${i + 1}`;
  $('#edMetin').value = i < 0 ? BOS_SABLON : kuyruk[i].metin;
  $('#edDurum').textContent = ''; $('#edDurum').className = 'durumYazi';
  $('#editor').classList.add('goster');
}
function kontrol() {
  const { senaryo: s, hatalar } = metniCoz($('#edMetin').value);
  const d = $('#edDurum');
  if (hatalar.length) { d.className = 'durumYazi hata'; d.textContent = hatalar.join('\n'); }
  else { d.className = 'durumYazi ok'; d.textContent = `✓ ${MEKAN_AD[s.mekan]} · ${s.giris.length + s.anlatim.length + 3} replik · telefonda ${s.cagri.length} konuşma · ${s.A.isim} & ${s.B.isim}`; }
  return { s, hatalar };
}
$('#edKontrol').onclick = kontrol;
$('#edIptal').onclick = () => $('#editor').classList.remove('goster');
$('#edKaydet').onclick = () => {
  const { hatalar, s } = kontrol();
  if (hatalar.some(h => h.startsWith('En az'))) return;
  const metin = $('#edMetin').value;
  if (editorIndeks < 0) kuyrugaEkle(metin);
  else Object.assign(kuyruk[editorIndeks], { metin, baslik: s.kanca || s.baslik, mekan: s.mekan, durum: kuyruk[editorIndeks].durum === 'hatali' ? 'bekliyor' : kuyruk[editorIndeks].durum }), kaydetKuyruk();
  $('#editor').classList.remove('goster'); senListeCiz(); toast('✓ Senaryo kaydedildi');
};
$('#yeniSen').onclick = () => editorAc(-1);
$('#hazirEkle').onclick = () => {
  for (let i = 0; i < 10; i++) kuyrugaEkle(metneCevir(rastgeleSenaryo(ayar)), false);
  kaydetKuyruk(); senListeCiz(); toast('🎲 10 yeni rastgele senaryo eklendi. İstersen düzenle.');
};
$('#geminiYaz').onclick = async () => {
  if (!ayar.apiKey) return toast('Önce Ayarlar\'dan Gemini API anahtarı ekle.');
  if (!navigator.onLine) return toast('Bunun için internet lazım.');
  const b = $('#geminiYaz'); b.disabled = true;
  try {
    for (let i = 0; i < 5; i++) {
      b.textContent = `Yazılıyor ${i + 1}/5…`;
      const s = await senaryoUret(ayar, oku('nvb_gecmis', []), () => { });
      const g = oku('nvb_gecmis', []); g.push(`${s.baslik} — ${s.giris?.[0]?.metin || ''}`); yaz('nvb_gecmis', g.slice(-40));
      kuyrugaEkle(metneCevir(s)); senListeCiz();
    }
    toast('✓ 5 yeni senaryo eklendi. İstersen düzenle, internetsiz üretebilirsin.', 4500);
  } catch (e) { toast('✗ ' + e.message, 6000); }
  finally { b.disabled = false; b.textContent = '✨ Gemini 5 tane yazsın'; }
};

// ------------------------------------------------------------ üretim
const adim = (ad, durum) => { const e = document.querySelector(`.adim[data-a="${ad}"]`); e.className = 'adim ' + (durum || ''); };
const adimlariSifirla = () => ['senaryo', 'ses', 'video', 'kayit'].forEach(a => adim(a, ''));
let sonBildirim = 0;
const bar = (p, metin) => {
  $('#bar').style.width = (p * 100).toFixed(1) + '%';
  if (geceAcik) $('#geceYuzde').textContent = `${metin || 'Video üretiliyor'} · %${Math.round(p * 100)}`;
  const simdi = Date.now();
  try { A?.nabiz?.(); } catch { }
  if (A?.bildirim && simdi - sonBildirim > 1500) { sonBildirim = simdi; try { A.bildirim(metin || 'Video üretiliyor', Math.round(p * 100)); } catch { } }
};
const onizCtx = $('#onizleme').getContext('2d');

// ------------------------------------------------------------ GECE MODU
// Ekran kapalıyken üretim takılırsa telefon ekranı en kısık, simsiyah açar (üretim sürsün diye).
let geceAcik = false;
window.geceModu = acik => {
  geceAcik = !!acik;
  $('#gece').classList.toggle('goster', geceAcik);
};
$('#gece').onclick = () => { window.geceModu(false); try { A?.geceModuBitir?.(); } catch { } };

$('#olusturBtn').onclick = () => uretimBaslat(ayar.adet);

/** Video üretir; kaç tanesinin başarıyla bittiğini döndürür. */
async function uretimBaslat(adet) {
  if (calisiyor) return 0;
  if (ayar.kaynak === 'gemini' && !ayar.apiKey) toast('API anahtarı yok: senaryolarından devam edilecek.', 4000);
  if (ayar.kaynak === 'sinema' && !($('#sinemaIstem').value.trim())) { toast('Önce videoyu anlat ya da bir özel gün seç.'); return 0; }
  if (ayar.kaynak === 'kuyruk' && !siradakiSen() && !(ayar.dongu && kuyruk.length)) { toast('Sırada senaryo yok. Senaryolar sekmesinden ekle ya da 🎲 Otomatik seç.'); return 0; }
  calisiyor = true; iptalIstek = false;
  $('#olusturBtn').classList.add('calisiyor');
  $('#ilerleme').classList.add('goster');
  $('#ipucu').style.display = 'none';
  try { A?.arkaPlanBasla?.(); } catch { }
  if (A?.ekranAcik) A.ekranAcik(true);
  let basarili = 0;
  try {
    await document.fonts.load('800 50px Inter'); await document.fonts.load('600 40px Inter'); await document.fonts.load('700 40px Inter'); await document.fonts.load('500 40px Inter');
    for (let i = 0; i < adet && !iptalIstek; i++) {
      $('#sayac').textContent = `VİDEO ${i + 1} / ${adet}`;
      $('#olusturYazi').textContent = `${i + 1}/${adet}`;
      await isiNefes(true);
      if (iptalIstek) break;
      try { if (await (ayar.kaynak === 'film' ? birFilm(i) : ayar.kaynak === 'sinema' ? birSinema(i) : birVideo(i))) basarili++; else break; }
      catch (e) {
        if (e.message === 'IPTAL') break;
        console.error(e);
        toast('✗ ' + (e.message || e), 6000);
        if (/API anahtarı/.test(e.message)) break;
      }
    }
  } finally {
    calisiyor = false;
    $('#olusturBtn').classList.remove('calisiyor');
    $('#olusturYazi').textContent = 'OLUŞTUR'; $('#olusturAlt').textContent = 'dokun ve başlasın';
    if (A?.ekranAcik) A.ekranAcik(false);
    try { A?.arkaPlanBitir?.(basarili ? `${basarili} video hazır 🎬` : ''); } catch { }
    if (basarili) toast(`✓ ${basarili} video hazır! Videolar sekmesinde.`, 4000);
    kaynakCiz();
    setTimeout(() => { if (!calisiyor) { $('#ilerleme').classList.remove('goster'); $('#ipucu').style.display = ''; } }, 2500);
  }
  return basarili;
}
$('#durdurBtn').onclick = () => { iptalIstek = true; toast('Durduruluyor…'); };

// ------------------------------------------------------------ ISINMA KORUMASI
// Sadece SENİN sınırına bakar: sınırın altında üretim tam hızda sürer, hiç yavaşlamaz.
// Sınır geçilince SOĞUTMA MODU: tüm çizim/kodlama durur, ekran kapanır (ya da en kısığa iner),
// şarjdaysa uyarılır; pil sıcaklığı sınırın 2°C altına inince kaldığı yerden tam hızla devam eder.
// Tek istisna: Android "kritik ısı" derse (telefon kendini korumaya başlar) sınırı beklemeden soğutur.
const KRITIK = 4; // PowerManager.THERMAL_STATUS_CRITICAL
function isiOku() {
  try { const o = JSON.parse(A?.isiDurum?.() || 'null'); if (o) return o; } catch { }
  return null;
}
function isiSeviye(o, sinir) {
  if (!o) return 'normal';
  if ((o.pil || 0) >= sinir || (o.termal ?? 0) >= KRITIK) return 'sicak';
  if ((o.pil || 0) >= sinir - 1.5) return 'ilik'; // sadece bilgi: renk değişir, üretim yavaşlamaz
  return 'normal';
}
function isiYaz(o, ek = '') {
  const e = $('#isiYazi'); if (!e) return;
  if (!o || !ayar.isiKoruma) { e.textContent = ''; return; }
  const sinir = Number(ayar.isiSinir) || 41;
  const sv = isiSeviye(o, sinir);
  e.className = 'isiYazi ' + sv;
  e.textContent = `🌡️ ${o.pil ? o.pil.toFixed(1) + '°C' : ''} / sınır ${sinir}°C${o.sarj ? ' · 🔌 şarjda' : ''}${ek}`;
}
let sonIsi = 0, sogutuluyor = false;
async function isiNefes(videoArasi = false) {
  if (!ayar.isiKoruma || !A?.isiDurum) return;
  const simdi = Date.now();
  if (!videoArasi && simdi - sonIsi < 1500) return;
  sonIsi = simdi;
  const sinir = Number(ayar.isiSinir) || 41;
  let o = isiOku();
  isiYaz(o);
  if (isiSeviye(o, sinir) !== 'sicak') return;

  // ---- SOĞUTMA MODU
  sogutuluyor = true;
  const kritik = (o.termal ?? 0) >= KRITIK && (o.pil || 0) < sinir;
  let sarj = false;
  try { sarj = !!A.sogut?.(true, ayar.isiEkranKapat !== false); } catch { }
  toast(`🧊 Soğutma modu: ${kritik ? 'Android kritik ısınma bildirdi' : `pil ${o.pil.toFixed(1)}°C, sınır ${sinir}°C`}. Üretim durdu${ayar.isiEkranKapat !== false ? ', ekran kapatılıyor' : ''}.${sarj ? ' 🔌 Şarjdan çıkarırsan çok daha hızlı soğur.' : ''}`, 7000);
  const bas = Date.now(), hedef = sinir - 2;
  while (!iptalIstek && Date.now() - bas < 30 * 60 * 1000) {
    const d = Math.round((Date.now() - bas) / 1000);
    const sure = `${Math.floor(d / 60)}:${String(d % 60).padStart(2, '0')}`;
    $('#olusturAlt').textContent = '🧊 soğuyor';
    isiYaz(o, ` · soğutma ${sure} · ${hedef}°C'ye inince devam`);
    try { A.bildirim(`🧊 Soğutma modu · ${o?.pil ? o.pil.toFixed(1) : '?'}°C → ${hedef}°C · ${sure}${o?.sarj ? ' · şarjdan çıkar' : ''}`, -1); A.nabiz?.(); } catch { }
    await uyu(5000);
    o = isiOku() || o;
    if ((o.pil || 0) <= hedef && (o.termal ?? 0) < 3) break;
  }
  try { A.sogut?.(false, false); } catch { }
  sogutuluyor = false;
  sonIsi = Date.now();
  isiYaz(o);
  if (!iptalIstek) { toast('✓ Telefon soğudu, tam hızla devam ediliyor', 3000); try { A.bildirim('Video üretiliyor', -1); } catch { } }
}
function isiAyarCiz() {
  const e = $('#isiSimdi'); if (!e) return;
  const o = isiOku();
  e.textContent = o?.pil ? `Şu an pil: ${o.pil.toFixed(1)}°C${o.sarj ? ' (şarjda)' : ''}` : '';
}
window.uretimiDurdur = () => { iptalIstek = true; };

function kuyruktanAl() {
  let k = siradakiSen();
  if (!k && ayar.dongu && kuyruk.some(x => x.durum === 'yapildi')) {
    kuyruk.forEach(x => { if (x.durum === 'yapildi') x.durum = 'bekliyor'; }); kaydetKuyruk(); k = siradakiSen();
  }
  if (!k) return null;
  const { senaryo } = metniCoz(k.metin);
  return { s: senaryo, kayit: k };
}

async function birVideo(i) {
  adimlariSifirla(); bar(0, 'Senaryo hazırlanıyor');
  $('#baslikMini').textContent = 'Hazırlanıyor…';
  // 1) senaryo
  adim('senaryo', 'aktif');
  let s, kayit = null;
  if (ayar.kaynak === 'gemini' && ayar.apiKey && navigator.onLine) {
    try {
      s = await senaryoUret(ayar, oku('nvb_gecmis', []), m => { $('#olusturAlt').textContent = m; });
      const g = oku('nvb_gecmis', []); g.push(`${s.baslik} — ${s.giris?.[0]?.metin || ''}`); yaz('nvb_gecmis', g.slice(-40));
    } catch (e) { if (/API anahtarı/.test(e.message)) throw e; toast('Gemini hatası, senaryolarından devam: ' + e.message, 5000); }
  }
  if (!s && ayar.kaynak === 'otomatik') s = rastgeleSenaryo(ayar);
  if (!s) {
    const r = kuyruktanAl();
    if (r) { s = r.s; kayit = r.kayit; }
    else if (ayar.kaynak === 'gemini') s = rastgeleSenaryo(ayar);
    else { toast('Sırada senaryo kalmadı.'); return false; }
  }
  s = genellestir(s, ayar);
  if (!s.aciklama) s.aciklama = `${s.baslik}\n${ayar.marka}: ${ayar.urun}`;
  if (ayar.hashtagler && !s.aciklama.includes('#')) s.aciklama += `\n\n${ayar.hashtagler}`;
  $('#baslikMini').textContent = (kayit ? `#${kuyruk.indexOf(kayit) + 1} · ` : '') + s.baslik;
  adim('senaryo', 'tamam');
  if (iptalIstek) throw new Error('IPTAL');
  // 2) ses
  adim('ses', 'aktif'); bar(0, 'Seslendiriliyor');
  let sesler = null;
  const durum = m => { $('#olusturAlt').textContent = m; };
  if (ayar.sesMotoru === 'gemini' && ayar.apiKey && navigator.onLine) {
    try { sesler = await seslendir(ayar, s, durum); }
    catch (e) { toast('Gemini sesi alınamadı, telefonun sesi kullanılıyor.', 4000); }
  }
  if (!sesler && ayar.sesMotoru !== 'kapali' && telefonSesiVar()) {
    try { sesler = await telefonlaSeslendir(ayar, s, durum); }
    catch (e) { toast(e.message, 6000); }
  }
  adim('ses', 'tamam');
  if (iptalIstek) throw new Error('IPTAL');
  // 3) video
  adim('video', 'aktif');
  $('#olusturAlt').textContent = 'video çiziliyor';
  await bosluk();
  const plan = planla(s, sesler, ayar);
  const ciz = cizici(plan);
  const sesSig = miksle(plan.sesOlay, plan.sure, ayar.muzik ? muzik(plan.sure + 1, Date.now() % 997) : null, 0.42);
  const blob = await kodla({
    sure: plan.sure, fps: FPS, genislik: OW, yukseklik: OH, kare: ciz.kare, ses: sesSig,
    iptal: () => iptalIstek, nefes: isiNefes,
    ilerleme: (p, tv) => {
      bar(p, `Video ${i + 1} çiziliyor`); $('#olusturAlt').textContent = `%${Math.round(p * 100)}`;
      if (tv && !document.hidden && !sogutuluyor) onizCtx.drawImage(tv, 0, 0, 270, 480);
    },
  });
  adim('video', 'tamam');
  const kap = document.createElement('canvas');
  kap.width = 180; kap.height = 320;
  const cagri = plan.cekim.find(c => c.tip === 'cagri');
  kap.getContext('2d').drawImage(ciz.kare(cagri ? cagri.sonucT + 0.6 : plan.sure / 2), 0, 0, 180, 320);
  const kapak = kap.toDataURL('image/jpeg', 0.72);
  // 4) kayıt
  adim('kayit', 'aktif');
  const ad = `NeonBot_${new Date().toISOString().slice(0, 16).replace(/[:T]/g, '-')}_${i + 1}.${blob.type.includes('webm') ? 'webm' : 'mp4'}`;
  const uri = await kaydet(blob, ad);
  const id = Date.now() + '_' + i;
  oturumBlob.set(id, URL.createObjectURL(blob));
  videolar.unshift({ id, baslik: s.baslik, aciklama: s.aciklama, tarih: Date.now(), uri, kapak, ad });
  otoSirayaEkle(uri, s.aciklama, s.baslik);
  yaz('nvb_videolar', videolar.slice(0, 60));
  if (kayit) { kayit.durum = 'yapildi'; kaydetKuyruk(); }
  adim('kayit', 'tamam');
  return true;
}

// ------------------------------------------------------------ SİNEMA 3D
function ozelGunCiz() {
  const k = $('#ozelGun'); k.innerHTML = '';
  for (const g of OZEL_GUNLER) {
    const b = document.createElement('button'); b.textContent = g.ad;
    b.onclick = () => { $('#sinemaIstem').value = g.istem; ayar.sinemaIstem = g.istem; yaz('nvb_ayar', ayar); k.querySelectorAll('button').forEach(x => x.classList.toggle('secili', x === b)); };
    k.appendChild(b);
  }
  $('#sinemaIstem').value = ayar.sinemaIstem || '';
  $('#filmIstem').value = ayar.filmIstem || '';
  $('#filmIstem').oninput = e => { ayar.filmIstem = e.target.value; yaz('nvb_ayar', ayar); };
  $('#sinemaIstem').oninput = e => { ayar.sinemaIstem = e.target.value; yaz('nvb_ayar', ayar); };
}
async function birSinema(i) {
  adimlariSifirla(); bar(0, 'Sahne planı yazılıyor');
  $('#baslikMini').textContent = 'Sahneler planlanıyor…';
  adim('senaryo', 'aktif');
  const istem = $('#sinemaIstem').value.trim();
  let ham = null;
  if (ayar.apiKey && navigator.onLine) {
    try { ham = await planGemini(ayar, istem, i, m => { $('#olusturAlt').textContent = m; }); }
    catch (e) { if (/API anahtarı|API key/i.test(e.message)) throw e; toast('Gemini planı alınamadı, şablonla devam: ' + e.message, 5000); }
  }
  if (!ham) ham = planYerel(istem, ayar, i);
  const plan = planHazirla(ham, ayar, (Date.now() + i * 7919) % 100000);
  let aciklama = plan.aciklama || plan.baslik;
  if (ayar.hashtagler && !aciklama.includes('#')) aciklama += `\n\n${ayar.hashtagler}`;
  $('#baslikMini').textContent = '🎬 ' + plan.baslik;
  adim('senaryo', 'tamam');
  if (iptalIstek) throw new Error('IPTAL');
  return filmBitir(plan, i, aciklama, '🎬 ', 'Sinema');
}

/** Sinema motoruyla planı çizer, müziği (ve varsa anlatımı) ekler, galeriye kaydeder. */
async function filmBitir(plan, i, aciklama, onEk, dosyaOnEk) {
  adim('ses', 'aktif'); $('#olusturAlt').textContent = 'müzik besteleniyor';
  await bosluk();
  const sesSig = anlatimKaristir(await sinemaSesi(plan), plan);
  adim('ses', 'tamam');
  if (iptalIstek) throw new Error('IPTAL');
  adim('video', 'aktif'); $('#olusturAlt').textContent = 'film çiziliyor';
  const ciz = sinemaCizici(plan);
  const blob = await kodla({
    sure: plan.sure, fps: SFPS, genislik: SOW, yukseklik: SOH, kare: ciz.kare, ses: sesSig,
    iptal: () => iptalIstek, nefes: isiNefes,
    ilerleme: (p, tv) => {
      bar(p, `Film ${i + 1} çiziliyor`); $('#olusturAlt').textContent = `%${Math.round(p * 100)}`;
      if (tv && !document.hidden && !sogutuluyor) onizCtx.drawImage(tv, 0, 0, 270, 480);
    },
  });
  adim('video', 'tamam');
  const kap = document.createElement('canvas'); kap.width = 180; kap.height = 320;
  const ks = plan.sahneler.find(s => s.mekan !== 'siyah') || plan.sahneler[0];
  kap.getContext('2d').drawImage(ciz.kare(ks.bas + ks.sure * .55), 0, 0, 180, 320);
  const kapak = kap.toDataURL('image/jpeg', .72);
  adim('kayit', 'aktif');
  const ad = `${dosyaOnEk}_${new Date().toISOString().slice(0, 16).replace(/[:T]/g, '-')}_${i + 1}.${blob.type.includes('webm') ? 'webm' : 'mp4'}`;
  const uri = await kaydet(blob, ad);
  const id = Date.now() + '_' + i;
  oturumBlob.set(id, URL.createObjectURL(blob));
  videolar.unshift({ id, baslik: onEk + plan.baslik, aciklama, tarih: Date.now(), uri, kapak, ad });
  otoSirayaEkle(uri, aciklama, onEk + plan.baslik);
  yaz('nvb_videolar', videolar.slice(0, 60));
  adim('kayit', 'tamam');
  return true;
}

// ------------------------------------------------------------ REKLAM FİLMİ
// İşletmenin kendi işini anlatan film: Gemini plan yazar, hazır mekan yoksa sahneyi kendisi çizer (SVG),
// işletme sahibinin ağzından anlatım seslendirilir, altyazı + müzik + marka kapanışı.
async function birFilm(i) {
  adimlariSifirla(); bar(0, 'Reklam filmi planlanıyor');
  $('#baslikMini').textContent = 'Reklam filmi planlanıyor…';
  adim('senaryo', 'aktif');
  const durum = m => { $('#olusturAlt').textContent = m; };
  const istem = ($('#filmIstem').value || '').trim();
  let ham = null;
  if (ayar.apiKey && navigator.onLine) {
    try { ham = await reklamPlani(ayar, istem, i, durum); }
    catch (e) { if (/API anahtarı/.test(e.message)) throw e; toast('Gemini planı alınamadı, hazır sahnelerle devam: ' + e.message, 5000); }
  }
  if (!ham || !(ham.sahneler || []).length) ham = reklamYerel(ayar, i);
  ham.sahneler = ham.sahneler.slice(0, 8).map(s => ({ ...s, bayrak: false })); // hazır mekanlarda bayrak yok (özel gün değil)
  $('#baslikMini').textContent = '🎥 ' + (ham.baslik || ayar.marka);
  // özel sahneleri Gemini çizsin
  const ozeller = ham.sahneler.filter(s => s.mekan === 'ozel');
  for (let k = 0; k < ozeller.length; k++) {
    if (iptalIstek) throw new Error('IPTAL');
    const sh = ozeller[k];
    bar(k / ozeller.length, `Sahne ${k + 1}/${ozeller.length} çiziliyor`);
    durum(`🎨 Gemini sahne çiziyor ${k + 1}/${ozeller.length}: ${String(sh.cizim || '').slice(0, 60)}…`);
    try { A?.nabiz?.(); } catch { }
    try {
      sh.ozel = await sahneCiz(ayar, sh, durum);
      if (!(await sahneHazirla(sh))) throw new Error('çizim okunamadı');
    } catch (e) {
      if (/API anahtarı/.test(e.message)) throw e;
      // çizilemedi: sahne hazır mekanla devam etsin
      Object.assign(sh, { mekan: 'sokak', karakterler: [{ tip: 'sivil', eylem: 'yuru', adet: 2 }], kamera: 'yaklas', zaman: sh.zaman || 'sabah' });
      toast(`Sahne ${k + 1} çizilemedi, hazır mekan kullanıldı.`, 3000);
    }
  }
  adim('senaryo', 'tamam');
  if (iptalIstek) throw new Error('IPTAL');
  // anlatım sesi
  bar(0, 'Anlatım seslendiriliyor');
  ham.kapanis = { baslik: ham.kapanis?.baslik || ayar.slogan || '', alt: ham.kapanis?.alt ?? ayar.iletisim ?? '', anlatim: ham.kapanis?.anlatim || `${ayar.marka}. ${ayar.slogan || ''}`, bayrak: false };
  const metinler = [...ham.sahneler.map(s => String(s.anlatim || '').trim()), String(ham.kapanis.anlatim || '').trim()];
  const dolu = metinler.map((m, j) => [m, j]).filter(([m]) => m);
  let sesler = null;
  if (dolu.length && ayar.sesMotoru !== 'kapali') {
    if (ayar.sesMotoru === 'gemini' && ayar.apiKey && navigator.onLine) {
      try { sesler = await anlatimSeslendir(ayar, dolu.map(d => d[0]), durum); }
      catch (e) { toast('Gemini sesi alınamadı, telefonun sesi kullanılıyor.', 4000); }
    }
    if (!sesler && telefonSesiVar()) {
      try { sesler = await telefonlaAnlat(dolu.map(d => d[0]), durum); } catch (e) { toast(e.message, 5000); }
    }
  }
  if (sesler) dolu.forEach(([, j], k) => {
    const p = sesler[k]; if (!p) return;
    if (j < ham.sahneler.length) ham.sahneler[j].anlatimSes = p; else ham.kapanis.anlatimSes = p;
  });
  const plan = planHazirla(ham, ayar, (Date.now() + i * 7919) % 100000);
  let aciklama = plan.aciklama || plan.baslik;
  if (ayar.hashtagler && !aciklama.includes('#')) aciklama += `\n\n${ayar.hashtagler}`;
  if (iptalIstek) throw new Error('IPTAL');
  return filmBitir(plan, i, aciklama, '🎥 ', 'Reklam');
}

async function kaydet(blob, ad) {
  if (!A) { const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = ad; a.click(); return ''; }
  if (!A.dosyaBasla(ad, blob.type)) throw new Error('Galeriye yazılamadı');
  const P = 3 * 256 * 1024;
  for (let i = 0; i < blob.size; i += P) {
    const b64 = await new Promise((res, rej) => {
      const r = new FileReader(); r.onload = () => res(String(r.result).split(',')[1]); r.onerror = rej;
      r.readAsDataURL(blob.slice(i, i + P));
    });
    if (!A.dosyaParca(b64)) throw new Error('Kayıt sırasında hata');
    bar(i / blob.size, 'Galeriye kaydediliyor');
  }
  return A.dosyaBitir();
}

// ------------------------------------------------------------ videolar
function listeCiz() {
  otoYukle();
  const l = $('#liste');
  if (!videolar.length) { l.innerHTML = '<div class="bosListe">Henüz video yok.<br>Oluştur sekmesinden başla 🚀</div>'; return; }
  l.innerHTML = '';
  for (const v of videolar) {
    const e = document.createElement('div'); e.className = 'video';
    e.innerHTML = `${v.kapak ? `<img src="${v.kapak}">` : '<div class="bos"></div>'}
      <div class="bilgi"><h3></h3><div class="tarih">${new Date(v.tarih).toLocaleString('tr-TR')}${otoEtiket(v.uri)}</div>
      <div class="eylemler">
        <button class="ana" data-e="izle">▶ İzle</button>
        <button data-e="ig">Instagram</button><button data-e="tt">TikTok</button><button data-e="yt">YouTube</button>
        <button data-e="pay">Paylaş…</button><button data-e="kop">Açıklamayı kopyala</button>
        ${A?.otoEkle && v.uri ? `<button data-e="sira">${otoSirada(v.uri) ? '📅 Sıradan çıkar' : '📅 Otomatik sıraya al'}</button>` : ''}<button data-e="sil">Sil</button>
      </div></div>`;
    e.querySelector('h3').textContent = v.baslik;
    e.querySelectorAll('button').forEach(b => b.onclick = () => eylem(v, b.dataset.e));
    l.appendChild(e);
  }
}
const PAKET = { ig: 'com.instagram.android', tt: 'com.zhiliaoapp.musically', yt: 'com.google.android.youtube', pay: '' };
function eylem(v, e) {
  if (e === 'izle') {
    const b = oturumBlob.get(v.id);
    if (b) { $('#video').src = b; $('#oynatici').classList.add('goster'); $('#video').play(); }
    else if (A && v.uri) A.ac(v.uri);
    else toast('Video galeride kayıtlı.');
  } else if (e in PAKET) {
    if (!A) return toast('Paylaşım telefonda çalışır.');
    A.kopyala(v.aciklama || '');
    toast('Açıklama kopyalandı, yapıştırman yeter 📋', 3500);
    const ok = A.paylas(v.uri, v.aciklama || '', PAKET[e]);
    if (!ok && PAKET[e]) { if (e === 'tt') A.paylas(v.uri, v.aciklama || '', 'com.ss.android.ugc.trill') || A.paylas(v.uri, v.aciklama || '', ''); else A.paylas(v.uri, v.aciklama || '', ''); }
  } else if (e === 'kop') {
    if (A) A.kopyala(v.aciklama || ''); else navigator.clipboard?.writeText(v.aciklama || '');
    toast('📋 Açıklama + hashtagler kopyalandı');
  } else if (e === 'sira') {
    if (otoSirada(v.uri)) { A.otoCikar(v.uri); toast('Otomatik paylaşım sırasından çıkarıldı'); }
    else { A.otoEkle(v.uri, v.aciklama || '', v.baslik || '', true); toast('📅 Sıraya alındı, zamanı gelince paylaşılacak'); }
    otoYukle(); listeCiz();
  } else if (e === 'sil') {
    if (A && v.uri) { A.sil(v.uri); A.otoCikar?.(v.uri); }
    videolar = videolar.filter(x => x.id !== v.id); yaz('nvb_videolar', videolar); listeCiz();
  }
}
$('#kapatOyn').onclick = () => { $('#video').pause(); $('#oynatici').classList.remove('goster'); };
window.geriTusu = () => {
  if ($('#editor').classList.contains('goster')) { $('#editor').classList.remove('goster'); return true; }
  if ($('#oynatici').classList.contains('goster')) { $('#kapatOyn').click(); return true; }
  const ana = document.querySelector('nav button[data-s="olustur"]');
  if (!ana.classList.contains('aktif')) { sayfaAc('olustur'); return true; }
  return false;
};

// ------------------------------------------------------------ OTOMATİK INSTAGRAM
let oto = { acik: false, saatler: ['19:00'], otoEkle: true, uret: true, kuyruk: [] };
function otoYukle() {
  if (!A?.otoDurum) return;
  try { oto = JSON.parse(A.otoDurum()); } catch { }
}
const otoKayit = uri => (oto.kuyruk || []).find(k => k.uri === uri);
const otoSirada = uri => otoKayit(uri)?.durum === 'bekliyor';
function otoEtiket(uri) {
  const k = otoKayit(uri); if (!k) return '';
  if (k.durum === 'bekliyor') return ' · <span class="otoEt">📅 sırada</span>';
  if (k.durum === 'paylasildi') return ' · <span class="otoEt ok">✓ Instagram\'da</span>';
  return ` · <span class="otoEt hata">✗ ${esc(k.not || 'paylaşılamadı')}</span>`;
}
function otoSirayaEkle(uri, aciklama, baslik) {
  if (!uri || !A?.otoEkle) return;
  try { A.otoEkle(uri, aciklama || '', baslik || '', otoModu); } catch { }
}
function otoKaydet(degisen) {
  Object.assign(oto, degisen);
  try { A?.otoAyarKaydet?.(JSON.stringify({ acik: oto.acik, saatler: oto.saatler, otoEkle: oto.otoEkle, uret: oto.uret, internetAc: oto.internetAc, internetTur: oto.internetTur })); } catch { }
  otoYukle(); otoCiz();
}
function otoCiz() {
  const kutu = $('#otoKutu'); if (!kutu) return;
  if (!A?.otoDurum) { kutu.innerHTML = '<div class="sinemaNot" style="text-align:left">Otomatik paylaşım sadece telefondaki uygulamada çalışır.</div>'; return; }
  for (const k of ['acik', 'otoEkle', 'uret', 'internetAc']) {
    const sw = $('#oto-' + k);
    sw.classList.toggle('acik', !!oto[k]);
    sw.onclick = () => {
      if (k === 'acik' && !oto.acik && !oto.erisilebilirlik) toast('Önce aşağıdan Erişilebilirlik iznini aç, yoksa paylaşım yapılamaz.', 4500);
      otoKaydet({ [k]: !oto[k] });
    };
  }
  const it = $('#otoInternetTur'); it.value = oto.internetTur || 'mobil'; it.onchange = () => otoKaydet({ internetTur: it.value });
  $('#otoInternetSatir').style.display = oto.internetAc === false ? 'none' : '';
  const ch = $('#otoSaatler'); ch.innerHTML = '';
  (oto.saatler || []).forEach(sa => {
    const b = document.createElement('button'); b.className = 'saatCip'; b.innerHTML = `${esc(sa)} <i>✕</i>`;
    b.onclick = () => otoKaydet({ saatler: oto.saatler.filter(x => x !== sa) });
    ch.appendChild(b);
  });
  if (!(oto.saatler || []).length) ch.innerHTML = '<span class="sinemaNot">Henüz saat yok, aşağıdan ekle.</span>';
  const izin = (id, ok, yazi) => { const e = $(id); e.classList.toggle('ok', !!ok); e.querySelector('button').textContent = ok ? '✓ Açık' : yazi; };
  izin('#izErisim', oto.erisilebilirlik, 'Aç');
  izin('#izYonetici', oto.yonetici, 'İzin ver');
  izin('#izPil', oto.pil, 'Kaldır');
  const bekleyen = (oto.kuyruk || []).filter(k => k.durum === 'bekliyor').length;
  let d = '';
  if (!oto.instagram) d += '⚠️ Instagram yüklü değil.<br>';
  if (oto.acik && oto.sonraki) d += `Sıradaki paylaşım: <b>${new Date(oto.sonraki).toLocaleString('tr-TR', { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</b><br>`;
  else d += 'Otomatik paylaşım kapalı.<br>';
  d += `Sırada <b>${bekleyen}</b> video bekliyor${!bekleyen && oto.uret ? ' (saat gelince önce bir tane üretilecek)' : ''}.`;
  if (oto.sonSonuc) d += `<br>Son: ${esc(oto.sonSonuc)}`;
  $('#otoDurum').innerHTML = d;
}
$('#otoSaatEkle').onclick = () => {
  const v = $('#otoSaat').value;
  if (!/^\d{2}:\d{2}$/.test(v)) return toast('Bir saat seç.');
  if ((oto.saatler || []).includes(v)) return toast('Bu saat zaten var.');
  otoKaydet({ saatler: [...(oto.saatler || []), v].sort() });
  toast(`✓ Her gün ${v}'da paylaşılacak`);
};
$('#izErisim button').onclick = () => { A?.izinAc('erisim'); toast('Listeden "Neon Video Bot · Otomatik Instagram"ı bul ve aç.', 5000); };
$('#izKisitli').onclick = e => { e.preventDefault(); A?.izinAc('kisitli'); toast('Sağ üstteki ⋮ menüsünden "Kısıtlanmış ayarlara izin ver"e dokun.', 6000); };
$('#izYonetici button').onclick = () => A?.izinAc('yonetici');
$('#izPil button').onclick = () => A?.izinAc('pil');
$('#otoSimdi').onclick = () => {
  if (!A?.otoSimdi) return toast('Bu sadece telefonda çalışır.');
  if (!oto.erisilebilirlik) return toast('Önce Erişilebilirlik iznini aç.');
  toast('Instagram açılıyor, telefona dokunma…', 4000);
  setTimeout(() => A.otoSimdi(), 1200);
};
window.otoYenile = () => { otoYukle(); otoCiz(); if ($('#s-videolar').classList.contains('aktif')) listeCiz(); };
// zamanlanmış saatte sırada video yoksa: bir video üret, sonra paylaşım devam etsin
async function otoUretCalistir() {
  sayfaAc('olustur');
  // elle başlatılmış bir üretim sürüyorsa bitmesini bekle
  while (calisiyor) await uyu(2000);
  otoModu = true;
  let n = 0;
  try { n = await uretimBaslat(1); } finally { otoModu = false; }
  try { A?.otoUretimBitti?.(n); } catch { }
}
window.otoUret = () => { otoUretCalistir(); return true; };

// ------------------------------------------------------------ KURULUM (ilk açılış)
const ORNEK = { marka: 'Tatlı Köşe Pastanesi', isletmeTuru: 'pastane', urun: 'Ev yapımı yaş pasta ve tatlılar, aynı gün eve teslim.',
  urunler: 'doğum günü pastası, profiterol, cheesecake, su böreği', tip: 'siparis', farklar: 'Aynı gün teslimat, Tamamen ev yapımı, Kapıda ödeme',
  vurgu: 'Mutfakta pastanın hazırlanışı, süsleme, kutulama, kuryeyle eve teslim, doğum günü kutlaması.',
  slogan: 'Her kutlamanın tatlı hali.', cta: 'Hemen sipariş verin', iletisim: '@tatlikose', sektorler: 'Aileler, doğum günleri, ofisler' };
const KURULUM_ALAN = ['marka', 'isletmeTuru', 'urun', 'urunler', 'tip', 'farklar', 'vurgu', 'slogan', 'cta', 'iletisim', 'sektorler'];
function etiketTemiz(s) { return '#' + s.toLocaleLowerCase('tr-TR').replace(/[^\p{L}\p{N}]/gu, ''); }
function hashtagOner(a) {
  const t = [a.isletmeTuru, ...(a.sektorler || '').split(',').slice(0, 2)].map(x => (x || '').trim()).filter(Boolean).map(etiketTemiz);
  return [...new Set([...t, etiketTemiz(a.marka || ''), '#reels', '#keşfet'])].filter(x => x.length > 2).join(' ');
}
function kurulumAc() {
  KURULUM_ALAN.forEach(k => { const e = $('#k-' + k); if (e) e.value = ayar[k] || (k === 'tip' ? 'siparis' : ''); });
  $('#k-asistan').checked = ayar.skecTuru === 'asistan';
  $('#kurulum').classList.add('goster');
}
$('#kurulumOrnek').onclick = () => KURULUM_ALAN.forEach(k => { const e = $('#k-' + k); if (e) e.value = ORNEK[k] || ''; });
$('#kurulumBitir').onclick = () => {
  const y = {};
  KURULUM_ALAN.forEach(k => { const e = $('#k-' + k); if (e) y[k] = e.value.trim(); });
  if (!y.marka) return toast('İşletmenin / markanın adını yaz.');
  if (!y.isletmeTuru) return toast('Ne iş yaptığını yaz (ör. pastane, kuaför, diş kliniği).');
  if (!y.urunler) return toast('En az bir ürün ya da hizmet yaz.');
  Object.assign(ayar, y, { skecTuru: $('#k-asistan').checked ? 'asistan' : 'genel', kurulum: true });
  if (ayar.apiKey && ayar.kaynak === 'otomatik') ayar.kaynak = 'film';
  if (!ayar.hashtagler) ayar.hashtagler = hashtagOner(ayar);
  yaz('nvb_ayar', ayar);
  $('#kurulum').classList.remove('goster');
  ayarDoldur(); apiDurum();
  toast(`✓ Hazır! Videolar ${ayar.marka} için üretilecek.`, 3500);
};
$('#kurulumKapat').onclick = () => { if (ayar.marka) $('#kurulum').classList.remove('goster'); else toast('Önce işletme bilgilerini doldur.'); };
$('#kurulumAcBtn').onclick = () => kurulumAc();

apiDurum(); adetCiz(); ayarDoldur(); ozelGunCiz(); kaynakCiz();
if (!ayar.kurulum || !ayar.marka) kurulumAc();
otoYukle(); otoCiz();
try { if (A?.bekleyenKomut?.() === 'uret') uyu(800).then(() => window.otoUret()); } catch { }
