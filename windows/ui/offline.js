const side = location.search === '?side', w = window.chrome.webview, $ = id => document.getElementById(id);
w.addEventListener('message', e => { const m = e.data; if (!m || !m.words) return; const t = k => m.words[k], on = m.online ? ['off.server', 'off.serverBody'] : ['off.title', 'off.body'];
  document.documentElement.lang = m.lang === 'ku' ? 'ckb' : m.lang; document.documentElement.dir = m.lang === 'en' ? 'ltr' : 'rtl'; document.documentElement.classList.toggle('dark', m.dark);
  $('h').textContent = t(on[0]); $('b').textContent = t(on[1]); $('r').textContent = t('off.retry'); });
$('r').onclick = () => side ? history.back() : w.postMessage({ t: 'again' });
w.postMessage({ t: 'off' });
