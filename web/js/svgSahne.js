// ÜRETİLEN SAHNELER: Gemini'nin vektör (SVG) olarak çizdiği sahneleri güvenle resme çevirir ve oynatır.
// Gemini'den gelen hiçbir kod çalıştırılmaz: SVG temizlenir (betik, dış bağlantı, gömülü HTML yok) ve
// sadece <img> olarak (betiksiz, ağsız) çizilir. Hareketler bizim sabit listemizden seçilir.

export const HAREKETLER = ['sabit', 'kay', 'yuru', 'zipla', 'salla', 'nabiz', 'don'];
export const OZEL_KAMERALAR = ['sabit', 'yaklas', 'uzaklas', 'pan_sag', 'pan_sol', 'yukari'];
const W = 1080, H = 1920;

const IZINLI = new Set(['svg', 'g', 'defs', 'path', 'rect', 'circle', 'ellipse', 'line', 'polyline', 'polygon',
  'lineargradient', 'radialgradient', 'stop', 'text', 'tspan', 'clippath', 'mask', 'use', 'symbol', 'title', 'desc', 'pattern', 'filter',
  'fegaussianblur', 'feoffset', 'feblend', 'fecolormatrix', 'femerge', 'femergenode', 'fedropshadow', 'feflood', 'fecomposite']);

