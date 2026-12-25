// Stands in for mivoo.cloud on the test Mac, so the app can be tried and photographed without a real account.
// The pages come from the live site; the shop behind them is made up (shop.json), and nothing is ever written anywhere.
//   sudo node test/server.mjs cert.pem key.pem     (mivoo.cloud must point to 127.0.0.1 in /etc/hosts)
//   GET /__ctl/down | up | out | in | fresh | ar | en | light | dark     no answer, answers again, signed out or in, as on a phone that never opened it (fresh), language, day or night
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
let down = false, signed = false, fresh = false, push = false, due = false, said = [], lang = 'ar', theme = 'light';

if (!shop.imgs) shop.imgs = {};
const first = ['p9', 'p10', 'p20', 'p11', 'p3', 'p6', 'p14', 'p15', 'p4', 'p24', 'p21', 'p13', 'p12', 'p16', 'p8', 'p1', 'p5', 'p22', 'p7', 'p19', 'p18', 'p23', 'p2', 'p17'];
const st = shop['GET /api/public/store/mivo-shop']; if (st) st.items.sort((a, b) => first.indexOf(a.id) - first.indexOf(b.id));

// alerts: the page turns them on by itself, and what the app says to the page is written down here
const ASK = ";addEventListener('load',()=>setTimeout(()=>{const o=window.__mvApp;if(!o)return;const f=o.on;o.on=m=>{if(m.t==='push'||m.from==='push')fetch('/__ctl/said?'+encodeURIComponent(JSON.stringify(m)));return f(m)};webkit.messageHandlers.mivo.postMessage({t:'push',do:'ask'})},4000))";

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

// what was asked and when, and whether this server itself ever stood still: the log ends up beside the pictures
const at = () => new Date().toISOString().slice(11, 23);
let beat = Date.now(); setInterval(() => { const n = Date.now(); if (n - beat > 3000) console.log(at(), 'stood still', n - beat, 'ms'); beat = n; }, 1000).unref();
const answer = async (q, a) => {
  if (!q.url.startsWith('/__ctl/send')) { const t = Date.now(); console.log(at(), q.method, q.url.slice(0, 90)); a.on('close', () => { if (Date.now() - t > 2000) console.log(at(), 'took', Date.now() - t, 'ms', q.url.slice(0, 90)); }); }
  const u = new URL(q.url, 'https://' + HOST);
  const json = (s, o) => { a.writeHead(s, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' }); a.end(JSON.stringify(o)); };
  if (u.pathname.startsWith('/__ctl/')) {
    const w = u.pathname.slice(7);
    if (w === 'down') down = true; else if (w === 'up') down = false; else if (w === 'out') signed = false; else if (w === 'in') signed = true; else if (w === 'fresh') fresh = true; else if (w === 'push') { push = true; said = []; } else if (w === 'nopush') push = false; else if (w === 'due') due = true;
    else if (w === 'send') { const d = due; due = false; a.writeHead(200); return a.end(d ? '1' : ''); } // the workflow asks every few seconds, and sends the simulator an alert
    else if (w === 'said') { if (u.search) said.push(decodeURIComponent(u.search.slice(1))); return json(200, said); }
    else if (w === 'ar' || w === 'en') lang = w; else if (w === 'light' || w === 'dark') theme = w;
    return json(200, { down, signed });
  }
  if (down) return q.socket.destroy();
  if (u.pathname === '/config.js') {
    // the first-time questions (layout) are answered already, and the pictures choose their language and theme
    const keep = { 'mv-lay': 'orig', ['mv-lay-' + uid]: 'orig', ['mv-lay-asked-' + uid]: '1', 'mv-lang': lang, 'mv-theme': theme, ...(signed ? { 'mivo.t': 't' } : {}) };
    a.writeHead(200, { 'content-type': 'text/javascript', 'cache-control': 'no-store' });
    return a.end('window.MIVO_CLOUD=null;window.MIVO_SENTRY=null;try{const k=' + JSON.stringify(keep) + ';for(const x in k)localStorage.setItem(x,k[x])' + (signed ? '' : ';localStorage.removeItem("mivo.t");localStorage.removeItem("mv-boot")') + (fresh ? ';localStorage.removeItem("mv-app-side")' : '') + '}catch(_){}' + (push ? ASK : ''), () => { fresh = false; });
  }
  if (u.pathname.startsWith('/api/')) {
    const body = new Promise(ok => { let s = ''; q.on('data', d => { s += d; }); q.on('end', () => ok(s)); });
    const k = q.method + ' ' + u.pathname;
    if (u.pathname === '/api/img') { const p = shop.imgs && shop.imgs[u.searchParams.get('p')]; if (!p) return json(404, {}); const m = /^data:(image\/[a-z]+);base64,(.*)$/.exec(p); a.writeHead(200, { 'content-type': m[1], 'cache-control': 'max-age=300' }); return a.end(Buffer.from(m[2], 'base64')); }
    if (u.pathname === '/api/store/imgs') { const o = {}; for (const i of (u.searchParams.get('ids') || '').split(',')) if (shop.imgs && shop.imgs[i]) o[i] = shop.imgs[i]; return json(200, { imgs: o }); }
    if (k === 'POST /api/login') { signed = true; return json(200, { ok: true }); }
    // a new account: any details do, the code on "WhatsApp" is 123456, and it opens the same made-up shop
    if (k === 'POST /api/signup') return json(200, { ok: true, verify: true, pendingId: 'try', to: '0770 *** 4567' });
    if (k === 'POST /api/signup/verify') { const s = await body; if (!/123456/.test(s)) return json(401, { error: 'الرمز غير صحيح.' }); signed = true; return json(200, { ok: true, recoveryCode: 'MVTR-Y7K2-9QFA-4HXD' }); }
    if (k === 'POST /api/logout') { signed = false; return json(200, { ok: true }); }
    if (!u.pathname.startsWith('/api/public/') && !signed) return json(401, { error: 'سجّل الدخول.' });
    return shop[k] !== undefined ? json(200, lang === 'en' ? english(shop[k]) : shop[k]) : json(q.method === 'GET' ? 404 : 200, q.method === 'GET' ? { error: '-' } : { ok: true });
  }
  try {
    const v = await live(/^\/store\/[^.]+$/.test(u.pathname) ? '/store' : u.pathname);
    const h = {};
    for (const n of ['content-type', 'cache-control', 'content-security-policy', 'location', 'service-worker-allowed']) if (v.h[n]) h[n] = v.h[n];
    a.writeHead(v.s, h); a.end(v.b);
  } catch { q.socket.destroy(); }
};
if (dir) http.createServer(answer).listen(3090, '127.0.0.1', () => console.log('ready, pages from', dir));
else https.createServer({ cert: readFileSync(process.argv[2]), key: readFileSync(process.argv[3]) }, answer).listen(443, () => console.log('ready, live pages from', real));
