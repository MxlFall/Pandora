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

  const browserPreview = galleryPreview;
  galleryPreview = function(file) {
    if (!file) return '';
    if (!isNativeFolder(file.path)) return browserPreview(file);
    if (file.type!=='image') return '';
    return android.mediaUrl(JSON.stringify(filePath(file.path,file.name))) || '';
  };

  openInternalFile = function(name, type, path) {
    if (!isNativeFolder(path)) {
      toast('Este módulo ainda não tem acesso nativo a esses arquivos.');
      return;
    }
    if (PandoraFormats.identify(name,type).type==='image') {
      openImageViewer(name,path);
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
  archiveDialog = function() {
    hideMenu();
    modal('Compactar','<p>Compactação ainda não está implementada no Android.</p><p>Os arquivos originais não serão modificados.</p><button class="action" data-modal-action="close">Fechar</button>');
  };

  const originalCommand = command;
  command = function(action) {
    if (action==='nativeclassic') {
      perform('classic',{path:current().path.length?current().path:[...roots.map(r=>r.name).slice(0,1)]},()=>{hideMenu()});
      return;
    }
    if (action==='openas' || action==='install' || action==='openarchive') {
      const t=current(),name=selectedNames(t)[0];
      if (!name) return;
      openInternalFile(name,classifiedType(name),t.path);
      hideMenu();return;
    }
    if (['extract','playsequence','playlist'].includes(action)) {
      hideMenu();toast('Essa função ainda não está disponível no Android.');return;
    }
    return originalCommand(action);
  };
  const originalMainMenu=mainMenu;
  mainMenu = function() {
    originalMainMenu();
    if (rootNames.size) {
      const menu=$('menu');
      menu.insertAdjacentHTML('beforeend',
        '<button class="submenu-row" data-menu="nativeclassic">'+iconLabel('folder','Explorador clássico')+'</button>');
    }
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
    render();
  };
  window.pandoraAndroidBack = function() {
    if (typeof imageViewerState!=='undefined'&&imageViewerState) {
      ivClose();return true;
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

  // The initial HTML was rendered with demo roots by app.js. Immediately
  // replace it with actual device roots, before the user interacts.
  render();
})();
