// Stands in for mivoo.cloud while the app is tried, so no real account is needed (the same stand-in as ios/test).
// The pages come from the live site; the shop behind them is made up (shop.json), and nothing is ever written anywhere.
//   sudo node test/server.mjs cert.pem key.pem     (the emulator is told that mivoo.cloud is this computer)
//   GET /__ctl/down | up | out | in | ar | en | light | dark     no answer, answers again, signed out or in, language, day or night
//   GET /__ctl/shop     the next opening of the first page is a phone whose owner chose «customer»
import http from 'node:http';
import https from 'node:https';
import dns from 'node:dns/promises';
import { existsSync, readFileSync } from 'node:fs';

const HOST = 'mivoo.cloud';
const dir = process.env.SITE_DIR; // or a built copy of the site (its dist/), on http://127.0.0.1:3090
const resolver = new dns.Resolver();
resolver.setServers(['1.1.1.1', '8.8.8.8']); // the real address, past /etc/hosts
const [real] = dir ? [] : await resolver.resolve4(HOST);
const shop = JSON.parse(readFileSync(new URL('./shop.json', import.meta.url)));
const names = JSON.parse(readFileSync(new URL('./names.en.json', import.meta.url)));
const english = o => Array.isArray(o) ? o.map(english) : o && typeof o === 'object' ? Object.fromEntries(Object.entries(o).map(([k, v]) => [k, english(v)])) : names[o] || o;
const uid = shop['GET /api/bootstrap'].me.id;
const kept = new Map();
let down = false, signed = false, shopper = false, lang = 'ar', theme = 'light';

const TYPE = { js: 'text/javascript', css: 'text/css', html: 'text/html; charset=utf-8', svg: 'image/svg+xml', woff2: 'font/woff2', webp: 'image/webp', png: 'image/png', webmanifest: 'application/json' };
const live = path => new Promise((ok, no) => {
  if (dir) {
    const f = [path === '/' ? '/mivo.html' : path, path + '.html'].find(x => existsSync(dir + x));
    return ok(f ? { s: 200, h: { 'content-type': TYPE[f.split('.').pop()] || 'application/octet-stream' }, b: readFileSync(dir + f) } : { s: 404, h: {}, b: Buffer.from('') });
  }
  if (kept.has(path)) return ok(kept.get(path));
  https.get({ host: real, servername: HOST, path, headers: { host: HOST, 'accept-encoding': 'identity' } }, r => {
    const parts = [];
    r.on('data', d => parts.push(d));
    r.on('end', () => { const v = { s: r.statusCode, h: r.headers, b: Buffer.concat(parts) }; if (v.s === 200) kept.set(path, v); ok(v); });
  }).on('error', no);
});

const answer = async (q, a) => {
  const u = new URL(q.url, 'https://' + HOST);
  const json = (s, o) => { a.writeHead(s, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' }); a.end(JSON.stringify(o)); };
  if (u.pathname.startsWith('/__ctl/')) {
    const w = u.pathname.slice(7);
    if (w === 'down') down = true; else if (w === 'up') down = false; else if (w === 'out') signed = false; else if (w === 'in') signed = true;
    else if (w === 'shop') shopper = true; else if (w === 'ar' || w === 'en') lang = w; else if (w === 'light' || w === 'dark') theme = w;
    return json(200, { down, signed });
  }
  if (down) return q.socket.destroy();
  if (u.pathname === '/config.js') {
    // the first-time questions (layout) are answered already, and the pictures choose their language and theme
    const keep = { 'mv-lay': 'orig', ['mv-lay-' + uid]: 'orig', ['mv-lay-asked-' + uid]: '1', 'mv-lang': lang, 'mv-theme': theme };
    a.writeHead(200, { 'content-type': 'text/javascript', 'cache-control': 'no-store' });
    return a.end('window.MIVO_CLOUD=null;window.MIVO_SENTRY=null;try{const k=' + JSON.stringify(keep) + ';for(const x in k)localStorage.setItem(x,k[x])}catch(_){}');
  }
  if (u.pathname === '/side.js') { // a phone that is signed in keeps its sign-in, and the first question (a business or a customer?) looks for it
    const v = await live(u.pathname);
    a.writeHead(200, { 'content-type': 'text/javascript', 'cache-control': 'no-store' });
    return a.end('try{localStorage.' + (signed ? "setItem('mivo.t','made-up')" : "removeItem('mivo.t')") + '}catch(_){}\n' + v.b);
  }
  if (u.pathname === '/' && shopper) {
    shopper = false; a.writeHead(200, { 'content-type': 'text/html', 'cache-control': 'no-store' });
    return a.end("<!doctype html><script>localStorage.setItem('mv-app-side','shop');location.replace('/store?app=1')</script>");
  }
  if (q.method === 'GET' && u.pathname === '/api/public/stores') { // the customers' store, with this one made-up shop in it
    const st = { slug: 'nukhba', name: 'النخبة للأجهزة المنزلية', mode: 'shop', logo: false, about: 'أجهزة منزلية بضمان سنة', city: 'بغداد', type: 'electronics', n: 6 };
    const it = [['ثلاجة 16 قدم', 685000], ['غسالة 9 كغم', 540000], ['مكيف 1.5 طن', 795000], ['مكنسة 2200 واط', 118000], ['ميكروويف 30 لتر', 132000], ['خلاط 1.5 لتر', 42000]];
    return json(200, { stores: [st], items: it.map(([name, price], i) => ({ slug: st.slug, store: st.name, id: 'p' + i, name, price, img: 1, out: false })) });
  }
  if (u.pathname.startsWith('/api/')) {
    q.resume();
    const k = q.method + ' ' + u.pathname;
    if (k === 'POST /api/login') { signed = true; return json(200, { ok: true }); }
    if (k === 'POST /api/logout') { signed = false; return json(200, { ok: true }); }
    if (k !== 'GET /api/public/info' && !signed) return json(401, { error: 'سجّل الدخول.' });
    return shop[k] !== undefined ? json(200, lang === 'en' ? english(shop[k]) : shop[k]) : json(q.method === 'GET' ? 404 : 200, q.method === 'GET' ? { error: '-' } : { ok: true });
  }
  try {
    const v = await live(u.pathname);
    const h = {};
    for (const n of ['content-type', 'cache-control', 'content-security-policy', 'location', 'service-worker-allowed']) if (v.h[n]) h[n] = v.h[n];
    a.writeHead(v.s, h); a.end(v.b);
  } catch { q.socket.destroy(); }
};
if (dir) http.createServer(answer).listen(3090, '127.0.0.1', () => console.log('ready, pages from', dir));
else https.createServer({ cert: readFileSync(process.argv[2]), key: readFileSync(process.argv[3]) }, answer).listen(443, () => console.log('ready, live pages from', real));
