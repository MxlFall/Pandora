/*
 * Pandora Android adapter for the Hatchable interface.
 *
 * The browser demo and the Android filesystem are deliberately DIFFERENT:
 * never write to DEMO/folderOverrides for a real Android operation.
 * Files are addressed only through root-relative JSON arrays accepted by Kotlin.
 */
(() => {
  'use strict';
  const android = window.PandoraAndroid;
  if (!android) return;

  const asJson = (raw) => {
    try { return JSON.parse(raw); }
    catch (e) { return {ok:false, message:'Resposta do Android inválida.'}; }
  };
  const rootResult = asJson(android.roots());
  const roots = rootResult.ok ? rootResult.roots : [];
  try {
    const name = android.appVersion();
    const badge = document.getElementById('appVersion');
    if (badge) badge.textContent = name ? 'v' + name : 'Versão indisponível';
  } catch (e) {}
  const rootNames = new Set(roots.map(r => r.name));
  DEMO_STORAGE.splice(0, DEMO_STORAGE.length, ...roots);

  const dirCache = new Map();
  const metadataCache = new Map();
  const trashIds = new Map();
  let readCount = 0;
  const MAX_DIRECTORY_READS = 180;
  let counter = 0;
  const callbacks = new Map();
  let working = false;
  const filePath = (folder, name) => [...folder, name];
  const selectedNames = (t=current()) => [...t.selected];
  const isNativeFolder = (path) =>
    Array.isArray(path) && path.length > 0 && rootNames.has(path[0]);

  window.PandoraNativeResult = (id, raw) => {
    const callback = callbacks.get(id);
    if (!callback) return;
    callbacks.delete(id);
    callback(asJson(raw));
  };
  function perform(command, payload, onDone) {
    if (working) { toast('Uma operação está em andamento.'); return; }
    working = true;
    const id = 'native' + (++counter);
    callbacks.set(id, response => {
      working = false;
      dirCache.clear();
      metadataCache.clear();
      if (onDone) onDone(response);
      else { toast(response.message || 'Operação concluída.'); render(); }
      if (response.ok && current()?.kind==='gallery') requestMediaIndex(true);
    });
    try {
      android.submit(id, command, JSON.stringify(payload));
    } catch (e) {
      callbacks.delete(id);
      working = false;
      toast('Falha na comunicação com o Android.');
    }
  }
  function getDirectory(path) {
    if (!Array.isArray(path) || !path.length) return [];
    if (path[0] === 'Lixeira') {
      if (path.length !== 1) return [];
      const raw = asJson(android.trashList());
      if (!raw.ok) return [];
      trashIds.clear();
      const used = new Set();
      return raw.entries.map(entry => {
        let name = entry.name;
        if (used.has(name)) name += ' [' + entry.id.slice(0,8) + ']';
        used.add(name);
        trashIds.set(name, entry.id);
        return [name, entry.type];
      });
    }
    if (!isNativeFolder(path)) return [];
    const key = pathKey(path), cached = dirCache.get(key);
    if (cached && Date.now()-cached.timestamp < 4000) return cached.entries;
    // Some views recurse through many directories. Keep synchronous bridge
    // calls bounded; large media collections will use a MediaStore index later.
    if (readCount++ >= MAX_DIRECTORY_READS) return [];
    const response = asJson(android.listDirectory(JSON.stringify(path)));
    if (!response.ok) return [];
    const entries = response.items.map(row => {
      const name = row[0], type = row[1];
      metadataCache.set(pathKey([...path, name]), {
        size: Number(row[2]) || 0,
        thumbUrl: typeof row[4]==='string'?row[4]:'',
        date: Number(row[3]) || 0,
        created: null,
        modified: Number(row[3]) || 0
      });
      return [name, type];
    });
    dirCache.set(key, {timestamp:Date.now(), entries});
    return entries;
  }
  itemsAt = getDirectory;

  const oldRender = render;
  render = function(...args) {
    readCount = 0;
    return oldRender(...args);
  };

  meta = function(name, type, folder) {
    if (!Array.isArray(folder) || !isNativeFolder(folder)) {
      return {size:0,date:0,created:null,modified:0};
    }
    const key = pathKey([...folder,name]);
    const cached = metadataCache.get(key);
    if (cached) return cached;
    const data = asJson(android.metadata(JSON.stringify([...folder,name])));
    const result = {
      size: data.ok ? Number(data.size)||0 : 0,
      date: data.ok ? Number(data.modified)||0 : 0,
      created: null,
      modified: data.ok ? Number(data.modified)||0 : 0
    };
    metadataCache.set(key,result);
    return result;
  };

  aggregate = function(items, includeRoots=false, basePath=current().path) {
    if (!items.length) return {folders:0,files:0,bytes:0};
    if (basePath[0] === 'Lixeira') {
      return {folders:items.filter(([,t])=>t==='folder').length,files:items.filter(([,t])=>t!=='folder').length,bytes:0};
    }
    const paths = items.map(([name]) => filePath(basePath,name));
    const response = asJson(android.properties(JSON.stringify(paths)));
    if (!response.ok) return {folders:0,files:0,bytes:0};
    return {
      folders: response.folders + (includeRoots?items.filter(([,type])=>type==='folder').length:0),
      files: response.files,
      bytes: response.bytes
    };
  };

  existingFolder = function(path) {
    if (!isNativeFolder(path)) return path.length===1 && path[0]==='Lixeira';
    const response = asJson(android.metadata(JSON.stringify(path)));
    return Boolean(response.ok && response.type==='folder');
  };

  // Fast native thumbnails: never decode full-resolution photos in the grid.
  const thumbnailFor = (f) => f.thumbUrl ||
    metadataCache.get(pathKey(filePath(f.path,f.name)))?.thumbUrl ||
    android.thumbnailUrl(JSON.stringify(filePath(f.path,f.name))) || '';
  window.PandoraFilePreview = (file, tab) => {
    if (!isNativeFolder(tab.path) ||
        !['image','video'].includes(file.type)) return iconFor(file.type);
    const src=thumbnailFor({...file,path:tab.path});
    if (!src) return iconFor(file.type);
    return '<span class="file-media-thumb"><img loading="lazy" decoding="async" src="' +
      esc(src)+'" alt="">'+(file.type==='video'?
      '<span class="gallery-video-badge">'+icon('play')+'</span>':'')+'</span>';
  };
  const browserPreview = galleryPreview;
  galleryPreview = function(file) {
    if (!file) return '';
    if (!isNativeFolder(file.path)) return browserPreview(file);
    if (!['image','video'].includes(file.type)) return '';
    return thumbnailFor(file);
  };
  window.PandoraFullImageSource = (file) => isNativeFolder(file.path)
    ? (android.mediaUrl(JSON.stringify(filePath(file.path,file.name))) || '')
    : browserPreview(file);
  window.PandoraVideoRotate = () => android.rotateVideoScreen();
  window.PandoraVideoAutoRotate = (enabled) => android.setVideoAutoRotate(Boolean(enabled));
  window.PandoraSaveEditedImage = (name,png,notify) => {
    if(working){notify(false,'Uma operação está em andamento.');return}
    perform('saveEditedImage',{name,png},r=>notify(Boolean(r.ok),r.message||'Não foi possível salvar a imagem.'));
  };
  window.PandoraSaveVideoFrame = (name,png,notify) => {
    if(working){notify('Uma operação está em andamento.');return}
    perform('saveVideoFrame',{name,png},r=>notify(r.message||'Não foi possível salvar a captura.'));
  };
  window.PandoraMediaShare = (file,notify) => {
    if(!isNativeFolder(file.path)){notify('Arquivo sem acesso nativo.');return}
    perform('share',{folder:[...file.path],names:[file.name]},r=>{if(!r.ok)notify(r.message)});
  };
  window.PandoraVideoResetRotation = () => android.resetVideoScreen();
  window.PandoraVideoPip = (width,height) => android.enterVideoPip(width,height);
  window.PandoraVideoSource = (file) => isNativeFolder(file.path)
    ? (android.mediaUrl(JSON.stringify(filePath(file.path,file.name))) || '') : '';

  // RPG Maker resources require the legitimate per-project encryption key.
  // It remains in native process memory only; never in localStorage or a file.
  let pendingRpgImage=null;
  function nativeRpgPreview(name,path) {
    pendingRpgImage={name,path:[...path]};
    modal('Imagem RPG Maker',
      '<div class="special-file">'+iconLabel('image',esc(name))+'</div>'+
      '<p class="note">Para visualizar recursos gráficos MV/MZ protegidos, informe a chave de criptografia do seu projeto autorizado. Nenhum arquivo será modificado.</p>'+
      '<label for="rpgKeyInput">Chave do projeto (32 caracteres hexadecimais)</label>'+
      '<input id="rpgKeyInput" type="password" maxlength="32" autocomplete="off" placeholder="Chave de criptografia">'+
      '<label class="archive-check"><input type="checkbox" id="rpgShowKey">Mostrar chave</label>'+
      '<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button>'+
      '<button class="action" data-rpg-preview>Abrir imagem</button></div>');
  }
  $('modal').addEventListener('change',event=>{
    if(event.target.id==='rpgShowKey')$('rpgKeyInput').type=
      event.target.checked?'text':'password';
  });
  $('modal').addEventListener('click',event=>{
    if(!event.target.closest('[data-rpg-preview]'))return;
    event.preventDefault();event.stopPropagation();
    const context=pendingRpgImage;
    if(!context){toast('Imagem indisponível.');return}
    const key=$('rpgKeyInput')?.value.trim()||'';
    if(!/^[0-9a-f]{32}$/i.test(key)){
      toast('A chave deve ter 32 caracteres hexadecimais.');return;
    }
    perform('rpgImageKey',{path:filePath(context.path,context.name),key},r=>{
      if(!r.ok){toast(r.message||'Chave inválida.');return}
      closeModal();openImageViewer(context.name,context.path);
    });
  },true);

  // The viewer must use the ORIGINAL image to preserve detail when zooming.
  const originalIvSrc = ivSrc;
  ivSrc = function(file) {
    if (file && file.type==='image' && isNativeFolder(file.path))
      return window.PandoraFullImageSource(file);
    return originalIvSrc(file);
  };
  // Only load thumbnails near the active image, not thousands of full photos.
  const originalIvThumbs = ivThumbs;
  ivThumbs = function() {
    const state=imageViewerState;
    if (!state || !state.queue.some(f=>isNativeFolder(f.path))) {
      originalIvThumbs();return;
    }
    const first=Math.max(0,state.index-7);
    const last=Math.min(state.queue.length,state.index+8);
    $('ivThumbs').innerHTML=state.queue.slice(first,last).map((f,offset)=>{
      const index=first+offset,src=isNativeFolder(f.path)?thumbnailFor(f):originalIvSrc(f);
      return '<button class="iv-thumb '+(index===state.index?'current':'')+
        '" data-iv-thumb="'+index+'" title="'+esc(f.name)+'">'+
        (src?'<img loading="lazy" src="'+esc(src)+'" alt="">':icon('image'))+'</button>';
    }).join('');
    if(state.controls)ivScrollThumb();
  };

  // MediaStore already tracks images and videos. Build albums once on a
  // worker thread instead of recursively calling Java for each folder.
  let mediaStatus='loading';
  let indexedMedia=[];
  let galleryRevision=0;
  let lastMediaScan=0;
  let indexRequestPending=false;
  let fullRefreshPending=false;
  const MEDIA_REFRESH_AGE=3*60*1000;
  const originalGalleryHTML=galleryHTML;
  const normalizeMedia=(rows)=>rows.map(row=>{
    const full=row[0];
    if(!Array.isArray(full) || full.length<2) return null;
    return {name:full.at(-1),type:row[1],path:full.slice(0,-1),
      size:Number(row[2])||0,date:Number(row[3])||0,
      thumbUrl:row[4]||'',created:null,modified:Number(row[3])||0};
  }).filter(Boolean);
  const galleryCache=new Map();
  let mediaSignature='';
  let galleryRenderTimer=null;
  let galleryHasPainted=false;
  function mediaRowsSignature(rows) {
    // Keep memory bounded: do not retain a second JSON copy of the entire
    // MediaStore listing just to detect unchanged scans.
    let a=2166136261,b=0x9e3779b9;
    for(const row of rows){
      const path=Array.isArray(row[0])?row[0].join('/'):String(row[0]);
      const value=path+'|'+row[1]+'|'+row[2]+'|'+row[3]+'|'+row[4];
      for(let i=0;i<value.length;i++){
        a=Math.imul(a^value.charCodeAt(i),16777619);
        b=Math.imul(b+value.charCodeAt(i),2246822519);
      }
    }
    return rows.length+':'+(a>>>0)+':'+(b>>>0);
  }
  function applyMediaResponse(response){
    if(!response.ok) {
      if(!indexedMedia.length){mediaStatus='failed';if(current()?.kind==='gallery')render();}
      return;
    }
    const rows=response.items||[];
    const signature=mediaRowsSignature(rows);
    lastMediaScan=Date.now();
    mediaStatus=response.partial?'partial':'ready';
    if(signature===mediaSignature)return;
    mediaSignature=signature;
    indexedMedia=normalizeMedia(rows);
    // The native index is bounded (and can be truncated), so absence from
    // this listing is NOT proof that a selected file was deleted. Preserve
    // selections across refreshes; explicit user actions manage them.
    galleryRevision++;
    galleryCache.clear();
    // Paint the first snapshot promptly. Subsequent partial/full responses
    // are batched so the grid is not torn down multiple times in succession.
    if(current()?.kind==='gallery'){
      if(!galleryHasPainted){
        galleryHasPainted=true;
        render();
      }else{
        if(galleryRenderTimer)clearTimeout(galleryRenderTimer);
        galleryRenderTimer=setTimeout(()=>{
          galleryRenderTimer=null;
          if(current()?.kind==='gallery')render();
        },250);
      }
    }
  }
  function requestFullMediaIndex(force=false){
    if(fullRefreshPending)return;
    fullRefreshPending=true;
    const id='galleryFull'+(++counter);
    callbacks.set(id,response=>{
      fullRefreshPending=false;
      applyMediaResponse(response);
    });
    try { android.submit(id,'mediaIndexFull',JSON.stringify({force})); }
    catch(e) { callbacks.delete(id);fullRefreshPending=false; }
  }
  function requestMediaIndex(force=false) {
    // Never interrupt an album with a loading screen if older data exists.
    if(indexRequestPending || fullRefreshPending)return;
    if(force && indexedMedia.length) {
      requestFullMediaIndex(true);
      return;
    }
    if(!force && indexedMedia.length && Date.now()-lastMediaScan<MEDIA_REFRESH_AGE)return;
    indexRequestPending=true;
    if(!indexedMedia.length)mediaStatus='loading';
    const id='gallery'+(++counter);
    callbacks.set(id,response=>{
      indexRequestPending=false;
      applyMediaResponse(response);
      if(response.ok&&response.partial)requestFullMediaIndex();
    });
    try { android.submit(id,'mediaIndex','{}'); }
    catch(e) { callbacks.delete(id);indexRequestPending=false;mediaStatus='failed'; }
  }
  galleryMedia=function(tab) {
    if (mediaStatus==='loading' || mediaStatus==='failed')
      return {media:[],albums:[],hierarchy:[]};
    const filter=Array.isArray(tab.galleryFilter)?tab.galleryFilter:allGalleryFilters();
    const p=galleryPrefs(tab);
    const key=JSON.stringify([filter,p.hidden,galleryRevision]);
    const cached=galleryCache.get(key);
    if(cached) return cached;
    const media=indexedMedia.filter(f=>(p.hidden||!f.name.startsWith('.')) &&
      galleryAllowed(f.name,f.type,f.path,filter));
    const albumsByPath=new Map(),hierarchyByPath=new Map();
    for(const f of media) {
      const parts=f.path,folderKey=pathKey(parts);
      let album=albumsByPath.get(folderKey);
      if(!album) {
        album={name:parts.at(-1),type:'folder',path:[...parts],
          count:0,size:0,cover:f,modified:f.modified,created:null};
        albumsByPath.set(folderKey,album);
      }
      album.count++;
      album.size+=f.size;
      for(let i=1;i<=parts.length;i++) {
        const parent=parts.slice(0,i),parentKey=pathKey(parent);
        let ancestor=hierarchyByPath.get(parentKey);
        if(!ancestor) {
          ancestor={name:parent.at(-1),type:'folder',path:parent,
            count:0,size:0,cover:f,modified:f.modified,created:null};
          hierarchyByPath.set(parentKey,ancestor);
        }
        ancestor.count++;
        ancestor.size+=f.size;
      }
    }
    const result={media,albums:[...albumsByPath.values()],
      hierarchy:[...hierarchyByPath.values()]};
    if(galleryCache.size>12)galleryCache.clear();
    galleryCache.set(key,result);
    return result;
  };
  galleryHTML=function(tab,query) {
    if(mediaStatus==='loading')
      return '<p class="empty-message">Carregando galeria do dispositivo...</p>';
    if(mediaStatus==='failed')
      return '<div class="empty-message">Não foi possível consultar a galeria. Confira o acesso aos arquivos.<p><button class="action" data-gallery-rescan>Tentar novamente</button></p></div>';
    if(!indexedMedia.length)
      return '<div class="empty-message">Nenhuma mídia localizada pelo índice. O Pandora também verificou as pastas acessíveis.<p><button class="action" data-gallery-rescan>Verificar novamente</button></p></div>';
    return originalGalleryHTML(tab,query);
  };
  $('pages').addEventListener('click', event => {
    if (event.target.closest('[data-gallery-rescan]')) {
      // A manual rescan must keep existing tiles visible while Android scans.
      // Clearing the index here made the entire gallery flash to a loading page.
      if(!indexedMedia.length)mediaStatus='loading';
      requestMediaIndex(true);
      if(!indexedMedia.length)render();
    }
  });
  // Open directly from the indexed location (without re-reading the folder).
  galleryOpenMedia=function(full) {
    const file=indexedMedia.find(f=>pathKey([...f.path,f.name])===pathKey(full));
    if(file?.type==='video'){const queue=indexedMedia.filter(f=>f.type==='video'&&pathKey(f.path)===pathKey(file.path));openVideoQueue(queue,queue.indexOf(file));return;}
    if(file) openInternalFile(file.name,file.type,file.path);
  };
  // Index once on opening the application, then reuse the result for all albums.
  requestMediaIndex();

  openInternalFile = function(name, type, path) {
    if (!isNativeFolder(path)) {
      toast('Este módulo ainda não tem acesso nativo a esses arquivos.');
      return;
    }
    if(/\.(?:rpa|iso)$/i.test(name)) { containerList(path,name);return; }
    if(/\.(?:prx|pmf|at3|bin|sfo|elf)$/i.test(name)){containerPreview(path,name,null);return;}
    if(name.toLowerCase().endsWith('.zip')) { nativeArchiveList(path,name);return; }
    if(/\.(?:rpgmvp|png_)$/i.test(name)){
      perform('rpgImagePrepare',{path:filePath(path,name)},result=>{
        if(result.ok){openImageViewer(name,path);return}
        if(result.needsKey){nativeRpgPreview(name,path);return}
        toast(result.message||'Não foi possível ler a imagem RPG Maker.');
      });
      return;
    }
    const mediaType=PandoraFormats.identify(name,type).type;
    if (mediaType==='image') {
      openImageViewer(name,path);
      return;
    }
    if (mediaType==='video') {
      openVideoViewer(name,path);
      return;
    }
    perform('open',{path:filePath(path,name)},r=>{
      if (!r.ok) toast(r.message);
    });
  };

  /* The original action handlers mutate demo arrays. Replace them rather than
     showing success for changes that never reached the phone's filesystem. */
  operation = function(action) {
    const t=current();
    if (action==='cancelpaste') { clipboard=null; render(); return; }
    if (action==='paste') { startPaste(t); return; }
    if (!isNativeFolder(t.path) && t.path[0]!=='Lixeira') {
      toast('Abra um armazenamento real para esta operação.');
      return;
    }
    const names=selectedNames(t);
    if (!names.length) return;
    if (action==='copy'||action==='cut') {
      if (!isNativeFolder(t.path)) { toast('A Lixeira não pode ser copiada daqui.'); return; }
      clipboard={
        sourcePath:[...t.path],
        items:folderItems(t).filter(([name])=>t.selected.has(name)),
        cut:action==='cut',
        native:true
      };
      exitSelection();
      toast(action==='copy'?'Escolha a pasta de destino.':'Escolha a pasta para mover.');
      return;
    }
    if (action==='delete') { deleteDialog(); return; }
    if (action==='rename') { renameDialog(); return; }
    if (action==='restore') { restoreDialog(); return; }
    if (action==='trashproperties') { detail(); return; }
  };

  startPaste = function(t) {
    if (!clipboard || !isNativeFolder(t.path)) return;
    const clip=clipboard;
    const names=clip.items.map(([name])=>name);
    perform('transfer',{
      folder:[...clip.sourcePath],
      names,
      destination:[...t.path],
      move:Boolean(clip.cut)
    }, response => {
      if (response.ok || response.completed>0) clipboard=null;
      render();
      toast(response.message || 'Não foi possível transferir.');
    });
  };

  applyRename = function() {
    if (!renameContext || current().id!==renameContext.id) return;
    const names=renameContext.names;
    let targets;
    try { targets=readRenameNames(); }
    catch (e) { renameError(e.message); return; }
    if (targets.length!==names.length || targets.some(n=>!validItemName(n))) {
      renameError('Informe nomes válidos.'); return;
    }
    const t=current();
    perform('rename', {
      folder:[...t.path],
      changes:names.map((old,i)=>({old,name:targets[i]}))
    }, response => {
      if (!response.ok) { renameError(response.message); return; }
      closeModal();
      exitSelection();
      toast(response.message);
    });
  };

  applyDelete = function() {
    if (!deleteContext || current().id!==deleteContext.tabId) return;
    const path=[...deleteContext.path], names=[...deleteContext.names];
    if (path[0]==='Lixeira') {
      const ids=names.map(n=>trashIds.get(n)).filter(Boolean);
      if (!ids.length) { toast('Seleção da Lixeira indisponível.'); return; }
      const finish=(index,done,errors) => {
        if(index>=ids.length) {
          closeModal();exitSelection();render();
          toast(done+' excluído(s) definitivamente.'+(errors?' '+errors+' falha(s).':''));
          return;
        }
        perform('erase',{id:ids[index]},r=>{
          finish(index+1,done+(r.ok?1:0),errors+(r.ok?0:1));
        });
      };
      finish(0,0,0); return;
    }
    if (!$('moveToTrash')?.checked) {
      toast('Exclusão definitiva disponível apenas na Lixeira.');
      return;
    }
    perform('trash', {folder:path,names}, response=>{
      closeModal();exitSelection();render();
      toast(response.message || 'Não foi possível mover para a Lixeira.');
    });
  };

  applyRestore = function() {
    if (!restoreContext || current().id!==restoreContext.id) return;
    const ids=restoreContext.names.map(n=>trashIds.get(n)).filter(Boolean);
    if(!ids.length) { toast('Nenhum item recuperável selecionado.'); return; }
    const run=(i,done,errors)=>{
      if(i>=ids.length) {
        closeModal();exitSelection();render();
        toast(done+' restaurado(s).'+(errors?' '+errors+' falha(s).':''));
        return;
      }
      perform('restore',{id:ids[i]},r=>run(i+1,done+(r.ok?1:0),errors+(r.ok?0:1)));
    };
    run(0,0,0);
  };

  shareDialog = function() {
    const t=current(),names=selectedNames(t);
    if (!isNativeFolder(t.path)||!names.length) return;
    perform('share',{folder:[...t.path],names},r=>{
      if(!r.ok)toast(r.message);
    });
  };
  // The original Hatchable dialogs are preserved visually. Only operations
  // implemented by the Android backend are enabled; no simulated success.
  let nativeArchiveContext=null;
  const browserArchiveDialog=archiveDialog;
  archiveDialog = function() {
    const t=current(), names=selectedNames(t);
    if(!isNativeFolder(t.path)||!names.length) {
      toast('Selecione arquivos de uma pasta real.');return;
    }
    nativeArchiveContext={id:t.id,path:[...t.path],names};
    hideMenu();
    browserArchiveDialog();
    $('modalBody').querySelectorAll('input[name="archiveType"]').forEach(input=>{
      if(input.value!=='ZIP'){
        input.disabled=true;
        input.closest('label').style.opacity='.46';
        input.closest('label').title='Disponível em uma próxima atualização';
      }else input.checked=true;
    });
    const note=$('archiveFormatNote');
    if(note){note.textContent='ZIP sem senha já disponível. ZIP protegido, 7Z, RAR e TAR.GZ serão ativados depois da validação dos leitores correspondentes.';note.classList.remove('hidden')}
    const suggested=$('archiveName');
    if(suggested&&suggested.value.toLowerCase().endsWith('.zip')) {
      suggested.value=suggested.value.slice(0,-4);
    }
  };

  let containerView = null;
  function containerList(path,name,parent='',start=0){
    if(!isNativeFolder(path))return;
    const context={path:[...path],name,parent,start};
    containerView=context;
    modal('Conteúdo do arquivo','<p>Carregando conteúdo...</p>');
    const loading=$('modalBody').firstElementChild;
    perform('archiveList',{path:filePath(path,name),parent,start},response=>{
      if(containerView!==context||$('modal').classList.contains('hidden')||$('modalBody').firstElementChild!==loading)return;
      if(!response.ok){modal('Erro','<p>'+esc(response.message||'Arquivo indisponível.')+'</p>');return;}
      const entries=response.entries||[];
      context.entries=entries;
      const rows=entries.map((e,i)=>'<div class="special-file"><button class="action secondary" data-container-entry="'+i+'">'+iconLabel(e.folder?'folder':fileIconName(PandoraFormats.identify(e.name).type),esc(e.name.split('/').pop()))+'</button><small>'+compactBytes(e.size||0)+'</small><button class="action secondary" data-container-extract="'+i+'">Extrair</button></div>').join('');
      modal('Conteúdo do arquivo','<div class="special-file">'+iconLabel('archive',esc(name+(parent?' / '+parent:'')))+'</div>'+
        '<div class="dialog-actions">'+(parent?'<button class="action secondary" data-container-back>Voltar</button>':'')+
        '<button class="action" data-container-extract-all>Extrair tudo</button></div>'+
        '<div class="special-list">'+(rows||'<p>Pasta vazia.</p>')+'</div>'+
        '<p class="note">'+Number(response.count||0)+' itens</p><div class="dialog-actions">'+
        (start>0?'<button class="action secondary" data-container-page="-1">Anterior</button>':'')+
        (start+entries.length<response.count?'<button class="action secondary" data-container-page="1">Próxima</button>':'')+'</div>');
    });
  }
  function containerPreview(path,name,entry,back=null){
    modal('Visualizar arquivo','<p>Carregando prévia...</p>');
    const loading=$('modalBody').firstElementChild;
    perform('containerPreview',{path:filePath(path,name),entry:entry||''},r=>{
      if($('modal').classList.contains('hidden')||$('modalBody').firstElementChild!==loading)return;
      if(!r.ok){modal('Erro','<p>'+esc(r.message)+'</p>');return;}
      let body='<div class="special-file">'+esc(r.name)+' · '+compactBytes(r.size)+'</div>';
      if(r.kind==='image')body+='<img alt="Prévia" style="max-width:100%;max-height:55vh;object-fit:contain" src="'+esc(r.url)+'">';
      else if(r.kind==='audio'||r.kind==='video')body+='<'+r.kind+' controls style="max-width:100%" src="'+esc(r.url)+'"></'+r.kind+'>';
      else body+='<pre style="white-space:pre-wrap;overflow-wrap:anywhere;max-height:50vh;overflow:auto">'+esc(r.body||'')+'</pre>';
      if(r.truncated)body+='<p class="note">Prévia limitada. O arquivo original permanece intacto.</p>';
      if(back){containerView=back;body+='<div class="dialog-actions"><button class="action secondary" data-container-return>Voltar</button><button class="action" data-container-preview-extract>Extrair</button></div>';back.previewEntry=entry;}
      modal('Visualizar arquivo',body);
    });
  }
  $('modal').addEventListener('click',event=>{
    const b=event.target.closest('[data-container-entry],[data-container-extract],[data-container-extract-all],[data-container-back],[data-container-page],[data-container-return],[data-container-preview-extract]');
    const c=containerView;if(!b||!c)return;
    event.preventDefault();event.stopImmediatePropagation();
    if(b.hasAttribute('data-container-back')){containerList(c.path,c.name,c.parent.split('/').slice(0,-1).join('/'));return;}
    if(b.hasAttribute('data-container-return')){containerList(c.path,c.name,c.parent,c.start);return;}
    if(b.hasAttribute('data-container-page')){containerList(c.path,c.name,c.parent,c.start+Number(b.dataset.containerPage)*200);return;}
    if(b.hasAttribute('data-container-entry')){
      const e=c.entries[Number(b.dataset.containerEntry)];if(!e)return;
      if(e.folder)containerList(c.path,c.name,e.name);else containerPreview(c.path,c.name,e.name,c);
      return;
    }
    const entry=b.hasAttribute('data-container-preview-extract')?c.previewEntry:b.hasAttribute('data-container-extract')?c.entries[Number(b.dataset.containerExtract)]?.name:null;
    if(!b.hasAttribute('data-container-extract-all')&&!entry)return;
    perform('containerExtract',{path:filePath(c.path,c.name),entry:entry||''},r=>{toast(r.message||'Extração indisponível.');if(r.ok)render();});
  },true);

  function nativeArchiveList(path, name){
    if(!isNativeFolder(path))return;
    modal('Abrir ZIP','<p>Carregando conteúdo do arquivo...</p>');
    perform('archiveList',{path:filePath(path,name)},response=>{
      if(!response.ok){modal('Erro', '<p>'+esc(response.message||'ZIP indisponível.')+'</p>');return}
      const entries=response.entries||[];
      const rows=entries.map(entry=>
        '<div class="special-file">'+iconLabel(entry.folder?'folder':'file',esc(entry.name))+
        '<small>'+compactBytes(entry.size||0)+'</small></div>').join('');
      modal('Conteúdo do ZIP',
        '<div class="special-file">'+iconLabel('archive',esc(name))+'</div>'+
        '<div class="special-list">'+(rows||'<p>ZIP vazio.</p>')+'</div>'+
        '<p class="note">'+Number(response.count||0)+' itens no ZIP.'+
        (response.count>entries.length?' Exibindo os primeiros '+entries.length+'.':'')+'</p>'+
        '<div class="dialog-actions"><button class="action" data-modal-action="close">Fechar</button></div>');
    });
  }

  applyExtract = function() {
    const c=specialContext;
    if(!c||c.action!=='extract'||current().id!==c.id)return;
    if(!isNativeFolder(c.path)){toast('Abra uma pasta real.');return}
    const names=c.items.map(item=>item.name);
    const password=$('extractPassword')?.value||'';
    if(password){toast('ZIP com senha ainda não está disponível. Nenhum arquivo foi alterado.');return}
    if(names.length===1 && /\.(?:rpa|iso)$/i.test(names[0])){
      perform('containerExtract',{path:filePath(c.path,names[0])},r=>{
        if(r.ok){closeModal();exitSelection();render()} toast(r.message||'Não foi possível extrair.');
      });return;
    }
    if(names.some(n=>!n.toLowerCase().endsWith('.zip'))){
      toast('Selecione ZIPs ou um único RPA/ISO.');return;
    }
    const separate=Boolean($('extractFolders')?.checked);
    perform('archiveExtract',{folder:[...c.path],names,destination:[...c.path],separate},r=>{
      if(r.ok){closeModal();exitSelection();render()}
      toast(r.message||'Não foi possível descompactar.');
    });
  };

  // A capture-phase handler prevents the demo's "confirm" action from closing
  // the dialog without actually creating an archive.
  $('modal').addEventListener('click',event=>{
    if(!event.target.closest('[data-confirm-archive]'))return;
    event.preventDefault();event.stopPropagation();
    const c=nativeArchiveContext;
    if(!c||current().id!==c.id){toast('Seleção não disponível.');return}
    const type=$('modalBody').querySelector('input[name="archiveType"]:checked')?.value;
    if(type!=='ZIP'){toast('Este formato ainda não está disponível.');return}
    if($('archivePassword')?.value){
      toast('ZIP com senha ainda não está disponível; nenhum arquivo foi criado.');
      return;
    }
    let name=$('archiveName')?.value.trim()||'';
    if(!name){toast('Informe um nome para o ZIP.');return}
    if(!name.toLowerCase().endsWith('.zip')) name+='.zip';
    if(!validItemName(name)){toast('Nome inválido.');return}
    const levels={'Guardar':0,'Rápido':1,'Standard':6,'Melhor':9};
    const level=levels[$('archiveLevel')?.value]??6;
    perform('archiveCreate',{folder:[...c.path],names:[...c.names],name,level},r=>{
      if(r.ok){closeModal();exitSelection();render()}
      toast(r.message||'Não foi possível compactar.');
    });
  },true);

  const originalCommand = command;
  command = function(action) {
    if(action==='extract'){
      const t=current(),names=selectedNames(t);
      if(!isNativeFolder(t.path)||!names.length){toast('Selecione arquivos ZIP reais.');return}
      hideMenu();specialSelectionAction('extract');return;
    }
    if(action==='openarchive'){
      const t=current(),name=selectedNames(t)[0];
      if(name) /\.(?:rpa|iso)$/i.test(name)?containerList(t.path,name):nativeArchiveList(t.path,name);
      hideMenu();return;
    }
    if (action==='openas' || action==='install') {
      const t=current(),name=selectedNames(t)[0];
      if (!name) return;
      openInternalFile(name,classifiedType(name),t.path);
      hideMenu();return;
    }
    if(action==='playsequence'){
      const t=current(),queue=itemList(t).filter(f=>t.selected.has(f.name)&&f.type==='video').map(f=>({name:f.name,path:[...t.path]}));
      hideMenu();exitSelection();openVideoQueue(queue);return;
    }
    if(action==='playlist'){hideMenu();toast('Essa função ainda não está disponível no Android.');return;}
    return originalCommand(action);
  };
  galleryCapture = function(file) {
    if (file) {
      openStandaloneImage(file);
      toast('Prévia da captura. O arquivo ainda não foi salvo no armazenamento.');
    }
  };

  const modalRoot = $('modal');
  modalRoot.addEventListener('click', event=>{
    const button=event.target.closest('[data-confirm-create]');
    if(!button) return;
    // Intercept demo mutation in app.js.
    event.stopPropagation();
    event.preventDefault();
    const t=current(), kind=button.dataset.confirmCreate;
    let name=$('newName')?.value.trim()||'';
    if(kind==='text' && !name.toLowerCase().endsWith('.txt')) name+='.txt';
    if(!validItemName(name)) { toast('Informe um nome válido.'); return; }
    if(!isNativeFolder(t.path)) { toast('Abra uma pasta real.'); return; }
    perform('create',{
      folder:[...t.path],name,kind,
      content:kind==='text'?$('newContent')?.value||'':''
    }, response => {
      if(response.ok)closeModal();
      render();toast(response.message);
    });
  }, true);

  window.pandoraAndroidRefresh = function() {
    dirCache.clear();
    metadataCache.clear();
    if (current()?.kind==='gallery') requestMediaIndex(false);
    else render();
  };
  window.PandoraOpenVideoExternal = (name,path) =>
    perform('open',{path:filePath(path,name)},r=>{
      if(!r.ok)toast(r.message||'Nenhum aplicativo disponível para este vídeo.');
    });
  window.pandoraAndroidBack = function() {
    if(typeof videoViewerState!=='undefined'&&videoViewerState){
      vpBack();return true;
    }
    if (typeof imageViewerState!=='undefined'&&imageViewerState) {
      imageViewerKey({key:'Escape'});return true;
    }
    if (!$('modal').classList.contains('hidden')) { closeModal();return true; }
    if (!$('menu').classList.contains('hidden')) { hideMenu();return true; }
    if (selectionMode) { exitSelection();return true; }
    if (searchOpen) { closeSearch();return true; }
    if(current().kind==='home') return false;
    parent();return true;
  };

  // Image viewer actions also need the real native backend. The original
  // Hatchable handlers only rename a demo entry or try navigator.share.
  const browserImageRename = ivRename;
  ivRename = function() {
    const file=ivCurrent();
    if (!file || !isNativeFolder(file.path)) {
      browserImageRename();return;
    }
    const newName=$('ivRenameInput')?.value.trim()||'';
    const problem=$('ivRenameError');
    const fail=message=>{
      if (problem) {
        problem.textContent=message;
        problem.classList.remove('hidden');
      } else ivToast(message);
    };
    if (!validItemName(newName)) { fail('Nome inválido.');return; }
    if (newName===file.name) {
      $('ivDialog').classList.add('hidden');return;
    }
    perform('rename',{
      folder:[...file.path],
      changes:[{old:file.name,name:newName}]
    },result=>{
      if(!result.ok) { fail(result.message);return; }
      file.name=newName;
      $('ivName').textContent=newName;
      $('ivDialog').classList.add('hidden');
      ivThumbs();
      render();
      ivToast('Imagem renomeada.');
    });
  };

  const browserImageShare=ivShare;
  ivShare = async function() {
    const file=ivCurrent();
    if(!file || !isNativeFolder(file.path)) {
      return browserImageShare();
    }
    $('ivMenu').classList.add('hidden');
    perform('share',{
      folder:[...file.path],names:[file.name]
    },result=>{
      if (!result.ok) ivToast(result.message);
    });
  };

  const originalImageAction=ivHandleAction;
  ivHandleAction = function(action) {
    const file=ivCurrent();
    if(file && isNativeFolder(file.path)) {
      if(action==='external') {
        $('ivMenu').classList.add('hidden');
        perform('open',{path:filePath(file.path,file.name)},result=>{
          if(!result.ok) ivToast(result.message);
        });
        return;
      }
      if(action==='print') {
        $('ivMenu').classList.add('hidden');
        ivToast('Impressão direta ainda não está disponível.');
        return;
      }
    }
    return originalImageAction(action);
  };

  // If Android cannot decode a particular thumbnail, retain the native
  // type icon instead of leaving an empty/broken picture in the grid.
  $('pages').addEventListener('error', event => {
    const image=event.target;
    if (image.tagName!=='IMG') return;
    const container=image.closest('.file-media-thumb,.gallery-cover');
    if(!container) return;
    image.insertAdjacentHTML('afterend',
      icon(container.querySelector('.gallery-video-badge')?'video':'image'));
    image.remove();
  }, true);

  // The initial HTML was rendered with demo roots by app.js. Immediately
  // replace it with actual device roots, before the user interacts.
  render();
})();

