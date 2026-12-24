'use strict';
// the window before the first print of each kind of paper, and the list of printers from the account menu (PrintForm.cs)
const w = window.chrome.webview, $ = s => document.querySelector(s), esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
let D = null, S = { p: '', d: false, n: 1 };
const t = k => D.words[k] || k, st = x => x.s ? '<span class="st ' + x.s + '">' + esc(t('s.' + x.s)) + '</span>' : '<span class="st"></span>';

w.addEventListener('message', e => {
  const m = e.data; if (!m) return;
  if (m.t === 'state') { D.printers = m.printers; states(); return; }
  if (!m.words) return;
  D = m; const h = document.documentElement; h.lang = m.lang === 'ku' ? 'ckb' : m.lang; h.dir = m.lang === 'en' ? 'ltr' : 'rtl'; h.classList.toggle('dark', m.dark);
  if (m.mode === 'set') set(); else ask();
});

function ask() {
  const names = D.printers.map(x => x.n); S.p = names.includes(D.guess) ? D.guess : names[0] || ''; S.d = D.direct;
  $('#root').innerHTML = '<div class="pr"><div class="look"><div class="sheet' + (D.kind === 'receipt' ? ' roll' : '') + '"><iframe sandbox="allow-same-origin" tabindex="-1" aria-hidden="true"></iframe></div></div>'
    + '<form class="ask"><header><h1>' + esc(t('p.' + D.kind)) + '</h1><p class="mut tt"><bdi>' + esc(D.title) + '</bdi></p>' + (D.error ? '<p class="err" role="alert">' + esc(D.error) + '</p>' : '') + '</header>'
    + '<div class="scroll"><span class="lab" id="lp">' + esc(t('p.which')) + '</span>' + (names.length ? '<div role="radiogroup" aria-labelledby="lp">' + D.printers.map((x, i) => '<label class="one"><input type="radio" name="p" value="' + i + '"' + (x.n === S.p ? ' checked' : '') + '><b>' + esc(x.n) + '</b>' + st(x) + '</label>').join('') + '</div>'
      + '<button type="button" class="lnk" data-a="props">' + esc(t('p.props')) + '</button>' : '<p class="none">' + esc(t('p.none')) + '</p>')
    + (D.kind !== 'receipt' && names.length ? '<div class="row"><span id="lc">' + esc(t('p.copies')) + '</span><span class="num" role="group" aria-labelledby="lc"><button type="button" data-a="less" aria-label="−">−</button><output>1</output><button type="button" data-a="more" aria-label="+">+</button></span></div>' : '')
    + '</div>' + (names.length ? '<label class="sw"><span>' + esc(t('p.direct')) + '</span><input type="checkbox" role="switch" id="dir"' + (S.d ? ' checked' : '') + '><small>' + esc(t('p.directHint')) + '</small></label>' : '')
    + '<div class="acts"><button class="btn main" type="submit"' + (names.length ? '' : ' disabled') + '>' + esc(t('p.go')) + '</button><button type="button" class="btn" data-a="pdf">' + esc(t('p.pdf')) + '</button><button type="button" class="btn" data-a="close">' + esc(t('p.cancel')) + '</button></div></form></div>';
  mark(); paper(); $('.acts .main').focus();
}
const mark = () => document.querySelectorAll('.one').forEach(l => l.classList.toggle('on', l.firstChild.checked));
function states() {
  if (D.mode === 'set') { document.querySelectorAll('[data-k]').forEach(state); return; }
  document.querySelectorAll('.one').forEach((l, i) => { const x = D.printers[i]; if (x) l.lastChild.outerHTML = st(x); });
}
// the paper as it will come out, at its real proportions
function paper() {
  const f = $('.sheet iframe'), px = mm => mm / 25.4 * 96, W = px(D.w), M = px(D.m);
  f.style.width = W + 'px'; f.srcdoc = D.html.replace(/<head[^>]*>/i, x => x + '<base href="https://mivoo.cloud/">').replace(/<\/head>/i, '<style>html{background:#fff}body{padding:' + M + 'px!important;box-sizing:border-box!important;width:' + W + 'px!important;min-height:0!important;height:auto!important;overflow:hidden!important}</style>$&');
  const fit = () => { const b = f.contentDocument && f.contentDocument.body; if (!b) return; const tall = D.h ? Math.max(px(D.h), 0) : b.scrollHeight + 8, box = $('.look').clientWidth - 48, z = Math.min(D.kind === 'page' ? 1 : 1.12, box / W);
    f.style.height = tall + 'px'; f.style.transform = 'scale(' + z + ')'; const s = $('.sheet'); s.style.width = W * z + 'px'; s.style.height = tall * z + 'px'; };
  f.onload = () => { fit(); setTimeout(fit, 300); f.contentDocument.fonts.ready.then(fit); }; addEventListener('resize', fit);
}
document.addEventListener('change', e => {
  if (e.target.name === 'p') { S.p = D.printers[+e.target.value].n; mark(); }
  if (e.target.id === 'dir') S.d = e.target.checked;
  const s = e.target.closest('[data-k]'); if (s) { keep(s); state(s); }
});
document.addEventListener('submit', e => { e.preventDefault(); if (S.p) w.postMessage({ t: 'print', p: S.p, d: S.d, n: S.n }); });
document.addEventListener('click', e => {
  const b = e.target.closest('[data-a]'); if (!b) return; const a = b.dataset.a;
  if (a === 'less' || a === 'more') { S.n = Math.max(1, Math.min(99, S.n + (a === 'more' ? 1 : -1))); $('.num output').textContent = S.n; return; }
  if (a === 'props') { const s = b.closest('[data-k]'); w.postMessage({ t: 'props', p: s ? s.querySelector('select').value : S.p }); return; }
  w.postMessage({ t: a });
});

function set() {
  $('#root').innerHTML = '<div class="set"><h1>' + esc(t('p.set')) + '</h1><p class="mut">' + esc(t('p.setBody')) + '</p><div class="scroll">' + (D.printers.length ? ['receipt', 'label', 'page'].map(k => {
    const c = D.kept[k] || {}, now = D.printers.some(x => x.n === c.printer) ? c.printer : D.guesses[k];
    return '<section data-k="' + k + '"><h2><span id="t' + k + '">' + esc(t('k.' + k)) + '</span><span class="st"></span></h2><div class="sel"><select aria-labelledby="t' + k + '">' + D.printers.map(x => '<option' + (x.n === now ? ' selected' : '') + '>' + esc(x.n) + '</option>').join('') + '</select></div>'
      + '<div class="row"><label><input type="checkbox" role="switch" class="tog"' + (c.printer && !c.direct ? ' checked' : k === 'page' && !c.printer ? ' checked' : '') + '><span>' + esc(t('p.ask')) + '</span></label><button type="button" class="lnk" data-a="props">' + esc(t('p.props')) + '</button></div></section>';
  }).join('') : '<p class="none">' + esc(t('p.none')) + '</p>') + '</div><div class="acts" style="border:0"><button class="btn main" data-a="close">' + esc(t('p.done')) + '</button></div></div>';
  states(); $('.acts .main').focus();
}
function state(s) { const x = D.printers.find(p => p.n === s.querySelector('select').value); s.querySelector('h2').lastChild.outerHTML = x ? st(x) : '<span class="st"></span>'; }
const keep = s => w.postMessage({ t: 'keep', k: s.dataset.k, p: s.querySelector('select').value, d: !s.querySelector('.tog').checked });
w.postMessage({ t: 'hello' });
