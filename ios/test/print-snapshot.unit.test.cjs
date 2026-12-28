// Dependency-free unit tests for the embedded snapshot algorithm with a minimal DOM fixture.
// Native WebKit/AirPrint still needs the simulator suite.
const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'), path=require('node:path'), vm=require('node:vm');
const src=fs.readFileSync(process.env.SNAPSHOT_SWIFT||path.join(__dirname,'../Mivo/WebViewController.swift'),'utf8');
const js=src.match(/private static let printScript = """\s*([\s\S]*?)\s*"""/)[1];
class Element {
  constructor(tag, attrs={}, state={}) {
    this.tagName=tag.toUpperCase();this.attrs={...attrs};this.children=[];this.parent=null;
    Object.assign(this,state);
  }
  append(...items){for(let e of items){e.parent=this;this.children.push(e)}return this;}
  get type(){return this.attrs.type||''}
  get src(){return this.attrs.src||''} set src(v){this.attrs.src=v}
  get className(){return this.attrs.class||''} set className(v){this.attrs.class=v}
  get options(){return this.children}
  get selectedIndex(){return this.children.findIndex(x=>x.selected)}
  get value(){return this._value??this.attrs.value??''} set value(v){this._value=v}
  getAttribute(k){return this.attrs[k]??null}
  setAttribute(k,v){this.attrs[k]=String(v)}
  removeAttribute(k){delete this.attrs[k]}
  toggleAttribute(k,on){if(on)this.attrs[k]='';else delete this.attrs[k]}
  cloneNode(deep){const c=new Element(this.tagName,this.attrs,{_value:this._value,checked:this.checked,selected:this.selected,textContent:this.textContent});if(deep)c.append(...this.children.map(x=>x.cloneNode(true)));return c}
  querySelectorAll(selector){
    const names=selector.split(',').map(s=>s.toUpperCase());
    return this.children.flatMap(x=>[...(names.includes(x.tagName)||names.includes('LINK[REL=MANIFEST]')&&x.tagName==='LINK'&&x.attrs.rel==='manifest'?[x]:[]),...x.querySelectorAll(selector)]);
  }
  replaceWith(node){const i=this.parent.children.indexOf(this);this.parent.children[i]=node;node.parent=this.parent;this.parent=null;}
  remove(){if(this.parent){this.parent.children.splice(this.parent.children.indexOf(this),1);this.parent=null}}
  getBoundingClientRect(){return {width:20,height:30}}
  getContext(){return {drawImage:(source)=>{this.bitmap=source.bitmap}}}
  toDataURL(){return 'data:image/png;base64,'+this.bitmap}
  get outerHTML(){return '<'+this.tagName.toLowerCase()+Object.entries(this.attrs).map(([k,v])=>' '+k+'="'+v+'"').join('')+'>'+(this.textContent||'')+this.children.map(x=>x.outerHTML).join('')+'</'+this.tagName.toLowerCase()+'>'}
}
function capture(...nodes){
  const root=new Element('html').append(...nodes), messages=[];
  let clone;
  const original=root.cloneNode.bind(root); root.cloneNode=(deep)=>clone=original(deep);
  const document={documentElement:root,title:'Receipt',createElement:tag=>new Element(tag)};
  const window={webkit:{messageHandlers:{mivo:{postMessage:m=>messages.push(m)}}},dispatchEvent(){}};
  window.top=window;
  vm.runInNewContext(js,{document,window,setTimeout(){},Event:class{}});
  window.print();
  assert.equal(messages.length,1);
  return {clone, html:messages[0].html, title:messages[0].title};
}
test('canvas cannot shift blob image correspondence',()=>{
  const cv=new Element('canvas',{class:'code'},{bitmap:'CANVAS'});
  const photo=new Element('img',{src:'blob:logo',id:'logo'},{bitmap:'PHOTO',naturalWidth:3,naturalHeight:3});
  const out=capture(cv,photo);
  const [barcode,logo]=out.clone.querySelectorAll('img');
  assert.equal(barcode.src,'data:image/png;base64,CANVAS');
  assert.equal(logo.src,'data:image/png;base64,PHOTO');
});
test('prefilled password and hidden input attributes are absent from the serialized snapshot',()=>{
  const out=capture(new Element('input',{type:'password',value:'FAKE_PASSWORD'},{_value:'FAKE_TYPED'}),new Element('input',{type:'hidden',value:'FAKE_TOKEN'}),new Element('input',{value:'old'},{_value:'new'}));
  for(const value of ['FAKE_PASSWORD','FAKE_TYPED','FAKE_TOKEN']) assert.ok(!out.html.includes(value));
  assert.equal(out.clone.querySelectorAll('input')[2].getAttribute('value'),'new');
});
test('multi-select preserves every selected item and ordinary form controls and strips scripts',()=>{
  const select=new Element('select',{multiple:''}).append(new Element('option',{value:'a'},{selected:true}),new Element('option',{value:'b'},{selected:false}),new Element('option',{value:'c'},{selected:true}));
  const out=capture(select,new Element('textarea',{}, {_value:'new note'}),new Element('input',{type:'checkbox',checked:''},{checked:false}),new Element('input',{type:'radio'},{checked:true}),new Element('script'),new Element('iframe'),new Element('link',{rel:'manifest'}));
  assert.deepEqual(out.clone.querySelectorAll('option').filter(x=>x.getAttribute('selected')!==null).map(x=>x.getAttribute('value')),['a','c']);
  assert.equal(out.clone.querySelectorAll('textarea')[0].textContent,'new note');
  assert.equal(out.clone.querySelectorAll('input')[0].getAttribute('checked'),null);
  assert.equal(out.clone.querySelectorAll('input')[1].getAttribute('checked'),'');
  assert.equal(out.clone.querySelectorAll('script,iframe,link[rel=manifest]').length,0);
  assert.equal(out.title,'Receipt');
});
