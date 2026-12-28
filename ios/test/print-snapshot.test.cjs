/* Run with Playwright installed, and optionally CHROMIUM_PATH set to a Chromium executable.
 * This tests the embedded browser JavaScript, not native iOS printing. */
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright');
const source = fs.readFileSync(process.env.SNAPSHOT_SWIFT || path.join(__dirname, '../Mivo/WebViewController.swift'), 'utf8');
const script = source.match(/private static let printScript = """\s*([\s\S]*?)\s*"""/)[1];
let browser, page;
test.before(async () => {
  browser = await chromium.launch({headless: true, ...(process.env.CHROMIUM_PATH ? {executablePath: process.env.CHROMIUM_PATH} : {})});
  page = await browser.newPage();
});
test.after(async () => { await browser?.close(); });
async function capture(body, setup) {
  await page.setContent('<title>Receipt</title>' + body);
  await page.evaluate(() => { window.messages = []; window.webkit = {messageHandlers: {mivo: {postMessage: m => window.messages.push(m)}}}; });
  if (setup) await page.evaluate(setup);
  await page.evaluate(script);
  return await page.evaluate(() => {
    window.print();
    if (messages.length !== 1) throw new Error('Expected exactly one bridge message');
    const {html,title} = messages[0];
    const copy = new DOMParser().parseFromString(html, 'text/html');
    return { html, title, inputs: [...copy.querySelectorAll('input')].map(x=>({id:x.id,value:x.value,attribute:x.getAttribute('value'),checked:x.checked})),
      textarea: copy.querySelector('textarea')?.value,
      selected: [...copy.querySelectorAll('option:checked')].map(x=>x.value),
      images: [...copy.querySelectorAll('img')].map(x=>({id:x.id,src:x.getAttribute('src'),cls:x.className})),
      removed: copy.querySelectorAll('script, iframe, noscript, link[rel=manifest]').length };
  });
}
test('copies the canvas and blob image without shifting their identity', async () => {
  const snap = await capture('<canvas class="receipt-code" width="2" height="2"></canvas><img id="logo">', async () => {
    const cv = document.querySelector('canvas');
    cv.getContext('2d').fillStyle = 'red';
    cv.getContext('2d').fillRect(0,0,2,2);
    const icon = document.createElement('canvas'); icon.width=3; icon.height=3;
    icon.getContext('2d').fillStyle = 'blue'; icon.getContext('2d').fillRect(0,0,3,3);
    const blob = await new Promise(r=>icon.toBlob(r));
    const img = document.querySelector('img'); img.src=URL.createObjectURL(blob); await img.decode();
  });
  assert.equal(snap.images.length, 2);
  const barcode = snap.images.find(x=>x.cls==='receipt-code');
  const logo = snap.images.find(x=>x.id==='logo');
  assert.match(barcode.src,/^data:image\/png/);
  assert.match(logo.src,/^data:image\/png/);
  assert.notEqual(barcode.src,logo.src);
  const sizes=await page.evaluate(async data=>Promise.all(data.map(async src=>{const img=new Image();img.src=src;await img.decode();return [img.naturalWidth,img.naturalHeight]})),[barcode.src,logo.src]);
  assert.deepEqual(sizes,[[2,2],[3,3]]);
});
test('never serializes password or hidden input values, including prefilled attributes', async () => {
  const snap=await capture('<input id="pw" type="password" value="FAKE_PW"><input id="token" type="hidden" value="FAKE_TOKEN"><input id="normal" value="orig">',()=>{
    document.getElementById('pw').value='FAKE_TYPED';
    document.getElementById('normal').value='new';
  });
  for(const secret of ['FAKE_PW','FAKE_TOKEN','FAKE_TYPED']) assert.ok(!snap.html.includes(secret));
  assert.equal(snap.inputs.find(x=>x.id==='normal').value,'new');
});
test('retains multiple selections, textarea and checkbox state and strips executable markup', async () => {
  const snap=await capture('<select multiple><option value="a">a</option><option value="b">b</option><option value="c">c</option></select><textarea>old</textarea><input type="checkbox" checked id="check"><input type="radio" id="radio"><script>void 0</script><iframe></iframe><noscript>ignore</noscript><link rel="manifest">',()=>{
    const opts=document.querySelectorAll('option'); opts[0].selected=true;opts[2].selected=true;
    document.querySelector('textarea').value='edited';
    document.getElementById('check').checked=false;document.getElementById('radio').checked=true;
  });
  assert.deepEqual(snap.selected,['a','c']);
  assert.equal(snap.textarea,'edited');
  assert.equal(snap.inputs.find(x=>x.id==='check').checked,false);
  assert.equal(snap.inputs.find(x=>x.id==='radio').checked,true);
  assert.equal(snap.removed,0);
  assert.equal(snap.title,'Receipt');
});
