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
  try{sessionStorage.setItem('mv-intro','1')}catch(e){} // the site's own opening (the letters that turn into the logo) is not played after the app's, as on phones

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
    if(m.t==='land')land(m);else if(m.t==='go'&&go)go();else if(m.t==='here')here();
    if(m.t==='say')say(m)});
  // The opening's logo: the app draws it on its own cover, and here the page takes it over from the very same place and size, so the two
  // can be exchanged without anyone seeing it. It is there from the page's very first moment, behind the app's cover: a busy page draws late,
  // and then no picture of the page without it can slip through. Then it moves to the page's own logo (public/side.js), or fades with its ground.
  var go=null,put=null,first=function(){if(window.__mvOpen&&!go)build(window.__mvOpen)};
  if(document.documentElement)setTimeout(first,0);else new MutationObserver(function(r,o){if(document.documentElement){o.disconnect();first()}}).observe(document,{childList:true});
  function mark(n){performance.mark('mvo-'+n)}
  function here(){try{window.__mvMarkHere&&window.__mvMarkHere()}catch(e){}}
  function land(m){
    if(go&&!put)return;if(go)put(m);else build(m);mark('land');
    var told=false,tell=function(){if(told)return;told=true;mark('covered');post({t:'covered'});setTimeout(function(){go()},600)};
    requestAnimationFrame(function(){requestAnimationFrame(tell)});setTimeout(tell,700)}
  function build(m){
    var d=window.devicePixelRatio||1,o=document.createElement('div'),F='M33.626,75.77L33.619,75.778Q18,94 18,70L18,41Q18,22 29.124,37.403L64.731,86.704Q70,94 75.269,86.704L110.876,37.403Q122,22 122,41L122,70Q122,94 106.381,75.778L106.374,75.77',O='M33.626,75.77L76.984,25.185Q90,10 100.858,26.796L109.2,39.7';
    var p=function(q,c,w,e){return '<path d="'+q+'" fill="none" stroke="'+c+'" stroke-width="'+w+'" stroke-linejoin="round"'+(e||'')+'/>'},cut=function(i,q){return '<mask id="'+i+'" maskUnits="userSpaceOnUse" x="-10" y="-10" width="160" height="130"><rect x="-10" y="-10" width="160" height="130" fill="#fff"/>'+q+'</mask>'};
    o.setAttribute('aria-hidden','true');o.style.cssText='position:fixed;inset:0;z-index:2147483647;pointer-events:none;overflow:hidden;contain:strict';
    o.innerHTML='<div></div><svg xmlns="http://www.w3.org/2000/svg" viewBox="11.8 11.7 116.4 88.6" preserveAspectRatio="none"><defs>'+cut('mvo1',p(F,'#000',15.9))+cut('mvo2',p(O,'#000',15.9))+'</defs><g mask="url(#mvo1)"><g mask="url(#mvo2)">'+p(O,m.k,12.5,' transform="matrix(-1 0 0 1 140 0)"')+'</g>'+p(O,m.k,12.5)+'</g>'+p(F,m.b,12.5)+'</svg>';
    var g=o.firstChild,s=o.lastChild,x,y,w,h,off=function(){here();setTimeout(function(){o.remove()},100)};
    g.style.cssText='position:absolute;inset:0;background:'+m.g;s.style.cssText='position:absolute;display:block;overflow:visible;transform-origin:0 0;will-change:transform';
    put=function(n){m=n;d=window.devicePixelRatio||1;x=m.x/d;y=m.y/d;w=m.w/d;h=m.h/d;s.style.left=x+'px';s.style.top=y+'px';s.style.width=w+'px';s.style.height=h+'px'};put(m);
    document.documentElement.appendChild(o);mark('there');
    var done=false;go=function(){
      if(done)return;done=true;put=null;mark('go');
      var to=null;try{to=m.logo&&window.__mvMarkAt&&window.__mvMarkAt()}catch(e){}if(!to&&m.logo)to=[m.logo.x,m.logo.y,m.logo.w,m.logo.h];
      if(!to||!(to[2]>20&&to[3]>15)||to[0]<0||to[1]<0||to[0]+to[2]>innerWidth||to[1]+to[3]>innerHeight){here();o.animate([{opacity:1},{opacity:0}],{duration:240,easing:'ease-out',fill:'forwards'}).onfinish=function(){o.remove()};return}
      var rgb=function(c){return c&&c.length===3?'rgb('+c.join(',')+')':null},all=s.querySelectorAll('g path'),i;
      g.animate([{opacity:1},{opacity:0}],{duration:280,delay:100,easing:'ease-out',fill:'both'});
      for(i=0;i<all.length;i++)tint(all[i],m.k,rgb(m.logo.c));tint(s.lastChild,m.b,rgb(m.logo.p));
      s.animate([{transform:'none'},{transform:'translate('+(to[0]-x)+'px,'+(to[1]-y)+'px) scale('+to[2]/w+','+to[3]/h+')'}],{duration:420,easing:'cubic-bezier(.45,0,.2,1)',fill:'forwards'}).onfinish=off};
    function tint(q,a,b){if(b)q.animate([{stroke:a},{stroke:b}],{duration:420,fill:'forwards'})}}
  // one quiet line at the foot of the window, out of the cashier's way
  function say(m){
    if(!box){var h=document.createElement('div');h.style.cssText='position:fixed;inset:auto 0 0 0;z-index:2147483646;display:flex;justify-content:center;pointer-events:none';
      box=h.attachShadow({mode:'closed'});box.innerHTML='<style>div{all:initial;display:flex;align-items:center;gap:14px;max-width:min(92vw,560px);margin:0 0 22px;padding:11px 18px;border-radius:14px;background:#1E1E1C;color:#F6F4EF;font:400 14px/1.5 "Readex Pro","IBM Plex Sans Arabic","Segoe UI",Tahoma,sans-serif;box-shadow:0 1px 2px rgba(0,0,0,.2),0 14px 34px rgba(0,0,0,.24);border:1px solid rgba(255,255,255,.12);opacity:0;transform:translateY(8px);transition:opacity .18s,transform .18s}div.on{opacity:1;transform:none;pointer-events:auto}button{all:unset;cursor:pointer;color:#9DB9FF;font:inherit;padding:2px 4px;border-radius:6px;white-space:nowrap}button:focus-visible{outline:2px solid #9DB9FF}@media(prefers-reduced-motion:reduce){div{transition:none}}</style><div role="status" aria-live="polite"><span></span><button type="button"></button></div>';
      document.documentElement.appendChild(h)}
    var d=box.querySelector('div'),b=box.querySelector('button');d.dir=m.rtl?'rtl':'ltr';box.querySelector('span').textContent=m.text;b.textContent=m.button||'';b.hidden=!m.button;b.style.display=m.button?'':'none';
    b.onclick=function(){d.className='';post({t:m.does})};d.className='on';clearTimeout(gone);gone=setTimeout(function(){d.className=''},m.text.length>40?9000:4000)}
})();
