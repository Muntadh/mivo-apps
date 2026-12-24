// Draws the app's icons from the Mivo logo: node art/make.mjs (needs playwright-core and a Chromium, see CHROMIUM). The results are kept in the repository.
import { createRequire } from 'node:module'; import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
const need = createRequire((process.env.TOOLS || process.cwd()) + '/x.js'), { chromium } = need('playwright-core');
const here = new URL('.', import.meta.url), raw = readFileSync(new URL('logo.svg', here), 'utf8'), inner = raw.replace(/^[\s\S]*?<svg[^>]*>/, '').replace(/<\/svg>\s*$/, '');
const day = ['#1E1E1C', '#406AF7'], night = ['#F3F3F1', '#406AF7'];
// the logo's own box: x 11.75 to 128.25, y 11.4 to 97; its middle is 70, 54.4
const svg = (w, h, share, bg, [ink, blue], r = 0) => { const k = 116.5 / (share * Math.min(w, h * 1.36)), W = w * k, H = h * k, x = 70 - W / 2, y = 54.4 - H / 2;
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="${x} ${y} ${W} ${H}">${bg ? `<rect x="${x}" y="${y}" width="${W}" height="${H}" rx="${r * W}" fill="${bg}"/>` : ''}${inner.replaceAll('#1E1E1C', ink).replaceAll('#406AF7', blue)}</svg>`; };
const b = await chromium.launch({ executablePath: process.env.CHROMIUM, args: ['--no-sandbox', '--headless=shell', '--disable-gpu'] }), p = await b.newPage();
const draw = async (w, h, ...a) => { await p.setViewportSize({ width: w, height: h }); await p.setContent('<style>*{margin:0}svg{display:block}</style>' + svg(w, h, ...a)); return p.screenshot({ omitBackground: true }); };
const to = (f, d) => writeFileSync(new URL('../' + f, here), d);
mkdirSync(new URL('../package/Assets', here), { recursive: true }); mkdirSync(new URL('../build', here), { recursive: true });
for (const s of [100, 125, 150, 200, 400]) {
  const k = s / 100, n = x => Math.round(x * k);
  to(`package/Assets/Square150x150Logo.scale-${s}.png`, await draw(n(150), n(150), .52, null, day));
  to(`package/Assets/Square44x44Logo.scale-${s}.png`, await draw(n(44), n(44), .86, '#FFFFFF', day, .2));
  to(`package/Assets/Square71x71Logo.scale-${s}.png`, await draw(n(71), n(71), .58, null, day));
  to(`package/Assets/Square310x310Logo.scale-${s}.png`, await draw(n(310), n(310), .48, null, day));
  to(`package/Assets/Wide310x150Logo.scale-${s}.png`, await draw(n(310), n(150), .5, null, day));
  to(`package/Assets/StoreLogo.scale-${s}.png`, await draw(n(50), n(50), .82, '#FFFFFF', day));
}
const icons = [];
for (const s of [16, 20, 24, 30, 32, 36, 40, 48, 60, 64, 72, 80, 96, 256]) {
  const plate = await draw(s, s, .82, '#FFFFFF', day, .2);
  to(`package/Assets/Square44x44Logo.targetsize-${s}.png`, plate);
  to(`package/Assets/Square44x44Logo.targetsize-${s}_altform-unplated.png`, await draw(s, s, .98, null, night)); // the taskbar by night
  to(`package/Assets/Square44x44Logo.targetsize-${s}_altform-lightunplated.png`, await draw(s, s, .98, null, day)); // and by day
  if ([16, 20, 24, 32, 40, 48, 64, 256].includes(s)) icons.push([s, plate]);
}
// the window's own icon: a white plate, so it reads on a dark bar and on a light one
const head = Buffer.alloc(6 + 16 * icons.length); head.writeUInt16LE(1, 2); head.writeUInt16LE(icons.length, 4); let at = head.length;
icons.forEach(([s, d], i) => { const o = 6 + 16 * i; head[o] = head[o + 1] = s & 255; head.writeUInt16LE(1, o + 4); head.writeUInt16LE(32, o + 6); head.writeUInt32LE(d.length, o + 8); head.writeUInt32LE(at, o + 12); at += d.length; });
to('build/mivo.ico', Buffer.concat([head, ...icons.map(x => x[1])]));
to('build/logo-day.png', await draw(528, 528, .9, null, day)); to('build/logo-night.png', await draw(528, 528, .9, null, night));
to('art/store-300.png', await draw(300, 300, .7, '#FFFFFF', day)); to('art/store-2160.png', await draw(2160, 2160, .6, '#FFFFFF', day));
await b.close();
