/* Real CDP touch input in the debug Android WebView. Runtime.evaluate is used
 * only to navigate to test fixtures, scroll, inspect state, or enter text.
 * All selection, range menu, rename confirmation and back clicks use touch. */
'use strict';
const assert=require('node:assert/strict');
const {execFileSync}=require('node:child_process');
const {performance}=require('node:perf_hooks');
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
const fixture=['Armazenamento interno','PandoraSelectionTest'];
const photo=n=>'photo-'+String(n).padStart(3,'0')+'.png';
const adb=(...args)=>execFileSync('adb',args,{encoding:'utf8',timeout:15000}).trim();
let ws,serial=0;
const pending=new Map(),exceptions=[];
function send(method,params={}){
  if(!ws||ws.readyState!==WebSocket.OPEN)throw Error('WebView debug socket is closed');
  const id=++serial;
  return new Promise((resolve,reject)=>{
    const timer=setTimeout(()=>{pending.delete(id);reject(Error('CDP timeout: '+method));},15000);
    pending.set(id,{resolve,reject,timer,method});
    ws.send(JSON.stringify({id,method,params}));
  });
}
async function evaluate(expression){
  const response=await send('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});
  if(response.exceptionDetails)throw Error('WebView evaluation: '+(response.exceptionDetails.exception?.description||response.exceptionDetails.text));
  return response.result.value;
}
async function waitFor(label,condition,seconds=35){
  const until=performance.now()+seconds*1000;
  let error;
  while(performance.now()<until){
    try{const value=await condition();if(value)return value;}catch(e){error=e;}
    await delay(150);
  }
  throw Error(label+(error?': '+error.message:''));
}
const activePage="document.querySelector('[data-page=\"'+active+'\"]')";
const item=(attribute,key)=>"Array.from("+activePage+".querySelectorAll("+JSON.stringify('['+attribute+']')+")).find(n=>n.getAttribute("+JSON.stringify(attribute)+")==="+JSON.stringify(key)+")";
const global=selector=>"document.querySelector("+JSON.stringify(selector)+")";
const state=()=>evaluate("({kind:current().kind,path:current().path,mode:selectionMode,selected:Array.from(current().selected),label:document.getElementById('navLabel').innerText})");
const selected=(key)=>evaluate("selectionMode&&current().selected.has("+JSON.stringify(key)+")");
async function elementPoint(expr,scroll=true){
  await waitFor('Element missing: '+expr,()=>evaluate("Boolean("+expr+")"));
  if(scroll){await evaluate("("+expr+").scrollIntoView({block:'center',inline:'nearest'})");await delay(120);}
  const point=await evaluate("(()=>{const e="+expr+";if(!e||e.disabled)return null;const r=e.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2;const hit=document.elementFromPoint(x,y);return (r.width>0&&r.height>0&&(hit===e||e.contains(hit)))?{x,y}:null})()");
  assert.ok(point,'Element is not tappable: '+expr);
  return point;
}
const touch=(type,point)=>send('Input.dispatchTouchEvent',{type,touchPoints:point?[{x:point.x,y:point.y,id:1}]:[]});
async function tap(expr,scroll=false){
  const p=await elementPoint(expr,scroll);await touch('touchStart',p);await delay(65);await touch('touchEnd');await delay(90);
}
async function hold(expr,label,scroll=true){
  const p=await elementPoint(expr,scroll);await touch('touchStart',p);
  await waitFor(label,()=>evaluate("selectionMode&&longStart&&longStart.held"),4);
  return p;
}
async function endHold(){await touch('touchEnd');await delay(130);}
async function assertMarked(attr,key){
  await waitFor('Not selected: '+key,()=>selected(key),5);
  assert.equal(await evaluate("("+item(attr,key)+").getAttribute('aria-pressed')"),'true');
}
async function cancel(){
  await tap(global('#backBtn'));await waitFor('Selection did not cancel',()=>evaluate("!selectionMode"),5);
  assert.deepEqual((await state()).selected,[]);
}
async function moveTo(expr){
  const p=await elementPoint(expr,false);await touch('touchMove',p);await delay(130);
}
async function scrollTop(){
  await evaluate(activePage+".scrollTop=0");await delay(160);
}
async function loadUntil(attr,key){
  await waitFor('File not reached through pagination: '+key,async()=>{
    if(await evaluate("Boolean("+item(attr,key)+")"))return true;
    await evaluate(activePage+".scrollTop="+activePage+".scrollHeight");
    return false;
  },40);
}
async function connect(){
  const target=await waitFor('Pandora WebView CDP target missing',async()=>{
    const list=await (await fetch('http://127.0.0.1:9222/json',{signal:AbortSignal.timeout(3000)})).json();
    return list.find(t=>t.url?.includes('/pandora/index.html')&&t.webSocketDebuggerUrl);
  },60);
  ws=new WebSocket(target.webSocketDebuggerUrl);
  await new Promise((resolve,reject)=>{
    const timer=setTimeout(()=>reject(Error('WebView WebSocket connect timeout')),10000);
    ws.addEventListener('open',()=>{clearTimeout(timer);resolve();},{once:true});
    ws.addEventListener('error',()=>{clearTimeout(timer);reject(Error('WebView WebSocket error'));},{once:true});
  });
  ws.addEventListener('message',event=>{
    const data=JSON.parse(String(event.data));
    if(data.id){const saved=pending.get(data.id);if(!saved)return;pending.delete(data.id);clearTimeout(saved.timer);data.error?saved.reject(Error(saved.method+': '+data.error.message)):saved.resolve(data.result);}
    else if(data.method==='Runtime.exceptionThrown')exceptions.push(data.params.exceptionDetails.exception?.description||data.params.exceptionDetails.text);
  });
  await send('Runtime.enable');
  await waitFor('Pandora scripts not ready',()=>evaluate("typeof selectionTap==='function'&&typeof PandoraAndroid!=='undefined'&&document.readyState==='complete'"),40);
  console.log('WebView target',target.url,'Android',process.env.API);
  exceptions.length=0;
}
async function explorer(){
  await evaluate("makeTab('PandoraSelectionTest',"+JSON.stringify(fixture)+")");
  await waitFor('Real native directory not loaded',()=>evaluate("current().kind==='folder'&&Boolean("+item('data-file','folder-a')+")&&Boolean("+item('data-file',photo(0))+")"));
  assert.ok(await evaluate("selectionKeys(current()).length>=183"),'Native directory lacks fixture contents');
  await waitFor('Visible PNG not decoded',()=>evaluate("(()=>{const n="+item('data-file',photo(0))+";const im=n&&n.querySelector('img');return !!(im&&im.complete&&im.naturalWidth>0)})()"),30);
  assert.equal(await evaluate("(()=>{const n="+item('data-file',photo(100))+";const im=n&&n.querySelector('img');return !!(im&&im.hasAttribute('data-explorer-thumb')&&!im.hasAttribute('src'))})()"),true,'Offscreen PNG thumbnail requested eagerly');
  await evaluate("window.__probe={node:"+item('data-file',photo(0))+",image:("+item('data-file',photo(0))+").querySelector('img')}");
  await hold(item('data-file','folder-a'),'Folder long touch did not enter selection');
  await assertMarked('data-file','folder-a');await endHold();
  assert.equal((await state()).kind,'folder','Held folder opened unexpectedly');
  assert.deepEqual((await state()).path,fixture);
  assert.equal(await evaluate("window.__probe.node==="+item('data-file',photo(0))+"&&window.__probe.image===("+item('data-file',photo(0))+").querySelector('img')"),true,'Folder selection rebuilt PNG thumbnail');
  const samples=[];
  for(let i=0;i<6;i++){
    const before=performance.now(),want=i%2===0;
    await tap(item('data-file',photo(0)));
    await waitFor('Tap selection did not toggle',async()=>Boolean(await selected(photo(0)))===want,4);
    samples.push(performance.now()-before);
  }
  console.log('Explorer input + CDP + assertion latency (ms, emulator only):',samples.map(Math.round).join(', '));
  await cancel();
  await hold(item('data-file',photo(0)),'Photo hold did not activate');
  await assertMarked('data-file',photo(0));
  await moveTo(item('data-file',photo(1)));await moveTo(item('data-file',photo(2)));
  await assertMarked('data-file',photo(1));await assertMarked('data-file',photo(2));
  await moveTo(item('data-file',photo(1)));await assertMarked('data-file',photo(1));
  await endHold();
  await hold(item('data-file',photo(0)),'Selected item hold failed',false);
  await moveTo(item('data-file',photo(1)));await endHold();
  await waitFor('Deselection drag did not remove items',()=>evaluate("!current().selected.has('"+photo(0)+"')&&!current().selected.has('"+photo(1)+"')"),5);
  await cancel();
  await scrollTop();
  const p=await elementPoint(item('data-file',photo(0)),false);
  await touch('touchStart',p);await delay(60);await touch('touchMove',{x:p.x,y:Math.max(10,p.y-90)});await delay(500);await endHold();
  assert.equal(await evaluate('selectionMode'),false,'Scroll activated selection before hold');
  // Actual menu path available before first item. The inclusive range crosses the render batch.
  await tap(global('#moreBtn'));await tap(global('[data-menu="selectoptions"]'));await tap(global('[data-menu="selectrange"]'));
  await waitFor('Range mode not entered',()=>evaluate("rangeActive(current())"),5);
  await tap(item('data-file',photo(10)),true);
  await loadUntil('data-file',photo(150));await tap(item('data-file',photo(150)),true);
  const want=Array.from({length:141},(_,i)=>photo(i+10));
  assert.deepEqual((await state()).selected.slice().sort(),want,'Inclusive range across pagination mismatch');
  await tap(global('#moreBtn'));await tap(global('[data-menu="selectrange"]'));
  assert.equal(await evaluate("rangeActive(current())"),false);
  assert.equal((await state()).selected.length,141,'Disabling range cleared selected files');
  await cancel();
  await scrollTop();
  // Rename only a disposable fixture. The bytes must remain identical.
  const beforeHash=adb('shell','sha256sum','/sdcard/PandoraSelectionTest/'+photo(0)).split(/\s+/)[0];
  await hold(item('data-file',photo(0)),'Rename target hold failed');await endHold();
  const openStart=performance.now();
  await tap(global('#selectionBottom [data-operation="rename"]'));
  await waitFor('Rename dialog did not open',()=>evaluate("Boolean(document.getElementById('renameSingle'))"),5);
  console.log('Rename dialog (ms, emulator only):',Math.round(performance.now()-openStart));
  await evaluate("document.getElementById('renameSingle').value='renamed-smoke.png';document.getElementById('renameSingle').dispatchEvent(new Event('input',{bubbles:true}));document.activeElement.blur()");
  const renameStart=performance.now();
  await tap(global('[data-confirm-rename]'),true);
  await waitFor('Native rename did not complete',()=>evaluate("!selectionMode&&selectionKeys(current()).includes('renamed-smoke.png')&&!selectionKeys(current()).includes('"+photo(0)+"')"),30);
  assert.equal(adb('shell','sha256sum','/sdcard/PandoraSelectionTest/renamed-smoke.png').split(/\s+/)[0],beforeHash);
  console.log('Native rename + list refresh (ms, emulator only):',Math.round(performance.now()-renameStart));
  console.log('Explorer: hold, drag mark/unmark, scroll cancellation, stable preview, deferred thumbnail, 141-item range and actual rename OK');
}
async function archive(){
  await loadUntil('data-file','selection-archive.zip');await tap(item('data-file','selection-archive.zip'),true);
  await waitFor('Archive did not open',()=>evaluate("current().kind==='archive'&&Boolean("+item('data-zip-file','archive-folder')+")"));
  await hold(item('data-zip-file','archive-folder'),'Archive folder hold failed');await assertMarked('data-zip-file','archive-folder');await endHold();
  assert.equal((await state()).kind,'archive');
  await cancel();
  await hold(item('data-zip-file','entry-00.txt'),'Archive entry hold failed');await moveTo(item('data-zip-file','entry-01.txt'));await endHold();
  await assertMarked('data-zip-file','entry-00.txt');await assertMarked('data-zip-file','entry-01.txt');
  assert.equal(await evaluate("!document.getElementById('zipSelectionBottom').classList.contains('hidden')"),true);
  await cancel();console.log('Archive: folder hold and entry drag OK');
}
async function gallery(){
  await evaluate("shortcut('Galeria');galleryNavigate("+JSON.stringify(fixture)+")");
  const key=n=>JSON.stringify([...fixture,photo(n)]);
  await waitFor('Native gallery media not listed',()=>evaluate("current().kind==='gallery'&&Boolean("+item('data-gallery-media',key(1))+")"),75);
  await hold(item('data-gallery-media',key(1)),'Gallery long touch failed');
  await assertMarked('data-gallery-media',key(1));
  await moveTo(item('data-gallery-media',key(2)));await endHold();
  await assertMarked('data-gallery-media',key(2));await cancel();
  console.log('Gallery: long press and drag real image paths OK');
}
async function library(){
  await evaluate("shortcut('Biblioteca');current().moduleMode='TXT';render()");
  const a=JSON.stringify([...fixture,'folder-a','selection-note.txt']),b=JSON.stringify([...fixture,'folder-b','selection-note.txt']);
  await waitFor('Library fixture rows not indexed',()=>evaluate("current().kind==='module'&&Boolean("+item('data-module-key',a)+")&&Boolean("+item('data-module-key',b)+")"),90);
  await hold(item('data-module-key',a),'Library file hold failed');await assertMarked('data-module-key',a);await endHold();
  await tap(item('data-module-key',b),true);await assertMarked('data-module-key',b);
  assert.equal((await state()).selected.length,2,'Same basename collided across directories');
  assert.equal(await evaluate("!document.getElementById('moduleSelectionBottom').classList.contains('hidden')"),true);
  await cancel();console.log('Library: full-path selection of two files sharing a basename OK');
}
(async()=>{
  try{await connect();await explorer();await archive();await gallery();await library();
    assert.deepEqual(exceptions,[],'Unhandled WebView exceptions');console.log('PASS: real Android WebView touch selection and file fixtures');
  }catch(e){
    console.error(e.stack||e);
    try{console.error('Current UI state:',JSON.stringify(await state()));console.error('WebView exceptions:',JSON.stringify(exceptions));console.error('UI:',await evaluate("document.body.innerText.slice(0,4000)"));}catch(_){}
    process.exitCode=1;
  }finally{if(ws)ws.close();}
})();
