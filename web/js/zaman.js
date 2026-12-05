// Ekran kapalıyken (sayfa gizliyken) tarayıcı setTimeout'u çok yavaşlatır: 5 dk sonra dakikada bir çalışabilir.
// Bu yüzden üretim "takılmış" gibi görünüyordu. Bir Web Worker'ın zamanlayıcıları yavaşlatılmaz:
// bekleme işini ona yaptırıyoruz.
let isci = null, sayac = 0;
const bekleyen = new Map();

function isciAl() {
  if (isci !== null) return isci;
  try {
    const kod = 'onmessage = e => setTimeout(() => postMessage(e.data[0]), e.data[1]);';
    isci = new Worker(URL.createObjectURL(new Blob([kod], { type: 'text/javascript' })));
    isci.onmessage = e => { const r = bekleyen.get(e.data); bekleyen.delete(e.data); if (r) r(); };
    isci.onerror = () => { isci = false; for (const r of bekleyen.values()) r(); bekleyen.clear(); };
  } catch { isci = false; }
  return isci;
}

/** Ekran kapalıyken de zamanında biten bekleme. */
export function uyu(ms) {
  const w = isciAl();
  if (!w) return new Promise(r => setTimeout(r, ms));
  return new Promise(r => { const k = ++sayac; bekleyen.set(k, r); w.postMessage([k, ms]); });
}

/** Sıradaki işi hemen çalıştır (zamanlayıcısız kısa boşluk; arayüz nefes alsın). */
export const bosluk = () => new Promise(r => { const c = new MessageChannel(); c.port1.onmessage = () => r(); c.port2.postMessage(0); });
