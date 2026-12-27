/* Pandora — visualizador compartilhado de imagens, sem reamostragem do arquivo. */
let imageViewerState=null,ivToastTimer=null;
const imageViewerSampleOverrides=new Map();
const ivPointers=new Map();
// Decode the current image before swapping it into the viewport and keep
// previous/next frames warm. At most three originals are retained.
const ivDecoded=new Map();
function ivReady(f){
 const key=galleryFileKey(f);
 if(ivDecoded.has(key))return ivDecoded.get(key);
 const src=ivSrc(f);
 if(!src)return null;
 const image=new Image();image.decoding='async';image.src=src;
 const promise=typeof image.decode==='function'?image.decode():
   new Promise((resolve,reject)=>{
     if(image.complete&&image.naturalWidth){resolve();return}
     image.onload=resolve;image.onerror=reject;
   });
 const value={src,promise};
 ivDecoded.set(key,value);
 while(ivDecoded.size>3)ivDecoded.delete(ivDecoded.keys().next().value);
 return value;
}
function ivPreloadNeighbors(){
 const s=imageViewerState;if(!s)return;
 for(const i of [s.index-1,s.index+1]){
  if(i>=0&&i<s.queue.length){
    const future=ivReady(s.queue[i]);
    future?.promise.catch(()=>{});
  }
 }
}
let ivGesture=null,ivTap=null,ivTapTimer=null;
const ivClamp=(v,min,max)=>Math.max(min,Math.min(max,v));
const ivPrefs=Object.assign({background:'theme',pixels:false,deep:false},vpRead('pandora.image.settings.v1',{}));
function ivMaxZoom(){const normal=Math.max(5,1/(imageViewerState?.fit||1));return ivPrefs.deep?Math.max(normal,128,Math.min(512,normal*8)):normal}
function ivApplyPrefs(){
 const stage=$('imageViewerStage'),img=$('imageViewerImage');
 const backgrounds={theme:'var(--media-theme-bg,#dfbd85)',gray25:'#404040',gray50:'#808080',gray75:'#bfbfbf',black:'#000',white:'#fff',checker:'conic-gradient(#b5b5b5 25%,#eee 0 50%,#b5b5b5 0 75%,#eee 0) 0 0/24px 24px'};
 stage.style.background=backgrounds[ivPrefs.background]||backgrounds.theme;
 img.style.imageRendering=ivPrefs.pixels?'pixelated':'auto';
}
function ivPref(field,value){ivPrefs[field]=value;vpWrite('pandora.image.settings.v1',ivPrefs);ivApplyPrefs();const s=imageViewerState;if(s&&s.scale>ivMaxZoom()){s.scale=ivMaxZoom();ivApply()}}
function ivFile(f){return f.file||galleryLocalFiles.get(galleryFileKey(f))}
function ivSrc(f){if(f.file&&!f.path.length){if(!f.url){const mime=Object.prototype.hasOwnProperty.call(localMime,PandoraFormats.extension(f.name))?localMime[PandoraFormats.extension(f.name)]:f.file.type;f.url=URL.createObjectURL(mime&&mime!==f.file.type?new Blob([f.file],{type:mime}):f.file)}return f.url}return galleryPreview(f)}
function ivCurrent(){return imageViewerState?.queue[imageViewerState.index]}
// Layered source documents are view-only; never send them to the flattened image editor.
function ivIsLayerDocument(f){return /\.(?:psd|psb|ipv)$/i.test(String(f?.name||''))}
function ivImageQueue(name,path){
 const t=current(),key=pathKey([...path,name]);let entries=[];
 if(t.kind==='gallery'){
  const q=searchKey(searchQuery(t)),p=galleryPrefs(t);
  entries=gallerySort(galleryMedia(t).media.filter(f=>f.type==='image'&&(t.galleryFlat||q||pathKey(f.path)===pathKey(path))&&(!q||searchKey(f.name).includes(q)||searchKey(f.path.join('/')).includes(q))),p)
 }else{
  const p=prefs(t);
  if(searchQuery(t)){entries=gallerySort(recursiveSearch(searchRoots(t),searchQuery(t),p.hidden).filter(f=>f.type==='image'),p)}
  else entries=gallerySort(itemsAt(path).filter(([n,type])=>classifiedType(n,type)==='image'&&(p.hidden||!n.startsWith('.'))).map(([name,type])=>({name,type:'image',path:[...path],...meta(name,type,path)})),p);
 }
 if(!entries.some(f=>galleryFileKey(f)===key))entries.push({name,type:'image',path:[...path],...meta(name,'image',path)});
 return {entries,index:entries.findIndex(f=>galleryFileKey(f)===key)}
}
function openImageViewer(name,path){const q=ivImageQueue(name,path);ivOpen(q.entries,q.index)}
function openStandaloneImage(file){ivOpen([{name:file.name,type:'image',path:[],file,size:file.size,created:null,modified:file.lastModified}],0)}
function ivOpen(queue,index){
 if(!queue.length)return;ivClose();
 imageViewerState={queue,index,controls:false,orientation:'default',scale:1,angle:0,baseAngle:0,x:0,y:0,fit:1,width:0,height:0,flipX:false,flipY:false};
 $('imageViewer').classList.remove('hidden');ivApplyPrefs();ivSetControls(false);ivLoad();
}
function ivClose(){
 if(!imageViewerState)return;
 for(const f of imageViewerState.queue)if(f.url)URL.revokeObjectURL(f.url);
 clearTimeout(ivTapTimer);ivTap=null;ivPointers.clear();ivGesture=null;
 ivDecoded.clear();imageViewerState=null;$('imageViewerImage').removeAttribute('src');$('imageViewer').classList.add('hidden');$('ivMenu').classList.add('hidden');$('ivDialog').classList.add('hidden');$('ivToast').classList.add('hidden');
 if(screen.orientation?.unlock)try{screen.orientation.unlock()}catch(e){}
 if(document.fullscreenElement===$('imageViewer'))document.exitFullscreen?.().catch(()=>{});
}
function ivSetControls(show){
 const s=imageViewerState;if(!s)return;s.controls=show;
 $('imageViewerHeader').classList.toggle('hidden',!show);$('ivThumbs').classList.toggle('hidden',!show);
 if(!show)$('ivMenu').classList.add('hidden');else ivScrollThumb()
}
function ivScrollThumb(){const b=$('ivThumbs').querySelector('.current');if(b){const el=$('ivThumbs');el.scrollLeft=b.offsetLeft-el.offsetLeft-(el.clientWidth-b.clientWidth)/2}}
function ivThumbs(){
 const s=imageViewerState;
 $('ivThumbs').innerHTML=s.queue.map((f,i)=>{const src=ivSrc(f);return '<button class="iv-thumb '+(i===s.index?'current':'')+'" data-iv-thumb="'+i+'" aria-label="'+esc(f.name)+'" title="'+esc(f.name)+'">'+(src?'<img src="'+esc(src)+'" alt="" loading="lazy">':icon('image'))+'</button>'}).join('');
 if(s.controls)ivScrollThumb()
}
function ivLoad(){
 const s=imageViewerState,f=ivCurrent(),img=$('imageViewerImage');if(!f)return;
 clearTimeout(ivTapTimer);ivTap=null;ivPointers.clear();ivGesture=null;
 s.scale=1;s.angle=0;s.baseAngle=0;s.x=0;s.y=0;s.fit=1;s.width=0;s.height=0;s.flipX=false;s.flipY=false;
 const editButton=$('ivEdit');if(editButton){editButton.disabled=ivIsLayerDocument(f);editButton.title=ivIsLayerDocument(f)?'Documento com camadas: use o visualizador de camadas':'Editar imagem'}
 $('ivName').textContent=f.name;$('ivMenu').classList.add('hidden');$('ivDialog').classList.add('hidden');
 img.classList.add('hidden');img.removeAttribute('src');$('imageViewerFallback').classList.add('hidden');
 const full=ivReady(f);
 const thumbnail=galleryPreview(f);
 img.onload=()=>{if(ivCurrent()!==f)return;s.width=img.naturalWidth;s.height=img.naturalHeight;img.classList.remove('hidden');ivFit();ivApply()};
 img.onerror=()=>{if(ivCurrent()===f&&!full)ivFallback(f)};
 if(thumbnail&&full&&thumbnail!==full.src){img.src=thumbnail;if(img.complete&&img.naturalWidth)img.onload()}
 if(!full){if(!thumbnail)ivFallback(f)}
 else full.promise.then(()=>{
  if(ivCurrent()!==f)return;
  img.onerror=()=>{if(ivCurrent()===f)ivFallback(f)};
  img.src=full.src;
  if(img.complete&&img.naturalWidth)img.onload();
  ivPreloadNeighbors();
 }).catch(()=>{if(ivCurrent()===f&&(!thumbnail||img.classList.contains('hidden')))ivFallback(f)});
 ivThumbs();
}
function ivFallback(f){$('imageViewerImage').classList.add('hidden');const el=$('imageViewerFallback');el.innerHTML=icon('image')+'<span>'+esc(f.name)+'</span><span>Não foi possível visualizar esta imagem.</span>';el.classList.remove('hidden')}
function ivFit(){
 const s=imageViewerState;if(!s||!s.width||!s.height)return;
 const el=$('imageViewerStage'),rad=s.angle*Math.PI/180,cos=Math.abs(Math.cos(rad)),sin=Math.abs(Math.sin(rad));
 const bw=s.width*cos+s.height*sin,bh=s.width*sin+s.height*cos;
 s.fit=Math.min(el.clientWidth/bw,el.clientHeight/bh);const img=$('imageViewerImage');img.style.width=s.width*s.fit+'px';img.style.height=s.height*s.fit+'px';
}
function ivApply(){const s=imageViewerState;if(!s)return;$('imageViewerImage').style.transform='translate('+s.x+'px,'+s.y+'px) rotate('+s.angle+'deg) scale('+(s.flipX?-s.scale:s.scale)+','+(s.flipY?-s.scale:s.scale)+')'}
function ivReset(angle=0){const s=imageViewerState;if(!s)return;clearTimeout(ivTapTimer);ivTap=null;ivPointers.clear();ivGesture=null;s.scale=1;s.baseAngle=((angle%360)+360)%360;s.angle=s.baseAngle;s.x=0;s.y=0;ivFit();ivApply()}
function ivIsDefault(s){return Math.abs(s.scale-1)<.01&&Math.abs(s.x)<1&&Math.abs(s.y)<1&&Math.abs(((s.angle+180)%360+360)%360-180)<.01}
function ivStep(delta){const s=imageViewerState;if(!s)return;const n=s.index+delta;if(n>=0&&n<s.queue.length){s.index=n;ivLoad()}}
function ivRotate(degrees){const s=imageViewerState;if(!s)return;ivReset((s.baseAngle||0)+degrees);$('ivMenu').classList.add('hidden')}
function ivToast(message){const el=$('ivToast');el.textContent=message;el.classList.remove('hidden');clearTimeout(ivToastTimer);ivToastTimer=setTimeout(()=>el.classList.add('hidden'),2200)}
function ivMenu(type,refresh=false){
 const el=$('ivMenu');
 if(!refresh&&!el.classList.contains('hidden')&&el.dataset.kind===type){el.classList.add('hidden');return}
 el.dataset.kind=type;
 const rows=items=>items.map(([action,i,label])=>'<button data-iv-action="'+action+'">'+icon(i)+'<span>'+esc(label)+'</span></button>').join('');
 const rotations=rows([['right','rotatecw','Girar para direita'],['left','rotateccw','Girar para esquerda'],['180','restore','Girar 180°']]);
 const group=(label,body,open=false)=>'<details '+(open?'open':'')+'><summary>'+esc(label)+'</summary><div class="media-submenu">'+body+'</div></details>';
 const bgRows=values=>rows(values.map(([v,label])=>['bg:'+v,ivPrefs.background===v?'check':'unchecked',label]));
 const background=bgRows([['theme','Tema atual']])+'<div class="iv-gray-options"><span>Cinza:</span>'+[25,50,75].map(n=>'<button data-iv-action="bg:gray'+n+'" aria-pressed="'+(ivPrefs.background==='gray'+n)+'">'+n+'%</button>').join('')+'</div>'+bgRows([['checker','Quadriculado'],['black','Preto'],['white','Branco']]);
 const zoom=[['fit','maximize','Ajustar à tela'],['actual','scan','Tamanho real (100%)'],['resetview','restore','Restaurar visualização'],['flipx','flip-horizontal','Espelhar horizontalmente'],['flipy','flip-vertical','Espelhar verticalmente'],['pixels',ivPrefs.pixels?'check':'unchecked','Habilitar Zoom de pixels'],['deep',ivPrefs.deep?'check':'unchecked','Habilitar Zoom aprofundado']];
 if(type==='rotate')el.innerHTML=rotations;
 else {
  el.innerHTML=group('Girar imagem',rotations)+rows([['properties','info','Propriedades'],['rename','edit','Renomear'],['share','share','Compartilhar'],['external','open','Abrir com'],['locate','folder','Localizar na pasta'],['delete','trash','Apagar'],['copy','copy','Copiar'],['cut','cut','Cortar']])+group('Melhorias',group('Fundo da imagem',background)+group('Zoom',rows(zoom)))+group('Futuramente','<p class="media-pending">Imprimir · Definir como papel de parede</p>');
 }
 el.classList.remove('hidden')
}
function ivDialog(title,body){$('ivMenu').classList.add('hidden');$('ivDialogTitle').innerHTML=iconLabel(title==='Propriedades'?'info':'edit',esc(title));$('ivDialogBody').innerHTML=body;$('ivDialog').classList.remove('hidden')}
function ivDate(ms){if(ms===null||ms===undefined||!Number.isFinite(ms))return 'Indisponível';const d=new Date(ms),pad=n=>String(n).padStart(2,'0');return pad(d.getDate())+'/'+pad(d.getMonth()+1)+'/'+d.getFullYear()+' • '+pad(d.getHours())+':'+pad(d.getMinutes())}
function ivProperties(){
 const s=imageViewerState,f=ivCurrent(),file=ivFile(f),m=file?{size:file.size,created:null,modified:file.lastModified}:meta(f.name,f.type,f.path);
 const row=(label,value)=>'<div class="iv-prop"><label>'+label+':</label><span>'+esc(value)+'</span></div>';
 const resolution=s.width&&s.height?s.width+' x '+s.height+' ('+(s.width*s.height/1e6).toFixed(1)+' MP)':'Indisponível';
 ivDialog('Propriedades','<div class="iv-prop"><label>Nome:</label><div class="iv-prop-name"><span>'+esc(f.name)+'</span><button class="icon-button" data-iv-action="copyname" aria-label="Copiar nome">'+icon('copy')+'</button></div></div>'+row('Caminho',f.path.length?displayPath(f.path):'Arquivo selecionado')+row('Tamanho',compactBytes(m.size))+row('Resolução',resolution)+row('Data de criação',ivDate(m.created))+row('Data de modificação',ivDate(m.modified))+'<button class="action" data-iv-action="closedialog">'+iconLabel('close','Fechar')+'</button>')
}
function ivRenameDialog(){const f=ivCurrent();ivDialog('Renomear','<input id="ivRenameInput" maxlength="255" value="'+esc(f.name)+'" aria-label="Nome da imagem"><div id="ivRenameError" class="iv-error hidden"></div><div class="dialog-actions"><button class="action secondary" data-iv-action="closedialog">'+iconLabel('close','Cancelar')+'</button><button class="action" data-iv-action="confirmrename">'+iconLabel('check','OK')+'</button></div>')}
function ivRename(){
 const f=ivCurrent(),name=$('ivRenameInput').value.trim(),err=$('ivRenameError');
 const error=msg=>{err.textContent=msg;err.classList.remove('hidden')};
 if(!validItemName(name))return error('Informe um nome válido.');
 if(name===f.name){$('ivDialog').classList.add('hidden');return}
 if(!f.path.length)return error('Não é possível renomear o arquivo original pelo navegador.');
 const folder=mutableFolder({path:f.path});if(folder.some(x=>x[0]===name))return error('Já existe um item com esse nome.');
 const entry=folder.find(x=>x[0]===f.name);if(!entry)return error('Arquivo não encontrado.');
 const old=galleryFileKey(f),src=sampleImage(f.name)||imageViewerSampleOverrides.get(old),file=galleryLocalFiles.get(old),url=galleryObjectURLs.get(old),dimensions=galleryDimensions.get(old);
 entry[0]=name;entry[1]=classifiedType(name,entry[1]);f.name=name;const key=galleryFileKey(f);
 if(file){galleryLocalFiles.delete(old);galleryLocalFiles.set(key,file)}
 if(url){galleryObjectURLs.delete(old);galleryObjectURLs.set(key,url)}
 if(dimensions){galleryDimensions.delete(old);galleryDimensions.set(key,dimensions)}
 if(src){imageViewerSampleOverrides.delete(old);imageViewerSampleOverrides.set(key,src)}
 $('ivName').textContent=name;$('ivDialog').classList.add('hidden');ivThumbs();render()
}
async function ivShare(){
 const f=ivCurrent(),file=ivFile(f);$('ivMenu').classList.add('hidden');
 if(file&&navigator.share){try{const shared=file.name===f.name?file:new File([file],f.name,{type:file.type,lastModified:file.lastModified});if(!navigator.canShare||navigator.canShare({files:[shared]})){await navigator.share({files:[shared]});return}}catch(e){if(e.name==='AbortError')return}}
 ivToast('Compartilhamento de arquivo indisponível neste dispositivo.')
}
async function ivOrientation(v){
 const s=imageViewerState;if(!s)return;s.orientation=v;ivReset(s.baseAngle||0);$('ivMenu').classList.add('hidden');
 try{
  if(v==='default'){screen.orientation?.unlock?.();if(document.fullscreenElement===$('imageViewer'))await document.exitFullscreen();return}
  if(!screen.orientation?.lock)throw Error('unsupported');
  if(!document.fullscreenElement&&$('imageViewer').requestFullscreen)await $('imageViewer').requestFullscreen();
  await screen.orientation.lock(v)
 }catch(e){if(imageViewerState===s){s.orientation='default';ivToast('O navegador não permite forçar esta orientação.')}if(document.fullscreenElement===$('imageViewer'))document.exitFullscreen?.().catch(()=>{})}
}
function ivHandleAction(action){
 const f=ivCurrent();if(!f)return;
 if(action.startsWith('bg:')||action==='pixels'||action==='deep'){
  if(action.startsWith('bg:'))ivPref('background',action.slice(3));else ivPref(action,!ivPrefs[action]);
  const menu=$('ivMenu'),open=[...menu.querySelectorAll('details')].map(d=>d.open);ivMenu('more',true);[...menu.querySelectorAll('details')].forEach((d,i)=>d.open=!!open[i]);return;
 }
 if(action==='fit'){ivReset(imageViewerState.baseAngle||0);$('ivMenu').classList.add('hidden');return}
 if(action==='actual'){const v=imageViewerState;if(!v)return;v.scale=Math.max(.05,Math.min(ivMaxZoom(),1/Math.max(v.fit,.00001)));v.x=0;v.y=0;ivApply();$('ivMenu').classList.add('hidden');return}
 if(action==='resetview'){ivReset();imageViewerState.flipX=false;imageViewerState.flipY=false;ivApply();$('ivMenu').classList.add('hidden');return}
 if(action==='flipx'||action==='flipy'){const v=imageViewerState;if(!v)return;if(action==='flipx')v.flipX=!v.flipX;else v.flipY=!v.flipY;ivApply();$('ivMenu').classList.add('hidden');return}
 if(action==='properties'){ivProperties();return}
 if(['locate','delete','copy','cut'].includes(action)){mediaFileAction(f,action,ivClose,ivToast);return}
 if(action==='right')ivRotate(90);else if(action==='left')ivRotate(-90);else if(action==='180')ivRotate(180);
 else if(action==='rename')ivRenameDialog();else if(action==='confirmrename')ivRename();
 else if(action==='closedialog')$('ivDialog').classList.add('hidden');
 else if(action==='copyname'){if(navigator.clipboard?.writeText)navigator.clipboard.writeText(f.name).then(()=>ivToast('Nome copiado.')).catch(()=>ivToast('Não foi possível copiar.'));else ivToast('Área de transferência indisponível.')}
 else if(action==='share')ivShare();else if(action==='print'){$('ivMenu').classList.add('hidden');if(ivSrc(f))window.print();else ivToast('Imagem indisponível para impressão.')}
 else if(action==='open')ivMenu('open');else if(action==='define')ivMenu('wallpaper');
 else if(action==='external'){$('ivMenu').classList.add('hidden');mediaFileAction(f,'external',ivClose,ivToast)}
 else if(action==='inspect'){const file=ivFile(f);if(file){ivClose();renderLocalFile(file,'hex')}else{$('ivMenu').classList.add('hidden');ivProperties()}}
 else if(action.startsWith('wall-')){$('ivMenu').classList.add('hidden');ivToast('O navegador não permite alterar o papel de parede.')}
 else if(action==='orient')$('ivOrientChoices').classList.toggle('hidden');
 else if(action.startsWith('orientation:'))ivOrientation(action.split(':')[1])
}
function ivCenter(){const r=$('imageViewerStage').getBoundingClientRect();return {x:r.left+r.width/2,y:r.top+r.height/2}}
function ivPair(){const [a,b]=[...ivPointers.values()];return {x:(a.x+b.x)/2,y:(a.y+b.y)/2,d:Math.max(1,Math.hypot(b.x-a.x,b.y-a.y)),angle:Math.atan2(b.y-a.y,b.x-a.x)}}
function ivPinchStart(){const s=imageViewerState,p=ivPair(),center=ivCenter();ivGesture={kind:'pinch',p,scale:s.scale,angle:s.angle,x:s.x,y:s.y,cx:center.x,cy:center.y,moved:true}}
function ivPointerDown(e){
 if(!imageViewerState||e.button>0)return;const stage=$('imageViewerStage');stage.setPointerCapture?.(e.pointerId);
 ivPointers.set(e.pointerId,{x:e.clientX,y:e.clientY});
 if(ivPointers.size===2){clearTimeout(ivTapTimer);ivTap=null;ivPinchStart();return}
 if(ivPointers.size===1){const s=imageViewerState;ivGesture={kind:'pan',x:e.clientX,y:e.clientY,ox:s.x,oy:s.y,time:performance.now(),moved:false}}
}
function ivPointerMove(e){
 const s=imageViewerState,g=ivGesture;if(!s||!g||!ivPointers.has(e.pointerId))return;
 ivPointers.set(e.pointerId,{x:e.clientX,y:e.clientY});
 if(g.kind==='pinch'&&ivPointers.size>=2){
  const p=ivPair(),delta=p.angle-g.p.angle,scale=ivClamp(g.scale*p.d/g.p.d,.05,ivMaxZoom()),ratio=scale/g.scale,dx=g.p.x-g.cx-g.x,dy=g.p.y-g.cy-g.y;
  s.scale=scale;s.angle=g.angle+delta*180/Math.PI;s.x=p.x-g.cx-ratio*(dx*Math.cos(delta)-dy*Math.sin(delta));s.y=p.y-g.cy-ratio*(dx*Math.sin(delta)+dy*Math.cos(delta));ivApply();return
 }
 if(g.kind==='pan'||g.kind==='swipe'){
  const dx=e.clientX-g.x,dy=e.clientY-g.y;
  if(Math.hypot(dx,dy)>6)g.moved=true;
  const canSwipe=!g.afterPinch&&Math.abs(s.scale-1)<.055&&Math.abs(s.angle%360)<1;
  if(canSwipe && (g.kind==='swipe'||Math.abs(dx)>9&&Math.abs(dx)>Math.abs(dy)*1.06)){
   g.kind='swipe';s.x=ivClamp(dx*.22,-75,75);s.y=0;ivApply();return;
  }
  // One finger only pans while zoomed. Unzoomed movement is reserved for
  // swipe navigation, avoiding the old conflict with the picture zoom.
  if(!canSwipe&&g.moved){
   s.x=g.ox+dx;s.y=g.oy+dy;ivApply();
  }
 }
}
function ivTapAt(x,y){
 const s=imageViewerState;if(!s)return;const now=performance.now();
 if(ivTap&&now-ivTap.time<310&&Math.hypot(x-ivTap.x,y-ivTap.y)<36){
  clearTimeout(ivTapTimer);ivTap=null;if(!ivIsDefault(s)){ivReset()}else{const c=ivCenter();s.scale=3;s.x=-2*(x-c.x);s.y=-2*(y-c.y);ivApply()}return
 }
 ivTap={x,y,time:now};clearTimeout(ivTapTimer);ivTapTimer=setTimeout(()=>{ivTap=null;if(imageViewerState===s){if(!$('ivMenu').classList.contains('hidden'))$('ivMenu').classList.add('hidden');else ivSetControls(!s.controls)}},310)
}
function ivPointerUp(e){
 const s=imageViewerState,g=ivGesture;if(!s||!g||!ivPointers.has(e.pointerId))return;ivPointers.delete(e.pointerId);
 if(ivPointers.size===1){const p=[...ivPointers.values()][0];ivGesture={kind:'pan',x:p.x,y:p.y,ox:s.x,oy:s.y,time:performance.now(),moved:true,afterPinch:true};return}
 if(ivPointers.size)return;
 ivGesture=null;
 if(e.type==='pointercancel')return;
 if(g.kind==='pan'&&!g.moved)ivTapAt(e.clientX,e.clientY);
 else if(g.kind==='swipe'&&!g.afterPinch){
  const dx=e.clientX-g.x,dy=e.clientY-g.y;
  const threshold=ivClamp($('imageViewerStage').clientWidth*.09,30,44);
  s.x=0;s.y=0;ivApply();
  if(Math.abs(dx)>=threshold&&Math.abs(dx)>Math.abs(dy)*1.07)
   ivStep(dx<0?1:-1);
 }
}
function imageViewerKey(e){
 if(e.key==='Escape'){if(!$('ivDialog').classList.contains('hidden'))$('ivDialog').classList.add('hidden');else if(!$('ivMenu').classList.contains('hidden'))$('ivMenu').classList.add('hidden');else ivClose();return}
 if(!$('ivDialog').classList.contains('hidden'))return;
 if(e.key==='ArrowRight')ivStep(1);else if(e.key==='ArrowLeft')ivStep(-1)
}
for(const [id,key] of [['ivBack','back'],['ivDelete','trash'],['ivRotate','rotatecw'],['ivInfo','info'],['ivMore','more']])$(id).innerHTML=icon(key);
$('ivBack').addEventListener('click',ivClose);$('ivDelete').addEventListener('click',()=>ivHandleAction('delete'));$('ivRotate').addEventListener('click',()=>{if(!imageViewerState)return;ivReset(imageViewerState.baseAngle||0);ivMenu('rotate')});$('ivInfo').addEventListener('click',ivProperties);$('ivMore').addEventListener('click',()=>ivMenu('more'));
$('ivThumbs').addEventListener('click',e=>{const b=e.target.closest('[data-iv-thumb]');if(b){imageViewerState.index=Number(b.dataset.ivThumb);ivLoad()}});
$('imageViewer').addEventListener('click',e=>{const b=e.target.closest('[data-iv-action]');if(b)ivHandleAction(b.dataset.ivAction)});
$('imageViewerStage').addEventListener('pointerdown',ivPointerDown);$('imageViewerStage').addEventListener('pointermove',ivPointerMove);for(const event of ['pointerup','pointercancel'])$('imageViewerStage').addEventListener(event,ivPointerUp);
$('imageViewerStage').addEventListener('wheel',e=>{if(!imageViewerState)return;e.preventDefault();const s=imageViewerState,c=ivCenter(),old=s.scale;s.scale=ivClamp(old*Math.exp(-e.deltaY*.002),.05,ivMaxZoom());const ratio=s.scale/old;s.x=e.clientX-c.x-(e.clientX-c.x-s.x)*ratio;s.y=e.clientY-c.y-(e.clientY-c.y-s.y)*ratio;ivApply()},{passive:false});
window.addEventListener('resize',()=>{if(imageViewerState){ivFit();ivApply()}});

