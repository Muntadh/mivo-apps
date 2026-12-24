// Stands in for mivoo.cloud on the test Mac, so the app can be tried and photographed without a real account.
// The pages come from the live site; the shop behind them is made up (shop.json), and nothing is ever written anywhere.
//   sudo node test/server.mjs cert.pem key.pem     (mivoo.cloud must point to 127.0.0.1 in /etc/hosts)
//   GET /__ctl/down | /__ctl/up | /__ctl/out       no answer / answers again / signed out
import https from 'node:https';
import dns from 'node:dns/promises';
import { readFileSync } from 'node:fs';

const HOST = 'mivoo.cloud';
const resolver = new dns.Resolver();
resolver.setServers(['1.1.1.1', '8.8.8.8']); // the real address, past /etc/hosts
const [real] = await resolver.resolve4(HOST);
const shop = JSON.parse(readFileSync(new URL('./shop.json', import.meta.url)));
const kept = new Map();
let down = false, signed = false;

const live = path => new Promise((ok, no) => {
  if (kept.has(path)) return ok(kept.get(path));
  https.get({ host: real, servername: HOST, path, headers: { host: HOST, 'accept-encoding': 'identity' } }, r => {
    const parts = [];
    r.on('data', d => parts.push(d));
    r.on('end', () => { const v = { s: r.statusCode, h: r.headers, b: Buffer.concat(parts) }; if (v.s === 200) kept.set(path, v); ok(v); });
  }).on('error', no);
});

https.createServer({ cert: readFileSync(process.argv[2]), key: readFileSync(process.argv[3]) }, async (q, a) => {
  const u = new URL(q.url, 'https://' + HOST);
  const json = (s, o) => { a.writeHead(s, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' }); a.end(JSON.stringify(o)); };
  if (u.pathname.startsWith('/__ctl/')) {
    const w = u.pathname.slice(7);
    if (w === 'down') down = true; else if (w === 'up') down = false; else if (w === 'out') signed = false; else if (w === 'in') signed = true;
    return json(200, { down, signed });
  }
  if (down) return q.socket.destroy();
  if (u.pathname === '/config.js') { a.writeHead(200, { 'content-type': 'text/javascript' }); return a.end('window.MIVO_CLOUD=null;window.MIVO_SENTRY=null;try{localStorage.setItem("mv-lay","orig")}catch(_){}'); }
  if (u.pathname.startsWith('/api/')) {
    q.resume();
    const k = q.method + ' ' + u.pathname;
    if (k === 'POST /api/login') { signed = true; return json(200, { ok: true }); }
    if (k === 'POST /api/logout') { signed = false; return json(200, { ok: true }); }
    if (k !== 'GET /api/public/info' && !signed) return json(401, { error: 'سجّل الدخول.' });
    return shop[k] !== undefined ? json(200, shop[k]) : json(q.method === 'GET' ? 404 : 200, q.method === 'GET' ? { error: '-' } : { ok: true });
  }
  try {
    const v = await live(u.pathname);
    const h = {};
    for (const n of ['content-type', 'cache-control', 'content-security-policy', 'location', 'service-worker-allowed']) if (v.h[n]) h[n] = v.h[n];
    a.writeHead(v.s, h); a.end(v.b);
  } catch { q.socket.destroy(); }
}).listen(443, () => console.log('ready, live pages from', real));
