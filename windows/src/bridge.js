/* What the Windows app adds to every one of Mivo's own pages and frames before their scripts run. The page talks to its app through
   webkit.messageHandlers.mivo (docs/ios-app.md in Mivo-web); the same door is opened here, so one page serves every app. */
(function(){
  if(!/^https:\/\/(www\.)?mivoo\.cloud$/.test(location.origin)&&location.protocol!=='about:'||/^\/api\/__app\//.test(location.pathname))return;
  var N;try{N=window.top.chrome&&window.top.chrome.webview}catch(e){}N=N||window.chrome&&window.chrome.webview;if(!N||window.__mvPc)return;
  Object.defineProperty(window,'__mvPc',{value:1});
  var list=function(r,s){return Array.prototype.slice.call(r.querySelectorAll(s))},post=function(m){N.postMessage(m)},top1=window.top===window;
  try{var w=window.webkit||{};w.messageHandlers={mivo:{postMessage:post}};window.webkit=w}catch(e){}

  // printing: the app prints by itself, straight to the shop's printer. The paper is taken as it stands at that moment, because Mivo tidies a receipt away right after.
  function paper(){
    var css='',page='';
    function walk(rules,on){for(var i=0;i<rules.length;i++){var r=rules[i];
      if(r.type===6){page=r.cssText}
      else if(r.type===4){var p=/print/.test(r.media.mediaText)&&!/not\s+print/.test(r.media.mediaText);if(p||on)walk(r.cssRules,p||on)}
      else if(on)css+=r.cssText+'\n'}}
    Array.prototype.forEach.call(document.styleSheets,function(s){try{if(!s.disabled)walk(s.cssRules,s.media&&/print/.test(s.media.mediaText))}catch(e){}});
    return {css:css,page:page}}
  function snap(css){
    var root=document.documentElement,c=root.cloneNode(true),a=list(root,'canvas'),b=list(c,'canvas');
    a.forEach(function(x,i){try{var m=document.createElement('img'),r=x.getBoundingClientRect();m.src=x.toDataURL('image/png');m.className=x.className;m.setAttribute('style',(x.getAttribute('style')||'')+';width:'+r.width+'px;height:'+r.height+'px');b[i].replaceWith(m)}catch(e){}});
    a=list(root,'img');b=list(c,'img');
    a.forEach(function(x,i){if(!b[i]||!/^blob:/.test(x.src))return;try{var k=document.createElement('canvas');k.width=x.naturalWidth;k.height=x.naturalHeight;k.getContext('2d').drawImage(x,0,0);b[i].src=k.toDataURL('image/png')}catch(e){}});
    a=list(root,'input,textarea,select');b=list(c,'input,textarea,select');
    a.forEach(function(x,i){var y=b[i];if(!y)return;if(x.tagName==='TEXTAREA')y.textContent=x.value;else if(x.tagName==='SELECT'){Array.prototype.forEach.call(y.options,function(o,j){o.toggleAttribute('selected',j===x.selectedIndex)})}else if(x.type==='checkbox'||x.type==='radio')y.toggleAttribute('checked',x.checked);else if(x.type!=='password')y.setAttribute('value',x.value)});
    list(c,'script,iframe,noscript,link[rel=manifest],meta[http-equiv]').forEach(function(x){x.remove()});
    var h=c.querySelector('head');if(h){var s=document.createElement('style');s.textContent=css;h.appendChild(s);
      var p=document.createElement('meta');p.setAttribute('http-equiv','Content-Security-Policy');p.content="script-src 'none';object-src 'none'";h.insertBefore(p,h.firstChild)}
    return '<!doctype html>'+c.outerHTML}
  window.print=function(){
    var t=document.title,p=paper();try{if(!t&&!top1)t=window.top.document.title}catch(e){}
    try{post({t:'print',html:snap(p.css),page:p.page,title:t||''})}catch(e){}
    setTimeout(function(){try{window.dispatchEvent(new Event('afterprint'))}catch(e){}},600)};

  // an empty new window is a paper the page writes itself and prints (a journal entry): it gets a frame nobody sees
  var open0=window.open;
  window.open=function(u,n,f){
    if(u&&u!=='about:blank')return open0.call(window,u,n,f);
    var x=document.createElement('iframe');x.setAttribute('aria-hidden','true');x.tabIndex=-1;x.style.cssText='position:fixed;width:0;height:0;border:0;visibility:hidden';
    document.body.appendChild(x);setTimeout(function(){x.remove()},60000);return x.contentWindow};
  if(!top1)return;

  // a shop's computer has a scanner at the counter, which types; the phone's camera button is not for it
  document.addEventListener('DOMContentLoaded',function(){
    var s=document.createElement('style');s.textContent='.ia-scan{display:none!important}#axside{overflow-x:hidden!important}';document.head.appendChild(s);
    // «طابعات هاي الحاسبة» in the account menu, above signing out
    new MutationObserver(function(){var m=document.getElementById('axup'),o=m&&m.querySelector('[data-out]');if(!o||m.querySelector('[data-mvpr]')||!S.menu)return;
      var b=document.createElement('button');b.type='button';b.className='axi';b.setAttribute('data-mvpr','');
      b.innerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 9V4h10v5M7 17H5a2 2 0 0 1-2-2v-4a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2h-2M7 14h10v6H7z"/></svg><span></span>';b.lastChild.textContent=S.menu;
      o.parentNode.insertBefore(b,o)}).observe(document.documentElement,{childList:true,subtree:true});
    post({t:'drawer'})});
  document.addEventListener('click',function(e){var b=e.target.closest&&e.target.closest('[data-mvpr]');if(!b)return;post({t:'printers'});var m=document.getElementById('axup');if(m)m.classList.remove('on')},true);

  var S={menu:''},box=null,gone=0;
  N.addEventListener('message',function(e){var m=e.data;if(!m)return;
    if(m.t==='drawer'){S.menu=m.menu;
      // the drawer window needs no program to download here: the receipt printer is already known, and the shop only ticks the choice
      try{if(m.p&&!localStorage.getItem('mv-drawer'))localStorage.setItem('mv-drawer',JSON.stringify({p:m.p,ps:m.ps}))}catch(x){}return}
    if(m.t==='say')say(m)});
  // one quiet line at the foot of the window, out of the cashier's way
  function say(m){
    if(!box){var h=document.createElement('div');h.style.cssText='position:fixed;inset:auto 0 0 0;z-index:2147483646;display:flex;justify-content:center;pointer-events:none';
      box=h.attachShadow({mode:'closed'});box.innerHTML='<style>div{all:initial;display:flex;align-items:center;gap:14px;max-width:min(92vw,560px);margin:0 0 22px;padding:11px 18px;border-radius:14px;background:#1E1E1C;color:#F6F4EF;font:400 14px/1.5 "Readex Pro","IBM Plex Sans Arabic","Segoe UI",Tahoma,sans-serif;box-shadow:0 1px 2px rgba(0,0,0,.2),0 14px 34px rgba(0,0,0,.24);border:1px solid rgba(255,255,255,.12);opacity:0;transform:translateY(8px);transition:opacity .18s,transform .18s}div.on{opacity:1;transform:none;pointer-events:auto}button{all:unset;cursor:pointer;color:#9DB9FF;font:inherit;padding:2px 4px;border-radius:6px;white-space:nowrap}button:focus-visible{outline:2px solid #9DB9FF}@media(prefers-reduced-motion:reduce){div{transition:none}}</style><div role="status" aria-live="polite"><span></span><button type="button"></button></div>';
      document.documentElement.appendChild(h)}
    var d=box.querySelector('div'),b=box.querySelector('button');d.dir=m.rtl?'rtl':'ltr';box.querySelector('span').textContent=m.text;b.textContent=m.button||'';b.hidden=!m.button;b.style.display=m.button?'':'none';
    b.onclick=function(){d.className='';post({t:m.does})};d.className='on';clearTimeout(gone);gone=setTimeout(function(){d.className=''},m.text.length>40?9000:4000)}
})();
