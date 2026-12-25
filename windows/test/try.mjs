// Tries the installed app on a real Windows with a made-up shop and pretend printers. Every step is said aloud; the first that fails stops it.
import { spawn } from 'node:child_process'; import { existsSync, mkdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs'; import readline from 'node:readline';
import { chromium } from 'playwright-core';
const [app, shots, part] = process.argv.slice(2); mkdirSync(shots, { recursive: true });
const hand = spawn('powershell', ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', new URL('hand.ps1', import.meta.url).pathname.slice(1), '-App', app], { stdio: ['pipe', 'pipe', 'inherit'] });
const lines = readline.createInterface({ input: hand.stdout })[Symbol.asyncIterator]();
const ask = async o => { hand.stdin.write(o + '\n'); const { value } = await lines.next(); if (!/^ok/.test(value || '')) throw new Error(o + ' -> ' + value); return value.slice(3); };
const wait = ms => new Promise(r => setTimeout(r, ms)), ctl = w => fetch('https://mivoo.cloud/__ctl/' + w).then(r => r.json());
let n = 0; const ok = (what, v = true) => { if (!v) throw new Error('FAIL ' + what); console.log('ok  ', what); };
const shot = async name => { await wait(900); await ask('shot ' + shots + '\\' + String(++n).padStart(2, '0') + '-' + name + '.png'); };
const until = async (what, f, ms = 40000) => { const end = Date.now() + ms; let last; while (Date.now() < end) { try { const v = await f(); if (v) return v; } catch (e) { last = e; } await wait(250); } throw new Error('FAIL ' + what + (last ? ' · ' + last.message : '')); };
let b, page; const pages = () => b.contexts().flatMap(c => c.pages());
const attach = async () => { b = await until('the app starts', () => chromium.connectOverCDP('http://127.0.0.1:9333')); page = await until('its page', () => pages().find(p => /^https:\/\/mivoo\.cloud\//.test(p.url()))); page.on('pageerror', e => console.log('page:', e.message.slice(0, 300))); };
const start = async () => { await ask('start'); await attach(); }, stop = async () => { await b.close().catch(() => {}); ok('closes', await ask('close') === '0'); };
const other = (what, re) => until(what, () => pages().find(p => re.test(p.url())));
const signedIn = () => page.waitForSelector('#appx:not([hidden])', { timeout: 60000 }), go = async (w, re) => { await page.evaluate(k => __mvGo(k), w); await wait(900); };
const signIn = async () => { const q = page.locator('#mvside [data-side=biz]'); await q.waitFor({ timeout: 60000 }); await wait(900); await q.click(); /* asked at every opening */ const u = page.locator('#auth input:not([type=hidden])').first(); await u.waitFor({ timeout: 60000 }); await u.click(); await ask('front'); await u.fill('mivo.demo'); await page.locator('#auth input[type=password]').first().fill('made-up-1'); await page.keyboard.press('Enter'); await signedIn(); };
const pdf = async (name, gone = true) => { const f = 'C:\\mivo-try\\' + name; await until('the paper comes out: ' + name, () => existsSync(f) && statSync(f).size > 1500, 30000); await wait(1200); return f; };
const fresh = () => { for (const f of ['receipt.pdf', 'page.pdf', 'label.pdf']) rmSync('C:\\mivo-try\\' + f, { force: true }); };

const steps = {
  async open() {
    await ctl('ar'); await ctl('light'); await ctl('out'); await ctl('fresh'); await ctl('down');
    await start(); await until('no internet: the app says so itself', async () => /offline\.html/.test(page.url()) && await page.locator('#r').isVisible()); await shot('no-internet');
    await ctl('up'); await page.click('#r'); await page.waitForSelector('#mvside [data-side=biz]', { timeout: 60000 }); ok('comes back, and asks: a business or a customer?'); await shot('first-choice');
    ok('the page knows the app', /MivoApp\/[\d.]+ \(Windows\)/.test(await page.evaluate(() => navigator.userAgent)));
    await page.click('#mvside [data-side=biz]'); await shot('sign-in');
    await page.locator('#auth a[href="/privacy"]').first().click(); const s = await other('the privacy page opens beside it', /\/privacy/); await s.waitForLoadState(); await shot('beside'); await ask('keys %{F4}');
    await until('and closes', () => !pages().some(p => /\/privacy/.test(p.url())));
    await page.locator('#auth button, #auth a').filter({ hasText: 'أنشئ حساب' }).first().click(); await wait(800); await shot('new-account'); ok('an account can be opened');
    await stop();
    await start(); await signIn(); ok('signs in'); await wait(2500); await shot('home');
    ok('one window only', await (async () => { await ask('start'); await wait(4000); return await ask('count') === '1'; })());
    ok('no price of Mivo itself', !await page.evaluate(() => [...document.querySelectorAll('#axside *')].some(x => /اشتراك|الباقات/.test(x.textContent) && !x.children.length)));
    await stop(); await start(); await signedIn(); ok('stays signed in after a restart');
    await go('w_cash'); await ctl('down'); await wait(1500); await page.evaluate(() => dispatchEvent(new Event('offline'))); await shot('line-lost-at-the-cashier'); ok('the cashier stays open without the internet', await page.locator('#csq').isVisible());
    await stop(); await start(); await until('starts without the internet, from what it kept', async () => await page.locator('#appx:not([hidden])').count() === 1 || /offline/.test(page.url()), 60000); await wait(1500); await shot('started-without-internet'); console.log('      at', page.url());
    await ctl('up'); await stop();
  },
  // the opening: the logo draws itself on the app's own cover, and the page takes it over from the same place
  async motion() {
    await ctl('up'); await ctl('ar'); const film = async (name, ms = 9000) => { console.log('      film', name, await ask(`film ${shots}\\${name} ${ms}`)); await attach(); console.log('      ', await page.evaluate(() => performance.getEntriesByType('mark').concat(performance.getEntriesByType('paint')).map(x => x.name + ' ' + Math.round(x.startTime)).join(' · '))); };
    await ctl('light'); await ctl('out'); await ask('moves 0'); await film('still'); await page.waitForSelector('#mvside .mvs-mk'); ok('animation effects off: nothing moves, the page shows its logo', await page.evaluate(() => getComputedStyle(document.querySelector('#mvside .mvs-mk')).visibility === 'visible')); await stop();
    await ask('moves 1'); await film('first'); await page.waitForSelector('#mvside .mvs-mk'); const seen = () => page.evaluate(() => { const m = document.querySelector('#mvside .mvs-mk'), r = m.getBoundingClientRect(); return { shown: getComputedStyle(m).visibility, left: document.querySelectorAll('svg mask#mvo1').length, flag: window.__mvMark, x: r.x, y: r.y, w: r.width }; });
    let s = await seen(); console.log('      ', JSON.stringify(s)); ok('the page shows its own logo at the end, and ours is gone', s.shown === 'visible' && s.left === 0 && s.flag === 1);
    await page.reload(); await page.waitForSelector('#mvside .mvs-mk'); await wait(1200); s = await seen(); ok('a page loaded again later shows its logo at once', s.shown === 'visible' && !s.flag); await stop();
    await film('again'); s = await seen(); ok('the second opening too', s.shown === 'visible' && s.left === 0); await ctl('dark'); await page.reload(); await page.waitForSelector('#mvside .mvs-mk'); await wait(1200); await stop();
    await film('night'); s = await seen(); ok('and by night', s.shown === 'visible' && s.left === 0); await stop();
    await ctl('light'); await start(); await signIn(); await wait(1500); await stop(); await film('signed-in'); await signedIn(); ok('straight into the system: the logo fades, and the site plays no opening of its own', await page.evaluate(() => !document.querySelector('svg mask#mvo1') && sessionStorage.getItem('mv-intro') === '1')); await stop();
  },
  async sell() {
    await ctl('up'); await ctl('in'); await ctl('ar'); await ctl('light'); fresh();
    await start(); await signedIn(); await go('w_cash'); await page.waitForSelector('#csq'); await wait(1200); await shot('cashier');
    ok('no camera button at the counter', await page.locator('.ia-scan:visible').count() === 0);
    // the scanner: real key strokes from Windows, as fast as a scanner types, into whatever has the focus
    await ask('front'); await page.click('#csq'); await ask('keys 6281010072505{ENTER}'); await wait(700); await ask('keys 6281010072505{ENTER}'); await wait(900);
    const lines = await page.locator('.cs-ln').count(), q = await page.locator('.cs-ln input').first().inputValue(); ok('the scanner adds the item, twice: ' + lines + ' line, ' + q, lines === 1 && +q === 2); await shot('scanned');
    // the drawer, as the page itself asks for it
    const got = await page.evaluate(async () => { const r = await fetch('http://127.0.0.1:17662/v1/printers', { mode: 'cors', credentials: 'omit' }); return r.json(); }); console.log('      printers', JSON.stringify(got)); ok('the page sees the printers, with no other program', got.ok && got.printers.some(p => p.n === 'DRAWER 80 وصل'));
    ok('the drawer is ready before anyone sets it up', await page.evaluate(() => !!JSON.parse(localStorage.getItem('mv-drawer') || '{}').p));
    const open = p => page.evaluate(async n => { const t = Date.now(), r = await fetch('http://127.0.0.1:17662/v1/open', { method: 'POST', headers: { 'content-type': 'text/plain' }, body: n, mode: 'cors', credentials: 'omit' }); return { s: r.status, ms: Date.now() - t }; }, p);
    let r = await open('DRAWER 80 وصل'); const hex = await until('the printer hears it', () => readFileSync('C:\\mivo-try\\drawer.txt', 'utf8').trim()); ok('the drawer opens: ' + hex + ' in ' + r.ms + ' ms', r.s === 200 && hex === '1b700019fa1b700119fa');
    r = await open('OFF 80'); ok('a printer that is off says so, in ' + r.ms + ' ms', r.s === 409 && r.ms < 9000);
    // finish the sale with the cashier's own key, print from the finished sale
    await ask('front'); await page.click('#csq'); await ask('keys {F9}'); await page.waitForSelector('.cs-done, .cs-acts', { timeout: 20000 }); await wait(700); await shot('sold');
    await page.locator('[data-cs=print]').first().click(); const d = await other('the first receipt asks for a printer', /print\.html/); await d.waitForSelector('.one'); await wait(2500); await shot('which-printer');
    const xp = d.locator('.one', { hasText: 'XP-80T' }); ok('the receipt printer is already chosen', await xp.locator('input').isChecked()); await d.click('.acts .main'); await pdf('receipt.pdf'); await shot('receipt-sent'); ok('the first receipt is out');
    fresh(); let asked = false; const w = setInterval(() => { if (pages().some(p => /print\.html/.test(p.url()))) asked = true; }, 60); const t = Date.now(); await page.locator('[data-cs=print]').first().click(); await until('second receipt', () => existsSync('C:\\mivo-try\\receipt.pdf') && statSync('C:\\mivo-try\\receipt.pdf').size > 1500); clearInterval(w); ok('the second goes straight out, no window, in ' + (Date.now() - t) + ' ms', !asked);
    await wait(1500); await page.evaluate(() => 0);
    // the drawer window of the page itself
    await stop();
  },
  async papers() {
    await ctl('up'); await ctl('in'); await ctl('ar'); await ctl('light'); fresh(); await start(); await signedIn();
    await go('w_sales'); await page.locator('text=#172').first().click(); await wait(900); await shot('invoice');
    await page.locator('button, a').filter({ hasText: 'طباعة A4' }).first().click(); const d = await other('A4 asks', /print\.html/); await d.waitForSelector('.one'); await wait(1500); await d.locator('.one', { hasText: 'HP Laser' }).click(); await shot('a4-ask'); await d.click('.acts .main'); await pdf('page.pdf'); ok('A4 is out');
    // the printers' window from the account menu
    await wait(6000); await page.click('[data-pop=axup]'); await page.locator('[data-mvpr]').waitFor(); await wait(500); await shot('account-menu'); await page.click('[data-mvpr]'); const s = await other('the printers', /print\.html/); await s.waitForSelector('[data-k]'); await wait(2200); await shot('printers'); await s.locator('.acts .main').click(); await until('the printers close', () => !pages().some(p => /print\.html/.test(p.url()))); await wait(400); ok('the menu closed behind it', !await page.locator('[data-mvpr]').isVisible());
    // a label, exactly its own size
    await page.evaluate(() => { const f = document.createElement('iframe'); document.body.appendChild(f); f.onload = () => f.contentWindow.print(); f.srcdoc = '<!doctype html><html dir="rtl"><head><title>ملصق</title><style>@page{size:50mm 30mm;margin:0}*{box-sizing:border-box}html,body{margin:0}div{width:50mm;height:29.8mm;border:.4mm solid #000;font:3.4mm Tahoma;text-align:center;padding:3mm}</style></head><body><div>خلاط 1.5 لتر<br>42,000</div></body></html>'; });
    const l = await other('a label asks', /print\.html/); await l.waitForSelector('.one'); await wait(1200); await l.locator('.one', { hasText: 'XP-365B' }).click(); await shot('label-ask'); await l.click('.acts .main'); await pdf('label.pdf'); ok('the label is out');
    // a printer that is switched off: the app says so by itself
    await page.evaluate(() => webkit.messageHandlers.mivo.postMessage({ t: 'printers' })); const o = await other('the printers again', /print\.html/); await o.waitForSelector('[data-k=label] select'); await o.selectOption('[data-k=label] select', 'OFF 80'); await wait(400); await o.locator('.acts .main').click(); await wait(800);
    await page.evaluate(() => { const f = document.createElement('iframe'); document.body.appendChild(f); f.onload = () => f.contentWindow.print(); f.srcdoc = '<!doctype html><title>x</title><style>@page{size:50mm 30mm;margin:0}</style>x'; }); await wait(15000); await shot('printer-is-off'); await ask('clear OFF 80');
    await stop();
  },
  // the pictures for the store page: the app's own window, at twice its size
  async pics(lang) {
    const T = (a, e) => lang === 'ar' ? a : e; await ctl('up'); await ctl('in'); await ctl(lang); await ctl('light'); fresh();
    const big = async (name, p = page, w = 1520, h = 872) => { const c = await p.context().newCDPSession(p); if (w) { await c.send('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: 2, mobile: false }); await wait(1600); } const m = w ? {} : await p.evaluate(() => ({ x: 0, y: 0, width: innerWidth, height: innerHeight })); const { data } = await c.send('Page.captureScreenshot', { format: 'png', ...(w ? {} : { clip: { ...m, scale: 2 } }) }); writeFileSync(shots + '\\' + name + '.png', Buffer.from(data, 'base64')); if (w) await c.send('Emulation.clearDeviceMetricsOverride'); await c.detach(); console.log('      ', name); };
    const calm = () => page.evaluate(() => { document.activeElement && document.activeElement.blur(); });
    await start(); await signedIn(); await wait(2500); await big('home');
    const add = async () => { for (const n of T(['خلاط', 'محمصة خبز', 'ميزان مطبخ'], ['Blender', 'Toaster', 'Kitchen scale'])) { const q = page.locator('button:visible').filter({ hasText: n }).last(); if (await q.count()) await q.click(); await wait(400); } };
    for (const l of ['1', '2', '3', '4', '5', '6']) { await page.evaluate(l => localStorage.setItem('mv-cslay', JSON.stringify(l)), l); await page.reload(); await signedIn(); await go('w_cash'); await wait(1500); if (l === '1') await add(); await calm(); await big('cashier-' + l, page, 1520, l === '3' ? 700 : 872).catch(e => console.log(l, e.message)); }
    await page.evaluate(() => localStorage.removeItem('mv-cslay')); await page.reload(); await signedIn(); await go('w_cash'); await page.waitForSelector('#csq'); await add(); await calm(); await big('cashier');
    await ask('front'); await page.keyboard.press('F9'); await page.waitForSelector('.cs-done, .cs-acts', { timeout: 20000 }); await wait(700); await big('sold');
    await page.locator('[data-cs=print]').first().click(); const d = await other('print window', /print\.html/); await d.waitForSelector('.one'); await wait(2500); await big('ask', d, 0); await d.click('.acts .main'); await pdf('receipt.pdf');
    await wait(5000); await page.evaluate(() => webkit.messageHandlers.mivo.postMessage({ t: 'printers' })); const s = await other('the printers', /print\.html/); await s.waitForSelector('[data-k]'); await wait(1500); await s.selectOption('[data-k=receipt] select', 'Xprinter XP-80T'); await wait(300); await big('printers', s, 0); await s.locator('.acts .main').click(); await wait(600);
    for (const [k, w] of [['items', 'w_items'], ['debts', 'w_parties'], ['accounts', 'w_fs'], ['profit', 'w_reports'], ['orders', 'w_shoporders']]) { await go(k && w); await wait(1500); await big(k); }
    await go('w_sales'); await page.locator('text=#172').first().click(); await wait(900); await big('invoice');
    await ctl('dark'); await page.reload(); await signedIn(); await wait(2500); await big('night'); await ctl('light');
    await page.evaluate(() => { location.href = '/store/mivo-shop'; }).catch(() => {}); const m = await other('the shop\'s own store', /\/store\/mivo-shop/); await wait(6000); await big('store', m); await m.close().catch(() => {});
    await stop();
  },
  async sizes() {
    await ctl('up'); await ctl('in'); await ctl('ar'); await ctl('light'); await start(); await signedIn(); await go('w_cash'); await page.waitForSelector('#csq');
    for (const [w, h] of [[1024, 768], [1280, 720], [1366, 768], [1920, 1040]]) { await ask(`size ${w} ${h}`); await wait(900); const over = await page.evaluate(() => document.documentElement.scrollWidth - innerWidth); console.log('      ', w, h, 'inside', await page.evaluate(() => innerWidth + 'x' + innerHeight), 'over', over); ok(w + ' wide: nothing hangs out', over <= 1); await shot('cashier-' + w); }
    await ask('max'); await ask('front'); await ask('keys {F11}'); await wait(900); await shot('full-screen'); ok('F11 fills the screen', await page.evaluate(() => innerHeight >= screen.height - 2)); await ask('keys {F11}'); await wait(600);
    await ctl('dark'); await page.reload(); await signedIn(); await wait(1500); await shot('night'); await ctl('light'); await stop();
  },
};
try { for (const s of (part || 'open,motion,sell,papers,sizes').split(',')) { console.log('== ' + s); await steps[s.split('-')[0]](s.split('-')[1]); } console.log('ALL OK'); process.exitCode = 0; }
catch (e) { console.log(e.stack); process.exitCode = 1; await shot('failed').catch(() => {}); if (b) for (const p of pages()) console.log('open page', p.url()); }
hand.stdin.end(); process.exit();
