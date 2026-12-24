package com.mivoo.app

/**
 * What the app adds to every one of Mivo's own pages and frames before their scripts run. The page talks to the iPhone app through
 * webkit.messageHandlers.mivo (docs/ios-app.md in Mivo-web); the same door is opened here, so one page serves both phones.
 */
object Bridge {
    const val NAME = "MivoNative"

    const val SCRIPT = """
(function(){
  var N=window.MivoNative;if(!N||window.__mvPhone)return;
  Object.defineProperty(window,'__mvPhone',{value:'android'});
  var list=function(r,s){return Array.prototype.slice.call(r.querySelectorAll(s))};
  var seen={};
  function solid(c){if(!c||c==='transparent')return null;if(!(c in seen)){seen[c]=null;try{
    var k=document.createElement('canvas');k.width=k.height=1;var g=k.getContext('2d');g.fillStyle=c;g.fillRect(0,0,1,1);var d=g.getImageData(0,0,1,1).data;if(d[3]>200)seen[c]=[d[0],d[1],d[2]]}catch(e){}}
    return seen[c]}
  function colour(el){for(var c;el;el=el.parentElement)if(c=solid(getComputedStyle(el).backgroundColor))return c;return null}
  // what stands behind the phone's own strips: the bottom bar's colour below, the page's at the sides of a turned phone
  // (a bar is as wide as the page: a button that happens to stand there is not one; its height lets the colour go on beside the camera)
  function edges(){try{var b=colour(document.body),f=b,h=0,c,r;
    for(var el=document.elementFromPoint(innerWidth/2,innerHeight-3);el;el=el.parentElement){r=el.getBoundingClientRect();if(r.width>innerWidth*.96&&(c=solid(getComputedStyle(el).backgroundColor))){f=c;if(r.height<innerHeight/3)h=r.height;break}}
    return {foot:f,bar:Math.round(h*devicePixelRatio),page:colour(document.elementFromPoint(2,innerHeight/2))||b}}catch(e){return {}}}
  var edge='',store=null;
  function post(m){
    if(store&&m&&m.t==='bars'&&!m.own){store();return}
    if(m&&m.t==='bars'){var x=edges();edge=JSON.stringify(x);m=Object.assign({},m,x)}
    N.postMessage(JSON.stringify(m))}
  if(window.top===window)document.addEventListener('DOMContentLoaded',function(){
    var w8=0,look=function(){w8=0;if(!edge||document.querySelector('dialog[open],.axpop.on,#axdrw.on'))return;var x=edges(),s=JSON.stringify(x);if(s===edge)return;edge=s;N.postMessage(JSON.stringify(Object.assign({t:'edge'},x)))},
      soon=function(){if(!w8)w8=setTimeout(look,400)};
    new MutationObserver(soon).observe(document.body,{childList:true,subtree:true});addEventListener('resize',soon)});
  try{var w=window.webkit||{};w.messageHandlers={mivo:{postMessage:post}};window.webkit=w}catch(e){}

  // printing: a web view on Android ignores window.print(). The paper is taken as it stands at that moment, because Mivo tidies a receipt away right after.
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
    var t=document.title,p=paper();try{if(!t&&window.top!==window)t=window.top.document.title}catch(e){}
    try{N.postMessage(JSON.stringify({t:'print',html:snap(p.css),page:p.page,title:t||''}))}catch(e){}
    setTimeout(function(){try{window.dispatchEvent(new Event('afterprint'))}catch(e){}},600)};

  // an empty new window is a paper the page writes itself and prints (a journal entry): it gets a frame nobody sees
  var open0=window.open;
  window.open=function(u,n,f){
    if(u&&u!=='about:blank')return open0.call(window,u,n,f);
    var x=document.createElement('iframe');x.setAttribute('aria-hidden','true');x.tabIndex=-1;x.style.cssText='position:fixed;width:0;height:0;border:0;visibility:hidden';
    document.body.appendChild(x);setTimeout(function(){x.remove()},60000);return x.contentWindow};

  // files the page makes itself (Excel, the recovery code): a web view can't download those, so the app is given the file
  var made=new Map(),url0=URL.createObjectURL,rev0=URL.revokeObjectURL;
  URL.createObjectURL=function(b){var u=url0.call(URL,b);if(b instanceof Blob)made.set(u,b);return u};
  URL.revokeObjectURL=function(u){setTimeout(function(){made.delete(u)},15000);return rev0.call(URL,u)};
  function give(a){
    if(!a||!a.hasAttribute('download'))return false;var h=a.href,n=a.getAttribute('download')||'mivo',b=made.get(h);
    if(b){var r=new FileReader();r.onload=function(){N.postMessage(JSON.stringify({t:'file',name:n,type:b.type||'',data:String(r.result).split(',')[1]||''}))};r.readAsDataURL(b);return true}
    var m=/^data:([^;,]*)(;base64)?,(.*)$/.exec(h);
    if(m){N.postMessage(JSON.stringify({t:'file',name:n,type:m[1],data:m[2]?m[3]:btoa(unescape(m[3]))}));return true}
    return false}
  var click0=HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click=function(){if(!give(this))click0.call(this)};
  window.addEventListener('click',function(e){var a=e.target&&e.target.closest&&e.target.closest('a[download]');if(a&&give(a))e.preventDefault()},true);

  // the store is a plain page of the site that knows nothing of the app: its colours and its readiness are read off it here
  if(window.top===window&&/^\/store(\.html|\/|$)/.test(location.pathname)){
    var was='',due=0;
    var top1=function(el){
      for(var c,m;el;el=el.parentElement){c=getComputedStyle(el);m=/(?:rgba?|color|oklab|oklch)\([^()]*\)/.exec(c.backgroundImage);
        if(c=solid(c.backgroundColor)||m&&solid(m[0]))return c}
      return null};
    var tint=function(){due=0;if(!document.body)return;var c=top1(document.elementFromPoint(innerWidth/2,2)||document.body);if(!c)return;
      var h=document.documentElement,l=h.lang==='ckb'?'ku':h.lang||'ar',s=c.join()+l+h.dataset.theme;if(s===was)return;was=s;
      post({t:'bars',own:1,r:c[0],g:c[1],b:c[2],dark:(c[0]*299+c[1]*587+c[2]*114)/1000<128,lang:l})};
    var soon=function(){if(!due)due=setTimeout(tint,120)};store=soon;
    document.addEventListener('DOMContentLoaded',function(){
      new MutationObserver(soon).observe(document.documentElement,{attributes:true,childList:true,subtree:true,attributeFilter:['data-theme','lang']});
      addEventListener('scroll',soon,{passive:true});tint()});
    window.addEventListener('load',function(){tint();post({t:'ready'})})}

  // the phone's back button: closes what is open, then goes back through the windows, and at the first one leaves the app
  if(window.top!==window)return;
  var been=[],now='',win=function(){try{return (window.MIVO_PHONE||{}).win||''}catch(e){return ''}},look=0;
  document.addEventListener('DOMContentLoaded',function(){
    new MutationObserver(function(){if(look)return;look=setTimeout(function(){look=0;var k=win();if(k&&k!==now){if(now)been.push(now);if(been.length>30)been.shift();now=k}},60)}).observe(document.body,{childList:true,subtree:true})});
  var esc=function(){(document.activeElement||document.body).dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true,cancelable:true}))};
  window.__mvBack=function(){
    var d=list(document,'dialog[open]').pop();
    if(d){if(d.dispatchEvent(new Event('cancel',{cancelable:true}))&&d.open)d.close();return true}
    if(document.querySelector('.axpop.on,#axdrw.on,#axmain form.mv-win,#mvhp:not([hidden])')){esc();if(!document.querySelector('.axpop.on,#axdrw.on'))return true;list(document,'.axpop.on,#axdrw.on').forEach(function(x){x.classList.remove('on')});return true}
    var a=document.getElementById('appx');if(!a||a.hidden||!window.__mvGo)return false;
    var c=list(a,'#axmain button').filter(function(x){return x.offsetParent&&/^(إغلاق|سد|رجوع|Close|Back|داخستن|گەڕانەوە)$/.test(x.textContent.trim())})[0];if(c){c.click();return true}
    var k=win();while(been.length){var p=been.pop();if(p!==k){now=p;window.__mvGo(p);return true}}
    if(k&&k!=='w_dash'){now='w_dash';window.__mvGo('w_dash');return true}
    return false};
})();
"""
}