/* Non-destructive image editor: crop/rotate/brightness, export as a new PNG.
 * The image remains the primary viewport; controls occupy a compact footer. */
let pandoraEdit=null;
function peOpen(){
 const f=ivCurrent();
 if(ivIsLayerDocument(f)){ivToast('PSD, PSB e IPV são documentos somente de visualização de camadas. O editor de imagens não altera esses arquivos.');return}
 const ready=f&&ivReady(f);
 if(!ready)return;
 const image=new Image();
 image.onload=()=>{
  if(pandoraEdit)return;
  const root=document.createElement('section');root.className='pe-root';root.setAttribute('aria-label','Editor de imagens');
  root.innerHTML='<header class="pe-header"><button data-pe="close" aria-label="Voltar">✕</button><span>EDITOR DE IMAGENS</span><button data-pe="save" aria-label="Salvar cópia">✓</button></header>'+
   '<div class="pe-stage"><div class="pe-image-wrap"><canvas class="pe-canvas"></canvas><div class="pe-shade pe-top"></div><div class="pe-shade pe-bottom"></div><div class="pe-shade pe-left"></div><div class="pe-shade pe-right"></div><div class="pe-crop"><div class="pe-grid"></div></div></div></div>'+
   '<div class="pe-controls"><div class="pe-history"><button data-pe="undo" aria-label="Desfazer">↶ Desfazer</button><button data-pe="reset" aria-label="Restaurar edição">Restaurar</button></div><div class="pe-specific"></div><nav class="pe-tools" aria-label="Ferramentas"><button data-pe-tool="crop">Recortar</button><button data-pe-tool="rotate">Girar</button><button data-pe-tool="adjust">Ajustar</button></nav></div>';
  document.body.append(root);
  pandoraEdit={root,image,angle:0,brightness:100,contrast:100,saturation:100,ratio:0,ratioLabel:'Livre',tool:'crop',history:[],rect:{x:0,y:0,w:1,h:1}};
  root.addEventListener('click',peClick);
  const wrap=root.querySelector('.pe-image-wrap');
  let drag=null;
  wrap.addEventListener('pointerdown',e=>{
   if(!pandoraEdit||pandoraEdit.tool!=='crop')return;
   const bounds=wrap.getBoundingClientRect(),r=pandoraEdit.rect;
   const x=(e.clientX-bounds.left)/bounds.width,y=(e.clientY-bounds.top)/bounds.height;
   if(x<r.x-.025||x>r.x+r.w+.025||y<r.y-.025||y>r.y+r.h+.025)return;
   const nearRight=Math.abs(x-(r.x+r.w))<.045,nearBottom=Math.abs(y-(r.y+r.h))<.045;
   const nearLeft=Math.abs(x-r.x)<.045,nearTop=Math.abs(y-r.y)<.045;
   peSnapshot();drag={x,y,rect:{...r},mode:nearRight||nearBottom||nearLeft||nearTop?'resize':'move',nearRight,nearBottom,nearLeft,nearTop};
   wrap.setPointerCapture(e.pointerId);
  });
  wrap.addEventListener('pointermove',e=>{
   if(!drag||!pandoraEdit)return;
   const bounds=wrap.getBoundingClientRect(),dx=(e.clientX-bounds.left)/bounds.width-drag.x,dy=(e.clientY-bounds.top)/bounds.height-drag.y;
   const r=drag.rect;
   if(drag.mode==='move'){
    pandoraEdit.rect={...r,x:Math.max(0,Math.min(1-r.w,r.x+dx)),y:Math.max(0,Math.min(1-r.h,r.y+dy))};
   }else{
    let x=r.x,y=r.y,w=r.w,h=r.h;
    if(drag.nearRight)w=Math.max(.08,Math.min(1-x,r.w+dx));
    if(drag.nearBottom)h=Math.max(.08,Math.min(1-y,r.h+dy));
    if(drag.nearLeft){x=Math.max(0,Math.min(r.x+r.w-.08,r.x+dx));w=r.x+r.w-x}
    if(drag.nearTop){y=Math.max(0,Math.min(r.y+r.h-.08,r.y+dy));h=r.y+r.h-y}
    if(pandoraEdit.ratio){
     const canvas=pandoraEdit.root.querySelector('.pe-canvas'),target=pandoraEdit.ratio*canvas.height/canvas.width;
     h=w/target;
     if(y+h>1){h=1-y;w=h*target}
     if(x+w>1){w=1-x;h=w/target}
    }
    pandoraEdit.rect={x,y,w,h};
   }
   peOverlay();
  });
  for(const event of ['pointerup','pointercancel','lostpointercapture'])wrap.addEventListener(event,()=>{drag=null});
  peTool('crop');peDraw();
  window.addEventListener('resize',peDraw);
 };
 image.onerror=()=>ivToast('Não foi possível abrir esta imagem para edição.');
 ready.promise.then(()=>{if(ivCurrent()===f)image.src=ready.src}).catch(()=>ivToast('Não foi possível carregar a imagem original para edição.'));
}
function peClose(){
 if(!pandoraEdit||pandoraEdit.saving)return;
 pandoraEdit.root.remove();pandoraEdit=null;window.removeEventListener('resize',peDraw);
}
function peCanvas(exportFull=false){
 const s=pandoraEdit,canvas=exportFull?document.createElement('canvas'):s.root.querySelector('.pe-canvas');
 const rotated=s.angle%180!==0,w=rotated?s.image.naturalHeight:s.image.naturalWidth,h=rotated?s.image.naturalWidth:s.image.naturalHeight;
 // Preview is bounded for responsiveness; export uses original pixels when safe.
 const limit=exportFull?8192:4096,maxPixels=exportFull?32000000:16777216;
 const scale=Math.min(1,limit/Math.max(w,h),Math.sqrt(maxPixels/(w*h)));
 canvas.width=Math.max(1,Math.round(w*scale));canvas.height=Math.max(1,Math.round(h*scale));
 const ctx=canvas.getContext('2d');if(!ctx)throw Error('Canvas indisponível');ctx.save();ctx.translate(canvas.width/2,canvas.height/2);ctx.rotate(s.angle*Math.PI/180);
 ctx.filter='brightness('+s.brightness+'%) contrast('+s.contrast+'%) saturate('+s.saturation+'%)';
 const iw=s.image.naturalWidth*scale,ih=s.image.naturalHeight*scale;
 ctx.drawImage(s.image,-iw/2,-ih/2,iw,ih);ctx.restore();
 return canvas;
}
function peDraw(){
 const s=pandoraEdit;if(!s)return;
 const canvas=peCanvas(),wrap=s.root.querySelector('.pe-image-wrap');
 const stage=s.root.querySelector('.pe-stage');
 const scale=Math.max(0.01,Math.min(Math.max(1,stage.clientWidth-16)/canvas.width,Math.max(1,stage.clientHeight-16)/canvas.height));
 wrap.style.width=Math.max(1,canvas.width*scale)+'px';wrap.style.height=Math.max(1,canvas.height*scale)+'px';
 peOverlay();
}
function peOverlay(){
 const s=pandoraEdit;if(!s)return;
 const r=s.rect,root=s.root;
 const crop=root.querySelector('.pe-crop');
 crop.style.left=r.x*100+'%';crop.style.top=r.y*100+'%';crop.style.width=r.w*100+'%';crop.style.height=r.h*100+'%';
 crop.style.display=s.tool==='crop'?'block':'none';
 for(const [cls,css] of [['top',{left:0,top:0,width:100,height:r.y*100}],['bottom',{left:0,top:(r.y+r.h)*100,width:100,height:(1-r.y-r.h)*100}],['left',{left:0,top:r.y*100,width:r.x*100,height:r.h*100}],['right',{left:(r.x+r.w)*100,top:r.y*100,width:(1-r.x-r.w)*100,height:r.h*100}]]){
  const el=root.querySelector('.pe-'+cls);el.style.left=css.left+'%';el.style.top=css.top+'%';el.style.width=css.width+'%';el.style.height=css.height+'%';el.style.display=s.tool==='crop'?'block':'none';
 }
}
function peSnapshot(){const s=pandoraEdit;if(!s)return;s.history.push({angle:s.angle,brightness:s.brightness,contrast:s.contrast,saturation:s.saturation,ratio:s.ratio,ratioLabel:s.ratioLabel,rect:{...s.rect}});if(s.history.length>30)s.history.shift()}
function peRestore(snapshot){const s=pandoraEdit;if(!s||!snapshot)return;Object.assign(s,snapshot,{rect:{...snapshot.rect}});peTool(s.tool);peDraw()}
function peRatio(value){
 const s=pandoraEdit;if(!s)return;
 s.ratio=value;const canvas=s.root.querySelector('.pe-canvas');
 if(!value){s.rect={x:0,y:0,w:1,h:1};peOverlay();return}
 const imageRatio=canvas.width/canvas.height;
 let w=1,h=imageRatio/value;
 if(h>1){h=1;w=value/imageRatio}
 s.rect={x:(1-w)/2,y:(1-h)/2,w,h};peOverlay();
}
function peTool(tool){
 const s=pandoraEdit;if(!s)return;s.tool=tool;
 s.root.querySelectorAll('[data-pe-tool]').forEach(b=>b.classList.toggle('active',b.dataset.peTool===tool));
 const area=s.root.querySelector('.pe-specific');
 if(tool==='crop')area.innerHTML='<div class="pe-ratios">'+[['Livre',0],['Original',-1],['1:1',1],['4:3',4/3],['3:2',3/2],['5:4',5/4],['16:9',16/9],['21:9',21/9]].map(([label,value])=>'<button data-pe-ratio="'+value+'" data-pe-label="'+label+'" class="'+(s.ratioLabel===label?'active':'')+'">'+(s.ratioLabel===label&&s.ratio>0&&s.ratio<1&&value>1?label.split(':').reverse().join(':'):label)+'</button>').join('')+'</div>';
 else if(tool==='rotate')area.innerHTML='<div class="pe-ratios"><button data-pe-rotate="-90">↶ 90°</button><button data-pe-rotate="90">↷ 90°</button></div>';
 else area.innerHTML='<div class="pe-adjustments">'+[['brightness','Brilho',20,200],['contrast','Contraste',0,200],['saturation','Saturação',0,200]].map(([key,label,min,max])=>'<label class="pe-adjust">'+label+' <input type="range" min="'+min+'" max="'+max+'" value="'+s[key]+'" data-pe-adjust="'+key+'"><span>'+s[key]+'%</span></label>').join('')+'</div>';
 area.querySelectorAll('[data-pe-adjust]').forEach(input=>{input.addEventListener('pointerdown',peSnapshot,{once:true});input.addEventListener('input',e=>{const key=e.target.dataset.peAdjust;s[key]=Number(e.target.value);e.target.nextElementSibling.textContent=s[key]+'%';peDraw()})});
 peOverlay();
}
function peSave(){
 const s=pandoraEdit;if(!s||s.saving)return;s.saving=true;const saveButton=s.root.querySelector('[data-pe="save"]');if(saveButton)saveButton.disabled=true;
 const fail=message=>{s.saving=false;if(saveButton)saveButton.disabled=false;ivToast(message)};
 const rotated=s.angle%180!==0,originalW=rotated?s.image.naturalHeight:s.image.naturalWidth,originalH=rotated?s.image.naturalWidth:s.image.naturalHeight;
 const exportScale=Math.min(1,8192/Math.max(originalW,originalH),Math.sqrt(32000000/(originalW*originalH)));
 if(exportScale<0.999&& !window.confirm('Esta imagem excede o limite seguro de exportação. A cópia será reduzida para aproximadamente '+Math.round(originalW*exportScale)+' × '+Math.round(originalH*exportScale)+' pixels. Continuar?')){fail('Exportação cancelada.');return}
 let source;try{source=peCanvas(true)}catch(e){fail('Não foi possível processar esta imagem.');return}const r=s.rect,applyCrop=s.ratio!==0||r.w<1||r.h<1;
 const x=applyCrop?Math.round(r.x*source.width):0,y=applyCrop?Math.round(r.y*source.height):0;
 const w=applyCrop?Math.max(1,Math.min(source.width-x,Math.round(r.w*source.width))):source.width;
 const h=applyCrop?Math.max(1,Math.min(source.height-y,Math.round(r.h*source.height))):source.height;
 const result=document.createElement('canvas');result.width=w;result.height=h;
 try{const ctx=result.getContext('2d');if(!ctx)throw Error('Canvas indisponível');ctx.drawImage(source,x,y,w,h,0,0,w,h)}catch(e){fail('Não foi possível preparar a imagem para exportação.');return}
 try{result.toBlob(blob=>{
  if(!blob){fail('Falha ao exportar imagem.');return}
  if(pandoraEdit!==s)return;
  const name=((ivCurrent()?.name||'imagem').replace(/\.[^.]+$/,'').replace(/[^A-Za-z0-9_ -]/g,'_').slice(0,80)||'imagem')+'-editado.png';
  if(typeof window.PandoraSaveEditedImage==='function'){
   const reader=new FileReader();
   reader.onerror=()=>fail('Não foi possível preparar a imagem para salvar no Android.');
   reader.onload=()=>{
    if(pandoraEdit!==s)return;
    const data=String(reader.result||'');
    if(!data.startsWith('data:image/png;base64,')){fail('Formato de exportação inválido.');return}
    window.PandoraSaveEditedImage(name,data.slice('data:image/png;base64,'.length),(ok,message)=>{
     if(pandoraEdit!==s)return;
     if(!ok){fail(message||'Falha ao salvar imagem.');return}
     s.saving=false;peClose();ivToast(message||'Imagem salva.');
    });
   };
   reader.readAsDataURL(blob);
   return;
  }
  const url=URL.createObjectURL(blob),a=document.createElement('a');
  a.href=url;a.download=name;
  document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),60000);
  s.saving=false;peClose();
 },'image/png')}catch(e){fail('Não foi possível exportar esta imagem. Verifique o formato ou a origem do arquivo.')}
}
function peClick(e){
 const b=e.target.closest('button');if(!b||!pandoraEdit)return;
 if(b.dataset.pe==='close')peClose();
 else if(b.dataset.pe==='undo')peRestore(pandoraEdit.history.pop());
 else if(b.dataset.pe==='reset'){peSnapshot();peRestore({angle:0,brightness:100,contrast:100,saturation:100,ratio:0,ratioLabel:'Livre',rect:{x:0,y:0,w:1,h:1}})}
 else if(b.dataset.pe==='save')peSave();
 else if(b.dataset.peTool)peTool(b.dataset.peTool);
 else if(b.dataset.peRatio!==undefined){peSnapshot();const s=pandoraEdit,label=b.dataset.peLabel;let ratio=Number(b.dataset.peRatio);if(ratio===-1){const rotated=s.angle%180!==0;ratio=rotated?s.image.naturalHeight/s.image.naturalWidth:s.image.naturalWidth/s.image.naturalHeight;}if(s.ratioLabel===label&&ratio>0&&label!=='1:1'&&label!=='Original'){ratio=1/s.ratio;b.textContent=label.split(':').reverse().join(':')}else{s.root.querySelectorAll('[data-pe-ratio]').forEach(x=>{x.textContent=x.dataset.peLabel});}s.ratioLabel=label;peRatio(ratio);s.root.querySelectorAll('[data-pe-ratio]').forEach(x=>x.classList.toggle('active',x===b))}
 else if(b.dataset.peRotate){peSnapshot();const state=pandoraEdit;state.angle=(state.angle+Number(b.dataset.peRotate)+360)%360;peDraw();if(state.ratioLabel==='Original'){const rotated=state.angle%180!==0;peRatio(rotated?state.image.naturalHeight/state.image.naturalWidth:state.image.naturalWidth/state.image.naturalHeight)}}
}
(function peInstall(){
 const header=$('imageViewerHeader');if(!header)return;
 const button=document.createElement('button');button.className='icon-button';button.id='ivEdit';button.setAttribute('aria-label','Editar imagem');button.title='Editar imagem';
 button.innerHTML=icon('edit');button.addEventListener('click',peOpen);
 header.insertBefore(button,$('ivMore'));
})();