/** SVG metnini temizler: izinli etiketler dışındakileri, olay özniteliklerini, dış bağlantıları atar. */
export function svgTemizle(ham) {
  let s = String(ham || '').trim();
  s = s.replace(/^```(?:svg|xml)?\s*/i, '').replace(/```\s*$/, '');
  const bas = s.search(/<svg[\s>]/i), son = s.toLowerCase().lastIndexOf('</svg>');
  if (bas < 0 || son < 0) return null;
  s = s.slice(bas, son + 6);
  s = s.replace(/<!--[\s\S]*?-->/g, '').replace(/<\?[\s\S]*?\?>/g, '').replace(/<!\[CDATA\[[\s\S]*?\]\]>/g, '');
  // izinli olmayan etiketleri içerikleriyle birlikte at (script, style, foreignObject, image, a, iframe…)
  s = s.replace(/<(script|style|foreignObject|iframe|object|embed|image|video|audio|a|animate\w*|set)\b[\s\S]*?(<\/\1\s*>|\/>)/gi, '');
  s = s.replace(/<\/?([a-zA-Z][\w:-]*)\b[^>]*>/g, (et, ad) => IZINLI.has(ad.toLowerCase().replace(/^svg:/, '')) ? et : '');
  // öznitelikler: olaylar, dış bağlantılar, javascript:, dış url()
  s = s.replace(/\s(on\w+)\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)/gi, '');
  s = s.replace(/\s((?:xlink:)?href)\s*=\s*("[^"]*"|'[^']*')/gi, (m, a, v) => (/^["']#/.test(v) ? m : ''));
  s = s.replace(/url\(\s*(['"]?)(?!#)[^)]*\)/gi, 'none');
  s = s.replace(/javascript:/gi, '');
  if (!/xmlns=/.test(s.slice(0, 300))) s = s.replace(/<svg/i, '<svg xmlns="http://www.w3.org/2000/svg"');
  return s.length > 60 ? s : null;
}

function viewBox(s) {
  const m = /viewBox\s*=\s*["']\s*([-\d.eE]+)[\s,]+([-\d.eE]+)[\s,]+([\d.eE]+)[\s,]+([\d.eE]+)/i.exec(s);
  if (m) return [+m[1], +m[2], +m[3], +m[4]];
  const w = /\swidth\s*=\s*["']?([\d.]+)/i.exec(s), h = /\sheight\s*=\s*["']?([\d.]+)/i.exec(s);
  return w && h ? [0, 0, +w[1], +h[1]] : null;
}

/** Temiz SVG'yi istenen piksel boyutunda resme çevirir. */
export function svgResim(svg, gen, yuk, kirp = false) {
  return new Promise(res => {
    let s = svg.replace(/<svg\b([^>]*)>/i, (m, a) => {
      a = a.replace(/\s(width|height|preserveAspectRatio)\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)/gi, '');
      return `<svg${a} width="${Math.round(gen)}" height="${Math.round(yuk)}" preserveAspectRatio="${kirp ? 'xMidYMid slice' : 'xMidYMid meet'}">`;
    });
    if (!viewBox(svg)) s = s.replace(/<svg/i, `<svg viewBox="0 0 ${Math.round(gen)} ${Math.round(yuk)}"`);
    const img = new Image();
    let bitti = false;
    const zaman = setTimeout(() => { if (!bitti) { bitti = true; res(null); } }, 8000);
    img.onload = async () => {
      if (bitti) return; bitti = true; clearTimeout(zaman);
      try {
        const c = document.createElement('canvas'); c.width = Math.round(gen); c.height = Math.round(yuk);
        c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
        res(c);
      } catch { res(null); }
    };
    img.onerror = () => { if (!bitti) { bitti = true; clearTimeout(zaman); res(null); } };
    img.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(s);
  });
}

const cl = (v, a, b) => Math.max(a, Math.min(b, v));
const say = (v, d) => (Number.isFinite(+v) ? +v : d);

/**
 * Bir özel sahnenin çizimlerini resme çevirir. sh.ozel = { arka, katmanlar:[{svg, x, y, genislik, hareket, dx, dy}] }
 * Başarılıysa sh.oz = { arka: canvas, katmanlar: [...] } olur; arka plan çizilemezse false döner.
 */
export async function sahneHazirla(sh) {
  const o = sh.ozel || {};
  const arkaSvg = svgTemizle(o.arka);
  // kamera yakınlaşırken kenar görünmesin diye arka plan biraz büyük çizilir
  const arka = arkaSvg ? await svgResim(arkaSvg, W * 1.16, H * 1.16, true) : null;
  if (!arka) return false;
  const katmanlar = [];
  for (const k of (o.katmanlar || []).slice(0, 6)) {
    const svg = svgTemizle(k.svg);
    if (!svg) continue;
    const vb = viewBox(svg) || [0, 0, 100, 100];
    const gen = cl(say(k.genislik, 300), 40, 1100), yuk = gen * (vb[3] / Math.max(1, vb[2]));
    if (!(yuk > 4 && yuk < 2400)) continue;
    const r = await svgResim(svg, gen, yuk);
    if (!r) continue;
    katmanlar.push({
      r, gen, yuk,
      x: cl(say(k.x, W / 2), -400, W + 400), y: cl(say(k.y, H * .7), 0, H + 200),
      hareket: HAREKETLER.includes(k.hareket) ? k.hareket : 'sabit',
      dx: cl(say(k.dx, 0), -1600, 1600), dy: cl(say(k.dy, 0), -1600, 1600),
      faz: Math.random() * 6,
    });
  }
  sh.oz = { arka, katmanlar };
  return true;
}

const yum = u => u * u * (3 - 2 * u);

/** Özel sahneyi çizer (X: tuval bağlamı, lt: sahne içi süre, u: 0..1). */
export function ozelCiz(X, sh, lt, u) {
  const oz = sh.oz;
  if (!oz) return;
  const e = yum(cl(u, 0, 1));
  // kamera: tüm sahneye ölçek + kaydırma
  let s = 1.0, px = 0, py = 0;
  switch (sh.kamera) {
    case 'yaklas': s = 1 + .12 * e; break;
    case 'uzaklas': s = 1.12 - .12 * e; break;
    case 'pan_sag': s = 1.08; px = -60 + 120 * e; break;
    case 'pan_sol': s = 1.08; px = 60 - 120 * e; break;
    case 'yukari': s = 1.08; py = 70 - 140 * e; break;
    default: s = 1 + .03 * e;
  }
  X.save();
  X.translate(W / 2 - px, H / 2 - py); X.scale(s, s); X.translate(-W / 2, -H / 2);
  X.drawImage(oz.arka, -W * .08, -H * .08, W * 1.16, H * 1.16);
  for (const k of oz.katmanlar) {
    let x = k.x, y = k.y, ac = 0, olc = 1, ters = false;
    const t = lt + k.faz;
    switch (k.hareket) {
      case 'kay': x += k.dx * e; y += k.dy * e; break;
      case 'yuru': x += k.dx * u; y += k.dy * u - Math.abs(Math.sin(t * 7)) * 10; ac = Math.sin(t * 7) * .03; ters = k.dx < 0; break;
      case 'zipla': x += k.dx * e; y += k.dy * e - Math.abs(Math.sin(t * 4.5)) * 40; break;
      case 'salla': x += k.dx * e; y += k.dy * e; ac = Math.sin(t * 3) * .08; break;
      case 'nabiz': olc = 1 + Math.sin(t * 4) * .05; break;
      case 'don': ac = lt * 1.6; break;
    }
    X.save();
    X.translate(x, y);
    if (ac) X.rotate(ac);
    if (olc !== 1) X.scale(olc, olc);
    if (ters && k.cevir) X.scale(-1, 1);
    // x,y: nesnenin alt-orta noktası (yere basan nokta)
    X.drawImage(k.r, -k.gen / 2, k.hareket === 'don' || k.hareket === 'nabiz' ? -k.yuk / 2 : -k.yuk, k.gen, k.yuk);
    X.restore();
  }
  X.restore();
}
