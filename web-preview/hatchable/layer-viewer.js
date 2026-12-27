/* Read-only layered document inspector; original Pandora controls. */
(function(){
 'use strict';
 const C=window.PandoraLayerDocument;if(!C)return;
 const viewer=document.getElementById('imageViewer'),stage=document.getElementById('imageViewerStage'),img=document.getElementById('imageViewerImage');
 const button=document.createElement('button');button.id='ivLayers';button.className='iv-layer-toggle hidden';button.setAttribute('aria-label','Camadas');button.setAttribute('aria-expanded','false');button.innerHTML=icon('layers')+'<span>Camadas</span>';viewer.append(button);
 const side=document.createElement('aside');side.id='ivLayerPanel';side.className='iv-layer-panel hidden';side.setAttribute('aria-label','Camadas do documento');
 side.innerHTML='<header><strong>Camadas</strong><button id="ivLayerClose" aria-label="Fechar camadas">×</button></header><div class="iv-layer-meta" id="ivLayerMeta"></div><div class="iv-layer-list" id="ivLayerList"></div><div class="iv-layer-actions"><button id="ivLayerReset">Restaurar</button><button id="ivLayerSolo">Isolar</button></div><p class="iv-layer-note" id="ivLayerNote" role="status"></p>';viewer.append(side);
 const get=id=>document.getElementById(id),list=get('ivLayerList'),note=get('ivLayerNote'),meta=get('ivLayerMeta');
 let m=null,token=0;
 const supported=f=>/\.(psd|psb|ipv)$/i.test(f?.name||'');
 function closeCanvas(c){if(c){c.width=1;c.height=1}}
 function show(open){if(!m)return;side.classList.toggle('hidden',!open);viewer.classList.toggle('iv-layer-open',open);button.setAttribute('aria-expanded',String(open));requestAnimationFrame(()=>{if(m&&imageViewerState){ivFit();ivApply()}})}
 function close(){
  token++;if(m){if(m.url)URL.revokeObjectURL(m.url);if(m.mergedUrl)URL.revokeObjectURL(m.mergedUrl);for(const c of m.bitmaps?.values()||[])closeCanvas(c);closeCanvas(m.canvas);m.controller?.abort()}
  m=null;side.classList.add('hidden');button.classList.add('hidden');viewer.classList.remove('iv-layer-open');button.setAttribute('aria-expanded','false');list.replaceChildren();meta.textContent='';note.textContent='';
 }
 function setNote(text){note.textContent=text||''}
 function controls(){get('ivLayerReset').disabled=!m?.ready;get('ivLayerSolo').disabled=!m?.ready||m.selected==null}
 function renderRows(){
  if(!m?.doc)return;list.replaceChildren();const byId=m.byId;
  for(const l of m.doc.layers){
   const row=document.createElement('div');row.className='iv-layer-row';row.dataset.id=String(l.id);row.style.setProperty('--depth',String(Math.min(5,l.depth||0)));row.classList.toggle('selected',l.id===m.selected);row.classList.toggle('muted',!C.visible(l,byId));
   const select=document.createElement('button');select.className='iv-layer-pick';select.dataset.select=String(l.id);select.setAttribute('aria-label','Selecionar '+l.name);select.setAttribute('aria-pressed',String(l.id===m.selected));
   const thumb=document.createElement('span');thumb.className='iv-layer-thumb';
   if(l.group)thumb.textContent='▱';else if(m.thumbs.has(l.id)){const image=document.createElement('img');image.src=m.thumbs.get(l.id);image.alt='';thumb.append(image)}else if(m.failed.has(l.id))thumb.textContent='–';
   const name=document.createElement('span');name.className='iv-layer-name';name.textContent=l.name;select.append(thumb,name);
   const eye=document.createElement('button');eye.className='iv-layer-eye';eye.dataset.eye=String(l.id);eye.innerHTML=icon(l.visible?'eye':'eyeoff');eye.setAttribute('aria-label',(l.visible?'Ocultar ':'Mostrar ')+l.name);eye.setAttribute('aria-pressed',String(l.visible));eye.disabled=!m.ready;
   row.append(select,eye);list.append(row)
  }
  controls();
 }
 function makeCanvas(w,h){const c=document.createElement('canvas');c.width=w;c.height=h;return c}
 async function pngPixels(bytes){const bmp=await createImageBitmap(new Blob([bytes],{type:'image/png'}));try{const c=makeCanvas(bmp.width,bmp.height),ctx=c.getContext('2d',{willReadFrequently:true});ctx.drawImage(bmp,0,0);const rgba=ctx.getImageData(0,0,c.width,c.height).data;closeCanvas(c);return {width:bmp.width,height:bmp.height,rgba}}finally{bmp.close()}}
 async function layerPixels(doc,layer){
  if(doc.format==='ipv'){const png=await pngPixels(layer.png);return layer.atlas?C.decodeIpvAtlas(layer,png.rgba):png}
  return C.decodeLayer(doc,layer);
 }
 function opacity(layer,byId){let a=1,l=layer;while(l){a*=l.opacity/255;l=byId.get(l.parent)}return a}
 function draw(state){
  const ctx=state.canvas.getContext('2d');ctx.clearRect(0,0,state.canvas.width,state.canvas.height);
  for(const l of [...state.doc.layers].reverse()){
   const bitmap=state.bitmaps.get(l.id);if(!bitmap||!C.visible(l,state.byId))continue;
   ctx.save();ctx.globalAlpha=opacity(l,state.byId);ctx.globalCompositeOperation=C.blendMode(l.blend);ctx.drawImage(bitmap,l.left*state.scale,l.top*state.scale,l.width*state.scale,l.height*state.scale);ctx.restore()
  }
 }
 function showCanvas(state){
  if(m!==state)return;
  state.composition=true;draw(state);const seq=++state.renderSeq;
  state.canvas.toBlob(blob=>{if(!blob||m!==state||state.renderSeq!==seq)return;const url=URL.createObjectURL(blob),previous=state.url;state.url=url;img.src=url;img.classList.remove('hidden');get('imageViewerFallback').classList.add('hidden');if(previous)URL.revokeObjectURL(previous)},'image/png');
 }
 function restore(){
  if(!m?.ready)return;
  for(const l of m.doc.layers)l.visible=m.initial.get(l.id);
  m.selected=null;m.solo=false;renderRows();
  if(m.mergedUrl){m.composition=true;img.src=m.mergedUrl;img.classList.remove('hidden');get('imageViewerFallback').classList.add('hidden');m.renderSeq++}
  else if(m.originalUrl&&m.originalLoaded){m.composition=false;img.src=m.originalUrl;m.renderSeq++}
  else showCanvas(m);
  report();
 }
 function report(){if(!m?.ready)return;const visible=m.doc.layers.filter(l=>!l.group&&C.visible(l,m.byId)).length;meta.textContent=m.doc.width+' × '+m.doc.height+' · '+visible+'/'+m.doc.layers.filter(l=>!l.group).length+' visíveis';setNote(m.warning||'Toque no olho para ocultar ou mostrar. O arquivo não é alterado.')}
 function selected(id){if(!m?.doc)return;m.selected=id;renderRows();list.querySelector('[data-select="'+id+'"]')?.focus({preventScroll:true})}
 async function readSource(file,controller){
  const local=typeof ivFile==='function'?ivFile(file):file.file;
  if(local){if(local.size>C.MAX_FILE)throw Error('Documento acima de 64 MiB.');return new Uint8Array(await local.arrayBuffer())}
  const url=window.PandoraLayerSource?.(file);if(!url)throw Error('Documento original indisponível.');
  const res=await fetch(url,{signal:controller.signal,cache:'no-store'});if(!res.ok)throw Error('Não foi possível acessar o documento.');
  const length=Number(res.headers.get('Content-Length'));if(length>C.MAX_FILE)throw Error('Documento acima de 64 MiB.');
  const bytes=new Uint8Array(await res.arrayBuffer());if(bytes.length>C.MAX_FILE)throw Error('Documento acima de 64 MiB.');return bytes;
 }
 async function attach(file,full){
  close();if(!supported(file))return;
  const state={controller:new AbortController(),file,bitmaps:new Map(),thumbs:new Map(),failed:new Set(),initial:new Map(),selected:null,renderSeq:0,composition:false,ready:false,originalUrl:full?.src,originalLoaded:false};m=state;const ver=token;
  button.classList.remove('hidden');show(true);meta.textContent='Lendo documento…';setNote('Carregando camadas reais do arquivo.');controls();
  full?.promise.then(()=>{if(m===state)state.originalLoaded=true}).catch(()=>{});
  try{
   const bytes=await readSource(file,state.controller);if(ver!==token)return;
   const doc=C.open(bytes);state.doc=doc;state.byId=new Map(doc.layers.map(l=>[l.id,l]));state.initial=new Map(doc.layers.map(l=>[l.id,l.visible]));
   state.scale=Math.min(1,1500/Math.max(doc.width,doc.height),Math.sqrt(1800000/(doc.width*doc.height)));
   state.canvas=makeCanvas(Math.max(1,Math.round(doc.width*state.scale)),Math.max(1,Math.round(doc.height*state.scale)));
   meta.textContent=doc.width+' × '+doc.height+' · '+doc.layers.length+' camadas';
   if(doc.merged){state.mergedUrl=URL.createObjectURL(new Blob([doc.merged],{type:'image/png'}));state.composition=true;img.src=state.mergedUrl;img.classList.remove('hidden');get('imageViewerFallback').classList.add('hidden')}
   renderRows();let total=0,retained=0;
   for(const l of doc.layers){
    if(m!==state)return;if(!l.raster)continue;const px=l.width*l.height,rw=Math.max(1,Math.round(l.width*state.scale)),rh=Math.max(1,Math.round(l.height*state.scale));
    if(total+px>C.MAX_DECODE_PIXELS||retained+rw*rh>12000000){state.failed.add(l.id);continue}
    try{
     const raster=await layerPixels(doc,l);if(m!==state)return;const temp=makeCanvas(raster.width,raster.height);
     temp.getContext('2d').putImageData(new ImageData(raster.rgba,raster.width,raster.height),0,0);
     const preview=makeCanvas(rw,rh);preview.getContext('2d').drawImage(temp,0,0,rw,rh);closeCanvas(temp);state.bitmaps.set(l.id,preview);
     const small=makeCanvas(72,72),ctx=small.getContext('2d'),ratio=Math.min(72/rw,72/rh);ctx.drawImage(preview,(72-rw*ratio)/2,(72-rh*ratio)/2,rw*ratio,rh*ratio);state.thumbs.set(l.id,small.toDataURL('image/png'));closeCanvas(small);total+=px;retained+=rw*rh;
    }catch(err){state.failed.add(l.id)}
    if(m===state){renderRows();await new Promise(r=>setTimeout(r,0))}
   }
   if(m!==state)return;
   state.ready=true;
   if(!doc.layers.length)state.warning='Nenhuma camada raster compatível neste documento.';
   else if(state.failed.size)state.warning=state.failed.size+' camada(s) não puderam ser decodificadas. A composição pode diferir.';
   else if(doc.warnings.length||doc.layers.some(l=>l.group&&l.opacity!==255))state.warning='Máscaras, efeitos, grupos ou modos especiais podem diferir da prévia original.';
   // Compare actual default composition to the saved IPV preview; warn for
   // unknown order, hidden-layer flags or blend modes instead of claiming fidelity.
   if(doc.format==='ipv'&&state.mergedUrl&&state.bitmaps.size){
    draw(state);try{
     const original=await createImageBitmap(new Blob([doc.merged],{type:'image/png'})),test=makeCanvas(state.canvas.width,state.canvas.height),t=test.getContext('2d',{willReadFrequently:true});
     t.drawImage(original,0,0,test.width,test.height);original.close();
     const a=t.getImageData(0,0,test.width,test.height).data,b=state.canvas.getContext('2d').getImageData(0,0,test.width,test.height).data;
     let delta=0;for(let i=0;i<a.length;i+=4){delta+=Math.abs(a[i+3]-b[i+3]);for(let j=0;j<3;j++)delta+=Math.abs(a[i+j]*a[i+3]/255-b[i+j]*b[i+3]/255)}
     closeCanvas(test);if(delta/a.length>1.5)state.warning='A composição das camadas IPV pode diferir da prévia original; ordem ou visibilidade não confirmadas.';
    }catch{}
   }
   if(m!==state)return;
   renderRows();report();if(!state.mergedUrl&&!state.originalLoaded&&state.bitmaps.size)showCanvas(state);
   // Free original packed bytes once all raster previews have been generated.
   for(const l of doc.layers){delete l.png;delete l.atlas;delete l.planes}delete doc.data;delete doc.merged;
  }catch(err){if(m===state){meta.textContent='Camadas indisponíveis';setNote(err.message||'Formato não suportado.');controls()}}
 }
 button.addEventListener('click',()=>show(side.classList.contains('hidden')));
 get('ivLayerClose').addEventListener('click',()=>show(false));
 get('ivLayerReset').addEventListener('click',restore);
 get('ivLayerSolo').addEventListener('click',()=>{
  if(!m?.ready||m.selected==null)return;
  const id=m.selected,selectedLayer=m.byId.get(id);if(m.solo){restore();return}
  const ancestors=new Set([id]);let p=m.byId.get(selectedLayer.parent);while(p){ancestors.add(p.id);p=m.byId.get(p.parent)}
  for(const l of m.doc.layers){let p=l,keep=ancestors.has(l.id);while(!keep&&p.parent!=null){if(p.parent===id)keep=true;p=m.byId.get(p.parent);if(!p)break}l.visible=keep}
  m.solo=true;renderRows();report();showCanvas(m)
 });
 list.addEventListener('click',event=>{
  const eye=event.target.closest('[data-eye]'),pick=event.target.closest('[data-select]');
  if(eye&&m?.ready){const l=m.byId.get(Number(eye.dataset.eye));l.visible=!l.visible;m.solo=false;renderRows();report();showCanvas(m)}
  else if(pick)selected(Number(pick.dataset.select))
 });
 window.PandoraLayerViewer={attach,close,supported,usingComposition:()=>!!m?.composition,back:()=>{if(m&&!side.classList.contains('hidden')){show(false);return true}return false}};
})();
