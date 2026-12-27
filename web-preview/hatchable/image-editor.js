/* Pandora Studio — independent, offline image editor. */
(function(){
 'use strict';
 const C=window.PandoraImageEditCore;
 if(!C)return;
 const el=document.createElement('section');
 el.id='pandoraImageEditor';el.className='pe-root hidden';el.setAttribute('aria-label','Editor de imagens Pandora');
 el.innerHTML='<header class="pe-head"><button id="peBack" class="pe-icon" aria-label="Fechar editor">‹</button><div class="pe-heading"><strong>Editar imagem</strong><span id="peFilename"></span></div><button id="peSave" class="pe-primary">Salvar cópia</button></header>'+
 '<div class="pe-action-bar"><button id="peUndo" aria-label="Desfazer">↶ <span>Desfazer</span></button><button id="peRedo" aria-label="Refazer">↷ <span>Refazer</span></button><button id="peCompare" aria-pressed="false">Comparar</button><span id="peSize"></span></div>'+
 '<main id="peStage" class="pe-stage"><div id="peFrame" class="pe-preview"><canvas id="peCanvas" aria-label="Prévia da edição"></canvas><div id="peCrop" class="pe-crop hidden"><i data-handle="nw"></i><i data-handle="ne"></i><i data-handle="sw"></i><i data-handle="se"></i></div><div id="peLayerMarker" class="pe-layer-marker hidden"></div></div><div id="peLoading" class="pe-loading">Carregando imagem…</div></main>'+
 '<section class="pe-workbench"><nav id="peTools" class="pe-tools" aria-label="Ferramentas"></nav><div id="pePanel" class="pe-panel hidden"></div><div id="peToolActions" class="pe-tool-actions hidden"><button id="peCancelTool">Cancelar ajuste</button><button id="peApplyTool" class="pe-primary">Aplicar</button></div></section>'+
 '<p id="peStatus" class="pe-status" role="status"></p><div id="peDialog" class="pe-dialog hidden"><div class="pe-dialog-card" id="peDialogCard"></div></div><input type="file" id="peStickerFile" accept="image/png,image/jpeg,image/webp" hidden>';
 document.getElementById('app').append(el);
 const $e=id=>document.getElementById(id);
 const stage=$e('peStage'),canvas=$e('peCanvas'),frame=$e('peFrame'),panel=$e('pePanel'),cropBox=$e('peCrop'),marker=$e('peLayerMarker'),dialog=$e('peDialog'),card=$e('peDialogCard');
 const tools=[['crop','Recortar','squarecrop'],['filters','Filtros','image'],['adjust','Ajustar','settings'],['focus','Foco','eye'],['stickers','Adesivos','image'],['text','Texto','edit'],['overlay','Texturas','image'],['brush','Pincel','edit'],['layers','Camadas','layers'],['frame','Moldura','squarecrop'],['resize','Tamanho','size']];
 const labels={brightness:'Brilho',exposure:'Exposição',contrast:'Contraste',saturation:'Saturação',temperature:'Temperatura',tint:'Matiz verde/magenta',gamma:'Gama',shadows:'Sombras',highlights:'Realces',whites:'Brancos',blacks:'Pretos',clarity:'Claridade',sharpness:'Nitidez',vignette:'Vinheta'};
 const overlays={none:'Sem textura',warm:'Luz dourada',cool:'Luz fria',paper:'Papel',grain:'Grão',rain:'Chuva',fade:'Desbotado'};
 const blendModes={'normal':'Normal','multiply':'Multiplicar','screen':'Clarear','soft-light':'Luz suave','overlay':'Sobrepor','darken':'Escurecer','lighten':'Clarear áreas'};
 const fontChoices=['sans-serif','serif','monospace','Georgia','cursive'];
 const fontNames=['Sans','Serif','Mono','Georgia','Cursiva'];
 const emoji=['★','♥','✦','☀','☾','⚡','✓','✿','☁','❄','☺','✧'];
 const imageCache=new Map();
 const iconForEditor=(name)=>typeof icon==='function'?icon(name):'';
 const escapeText=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const uid=()=>Date.now().toString(36)+'-'+Math.random().toString(36).slice(2,8);
 let e=null,sequence=0,queued=false,gesture=null,cacheKey='',baseCanvas=null;
 const status=(message,error=false)=>{$e('peStatus').textContent=message||'';$e('peStatus').classList.toggle('error',error)};
 const canWork=()=>e&&e.image&&!e.busy;
 function scratch(w,h){const c=document.createElement('canvas');c.width=w;c.height=h;return c}
 function freeCanvas(c){if(c){c.width=1;c.height=1}}
 function displayDims(c,container){
  const w=Math.max(1,container.clientWidth-24),h=Math.max(1,container.clientHeight-24);
  const k=Math.min(w/c.width,h/c.height);
  frame.style.width=Math.max(1,c.width*k)+'px';frame.style.height=Math.max(1,c.height*k)+'px';
 }
 function baseGeometry(image,s,ctx,w,h,full){
  const iw=image.naturalWidth||image.width,ih=image.naturalHeight||image.height;
  const g=C.geometry(iw,ih,s,full),c=g.crop,b=g.box;
  ctx.save();ctx.scale(w/(b.width*c.w),h/(b.height*c.h));ctx.translate(-b.width*c.x,-b.height*c.y);
  ctx.translate(b.width/2,b.height/2);ctx.rotate((s.rotation+s.straighten)*Math.PI/180);
  ctx.scale(s.flipX?-1:1,s.flipY?-1:1);
  ctx.drawImage(image,-iw/2,-ih/2,iw,ih);ctx.restore();
 }
 function applyFocus(target,s){
  const f=s.focus;if(f.mode==='none'||f.strength<=0)return;
  const w=target.width,h=target.height,k=Math.max(.025,Math.min(.55,1/(1+f.strength*.26)));
  const tiny=scratch(Math.max(2,Math.round(w*k)),Math.max(2,Math.round(h*k)));
  const t=tiny.getContext('2d');t.imageSmoothingEnabled=true;t.imageSmoothingQuality='high';t.drawImage(target,0,0,tiny.width,tiny.height);
  const blurredSize=C.fit(w,h,1100,900000),b=scratch(blurredSize.width,blurredSize.height),bc=b.getContext('2d');
  bc.imageSmoothingQuality='high';bc.drawImage(tiny,0,0,b.width,b.height);freeCanvas(tiny);
  if(f.mode!=='gaussian'){
   const bw=b.width,bh=b.height,cx=f.x*bw,cy=f.y*bh,r=Math.max(6,Math.min(bw,bh)*f.radius/100);
   bc.globalCompositeOperation='destination-in';
   let mask;
   if(f.mode==='radial'){mask=bc.createRadialGradient(cx,cy,r*.35,cx,cy,r);mask.addColorStop(0,'transparent');mask.addColorStop(1,'black')}
   else{
    const a=f.angle*Math.PI/180,dx=Math.cos(a)*r,dy=Math.sin(a)*r;
    mask=bc.createLinearGradient(cx-dx,cy-dy,cx+dx,cy+dy);
    if(f.mode==='linear'){mask.addColorStop(0,'transparent');mask.addColorStop(.5,'transparent');mask.addColorStop(1,'black')}
    else{mask.addColorStop(0,'black');mask.addColorStop(.35,'transparent');mask.addColorStop(.65,'transparent');mask.addColorStop(1,'black')}
   }
   bc.fillStyle=mask;bc.fillRect(0,0,b.width,b.height);
  }
  const ctx=target.getContext('2d');ctx.save();ctx.globalCompositeOperation='source-atop';ctx.drawImage(b,0,0,w,h);ctx.restore();freeCanvas(b);
 }
 function applyOverlay(target,s){
  const o=s.overlay;if(o.mode==='none'||o.strength===0)return;
  const ctx=target.getContext('2d'),w=target.width,h=target.height;
  // Deterministic procedural textures, not copies of any proprietary LUTs or artwork.
  const image=ctx.getImageData(0,0,w,h),d=image.data,amount=o.strength/100;
  const blend=(a,b)=>o.blend==='multiply'?a*b/255:o.blend==='screen'?255-(255-a)*(255-b)/255:o.blend==='darken'?Math.min(a,b):o.blend==='lighten'?Math.max(a,b):o.blend==='overlay'?(a<128?2*a*b/255:255-2*(255-a)*(255-b)/255):o.blend==='soft-light'?a+(2*b/255-1)*(a*(255-a)/255):b;
  for(let i=0,p=0;i<d.length;i+=4,p++){
   if(!d[i+3])continue;
   const x=(p%w)/w,y=Math.floor(p/w)/h,n=((Math.imul(p+917,1103515245)>>>17)&255)/255;
   let r=128,g=128,b=128,alpha=amount;
   if(o.mode==='warm'){r=255;g=171;b=81;alpha*=Math.max(0,1-Math.hypot(x*.9,y*.9)/1.15)}
   else if(o.mode==='cool'){r=84;g=159;b=238;alpha*=Math.max(0,1-Math.hypot((1-x)*.9,y*.9)/1.15)}
   else if(o.mode==='paper'){r=206+n*35;g=193+n*32;b=161+n*28;alpha*=.55}
   else if(o.mode==='grain'){r=g=b=n*255;alpha*=.38}
   else if(o.mode==='rain'){r=176;g=202;b=225;alpha*=((Math.floor(x*w-y*h*.3)%23+23)%23<2&&n>.30)?.38:.035}
   else if(o.mode==='fade'){r=231;g=207;b=175;alpha*=.28}
   d[i]=d[i]+(blend(d[i],r)-d[i])*alpha;
   d[i+1]=d[i+1]+(blend(d[i+1],g)-d[i+1])*alpha;
   d[i+2]=d[i+2]+(blend(d[i+2],b)-d[i+2])*alpha;
  }
  ctx.putImageData(image,0,0);
 }
 function renderBase(s,w,h,full){
  const out=scratch(w,h),ctx=out.getContext('2d',{willReadFrequently:true});ctx.imageSmoothingQuality='high';
  baseGeometry(e.image,s,ctx,w,h,full);
  const a=C.combined(s);if(C.adjustKeys.some(k=>a[k])){
   const data=ctx.getImageData(0,0,w,h);C.pixels(data.data,w,h,a);ctx.putImageData(data,0,0);
  }
  applyFocus(out,s);applyOverlay(out,s);
  return out;
 }
 function drawLayer(ctx,layer,w,h){
  if(layer.visible===false)return;
  const min=Math.min(w,h);ctx.save();ctx.globalAlpha=layer.opacity/100;
  if(layer.type==='brush'){
   const pts=layer.points;if(pts.length){
    ctx.strokeStyle=layer.color;ctx.fillStyle=layer.color;ctx.lineWidth=Math.max(1,layer.size*min/100);ctx.lineCap='round';ctx.lineJoin='round';
    if(layer.hardness<100){ctx.shadowColor=layer.color;ctx.shadowBlur=ctx.lineWidth*(100-layer.hardness)/200;ctx.globalAlpha*=.4+layer.hardness*.006}
    ctx.beginPath();ctx.moveTo(pts[0].x*w,pts[0].y*h);for(let i=1;i<pts.length;i++)ctx.lineTo(pts[i].x*w,pts[i].y*h);
    if(pts.length===1){ctx.arc(pts[0].x*w,pts[0].y*h,ctx.lineWidth/2,0,Math.PI*2);ctx.fill()}else ctx.stroke()
   }
  }else{
   ctx.translate(layer.x*w,layer.y*h);ctx.rotate(layer.angle*Math.PI/180);const sz=Math.max(1,layer.size*min/100);
   if(layer.type==='image'){
    const im=imageCache.get(layer.asset);if(im){const scale=sz/Math.max(im.naturalWidth,im.naturalHeight),iw=im.naturalWidth*scale,ih=im.naturalHeight*scale;ctx.scale(layer.flipX?-1:1,layer.flipY?-1:1);if('filter' in ctx)ctx.filter='brightness('+Math.max(0,1+(layer.brightness||0)/100)+') contrast('+Math.max(0,1+(layer.contrast||0)/100)+') saturate('+Math.max(0,1+(layer.saturation||0)/100)+')';ctx.drawImage(im,-iw/2,-ih/2,iw,ih)}
   }else{
    ctx.font=(layer.bold?'bold ':'')+Math.round(sz)+'px '+(layer.font||'sans-serif');ctx.textAlign=layer.align||'center';ctx.textBaseline='middle';
    const lines=String(layer.text||'').split('\n').slice(0,10),lh=sz*1.16;
    let widest=0;for(const line of lines)widest=Math.max(widest,ctx.measureText(line).width);
    if(layer.background&&layer.background!=='none'){
     ctx.fillStyle=layer.background;const left=ctx.textAlign==='left'?0:ctx.textAlign==='right'?-widest:-widest/2;
     ctx.fillRect(left-sz*.18,-lines.length*lh/2-sz*.05,widest+sz*.36,lines.length*lh+sz*.1);
    }
    ctx.fillStyle=layer.color||'#ffffff';for(let i=0;i<lines.length;i++)ctx.fillText(lines[i],0,(i-(lines.length-1)/2)*lh);
   }
  }
  ctx.restore();
 }
 function composite(out,base,s,full){
  const ctx=out.getContext('2d');ctx.clearRect(0,0,out.width,out.height);ctx.drawImage(base,0,0);
  if(full)return;
  finishLayers(out,s);
 }
 function finishLayers(out,s){
  const ctx=out.getContext('2d');
  for(const layer of s.layers)drawLayer(ctx,layer,out.width,out.height);
  if(s.frame.width>0){const border=Math.max(1,Math.min(out.width,out.height)*s.frame.width/100),w=out.width,h=out.height;ctx.fillStyle=s.frame.color;ctx.fillRect(0,0,w,border);ctx.fillRect(0,h-border,w,border);ctx.fillRect(0,0,border,h);ctx.fillRect(w-border,0,border,h)}
 }
 function visual(){
  if(!e?.image)return;
  const iw=e.image.naturalWidth,ih=e.image.naturalHeight,full=e.compare||e.tool==='crop';
  const s=e.compare?C.state():e.s,g=C.geometry(iw,ih,s,full),dim=C.fit(g.width,g.height);
  const key=JSON.stringify([s.rotation,s.straighten,s.flipX,s.flipY,full?null:s.crop,full?null:s.resize,s.adjust,s.filter,s.filterStrength,s.focus,s.overlay,dim.width,dim.height,full]);
  if(!baseCanvas||cacheKey!==key){freeCanvas(baseCanvas);baseCanvas=renderBase(s,dim.width,dim.height,full);cacheKey=key}
  if(canvas.width!==dim.width||canvas.height!==dim.height){canvas.width=dim.width;canvas.height=dim.height}
  composite(canvas,baseCanvas,s,full);displayDims(canvas,stage);
  const crop=e.s.crop;cropBox.classList.toggle('hidden',!(!e.compare&&e.tool==='crop'));
  cropBox.style.left=crop.x*100+'%';cropBox.style.top=crop.y*100+'%';cropBox.style.width=crop.w*100+'%';cropBox.style.height=crop.h*100+'%';
  const layer=selectedLayer();marker.classList.toggle('hidden',!(layer&&!full&&layer.type!=='brush'&&e.tool==='layers'));
  if(layer&&layer.type!=='brush'){marker.style.left=layer.x*100+'%';marker.style.top=layer.y*100+'%';marker.style.width=Math.max(20,Math.min(frame.clientWidth,frame.clientHeight)*layer.size/100)+'px';marker.style.height=marker.style.width;marker.style.transform='translate(-50%,-50%) rotate('+layer.angle+'deg)'}
  updateSize();
 }
 function schedule(){
  if(queued)return;queued=true;requestAnimationFrame(()=>{queued=false;try{visual()}catch(err){status('Falha ao processar a imagem. Reduza o tamanho ou tente outro formato.',true)}});
 }
 function dims(){return C.geometry(e.image.naturalWidth,e.image.naturalHeight,e.s)}
 function updateSize(){if(!e?.image)return;const g=dims();$e('peSize').textContent=g.width+' × '+g.height;$e('peSize').classList.toggle('error',!C.safeSize(g.width,g.height))}
 function sync(){
  if(!e)return;$e('peUndo').disabled=!canWork()||!e.history.canUndo();$e('peRedo').disabled=!canWork()||!e.history.canRedo();$e('peSave').disabled=!canWork();$e('peCompare').disabled=!canWork();
  $e('peCompare').setAttribute('aria-pressed',String(e.compare));updateSize();
 }
 function commit(){if(!e)return;e.history.commit(e.s);sync()}
 function change(fn,redrawPanel=false,live=false){if(!canWork())return;fn(e.s);e.compare=false;sync();schedule();if(!live)commit();if(redrawPanel)renderPanel()}
 function historyStep(way){if(!canWork())return;commit();if(e.history[way]()){e.s=C.copy(e.history.read());e.compare=false;if(!selectedLayer())e.selected=null;renderPanel();sync();schedule()}}
 function toolChrome(){
  const home=e.tool==='home';panel.classList.toggle('hidden',home);$e('peToolActions').classList.toggle('hidden',home);
  el.classList.toggle('pe-home',home);$e('peTools').querySelectorAll('button').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.tool===e.activeTool)));
 }
 function finishTool(cancel=false){
  if(!e||!canWork())return;
  if(cancel&&e.toolSnapshot){e.history.restore(e.toolSnapshot);e.s=C.copy(e.history.read());e.ratio='free';if(!selectedLayer())e.selected=null}
  else commit();
  e.tool='home';e.activeTool='home';e.toolSnapshot=null;e.compare=false;toolChrome();renderPanel();sync();schedule();
 }
 function selectTool(tool){
  if(!canWork())return;
  if(e.tool!=='home')finishTool(false);
  commit();e.toolSnapshot=e.history.snapshot();e.activeTool=tool;e.tool=(tool==='text'||tool==='stickers')?'layers':tool;e.compare=false;
  toolChrome();renderPanel();if(tool==='text'&&selectedLayer()?.type!=='text')addLayer('text',{text:'Seu texto',size:8});schedule();
 }
 function drawButtons(items,action,selected){return '<div class="pe-chips">'+items.map(([key,name])=>'<button data-action="'+action+'" data-value="'+escapeText(key)+'" aria-pressed="'+(String(key)===String(selected))+'">'+escapeText(name)+'</button>').join('')+'</div>'}
 function slider(path,label,v,min,max,step=1,suffix=''){
  return '<label class="pe-slider"><span>'+escapeText(label)+'<output>'+escapeText(v)+suffix+'</output></span><input data-setting="'+path+'" type="range" min="'+min+'" max="'+max+'" step="'+step+'" value="'+v+'" aria-label="'+escapeText(label)+'" data-suffix="'+suffix+'"></label>';
 }
 function color(path,label,value){return '<label class="pe-field pe-color"><span>'+label+'</span><input type="color" data-setting="'+path+'" value="'+escapeText(value)+'" aria-label="'+escapeText(label)+'"></label>'}
 function select(path,label,choices,value){return '<label class="pe-field"><span>'+label+'</span><select data-setting="'+path+'" aria-label="'+escapeText(label)+'">'+choices.map(([key,name])=>'<option value="'+escapeText(key)+'" '+(String(key)===String(value)?'selected':'')+'>'+escapeText(name)+'</option>').join('')+'</select></label>'}
 function action(id,label){return '<button data-action="'+id+'">'+escapeText(label)+'</button>'}
 function title(label,button=''){return '<div class="pe-panel-heading"><strong>'+escapeText(label)+'</strong>'+button+'</div>'}
 function selectedLayer(){return e?.s.layers.find(l=>l.id===e.selected)}
 function layerPanel(){
  const s=e.s,l=selectedLayer();
  let html=title('Elementos')+'<div class="pe-chips">'+action('add-text','Adicionar texto')+action('import-sticker','Importar imagem')+'</div>'+
   '<div class="pe-stickers">'+emoji.map(x=>'<button data-action="sticker" data-value="'+x+'" aria-label="Adicionar símbolo '+x+'">'+x+'</button>').join('')+'</div>';
  if(s.layers.length)html+='<div class="pe-layers">'+s.layers.slice().reverse().map((x,i)=>'<button data-action="select-layer" data-value="'+x.id+'" aria-pressed="'+(x.id===e.selected)+'">'+escapeText(x.type==='brush'?'Traço '+(s.layers.length-i):x.type==='image'?'Imagem':(x.text||'Texto').slice(0,32))+'</button>').join('')+'</div>';
  if(!l)return html+'<p class="pe-note">Adicione um elemento para posicionar e personalizar.</p>';
  html+='<div class="pe-chips">'+action('layer-up','Subir')+action('layer-down','Descer')+action('layer-toggle',l.visible===false?'Mostrar':'Ocultar')+action('layer-duplicate','Duplicar')+action('layer-delete','Excluir')+'</div>';
  if(l.type==='brush')return html+slider('layer.opacity','Opacidade',l.opacity,0,100,1,'%')+color('layer.color','Cor do traço',l.color);
  if(l.type==='text'||l.type==='sticker')html+='<label class="pe-field"><span>Texto</span><textarea maxlength="240" data-setting="layer.text" rows="2" aria-label="Texto do elemento">'+escapeText(l.text)+'</textarea></label>'+
   color('layer.color','Cor',l.color)+select('layer.font','Fonte',fontChoices.map((f,i)=>[f,fontNames[i]]),l.font)+select('layer.align','Alinhamento',[['left','Esquerda'],['center','Centro'],['right','Direita']],l.align)+
   '<div class="pe-chips">'+action('layer-bold',l.bold?'Remover negrito':'Negrito')+action('layer-background',l.background==='none'?'Adicionar fundo':'Remover fundo')+'</div>'+
   (l.background!=='none'?color('layer.background','Fundo',l.background):'');
  if(l.type==='image')html+='<div class="pe-chips">'+action('layer-flip-x','Espelhar H')+action('layer-flip-y','Espelhar V')+action('replace-sticker','Substituir imagem')+'</div>'+slider('layer.brightness','Brilho da imagem',l.brightness||0,-100,100)+slider('layer.contrast','Contraste da imagem',l.contrast||0,-100,100)+slider('layer.saturation','Saturação da imagem',l.saturation||0,-100,100);
  return html+slider('layer.size','Tamanho',l.size,2,100,1,'%')+slider('layer.angle','Rotação',l.angle,-180,180,1,'°')+slider('layer.opacity','Opacidade',l.opacity,0,100,1,'%')+slider('layer.x','Posição horizontal',Math.round(l.x*100),0,100,1,'%')+slider('layer.y','Posição vertical',Math.round(l.y*100),0,100,1,'%')+'<p class="pe-note">Arraste o elemento diretamente na imagem.</p>';
 }
 function filterCards(){
  if(!e.filterThumbnails){
   const size=C.fit(e.image.naturalWidth,e.image.naturalHeight,112,12544),sample=scratch(size.width,size.height),ctx=sample.getContext('2d',{willReadFrequently:true});
   ctx.drawImage(e.image,0,0,sample.width,sample.height);
   const raw=ctx.getImageData(0,0,sample.width,sample.height);e.filterThumbnails={};
   for(const id of Object.keys(C.filters)){
    const p=ctx.createImageData(sample.width,sample.height);p.data.set(raw.data);
    C.pixels(p.data,p.width,p.height,C.combined({...C.state(),filter:id}));ctx.putImageData(p,0,0);
    e.filterThumbnails[id]=sample.toDataURL('image/png');
   }
   freeCanvas(sample);
  }
  return '<div class="pe-filter-grid">'+Object.entries(C.filters).map(([id,p])=>'<button data-action="filter" data-value="'+id+'" aria-pressed="'+(e.s.filter===id)+'"><img src="'+e.filterThumbnails[id]+'" alt=""><span>'+escapeText(p.label)+'</span></button>').join('')+'</div>';
 }
 function renderPanel(){
  if(!e?.image){panel.innerHTML='';return}
  const s=e.s,g=dims();
  if(e.tool==='home'){panel.innerHTML='';return}
  if(e.tool==='crop'){
   panel.innerHTML=title('Recorte e transformação',action('reset-geometry','Redefinir'))+
    drawButtons([['free','Livre'],['1','1:1'],['1.333333333','4:3'],['1.5','3:2'],['1.777777778','16:9'],['0.8','4:5'],['0.5625','9:16'],['0.75','3:4'],['0.666666667','2:3'],['1.25','5:4']],'ratio',e.ratio)+
    '<div class="pe-chips">'+action('left','↶ 90°')+action('right','↷ 90°')+action('flip-x','Espelhar H')+action('flip-y','Espelhar V')+action('ratio-swap','Alternar orientação')+'</div>'+
    slider('straighten','Endireitar',s.straighten,-45,45,1,'°')+
    '<p class="pe-note">Arraste o quadro ou seus cantos. O recorte é aplicado na exportação.</p>';
  }else if(e.tool==='adjust'){
   panel.innerHTML=title('Ajustes',action('reset-adjust','Redefinir'))+C.adjustKeys.map(k=>slider('adjust.'+k,labels[k],s.adjust[k],-100,100)).join('');
  }else if(e.tool==='filters'){
   panel.innerHTML=title('Filtros')+filterCards()+slider('filterStrength','Intensidade',s.filterStrength,0,100,1,'%');
  }else if(e.tool==='focus'){
   panel.innerHTML=title('Desfoque seletivo')+drawButtons([['none','Desligado'],['gaussian','Total'],['radial','Radial'],['linear','Linear'],['mirrored','Espelhado']],'focus',s.focus.mode)+
    slider('focus.strength','Intensidade',s.focus.strength,0,100,1,'%')+(s.focus.mode!=='gaussian'&&s.focus.mode!=='none'?slider('focus.radius','Área nítida',s.focus.radius,8,100,1,'%')+slider('focus.x','Centro X',Math.round(s.focus.x*100),0,100,1,'%')+slider('focus.y','Centro Y',Math.round(s.focus.y*100),0,100,1,'%')+(s.focus.mode!=='radial'?slider('focus.angle','Ângulo',s.focus.angle,-180,180,1,'°'):'')+'<p class="pe-note">Toque na imagem para mover a área de foco.</p>':'');
  }else if(e.tool==='layers'){panel.innerHTML=layerPanel()}
  else if(e.tool==='brush'){
   panel.innerHTML=title('Desenho livre',action('clear-brush','Limpar traços'))+color('brush.color','Cor do pincel',e.brush.color)+
    slider('brush.size','Espessura',e.brush.size,.2,12,.2,'%')+slider('brush.hardness','Dureza',e.brush.hardness,0,100,1,'%')+
    slider('brush.opacity','Opacidade',e.brush.opacity,5,100,1,'%')+'<p class="pe-note">Desenhe sobre a imagem. Cada traço pode ser desfeito ou editado como elemento.</p>';
  }else if(e.tool==='overlay'){
   panel.innerHTML=title('Texturas originais')+drawButtons(Object.entries(overlays),'overlay',s.overlay.mode)+slider('overlay.strength','Intensidade',s.overlay.strength,0,100,1,'%')+select('overlay.blend','Mesclagem',Object.entries(blendModes),s.overlay.blend);
  }else if(e.tool==='frame'){
   panel.innerHTML=title('Moldura')+slider('frame.width','Espessura',s.frame.width,0,20,.5,'%')+color('frame.color','Cor',s.frame.color);
  }else if(e.tool==='resize'){
   panel.innerHTML=title('Dimensões de saída',action('resize-reset','Original'))+
    '<div class="pe-size-fields"><label>Largura (px)<input id="peWidth" type="number" min="1" max="'+C.MAX_SIDE+'" value="'+g.width+'"></label><label>Altura (px)<input id="peHeight" type="number" min="1" max="'+C.MAX_SIDE+'" value="'+g.height+'"></label></div>'+
    '<label class="pe-field"><span>Manter proporção</span><input id="peAspect" type="checkbox" '+(e.aspect?'checked':'')+'></label><div class="pe-chips">'+action('resize-apply','Aplicar tamanho')+action('resize-fit','Ajustar ao limite')+'</div><p class="pe-note">A saída mantém a resolução original por padrão. Limite de '+(C.MAX_PIXELS/1e6)+' MP e '+C.MAX_SIDE+' px por lado.</p>';
  }
 }
 function addLayer(type,extra={}){
  if(e.s.layers.length>=80){status('Limite de 80 elementos por edição.',true);return}
  const layer={id:uid(),type,x:.5,y:.5,size:type==='text'?8:18,angle:0,opacity:100,color:'#ffffff',font:'sans-serif',align:'center',bold:false,background:'none',visible:true,...extra};
  if(type==='image'&&imageCache.size>8){status('Limite de imagens adicionais atingido.',true);return}
  change(s=>{s.layers.push(layer);e.selected=layer.id},true);return layer;
 }
 function numericInput(target,key){
  if(target.type==='range'||target.type==='number')return Number(target.value);
  if(target.type==='checkbox')return target.checked;
  return target.value;
 }
 function updateSetting(target,live){
  const key=target.dataset.setting;if(!key||!canWork())return;
  let value=numericInput(target,key);if(typeof value==='number'&&!Number.isFinite(value))return;
  const output=target.closest('.pe-slider')?.querySelector('output');if(output)output.textContent=value+(target.dataset.suffix||'');
  const [group,prop]=key.split('.');
  if(group==='brush'){e.brush[prop]=value;return}
  if(group==='layer'){
   const layer=selectedLayer();if(!layer)return;
   if(prop==='x'||prop==='y')value/=100;
   change(()=>{layer[prop]=value},false,live);return;
  }
  if(group==='focus'&&(prop==='x'||prop==='y'))value/=100;
  change(s=>{if(prop)s[group][prop]=value;else s[group]=value;if(group==='straighten'){s.crop=C.emptyCrop();s.resize=null;e.ratio='free'}},false,live);
 }
 function dialogShow(html){card.innerHTML=html;dialog.classList.remove('hidden');card.querySelector('input,button,select')?.focus()}
 function dialogHide(){if(!e?.busy){dialog.classList.add('hidden');card.innerHTML=''}}
 function filename(file,ext){const stem=String(file.name||'imagem').replace(/\.[^.]+$/,'').replace(/[\\/:\u0000\r\n]/g,'_');return (stem.slice(0,215)||'imagem')+'_editada.'+ext}
 function outputName(name,ext){return String(name).trim().replace(/\.(?:jpg|jpeg|png|webp)$/i,'')+'.'+ext}
 function blobFromCanvas(c,mime,quality){return new Promise((resolve,reject)=>c.toBlob(b=>b&&b.type===mime?resolve(b):reject(Error('Formato de saída não disponível neste dispositivo.')),mime,quality))}
 function exportDialog(){
  if(!canWork())return;commit();const g=dims();if(!C.safeSize(g.width,g.height)){selectTool('resize');status('A imagem excede o limite de resolução. Ajuste o tamanho antes de exportar.',true);return}
  const native=typeof window.PandoraSaveEditedImage==='function',sourceFolder=native&&e.file.path?.length;
  dialogShow('<h2>Salvar uma cópia</h2><p class="pe-note">O arquivo original será preservado. '+g.width+' × '+g.height+' px.</p><label>Nome<input id="peOutputName" maxlength="230" value="'+escapeText(filename(e.file,'png'))+'"></label>'+
   '<label>Formato<select id="peOutputFormat"><option value="png">PNG · preserva transparência</option><option value="jpg">JPEG · fundo branco</option><option value="webp">WebP</option></select></label>'+
   '<label>Qualidade <output id="peQualityValue">92%</output><input id="peQuality" type="range" min="10" max="100" value="92" aria-label="Qualidade" disabled></label>'+
   (native?'<label>Destino<select id="peDestination">'+(sourceFolder?'<option value="source">Pasta da imagem</option>':'')+'<option value="pictures">Pictures/Pandora/Editadas</option></select></label>':'<p class="pe-note">O navegador fará o download do arquivo.</p>')+
   '<p id="peSaveProgress" role="status"></p><div class="pe-dialog-actions"><button data-dialog="cancel">Cancelar</button><button class="pe-primary" data-dialog="export">Salvar</button></div>');
 }
 async function exportImage(){
  if(!canWork())return;const model=e,g=dims(),ext=$e('peOutputFormat').value,mime=ext==='jpg'?'image/jpeg':'image/'+ext;
  const name=outputName($e('peOutputName').value,ext);
  if(!name||name.startsWith('.')||name.length>255||/[\\/:\u0000\r\n]/.test(name)){status('Informe um nome válido para a cópia.',true);$e('peSaveProgress').textContent='Nome inválido.';return}
  const quality=Number($e('peQuality').value)/100,destination=$e('peDestination')?.value||'pictures';
  model.busy=true;sync();card.querySelectorAll('button,input,select').forEach(x=>x.disabled=true);$e('peSaveProgress').textContent='Renderizando na resolução de saída…';
  let base=null,result=null;
  try{
   await new Promise(r=>setTimeout(r,40));
   if(!C.safeSize(g.width,g.height))throw Error('Resolução acima do limite seguro.');
   result=renderBase(model.s,g.width,g.height,false);finishLayers(result,model.s);
   if(ext==='jpg'){const ctx=result.getContext('2d');ctx.globalCompositeOperation='destination-over';ctx.fillStyle='#ffffff';ctx.fillRect(0,0,g.width,g.height);ctx.globalCompositeOperation='source-over'}
   const blob=await blobFromCanvas(result,mime,quality);freeCanvas(result);result=null;
   if(typeof window.PandoraSaveEditedImage==='function'){
    $e('peSaveProgress').textContent='Gravando cópia…';
    const response=await window.PandoraSaveEditedImage({file:model.file,name,mime,blob,width:g.width,height:g.height,destination},msg=>{if($e('peSaveProgress'))$e('peSaveProgress').textContent=msg});
    if(!response?.ok)throw Error(response?.message||'Não foi possível salvar a cópia.');
    status(response.message||'Cópia salva.');
   }else{
    const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download=name;document.body.append(a);a.click();a.remove();setTimeout(()=>URL.revokeObjectURL(url),10000);status('Download da cópia iniciado.');
   }
   model.saved=JSON.stringify(model.s);model.busy=false;dialogHide();finishTool(false);
  }catch(err){status(err.message||'Falha ao exportar.',true);if($e('peSaveProgress'))$e('peSaveProgress').textContent=err.message||'Falha ao exportar.';card.querySelectorAll('button,input,select').forEach(x=>x.disabled=false);if($e('peQuality'))$e('peQuality').disabled=ext==='png'}
  finally{freeCanvas(base);freeCanvas(result);model.busy=false;sync()}
 }
 function closeNow(){
  if(!e)return;sequence++;e=null;gesture=null;freeCanvas(baseCanvas);baseCanvas=null;cacheKey='';freeCanvas(canvas);imageCache.clear();
  dialog.classList.add('hidden');card.innerHTML='';el.classList.add('hidden');status('');panel.innerHTML='';
  if(typeof imageViewerState!=='undefined'&&imageViewerState){ivSetControls(true)}
 }
 function back(){
  if(!e)return false;
  if(e.busy){status('Aguarde o salvamento terminar.');return true}
  if(!dialog.classList.contains('hidden')){dialogHide();return true}
  if(e.image&&e.tool!=='home'){finishTool(true);return true}
  if(e.image&&JSON.stringify(e.s)!==e.saved){dialogShow('<h2>Sair da edição?</h2><p>Há alterações que ainda não foram salvas nesta sessão.</p><div class="pe-dialog-actions"><button data-dialog="cancel">Continuar</button><button data-dialog="discard">Descartar</button><button class="pe-primary" data-dialog="save">Salvar cópia</button></div>')}
  else closeNow();return true;
 }
 async function open(file,source){
  if(e)return false;if(!file)return false;
  const ext=String(file.name||'').split('.').pop().toLowerCase();
  // Native PSD and RPG Maker previews may be rasterized/scaled; do not silently
  // treat them as editable originals. Animated images export a single frame.
  if(['psd','psb','ipv','svg','svgz','rpgmvp','png_'].includes(ext)){
   (typeof ivToast==='function'&&typeof imageViewerState!=='undefined'&&imageViewerState?ivToast:toast)('Este formato ainda não tem edição raster de resolução original.');return false;
  }
  let src=source;
  try{if(!src)src=typeof ivSrc==='function'?ivSrc(file):null}catch(err){}
  if(!src){(typeof imageViewerState!=='undefined'&&imageViewerState?ivToast:toast)('Não foi possível acessar a imagem original.');return false}
  const initial=C.state(),token=++sequence;
  e={file:{...file,path:[...(file.path||[])]},image:null,s:initial,saved:JSON.stringify(initial),history:C.newHistory(initial),tool:'home',activeTool:'home',toolSnapshot:null,ratio:'free',aspect:true,compare:false,busy:false,selected:null,brush:{color:'#f8c66c',size:2,hardness:100,opacity:100}};
  $e('peFilename').textContent=file.name||'Imagem';$e('peLoading').textContent='Carregando imagem original…';$e('peLoading').classList.remove('hidden');frame.classList.add('hidden');el.classList.remove('hidden');
  if(typeof imageViewerState!=='undefined'&&imageViewerState){$('ivMenu').classList.add('hidden')}
  status('');sync();$e('peTools').innerHTML=tools.map(([id,label,glyph])=>'<button data-tool="'+id+'" aria-pressed="'+false+'">'+iconForEditor(glyph)+'<span>'+label+'</span></button>').join('');
  try{
   const image=new Image();image.decoding='async';image.src=src;await image.decode();
   if(token!==sequence||!e)return false;
   if(!image.naturalWidth||!image.naturalHeight)throw Error('Imagem inválida.');
   e.image=image;$e('peLoading').classList.add('hidden');frame.classList.remove('hidden');toolChrome();renderPanel();sync();schedule();
   if(['gif','apng'].includes(ext))status('Imagem animada: a cópia será um quadro estático.');
   else if(!C.safeSize(image.naturalWidth,image.naturalHeight))status('Imagem grande: ajuste as dimensões antes de salvar.');
   return true;
  }catch(err){if(token===sequence&&e){$e('peLoading').textContent='Formato não decodificável ou imagem danificada.';status('Não foi possível abrir a imagem original para edição.',true)}return false}
 }
 function handleAction(id,value){
  if(!canWork())return;const s=e.s,l=selectedLayer(),g=dims();
  if(id==='ratio'){
   e.ratio=value;change(x=>{x.crop=value==='free'?x.crop:C.ratioCrop(x.crop,g.box.width,g.box.height,Number(value));x.resize=null},true);
  }else if(id==='ratio-swap'){
   const old=e.ratio==='free'?g.naturalWidth/g.naturalHeight:Number(e.ratio);const next=1/old;
   const ratios=['1','1.333333333','1.5','1.777777778','0.8','0.5625','0.75','0.666666667','1.25'];const nearest=ratios.find(r=>Math.abs(Number(r)-next)<.00001)||String(next);
   e.ratio=nearest;change(x=>{x.crop=C.ratioCrop(x.crop,g.box.width,g.box.height,Number(nearest));x.resize=null},true);
  }else if(id==='left'||id==='right'){change(()=>{e.s=C.rotate(e.s,id==='left'?-90:90);e.ratio='free'},true)}
  else if(id==='flip-x'||id==='flip-y'){change(()=>{e.s=C.flip(e.s,id.at(-1))},true)}
  else if(id==='reset-geometry')change(x=>{Object.assign(x,{rotation:0,straighten:0,flipX:false,flipY:false,crop:C.emptyCrop(),resize:null});e.ratio='free'},true);
  else if(id==='reset-adjust')change(x=>{x.adjust=C.defaultAdjust()},true);
  else if(id==='filter')change(x=>{x.filter=value},true);
  else if(id==='focus')change(x=>{x.focus.mode=value},true);
  else if(id==='overlay')change(x=>{x.overlay.mode=value},true);
  else if(id==='clear-brush')change(x=>{x.layers=x.layers.filter(a=>a.type!=='brush')},true);
  else if(id==='add-text'){addLayer('text',{text:'Seu texto',size:8});panel.querySelector('textarea')?.focus()}
  else if(id==='sticker')addLayer('sticker',{text:value,size:18});
  else if(id==='import-sticker'||id==='replace-sticker'){e.replaceSticker=id==='replace-sticker'?l?.id:null;$e('peStickerFile').click()}
  else if(id==='select-layer'){e.selected=value;renderPanel();schedule()}
  else if(id==='layer-delete'&&l)change(x=>{x.layers=x.layers.filter(a=>a!==l);e.selected=null},true);
  else if(id==='layer-toggle'&&l)change(()=>{l.visible=l.visible===false},true);
  else if(id==='layer-duplicate'&&l){addLayer(l.type,{...C.copy(l),id:uid(),x:C.clamp(l.x+.03,0,1),y:C.clamp(l.y+.03,0,1)})}
  else if((id==='layer-up'||id==='layer-down')&&l)change(x=>{const i=x.layers.indexOf(l),j=i+(id==='layer-up'?1:-1);if(j>=0&&j<x.layers.length)[x.layers[i],x.layers[j]]=[x.layers[j],x.layers[i]]},true);
  else if(id==='layer-bold'&&l)change(()=>{l.bold=!l.bold},true);
  else if(id==='layer-background'&&l)change(()=>{l.background=l.background==='none'?'#25201c':'none'},true);
  else if(id==='layer-flip-x'&&l)change(()=>{l.flipX=!l.flipX},true);
  else if(id==='layer-flip-y'&&l)change(()=>{l.flipY=!l.flipY},true);
  else if(id==='resize-reset')change(x=>{x.resize=null},true);
  else if(id==='resize-fit')change(x=>{x.resize=C.limitedSize(g.naturalWidth,g.naturalHeight)},true);
  else if(id==='resize-apply'){
   const w=Number($e('peWidth').value),h=Number($e('peHeight').value);
   if(!C.safeSize(w,h)){status('Dimensões inválidas ou acima do limite.',true);return}
   change(x=>{x.resize={width:w,height:h}},true);status('Tamanho de saída atualizado.');
  }
 }
 function point(ev){const rect=frame.getBoundingClientRect();return {x:C.clamp((ev.clientX-rect.left)/rect.width,0,1),y:C.clamp((ev.clientY-rect.top)/rect.height,0,1)}}
 function down(ev){
  if(!canWork()||e.compare||ev.button>0||gesture)return;const p=point(ev),s=e.s;
  if(e.tool==='crop'){const hit=ev.target.dataset.handle;gesture={id:ev.pointerId,kind:'crop',handle:hit||'move',start:p,old:{...s.crop}}}
  else if(e.tool==='brush'){
   if(s.layers.length>=80){status('Limite de elementos atingido.',true);return}
   const l={id:uid(),type:'brush',points:[p],...e.brush,visible:true};s.layers.push(l);e.selected=l.id;gesture={id:ev.pointerId,kind:'brush',layer:l};
  }else if(e.tool==='layers'){
   const layer=selectedLayer()||s.layers.slice().reverse().find(l=>l.type!=='brush'&&l.visible!==false&&Math.hypot(l.x-p.x,l.y-p.y)<.16);
   if(!layer||layer.type==='brush')return;e.selected=layer.id;gesture={id:ev.pointerId,kind:'layer',start:p,layer,old:{x:layer.x,y:layer.y}};
  }else if(e.tool==='focus'&&s.focus.mode!=='none'&&s.focus.mode!=='gaussian'){
   gesture={id:ev.pointerId,kind:'focus',old:{x:s.focus.x,y:s.focus.y}};s.focus.x=p.x;s.focus.y=p.y;
  }else return;
  ev.preventDefault();frame.setPointerCapture?.(ev.pointerId);schedule();
 }
 function move(ev){
  if(!gesture||gesture.id!==ev.pointerId||!e)return;const g=gesture,p=point(ev),s=e.s;
  if(g.kind==='brush'){const pts=g.layer.points,last=pts.at(-1);if(pts.length<2400&&Math.hypot(last.x-p.x,last.y-p.y)>.001)pts.push(p)}
  else if(g.kind==='layer'){g.layer.x=C.clamp(g.old.x+p.x-g.start.x,0,1);g.layer.y=C.clamp(g.old.y+p.y-g.start.y,0,1)}
  else if(g.kind==='focus'){s.focus.x=p.x;s.focus.y=p.y}
  else if(g.kind==='crop'){
   const c=g.old,dx=p.x-g.start.x,dy=p.y-g.start.y,h=g.handle;
   if(h==='move'){s.crop=C.cropNormalized({x:c.x+dx,y:c.y+dy,w:c.w,h:c.h})}
   else{
    let left=c.x,right=c.x+c.w,top=c.y,bottom=c.y+c.h;
    if(h.includes('w'))left=C.clamp(left+dx,0,right-.02);else right=C.clamp(right+dx,left+.02,1);
    if(h.includes('n'))top=C.clamp(top+dy,0,bottom-.02);else bottom=C.clamp(bottom+dy,top+.02,1);
    if(e.ratio!=='free'){
     const b=C.geometry(e.image.naturalWidth,e.image.naturalHeight,s,true).box,ratio=Number(e.ratio)*b.height/b.width;
     const cw=right-left,ch=bottom-top,nw=Math.min(cw,ch*ratio),nh=nw/ratio;
     if(h.includes('w'))left=right-nw;else right=left+nw;if(h.includes('n'))top=bottom-nh;else bottom=top+nh;
    }
    s.crop=C.cropNormalized({x:left,y:top,w:right-left,h:bottom-top})
   }
   s.resize=null;
  }
  schedule();
 }
 function up(ev){if(!gesture||gesture.id!==ev.pointerId||!e)return;gesture=null;commit();renderPanel();schedule()}
 $e('peTools').addEventListener('click',ev=>{const b=ev.target.closest('[data-tool]');if(b)selectTool(b.dataset.tool)});
 panel.addEventListener('click',ev=>{const b=ev.target.closest('[data-action]');if(b)handleAction(b.dataset.action,b.dataset.value)});
 panel.addEventListener('input',ev=>{
  const t=ev.target;if(!e)return;
  if((t.id==='peWidth'||t.id==='peHeight')&&e.aspect){const g=dims(),v=Number(t.value);if(v>0){if(t.id==='peWidth')$e('peHeight').value=Math.max(1,Math.round(v*g.naturalHeight/g.naturalWidth));else $e('peWidth').value=Math.max(1,Math.round(v*g.naturalWidth/g.naturalHeight))}}
  else updateSetting(t,true);
 });
 panel.addEventListener('change',ev=>{if(ev.target.id==='peAspect'){e.aspect=ev.target.checked;return}if(ev.target.dataset.setting){updateSetting(ev.target,false);commit()}});
 $e('peStickerFile').addEventListener('change',async ev=>{
  const file=ev.target.files?.[0],model=e;ev.target.value='';if(!file||!canWork())return;
  if(!['image/png','image/jpeg','image/webp'].includes(file.type)||file.size>8*1024*1024){status('Escolha PNG, JPEG ou WebP de até 8 MB.',true);return}
  let url=URL.createObjectURL(file);
  try{const image=new Image();image.src=url;await image.decode();if(e!==model)return;
   const dim=C.fit(image.naturalWidth,image.naturalHeight,768,600000),small=scratch(dim.width,dim.height);small.getContext('2d').drawImage(image,0,0,dim.width,dim.height);
   const sticker=new Image();sticker.src=small.toDataURL('image/png');await sticker.decode();freeCanvas(small);if(e!==model)return;
   if(imageCache.size>=8){status('Limite de 8 imagens adicionais por sessão.',true);return}
   const asset=uid();imageCache.set(asset,sticker);const replace=e.s.layers.find(l=>l.id===e.replaceSticker);e.replaceSticker=null;
   if(replace)change(()=>{replace.asset=asset},true);else addLayer('image',{asset,size:30});
  }catch(err){status('Não foi possível abrir o adesivo.',true)}finally{URL.revokeObjectURL(url)}
 });
 for(const [event,fn] of [['pointerdown',down],['pointermove',move],['pointerup',up],['pointercancel',up]])frame.addEventListener(event,fn);
 $e('peBack').onclick=back;$e('peUndo').onclick=()=>historyStep('undo');$e('peRedo').onclick=()=>historyStep('redo');
 $e('peCompare').onclick=()=>{if(!canWork())return;commit();e.compare=!e.compare;sync();schedule()};
 $e('peSave').onclick=exportDialog;$e('peApplyTool').onclick=()=>finishTool(false);$e('peCancelTool').onclick=()=>finishTool(true);
 card.addEventListener('click',ev=>{const a=ev.target.closest('[data-dialog]')?.dataset.dialog;if(!a||!e||e.busy)return;if(a==='discard')closeNow();else if(a==='cancel')dialogHide();else if(a==='save')exportDialog();else if(a==='export')exportImage()});
 card.addEventListener('change',ev=>{if(ev.target.id==='peOutputFormat'){$e('peOutputName').value=outputName($e('peOutputName').value,ev.target.value);$e('peQuality').disabled=ev.target.value==='png'}});
 card.addEventListener('input',ev=>{if(ev.target.id==='peQuality')$e('peQualityValue').textContent=ev.target.value+'%'});
 document.addEventListener('keydown',ev=>{if(!e)return;if(ev.key==='Escape'){ev.preventDefault();ev.stopImmediatePropagation();back()}else if((ev.ctrlKey||ev.metaKey)&&ev.key.toLowerCase()==='z'&&!['INPUT','TEXTAREA','SELECT'].includes(ev.target.tagName)){ev.preventDefault();ev.stopImmediatePropagation();historyStep(ev.shiftKey?'redo':'undo')}else if(!el.contains(ev.target)){ev.stopImmediatePropagation()}},true);
 window.addEventListener('resize',()=>{if(e)schedule()});if(typeof ResizeObserver==='function')new ResizeObserver(()=>{if(e?.image)displayDims(canvas,stage)}).observe(stage);
 window.PandoraImageEditor={open,back,isOpen:()=>!!e};
})();
