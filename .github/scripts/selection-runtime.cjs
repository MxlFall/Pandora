/* Android input commands inject actual MotionEvents into the WebView. CDP only
 * navigates to fixtures, inspects state, scrolls to test targets and enters text. */
'use strict';
const assert=require('node:assert/strict');
const {execFileSync}=require('node:child_process');
const {performance}=require('node:perf_hooks');
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
const fixture=['Armazenamento interno','PandoraSelectionTest'];
const photo=n=>'photo-'+String(n).padStart(3,'0')+'.png';
const adb=(...args)=>execFileSync('adb',args,{encoding:'utf8',timeout:15000}).trim();
let ws,serial=0,nativeFrame;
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
  return waitFor('Element is not tappable: '+expr,()=>evaluate("(()=>{const e="+expr+";if(!e||e.disabled)return null;const r=e.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2;const hit=document.elementFromPoint(x,y);return (r.width>0&&r.height>0&&(hit===e||e.contains(hit)))?{x,y}:null})()"),5);
}
async function nativeBounds(){
  const metrics=await evaluate("({dpr:window.devicePixelRatio,width:window.innerWidth,height:window.innerHeight})");
  const xml=await waitFor('Cannot locate WebView accessibility bounds',async()=>{
    adb('shell','uiautomator','dump','/sdcard/pandora-selection-window.xml');
    return adb('exec-out','cat','/sdcard/pandora-selection-window.xml');
  },40);
  const bounds=Array.from(xml.matchAll(/<node\b[^>]*class="android\.webkit\.WebView"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/g),m=>m.slice(1).map(Number))
    .sort((a,b)=>(b[2]-b[0])*(b[3]-b[1])-(a[2]-a[0])*(a[3]-a[1]))[0];
  assert.ok(bounds,'WebView not in UIAutomator XML: '+xml.slice(0,1200));
  assert.ok(Math.abs(bounds[2]-bounds[0]-metrics.width*metrics.dpr)<12,'WebView width and CSS viewport mismatch');
  nativeFrame={x:bounds[0],y:bounds[1],dpr:metrics.dpr};console.log('Native WebView bounds',bounds,'CSS',metrics);
}
function pixel(p){return [String(Math.round(nativeFrame.x+p.x*nativeFrame.dpr)),String(Math.round(nativeFrame.y+p.y*nativeFrame.dpr))];}
async function tap(expr,scroll=false){
  const p=await elementPoint(expr,scroll);adb('shell','input','touchscreen','tap',...pixel(p));await delay(100);
}
async function hold(expr,label,scroll=true){
  const p=await elementPoint(expr,scroll),xy=pixel(p);adb('shell','input','touchscreen','swipe',...xy,...xy,'750');
  await waitFor(label,()=>evaluate("selectionMode"),5);
  await delay(100);
}
async function nativeDrag(from,to,scroll=true){
  const a=await elementPoint(from,scroll),b=await elementPoint(to,false);
  const [x1,y1]=pixel(a),[x2,y2]=pixel(b);
  const output=execFileSync('adb',['shell','am','instrument','-w','-r','-e','x1',x1,'-e','y1',y1,'-e','x2',x2,'-e','y2',y2,'com.mxlfall.pandora.selectionfixture/.DragInstrumentation'],{encoding:'utf8',timeout:30000}).trim();
  assert.match(output,/INSTRUMENTATION_RESULT: drag=ok/,'Native drag injection failed: '+output);
  assert.match(output,/INSTRUMENTATION_CODE: -1(?:\s|$)/,'Native instrumentation did not succeed: '+output);
  await delay(180);
}
async function assertMarked(attr,key){
  await waitFor('Not selected: '+key,()=>selected(key),5);
  assert.equal(await evaluate("("+item(attr,key)+").getAttribute('aria-pressed')"),'true');
}
async function cancel(){
  await tap(global('#backBtn'));await waitFor('Selection did not cancel',()=>evaluate("!selectionMode"),5);
  assert.deepEqual((await state()).selected,[]);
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
  await evaluate("window.__touchTrace=[];['touchstart','touchmove','touchend','touchcancel','pointerdown','pointermove','pointerup','pointercancel','contextmenu','click'].forEach(type=>document.addEventListener(type,e=>{const point=e.changedTouches?e.changedTouches[0]:e;if(type.endsWith('move')&&window.__touchTrace.length&&window.__touchTrace[window.__touchTrace.length-1].type===type)return;window.__touchTrace.push({type,x:Math.round(point.clientX),y:Math.round(point.clientY),connected:e.target.isConnected,ms:Math.round(performance.now()),tag:e.target.tagName,closest:!!(e.target.closest&&e.target.closest('[data-file],[data-gallery-media],[data-gallery-album],[data-zip-file],[data-module-key],[data-favorite-key]')),pointer:e.pointerType||'',touches:e.touches?e.touches.length:null,mode:selectionMode});if(window.__touchTrace.length>100)window.__touchTrace.shift()},true));true");
  await nativeBounds();
}
async function explorer(){
  await evaluate("makeTab('PandoraSelectionTest',"+JSON.stringify(fixture)+")");
  await waitFor('Real native directory not loaded',()=>evaluate("current().kind==='folder'&&Boolean("+item('data-file','folder-a')+")&&Boolean("+item('data-file',photo(0))+")"));
  assert.ok(await evaluate("selectionKeys(current()).length>=183"),'Native directory lacks fixture contents');
  await waitFor('Visible PNG not decoded',()=>evaluate("(()=>{const n="+item('data-file',photo(0))+";const im=n&&n.querySelector('img');return !!(im&&im.complete&&im.naturalWidth>0)})()"),30);
  assert.equal(await evaluate("(()=>{const n="+item('data-file',photo(100))+";const im=n&&n.querySelector('img');return !!(im&&im.hasAttribute('data-explorer-thumb')&&!im.hasAttribute('src'))})()"),true,'Offscreen PNG thumbnail requested eagerly');
  await evaluate("window.__probe={node:"+item('data-file',photo(0))+",image:("+item('data-file',photo(0))+").querySelector('img')}");
  await hold(item('data-file','folder-a'),'Folder long touch did not enter selection');
  await assertMarked('data-file','folder-a');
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
  console.log('Explorer native input + assertion latency (ms, emulator only):',samples.map(Math.round).join(', '));
  await cancel();
  await scrollTop();
  // One full row: start at photo-002 and sweep through photo-005.
  await nativeDrag(item('data-file',photo(2)),item('data-file',photo(5)));
  for(let n=2;n<=5;n++)await assertMarked('data-file',photo(n));
  await nativeDrag(item('data-file',photo(2)),item('data-file',photo(4)),false);
  await waitFor('Deselection drag did not remove items',()=>evaluate("!current().selected.has('"+photo(2)+"')&&!current().selected.has('"+photo(3)+"')&&!current().selected.has('"+photo(4)+"')"),5);
  assert.equal(await selected(photo(5)),true,'Deselection drag removed an untouched item');
  await cancel();await scrollTop();
  const p=await elementPoint(item('data-file',photo(8)),false),a=pixel(p),b=pixel({x:p.x,y:Math.max(20,p.y-180)});
  adb('shell','input','touchscreen','swipe',...a,...b,'260');await delay(650);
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
  await hold(item('data-file',photo(0)),'Rename target hold failed');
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
  await hold(item('data-zip-file','archive-folder'),'Archive folder hold failed');await assertMarked('data-zip-file','archive-folder');
  assert.equal((await state()).kind,'archive');
  await cancel();
  await nativeDrag(item('data-zip-file','entry-00.txt'),item('data-zip-file','entry-01.txt'));
  await assertMarked('data-zip-file','entry-00.txt');await assertMarked('data-zip-file','entry-01.txt');
  assert.equal(await evaluate("!document.getElementById('zipSelectionBottom').classList.contains('hidden')"),true);
  await cancel();console.log('Archive: folder hold and entry drag OK');
}
async function gallery(){
  await evaluate("shortcut('Galeria');galleryNavigate("+JSON.stringify(fixture)+")");
  const key=n=>JSON.stringify([...fixture,photo(n)]);
  await waitFor('Native gallery media not listed',()=>evaluate("current().kind==='gallery'&&Boolean("+item('data-gallery-media',key(1))+")"),75);
  await nativeDrag(item('data-gallery-media',key(1)),item('data-gallery-media',key(2)));
  await assertMarked('data-gallery-media',key(1));
  await assertMarked('data-gallery-media',key(2));await cancel();
  console.log('Gallery: long press and drag real image paths OK');
}
async function library(){
  await evaluate("shortcut('Biblioteca');current().moduleMode='TXT';render()");
  const a=JSON.stringify([...fixture,'folder-a','selection-note.txt']),b=JSON.stringify([...fixture,'folder-b','selection-note.txt']);
  await waitFor('Library fixture rows not indexed',()=>evaluate("current().kind==='module'&&Boolean("+item('data-module-key',a)+")&&Boolean("+item('data-module-key',b)+")"),90);
  await hold(item('data-module-key',a),'Library file hold failed');await assertMarked('data-module-key',a);
  await tap(item('data-module-key',b),true);await assertMarked('data-module-key',b);
  assert.equal((await state()).selected.length,2,'Same basename collided across directories');
  assert.equal(await evaluate("!document.getElementById('moduleSelectionBottom').classList.contains('hidden')"),true);
  await cancel();console.log('Library: full-path selection of two files sharing a basename OK');
}
async function dismissFullscreenConfirmation(){
  adb('shell','uiautomator','dump','/sdcard/pandora-selection-window.xml');
  const xml=adb('exec-out','cat','/sdcard/pandora-selection-window.xml');
  if(!xml.includes('Viewing full screen'))return false;
  const size=adb('shell','wm','size').match(/Physical size:\s*(\d+)x(\d+)/);
  const x=size?Math.round(Number(size[1])/2):500;
  const y=size?Math.round(Number(size[2])*.35):600;
  adb('shell','input','swipe',String(x),'20',String(x),String(y),'350');
  await delay(600);
  return true;
}
async function tapGalleryNavigation(){
  for(const title of ['Galeria','Imagens']){
    await evaluate("shortcut("+JSON.stringify(title)+");galleryGrouping='folders';galleryNavigate([])");
    if(await evaluate('Boolean(current().galleryFlat)'))await tap(global('#galleryMode'));
    await waitFor(title+' album mode unavailable',()=>evaluate('!current().galleryFlat'),10);
    const folder=[...fixture,'folder-a'],albumKey=JSON.stringify(folder),mediaKey=JSON.stringify([...folder,'album-cover.png']);
    await waitFor(title+' album missing',()=>evaluate("Boolean("+item('data-gallery-album',albumKey)+")"),75);
    await tap(item('data-gallery-album',albumKey),true);
    await waitFor(title+' album tap did not navigate',()=>evaluate("!selectionMode&&pathKey(current().path)==="+JSON.stringify(albumKey)+"&&Boolean("+item('data-gallery-media',mediaKey)+")"),15);
    await tap(item('data-gallery-media',mediaKey),true);
    await waitFor(title+' image tap did not open native viewer',()=>/ResumedActivity[^\n]*PandoraMediaActivity/.test(adb('shell','dumpsys','activity','activities')),20);
    // The media viewer may reveal its controls on the first Back press.
    // Android can also show its first-run fullscreen confirmation above the viewer.
    for(let press=0;press<6;press++){
      const foreground=adb('shell','dumpsys','activity','activities');
      if(/ResumedActivity[^\n]*PandoraWebActivity/.test(foreground))break;
      if(/ResumedActivity[^\n]*PandoraMediaActivity/.test(foreground)){
        if(await dismissFullscreenConfirmation())continue;
        adb('shell','input','keyevent','4');
      }
      await delay(600);
    }
    await waitFor(title+' did not return to WebView',()=>/ResumedActivity[^\n]*PandoraWebActivity/.test(adb('shell','dumpsys','activity','activities')),20);
    await waitFor(title+' lost album on viewer return',()=>evaluate("!selectionMode&&pathKey(current().path)==="+JSON.stringify(albumKey)),15);
    // Native viewer transitions can change system insets and the WebView bounds.
    // Recalibrate after the visible document has returned, then inject a real tap.
    await waitFor(title+' WebView still hidden',()=>evaluate("document.visibilityState==='visible'"),15);
    await delay(600);
    await nativeBounds();
    await tap(global('#backBtn'));
    await waitFor(title+' back did not return to album list',()=>evaluate("current().kind==='gallery'&&current().path.length===0"),15);
  }
  console.log('Gallery and Images: actual album tap, native image viewer and back navigation OK');
}
async function albumFavorites(){
  await evaluate("shortcut('Galeria');galleryGrouping='folders';galleryNavigate([])");
  const a=JSON.stringify([...fixture,'folder-a']),b=JSON.stringify([...fixture,'folder-b']);
  await waitFor('Gallery album folders missing',()=>evaluate("Boolean("+item('data-gallery-album',a)+")&&Boolean("+item('data-gallery-album',b)+")"),60);
  await hold(item('data-gallery-album',a),'Album folder hold failed');await assertMarked('data-gallery-album',a);
  await tap(item('data-gallery-album',b),true);await assertMarked('data-gallery-album',b);
  assert.equal(await evaluate("galleryAlbumMode(current())&&current().selected.size===2&&gallerySelected(current()).length===0"),true);
  await tap(global('#pathSelectionBottom [data-path-selection="favorite"]'));
  await waitFor('Albums not saved as favorites',()=>evaluate("!selectionMode&&favorites.some(p=>pathKey(p)==="+JSON.stringify(a)+")&&favorites.some(p=>pathKey(p)==="+JSON.stringify(b)+")"));
  await evaluate("shortcut('Favoritos')");
  await hold(item('data-favorite-key',a),'Favorite folder hold failed');await assertMarked('data-favorite-key',a);
  await tap(item('data-favorite-key',b),true);await assertMarked('data-favorite-key',b);
  await tap(global('#pathSelectionBottom [data-path-selection="favorite"]'));
  await waitFor('Favorite shortcut removal failed',()=>evaluate("!selectionMode&&!favorites.some(p=>pathKey(p)==="+JSON.stringify(a)+"||pathKey(p)==="+JSON.stringify(b)+")"));
  assert.equal(adb('shell','cat','/sdcard/PandoraSelectionTest/folder-a/selection-note.txt'),'Pandora test folder-a');
  assert.equal(adb('shell','cat','/sdcard/PandoraSelectionTest/folder-b/selection-note.txt'),'Pandora test folder-b');
  console.log('Albums and Favorites: path-keyed selection and removal of shortcuts only OK');
}
async function transferFolder(){
  // These paths were created by this disposable test, never personal storage.
  const base='/sdcard/PandoraSelectionTest';
  const hash=path=>adb('shell','sha256sum',path).split(/\s+/)[0];
  const original=base+'/folder-a/selection-note.txt';
  const before=hash(original),png=hash(base+'/folder-a/album-cover.png');
  adb('shell','mkdir',base+'/transfer-dest');
  async function transfer(folder,destination,move){
    const request={folder,destination,names:['folder-a'],move};
    const start=performance.now();
    const result=await evaluate("JSON.parse(PandoraAndroid.action('transfer',"+JSON.stringify(JSON.stringify(request))+"))");
    assert.equal(result.ok,true,JSON.stringify(result));assert.equal(result.completed,1);
    assert.equal(result.destinations['folder-a'],'folder-a');
    console.log((move?'Folder move':'Folder copy')+' through native bridge (ms, emulator only):',Math.round(performance.now()-start));
  }
  await transfer(fixture,[...fixture,'folder-b'],false);
  assert.equal(hash(original),before);assert.equal(hash(base+'/folder-b/folder-a/selection-note.txt'),before);
  assert.equal(hash(base+'/folder-b/folder-a/album-cover.png'),png);
  await transfer([...fixture,'folder-b'],[...fixture,'transfer-dest'],true);
  adb('shell','test','!','-e',base+'/folder-b/folder-a');
  assert.equal(hash(base+'/transfer-dest/folder-a/selection-note.txt'),before);
  assert.equal(hash(base+'/transfer-dest/folder-a/album-cover.png'),png);
  assert.equal(hash(original),before);
  console.log('Transfer: nested copy and move preserved SHA-256 and removed only moved fixture OK');
}
(async()=>{
  try{await connect();await explorer();await archive();await gallery();await library();await tapGalleryNavigation();await albumFavorites();await transferFolder();
    assert.deepEqual(exceptions,[],'Unhandled WebView exceptions');console.log('PASS: real Android WebView touch selection and file fixtures');
  }catch(e){
    console.error(e.stack||e);
    try{console.error('Current UI state:',JSON.stringify(await state()));console.error('WebView exceptions:',JSON.stringify(exceptions));console.error('Native input trace:',JSON.stringify(await evaluate('window.__touchTrace')));console.error('UI:',await evaluate("document.body.innerText.slice(0,4000)"));}catch(_){}
    process.exitCode=1;
  }finally{if(ws)ws.close();}
})();
