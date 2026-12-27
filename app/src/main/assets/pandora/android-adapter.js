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
  function perform(command, payload, onDone, quiet=false) {
    if (working) { if(onDone)onDone({ok:false,message:'Uma operação está em andamento.'});else toast('Uma operação está em andamento.'); return; }
    working = true;
    const id = 'native' + (++counter);
    callbacks.set(id, response => {
      working = false;
      if(!quiet){dirCache.clear();metadataCache.clear();}
      if (onDone) onDone(response);
      else { toast(response.message || 'Operação concluída.'); render(); }
      if (!quiet&&response.ok && current()?.kind==='gallery') requestMediaIndex(true);
    });
    try {
      android.submit(id, command, JSON.stringify(payload));
    } catch (e) {
      callbacks.delete(id);
      working = false;
      if(onDone)onDone({ok:false,message:'Falha na comunicação com o Android.'});
      else toast('Falha na comunicação com o Android.');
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
  window.PandoraLayerSource = (file) => isNativeFolder(file.path)
    ? (android.mediaUrl(JSON.stringify(filePath(file.path,file.name))) || '').replace('/media/','/layerdoc/')
    : '';
  window.PandoraVideoRotate = () => android.rotateVideoScreen();
  window.PandoraVideoAutoRotate = (enabled) => android.setVideoAutoRotate(Boolean(enabled));
  window.PandoraSaveVideoFrame = (name,png,notify) => {
    if(working){notify('Uma operação está em andamento.');return}
    perform('saveVideoFrame',{name,png},r=>notify(r.message||'Não foi possível salvar a captura.'));
  };
  // Export a copy in bounded chunks; never send a full-resolution image as
  // one enormous JSON payload across the JavaScript bridge.
  window.PandoraSaveEditedImage = async (job,onProgress) => {
    const invoke=(name,payload,quiet=true)=>new Promise(resolve=>perform(name,payload,resolve,quiet));
    const blob=job.blob;
    if(!blob||blob.size<1||blob.size>64*1024*1024)return {ok:false,message:'Cópia vazia ou maior que 64 MiB.'};
    const destination=job.destination==='source'&&isNativeFolder(job.file.path)?'source':'pictures';
    let session;
    try{
      const opened=await invoke('imageEditBegin',{destination,folder:job.file.path||[],name:job.name,mime:job.mime,total:blob.size,width:job.width,height:job.height});
      if(!opened.ok)throw Error(opened.message||'Destino não disponível.');
      session=opened.session;
      const chunk=256*1024;
      for(let offset=0;offset<blob.size;offset+=chunk){
        const bytes=new Uint8Array(await blob.slice(offset,offset+chunk).arrayBuffer());
        let binary='';for(let i=0;i<bytes.length;i+=8192)binary+=String.fromCharCode(...bytes.subarray(i,i+8192));
        const response=await invoke('imageEditChunk',{session,offset,bytes:btoa(binary)});
        if(!response.ok||response.written!==offset+bytes.length)throw Error(response.message||'Falha na transferência da imagem.');
        onProgress?.('Gravando cópia… '+Math.round(response.written/blob.size*100)+'%');
      }
      onProgress?.('Validando imagem…');
      const result=await invoke('imageEditFinish',{session},false);
      if(!result.ok)throw Error(result.message||'Falha ao validar a cópia.');
      session=null;render();return result;
    }catch(e){if(session)await invoke('imageEditAbort',{session});return {ok:false,message:e.message||'Não foi possível salvar a imagem.'}}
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
  function applyMediaResponse(response){
    if(!response.ok) {
      if(!indexedMedia.length)mediaStatus='failed';
      return;
    }
    indexedMedia=normalizeMedia(response.items||[]);
    galleryRevision++;
    lastMediaScan=Date.now();
    mediaStatus=response.partial?'partial':'ready';
    galleryCache.clear();
    if(current()?.kind==='gallery')render();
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
      mediaStatus='loading';
      indexedMedia=[];
      galleryCache.clear();
      requestMediaIndex(true);
      render();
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
    if(type==='archive'||supportedArchiveName(name)||PandoraFormats.identify(name,type).viewer==='archive') { nativeArchiveList(path,name);return; }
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
  // Same extraction flow for long-press selection and opened archives.
  // Keep the actual native paths even when the archive was opened from a search.
  const archiveSuffix=/\.(?:tar\.(?:gz|bz2|xz)|tgz|tbz2|txz|zip|rar|7z|tar|gz|bz2|xz|zst|zstd|lz|lzma|lha|lzh|cab|jar|war)$/i;
  const multipartRar=/\.part\d+\.rar$/i;
  const supportedArchiveName=name=>archiveSuffix.test(name)&&!multipartRar.test(name);
  const archiveNameError=name=>multipartRar.test(name)?
    'RAR dividido em volumes ainda não é suportado.':
    'Formato ainda não suportado para extração: '+name;
  const creationExtensions={'ZIP':'.zip','7Z':'.7z','TAR.GZ':'.tar.gz'};
  let nativeArchiveContext=null;
  let nativeExtractContext=null;
  const browserArchiveDialog=archiveDialog;

  function updateArchiveCreationOptions(){
    const type=$('modalBody').querySelector('input[name="archiveType"]:checked')?.value;
    const password=$('archivePassword'),show=$('showArchivePassword'),note=$('archiveFormatNote');
    if(password){password.value='';password.disabled=true;password.type='password';}
    if(show){show.checked=false;show.disabled=true;}
    if(note){
      note.textContent='Criação sem senha em ZIP, 7Z e TAR.GZ. RAR está disponível apenas para leitura e extração.';
      note.classList.remove('hidden');
    }
  }
  archiveDialog = function() {
    const t=current(), names=selectedNames(t);
    if(working){toast('Uma operação está em andamento.');return}
    if(!isNativeFolder(t.path)||!names.length) {
      toast('Selecione arquivos de uma pasta real.');return;
    }
    nativeArchiveContext={id:t.id,path:[...t.path],names};
    hideMenu();
    browserArchiveDialog();
    $('modalBody').querySelectorAll('input[name="archiveType"]').forEach(input=>{
      input.disabled=!creationExtensions[input.value];
      if(input.disabled){
        input.closest('label').style.opacity='.46';
        input.closest('label').title='RAR: somente extração';
      }
      if(input.value==='ZIP')input.checked=true;
    });
    updateArchiveCreationOptions();
    const suggested=$('archiveName');
    if(suggested&&/\.(?:zip|7z|tar\.gz)$/i.test(suggested.value))
      suggested.value=suggested.value.replace(/\.(?:zip|7z|tar\.gz)$/i,'');
  };
  // Prevent the browser-only change handler from re-enabling password creation.
  $('modal').addEventListener('change',event=>{
    if(event.target.name!=='archiveType')return;
    event.stopPropagation();
    updateArchiveCreationOptions();
  },true);

  function showNativeExtract(path,names){
    if(working){toast('Uma operação está em andamento.');return}
    if(!isNativeFolder(path)||!names.length){toast('Abra uma pasta real.');return}
    const unsupported=names.find(n=>!supportedArchiveName(n));
    if(unsupported){toast(archiveNameError(unsupported));return}
    const c={path:[...path],names:[...names],id:current().id};
    nativeExtractContext=c;
    const list=names.map(name=>'<div class="special-file">'+iconLabel('archive',esc(name))+'</div>').join('');
    const zipOnly=names.every(n=>/\.(?:zip|jar|war)$/i.test(n));
    modal('Extrair','<div class="special-list">'+list+'</div>'+
      '<label class="extract-label">Destino</label><div class="extract-path">'+iconLabel('folder',esc(displayPath(path)))+'</div>'+
      '<label class="extract-choice"><input type="checkbox" id="extractFolders" checked>Criar uma pasta para cada arquivo</label>'+
      (zipOnly?'<label class="extract-label" for="extractPassword">Senha do ZIP (se necessária)</label><input type="password" id="extractPassword" autocomplete="off">':
        '<p class="note">RAR e 7Z protegidos por senha ainda não são suportados.</p>')+
      '<p class="note" id="nativeArchiveStatus" role="status"></p>'+
      '<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-confirm-extract>Extrair</button></div>');
  }

  function nativeArchiveList(path, name){
    if(working){toast('Uma operação está em andamento.');return}
    if(!isNativeFolder(path))return;
    if(!supportedArchiveName(name)){
      modal('Formato não suportado','<p>'+esc(archiveNameError(name))+'</p><button class="action" data-modal-action="close">Fechar</button>');
      return;
    }
    modal('Abrir arquivo','<p role="status">Carregando conteúdo do arquivo...</p>');
    const loading=$('modalBody').firstElementChild;
    const showExtract=()=>{
      const button=$('modalBody').querySelector('[data-native-archive-extract]');
      if(button)button.addEventListener('click',()=>showNativeExtract(path,[name]),{once:true});
    };
    perform('archiveList',{path:filePath(path,name)},response=>{
      if($('modal').classList.contains('hidden')||$('modalBody').firstElementChild!==loading)return;
      const action='<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Fechar</button>'+
        '<button class="action" data-native-archive-extract>Extrair</button></div>';
      if(!response.ok){
        modal('Não foi possível listar','<div class="special-file">'+iconLabel('archive',esc(name))+'</div><p>'+esc(response.message||'Arquivo indisponível.')+'</p>'+action);
        showExtract();return;
      }
      const entries=response.entries||[];
      const rows=entries.map(entry=>
        '<div class="special-file">'+iconLabel(entry.folder?'folder':'file',esc(entry.name))+
        '<small>'+(entry.size<0?'Tamanho desconhecido':compactBytes(entry.size||0))+
        (entry.encrypted?' · Protegido':'')+'</small></div>').join('');
      modal('Conteúdo do arquivo',
        '<div class="special-file">'+iconLabel('archive',esc(name))+'</div>'+
        '<div class="special-list">'+(rows||'<p>Arquivo vazio.</p>')+'</div>'+
        '<p class="note">'+Number(response.count||0)+' itens no arquivo.'+
        (response.count>entries.length?' Exibindo os primeiros '+entries.length+'.':'')+'</p>'+action);
      showExtract();
    });
  }

  function archiveBusy(button,status,message){
    if(button)button.disabled=true;
    if(status)status.textContent=message;
  }
  function finishArchiveDialog(marker,button,status,r,id){
    const stillOpen=!$('modal').classList.contains('hidden')&&$('modalBody').contains(marker);
    if(stillOpen){
      if(button)button.disabled=false;
      if(status)status.textContent=r.ok?'':(r.message||'Operação não concluída.');
      if(r.ok){closeModal();if(current().id===id)exitSelection();}
    }
    render();
    toast(r.message||(r.ok?'Operação concluída.':'Operação não concluída.'));
  }
  applyExtract = function() {
    const c=nativeExtractContext;
    if(!c||!isNativeFolder(c.path))return;
    if(working){toast('Uma operação está em andamento.');return}
    const marker=$('modalBody').firstElementChild;
    const button=$('modalBody').querySelector('[data-confirm-extract]');
    const status=$('nativeArchiveStatus');
    const separate=Boolean($('extractFolders')?.checked);
    const password=$('extractPassword')?.value||'';
    archiveBusy(button,status,'Extraindo arquivos… Aguarde.');
    perform('archiveExtract',{folder:c.path,names:c.names,destination:c.path,separate,password},
      r=>finishArchiveDialog(marker,button,status,r,c.id));
  };

  // Prevent the demo's confirmation from simulating a successful write.
  $('modal').addEventListener('click',event=>{
    const button=event.target.closest('[data-confirm-archive]');
    if(!button)return;
    event.preventDefault();event.stopPropagation();
    if(working){toast('Uma operação está em andamento.');return}
    const c=nativeArchiveContext;
    if(!c||current().id!==c.id){toast('Seleção não disponível.');return}
    const type=$('modalBody').querySelector('input[name="archiveType"]:checked')?.value;
    const ext=creationExtensions[type];
    if(!ext){toast('Este formato está disponível apenas para leitura.');return}
    let name=$('archiveName')?.value.trim()||'';
    if(!name){toast('Informe um nome para o arquivo.');return}
    if(!name.toLowerCase().endsWith(ext)){
      name=name.replace(/\.(?:zip|rar|7z|tar\.gz)$/i,'')+ext;
    }
    if(name.toLowerCase()===ext||!validItemName(name)){toast('Nome inválido.');return}
    const levels={'Guardar':0,'Rápido':1,'Standard':6,'Melhor':9};
    const level=levels[$('archiveLevel')?.value]??6;
    const marker=$('modalBody').firstElementChild;
    const status=$('archiveFormatNote');
    archiveBusy(button,status,'Compactando arquivos… Aguarde.');
    perform('archiveCreate',{folder:[...c.path],names:[...c.names],name,level},
      r=>finishArchiveDialog(marker,button,status,r,c.id));
  },true);

  const originalCommand = command;
  command = function(action) {
    if(action==='extract'){
      const t=current(),names=selectedNames(t);
      hideMenu();showNativeExtract(t.path,names);return;
    }
    if(action==='openarchive'){
      const t=current(),name=selectedNames(t)[0];
      hideMenu();if(name)nativeArchiveList(t.path,name);return;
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
    if(window.PandoraImageEditor?.isOpen())return window.PandoraImageEditor.back();
    if(window.PandoraLayerViewer?.back())return true;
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
