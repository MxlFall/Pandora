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
    try { const result=JSON.parse(raw);if(!result||typeof result!=='object'||Array.isArray(result))throw Error('invalid native response');return result; }
    catch (e) { return {ok:false, message:'Resposta do Android inválida.'}; }
  };
  try { android.setViewerTheme(pandoraTheme); } catch(_) {}
  function readNativeRoots(){try{const result=asJson(android.roots());return result.ok&&Array.isArray(result.roots)&&result.roots.every(r=>r&&typeof r.name==='string'&&r.name.length>0)?result:{ok:false,roots:[]};}catch(_){return {ok:false,roots:[]}}}
  const rootResult = readNativeRoots();
  const roots = rootResult.ok ? rootResult.roots : [];
  try {
    const name = android.appVersion();
    const badge = document.getElementById('appVersion');
    if (badge) badge.textContent = name ? 'v' + name : 'Versão indisponível';
  } catch (e) {}
  const rootNames = new Set(roots.map(r => r.name));
  DEMO_STORAGE.splice(0, DEMO_STORAGE.length, ...roots);
  function refreshStorageIndicator(){
    if(document.hidden)return;
    try{
      const result=readNativeRoots();
      if(!result.ok)return;
      const changed=JSON.stringify(result.roots)!==JSON.stringify(roots);
      if(changed){
        roots.splice(0,roots.length,...result.roots);
        DEMO_STORAGE.splice(0,DEMO_STORAGE.length,...roots);
        rootNames.clear();roots.forEach(root=>rootNames.add(root.name));
      }
      if(changed){
        if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='home'&&!searchOpen)render();
        else{const indicator=$('tabs').querySelector('.storage-remaining');if(indicator)indicator.outerHTML=storageIndicatorHTML()}
      }
    }catch(_){}
  }

  const dirCache = new Map();
  const metadataCache = new Map();
  const directoryPending=new Map(),directoryErrors=new Map(),sortedDirectories=new WeakMap();
  let directoryEpoch=0,renderingExplorer=false;
  const folderCountCache=new Map();let folderCountObserver=null,folderCountBusy=false;
  function releaseDirectoryListing(token){if(token)try{android.releaseDirectoryListing(token.scanId)}catch(_){}}
  function cancelDirectory(key){const token=directoryPending.get(key);directoryPending.delete(key);releaseDirectoryListing(token)}
  function invalidateDirectories(){directoryEpoch++;for(const key of directoryPending.keys())cancelDirectory(key);directoryErrors.clear();dirCache.clear();metadataCache.clear();folderCountCache.clear()}
  function removeDirectory(key){const old=dirCache.get(key);if(old){for(const name of old.entries){const itemKey=pathKey([...old.path,name[0]]);metadataCache.delete(itemKey);folderCountCache.delete(itemKey)}dirCache.delete(key)}}
  // Local mutations invalidate the affected subtree and ancestors only.
  // Other operations and storage permission changes retain full invalidation.
  function invalidateLocalDirectory(folder){
    if(!Array.isArray(folder)||!folder.length||!folder.every(p=>typeof p==='string')||!isNativeFolder(folder)){
      invalidateDirectories();return;
    }
    const prefix=(a,b)=>a.length<=b.length&&a.every((part,i)=>part===b[i]);
    const affected=key=>{
      try{const path=JSON.parse(key);return Array.isArray(path)&&(prefix(path,folder)||prefix(folder,path))}
      catch(_){return true}
    };
    for(const key of [...dirCache.keys()])if(affected(key))removeDirectory(key);
    // Deleting a pending token prevents a late native response from restoring stale data.
    for(const key of [...directoryPending.keys()])if(affected(key))cancelDirectory(key);
    for(const key of [...directoryErrors.keys()])if(affected(key))directoryErrors.delete(key);
    for(const key of [...metadataCache.keys()])if(affected(key))metadataCache.delete(key);
    for(const key of [...folderCountCache.keys()])if(affected(key))folderCountCache.delete(key);
  }
  function directoryEvictionKey(cache,activeKey,maxDirectories=16,maxEntries=25000){
    if(cache.size<=1||(cache.size<=maxDirectories&&[...cache.values()].reduce((sum,x)=>sum+x.entries.length,0)<=maxEntries))return null;
    for(const key of cache.keys())if(key!==activeKey)return key;
    return null;
  }
  // A periodic revalidation of an unchanged folder should not replace its
  // metadata arrays, cached sort order or live image elements.
  function sameDirectorySnapshot(cached,rows,metadata,path){
    return !!cached&&cached.entries.length===rows.length&&rows.every((row,i)=>{
      const old=cached.entries[i],meta=metadata.get(pathKey([...path,String(row[0])]));
      return old[0]===String(row[0])&&old[1]===row[1]&&!!meta&&meta.size===(Number(row[2])||0)&&
        meta.modified===(Number(row[3])||0)&&meta.thumbUrl===(typeof row[4]==='string'?row[4]:'');
    });
  }
  function rememberDirectory(path,response,limit){
    const key=pathKey(path);removeDirectory(key);directoryErrors.delete(key);
    const entries=(response.items||[]).map(row=>{const name=String(row[0]);metadataCache.set(pathKey([...path,name]),{size:Number(row[2])||0,thumbUrl:typeof row[4]==='string'?row[4]:'',date:Number(row[3])||0,created:null,modified:Number(row[3])||0});return [name,row[1]]});
    const value={timestamp:Date.now(),entries,path:[...path],limit,count:Number(response.count)||entries.length,truncated:!!response.truncated};
    dirCache.set(key,value);
    const tab=current(),activeKey=tab&&tab.kind==='folder'?pathKey(tab.path):key;
    for(let evict;(evict=directoryEvictionKey(dirCache,activeKey))!==null;)removeDirectory(evict);
    return value;
  }
  // Assemble one complete directory before sorting or exposing select-all.
  function acceptDirectoryPage(token,response){
    if(!response.ok)throw Error(response.message||'Não foi possível abrir a pasta.');
    const count=response.count,next=response.next,rows=response.items;
    if(!Number.isSafeInteger(count)||!Number.isSafeInteger(next)||!Array.isArray(rows)||
      count<0||rows.length>512||next!==token.offset+rows.length||next>count||
      (token.count!==null&&token.count!==count)||(next<count&&rows.length===0)||
      rows.some(r=>!Array.isArray(r)||typeof r[0]!=='string'||typeof r[1]!=='string'))
      throw Error('Resposta de listagem inválida.');
    token.count=count;token.offset=next;token.rows.push(...rows);
    return next===count;
  }
  function requestDirectory(path){
    const key=pathKey(path);if(directoryPending.has(key)||directoryErrors.has(key))return;
    const token={epoch:directoryEpoch,scanId:sessionPrefix+(++counter),offset:0,count:null,rows:[]};directoryPending.set(key,token);
    const valid=()=>directoryPending.get(key)===token&&token.epoch===directoryEpoch;
    const visible=()=>{const t=current();return t&&t.kind==='folder'&&pathKey(t.path)===key};
    function finish(error){
      if(!valid())return;
      cancelDirectory(key);
      const cached=dirCache.get(key);
      const unchanged=!error&&sameDirectorySnapshot(cached,token.rows,metadataCache,path);
      if(error)directoryErrors.set(key,error);
      else if(unchanged){cached.timestamp=Date.now();directoryErrors.delete(key)}
      else rememberDirectory(path,{items:token.rows,count:token.count,truncated:false},token.count);
      if(visible()&&(!unchanged||current()._explorerRestore)){
        const tab=current(),restore=tab._explorerRestore;
        if(!error&&restore&&restore.key===key){tab._scrollTop=restore.top;tab._resetScroll=true;delete tab._explorerRestore;}
        if(!deferGestureRefresh(tab))render();
      }
    }
    function nextPage(){
      if(!valid())return;
      if(!visible()){cancelDirectory(key);return}
      const id=sessionPrefix+(++counter);
      callbacks.set(id,response=>{
        if(!valid()){releaseDirectoryListing(token);return}
        if(!visible()){cancelDirectory(key);return}
        try{if(acceptDirectoryPage(token,response))finish();else nextPage()}
        catch(e){finish(e.message||'Falha ao consultar a pasta.')}
      });
      try{android.submit(id,'directoryListPage',JSON.stringify({path,scanId:token.scanId,offset:token.offset}))}
      catch(e){callbacks.delete(id);finish('Falha ao consultar a pasta.')}
    }
    nextPage();
  }
  const trashIds = new Map(),trashAliases=new Map();
  let trashError='';
  let readCount = 0;
  const MAX_DIRECTORY_READS = 180;
  let counter = 0;
  const sessionPrefix='n'+Date.now().toString(36)+Math.random().toString(36).slice(2,7)+'_';
  const callbacks = new Map();
  let quickWorking = false;
  const progressJobs=new Map();
  const filePath = (folder, name) => [...folder, name];
  const moduleLabels={gallery:'Galeria',video:'Vídeo',audio:'Música',book:'Biblioteca',app:'Aplicativos',convert:'Conversor',archive:'Compactados'};
  const ruleKey='pandora.module-hidden.v1';
  let moduleRules={};
  function moduleRuleMatches(rule,path){return Array.isArray(rule)&&Array.isArray(path)&&rule.length<=path.length&&rule.every((part,i)=>part===path[i])}
  function normalizeModuleRules(source){
    const normalized={};
    for(const kind of Object.keys(moduleLabels)){
      const raw=source&&Array.isArray(source[kind])?source[kind]:[];
      const rules=raw.filter(p=>Array.isArray(p)&&p.length>=2&&p.every(s=>typeof s==='string'&&s.length>0&&s!=='.'&&s!=='..')).sort((a,b)=>a.length-b.length);
      normalized[kind]=[];
      for(const rule of rules)if(!normalized[kind].some(parent=>moduleRuleMatches(parent,rule)))normalized[kind].push([...rule]);
    }
    return normalized;
  }
  try{moduleRules=normalizeModuleRules(JSON.parse(localStorage.getItem(ruleKey)||'{}'))}catch(_){moduleRules=normalizeModuleRules({})}
  let rulesRevision=0;
  function hiddenInModule(kind,path){return (moduleRules[kind]||[]).some(rule=>moduleRuleMatches(rule,path))}
  function persistModuleRules(){
    moduleRules=normalizeModuleRules(moduleRules);
    try{localStorage.setItem(ruleKey,JSON.stringify(moduleRules))}catch(_){}
    rulesRevision++;galleryCache.clear();moduleVisibleMemo=null;
  }
  function hiddenRulePaths(kind){return (moduleRules[kind]||[]).filter(Array.isArray)}
  function addModuleRules(kind,paths){
    if(!moduleLabels[kind])return;
    let rules=hiddenRulePaths(kind);
    for(const path of paths){
      if(!isNativeFolder(path)||path.length<2)continue;
      if(!rules.some(rule=>moduleRuleMatches(rule,path))){
        rules=rules.filter(rule=>!moduleRuleMatches(path,rule));rules.push([...path]);
      }
    }
    moduleRules[kind]=rules;
    // Applying a hide rule must leave that module in its normal filtered view.
    const title=moduleLabels[kind];
    for(const tab of tabs)if((kind==='gallery'&&tab.kind==='gallery')||(tab.kind==='module'&&tab.title===title))tab.showModuleExcluded=false;
  }
  function hideFromModule(kind,paths){
    addModuleRules(kind,paths);persistModuleRules();hideMenu();exitSelection();toast('Escondido de '+moduleLabels[kind]+'. Nenhum arquivo foi alterado.');
  }
  let moduleHideContext=null;
  function moduleHideMenu(){
    const t=current();let paths=[],contextPath=pathKey(t.path);
    if(t.kind==='folder'){
      if(!isNativeFolder(t.path))return;
      paths=selectedNames(t).map(n=>filePath(t.path,n));
    }else if(t.kind==='gallery'){
      paths=gallerySelected(t).map(f=>f.type==='folder'?[...f.path]:filePath(f.path,f.name));
    }else if(t.kind==='module'){
      paths=modulePicked(t).map(r=>r.path);
    }else return;
    paths=paths.filter(p=>Array.isArray(p)&&isNativeFolder(p)&&p.length>=2);
    if(!paths.length||!t.selected.size)return;
    moduleHideContext={id:t.id,path:contextPath,paths};
    const icons={gallery:'image',video:'video',audio:'music',book:'books',app:'app',convert:'convert',archive:'archive'};
    const body=menuHeading('Esconder do módulo','eye',true)+'<div class="module-hide-grid">'+Object.entries(moduleLabels).map(([kind,label])=>'<label class="module-hide-choice"><input type="checkbox" value="'+kind+'" data-module-hide-choice '+(paths.every(path=>hiddenInModule(kind,path))?'checked':'')+'>'+icon(icons[kind])+'<span>'+esc(label)+'</span></label>').join('')+'</div><div class="module-hide-actions"><button data-menu="main">'+iconLabel('close','Cancelar')+'</button><button data-menu="modulehide:apply">'+iconLabel('check','Aplicar')+'</button></div>';
    openMenu(body,'module-hide-menu');
  }
  function moduleRulesDialog(kind){
    const rules=hiddenRulePaths(kind);
    modal('Gerenciar escondidos','<p>'+esc(moduleLabels[kind]||'')+' · '+rules.length+' item(ns) ou pasta(s) ocultada(s)</p><p class="note">Ocultar afeta somente este módulo; os arquivos não são alterados. Use reexibir para mostrar o item novamente.</p>'+
      (rules.length?rules.map((rule,i)=>'<div class="module-rule-row"><span>'+esc(displayPath(rule))+'</span><button data-rule-remove="'+i+'" data-rule-kind="'+kind+'" aria-label="Reexibir">'+icon('restore')+'</button></div>').join('')+'<div class="dialog-actions"><button class="action secondary" data-rule-clear="'+kind+'">Reexibir todos</button></div>':'<p>Nenhum item escondido deste módulo.</p>'));
  }
  $('modal').addEventListener('click',e=>{
    const clear=e.target.closest('[data-rule-clear]');
    if(clear){const kind=clear.dataset.ruleClear;if(moduleLabels[kind]){moduleRules[kind]=[];persistModuleRules();render();moduleRulesDialog(kind);}return;}
    const btn=e.target.closest('[data-rule-remove]');if(!btn)return;
    e.preventDefault();e.stopImmediatePropagation();
    const kind=btn.dataset.ruleKind,i=Number(btn.dataset.ruleRemove);
    if(!moduleLabels[kind])return;
    moduleRules[kind]=hiddenRulePaths(kind).filter((_,n)=>n!==i);persistModuleRules();render();moduleRulesDialog(kind);
  },true);
  // Suppress Android text ActionMode on non-editable areas, without blocking
  // the existing long press file-selection gesture.
  function editableTarget(target){return Boolean((target == null || target.closest == null ? void 0 : target.closest('input:not([type=checkbox]):not([type=radio]):not([type=button]):not([type=submit]),textarea,[contenteditable=true]')))}
  for(const type of ['selectstart','contextmenu','dragstart'])document.addEventListener(type,e=>{
    if(!editableTarget(e.target)){e.preventDefault();if(type==='selectstart')((()=>{var _window$getSelection; return (_window$getSelection = window.getSelection()) == null ? void 0 : _window$getSelection.removeAllRanges()})())}
  },true);
  document.addEventListener('selectionchange',()=>{
    const selection=window.getSelection();
    if(selection&&!selection.isCollapsed&&!editableTarget(((()=>{var _selection$anchorNode; return (_selection$anchorNode = selection.anchorNode) == null ? void 0 : _selection$anchorNode.parentElement})())))selection.removeAllRanges();
  });
  document.addEventListener('pointerdown',e=>{if(!editableTarget(e.target))((()=>{var _window$getSelection; return (_window$getSelection = window.getSelection()) == null ? void 0 : _window$getSelection.removeAllRanges()})())},true);
  const selectedNames = (t=current()) => [...t.selected];
  const isNativeFolder = (path) =>
    Array.isArray(path) && path.length > 0 && rootNames.has(path[0]);

  function deliverNativeResult(id,response){
    const callback=callbacks.get(id);if(!callback)return false;
    callbacks.delete(id);
    try{callback(response&&typeof response==='object'&&!Array.isArray(response)?response:{ok:false,message:'Resposta do Android inválida.'})}
    catch(e){console.error('Falha ao processar resposta nativa',id,e);toast('Não foi possível atualizar a interface.');}
    finally{try{android.acknowledgeOperation(id)}catch(e){console.warn('Falha ao confirmar operação',id,e)}}
    return true;
  }
  window.PandoraNativeResult=(id,raw)=>deliverNativeResult(id,asJson(raw));
  let progressJob=null;
  const progressActions={packageInstall:'Preparando instalação',musicTags:'Salvando MP3',moduleImageEdit:'Editando imagens',moduleAppBackup:'Salvando backup',transfer:'Transferindo',trash:'Movendo para a lixeira',archiveCreate:'Compactando',archiveExtract:'Descompactando',archiveExtractSelection:'Extraindo seleção',archiveEdit:'Atualizando ZIP',archiveVerify:'Verificando integridade',eraseBatch:'Apagando definitivamente',moduleConvert:'Convertendo',moduleExtract:'Descompactando',restore:'Restaurando',erase:'Apagando definitivamente',restoreBatch:'Restaurando',trashEraseBatch:'Apagando definitivamente'};
  const operationOverlay=document.createElement('div');
  operationOverlay.id='nativeOperationOverlay';operationOverlay.hidden=true;
  operationOverlay.innerHTML='<section class="native-operation" role="dialog" aria-label="Progresso da operação"><h3></h3><div class="op-route"></div><div class="op-name"></div><div class="op-item-text"></div><progress class="op-item"></progress><div class="op-total-text"></div><progress class="op-total"></progress><div class="op-conflict" hidden></div><div class="op-buttons"><button data-op="switch">Outra tarefa</button><button data-op="cancel">Cancelar</button><button data-op="hide">Ocultar</button></div></section>';
  document.body.append(operationOverlay);
  const opBadge=document.createElement('button');opBadge.className='op-badge';opBadge.hidden=true;opBadge.textContent='Operação em andamento';document.body.append(opBadge);
  const op=(s)=>operationOverlay.querySelector(s);
  function pollOperation(){
    let job=progressJob;if(!job)return;
    for(const candidate of progressJobs.values()){
      const state=asJson(android.operationStatus(candidate.id));
      if(state.conflict&&candidate.conflict!==state.conflict+'|'+state.deadline+'|'+state.conflictToken){
        progressJob=job=candidate;operationOverlay.hidden=false;opBadge.hidden=true;break;
      }
    }
    const d=asJson(android.operationStatus(job.id));
    op('.op-route').textContent=job.route;
    op('[data-op="switch"]').hidden=progressJobs.size<2;
    op('h3').textContent=job.title;
    op('.op-name').textContent=d.name||'Preparando…';
    op('.op-item-text').textContent=(d.phase||'Preparando')+(d.size>0?' · '+formatBytes(d.bytes||0)+' / '+formatBytes(d.size):'');
    const item=op('.op-item');
    if(d.size>0){item.max=d.size;item.value=Math.min(d.size,d.bytes||0)}else item.removeAttribute('value');
    op('.op-total-text').textContent=(d.done||0)+' / '+(d.total||job.total||'…')+' itens';
    const total=op('.op-total');if(d.total>0){total.max=d.total;total.value=Math.min(d.total,d.done||0)}else total.removeAttribute('value');
    opBadge.textContent=progressJobs.size+' operação(ões) · '+job.title+' · '+(d.done||0)+'/'+(d.total||job.total||'…');
    if(d.conflict){
      const key=d.conflict+'|'+d.deadline+'|'+d.conflictToken;
      if(job.conflict!==key){job.conflict=key;operationOverlay.hidden=false;opBadge.hidden=true}
      const c=op('.op-conflict');c.hidden=false;
      if(c.dataset.conflict!==key){
        c.dataset.conflict=key;
        c.innerHTML='<strong>Nome já existente</strong><p>'+esc(d.conflict)+'</p><small></small><label class="delete-check"><input type="checkbox" data-conflict-all> Aplicar a todos desta tarefa</label><div class="op-buttons"><button data-op="skip">Ignorar</button><button data-op="keep">Manter ambos</button></div>';c.dataset.token=String(d.conflictToken);
      }
      c.querySelector('small').textContent='Sem resposta, este item será ignorado em '+Math.max(0,Math.ceil((d.deadline-Date.now())/1000))+' s.';
    }else{job.conflict=null;op('.op-conflict').hidden=true}
    op('[data-op="cancel"]').disabled=Boolean(d.cancelled);
    if(d.cancelled)op('.op-name').textContent='Cancelando com segurança…';
  }
  operationOverlay.addEventListener('click',e=>{
    const cmd=((()=>{var _e$target$closest; return (_e$target$closest = e.target.closest('[data-op]')) == null ? void 0 : _e$target$closest.dataset.op})());if(!cmd||!progressJob)return;
    if(cmd==='switch'){const list=[...progressJobs.values()];progressJob=list[(list.indexOf(progressJob)+1)%list.length];progressJob.minimized=false;pollOperation()}
    else if(cmd==='hide'){progressJob.minimized=true;operationOverlay.hidden=true;opBadge.hidden=false}
    else if(cmd==='cancel'){android.cancelOperation(progressJob.id);op('[data-op="cancel"]').disabled=true}
    else if(cmd==='skip'||cmd==='keep'){const c=op('.op-conflict'),all=((()=>{var _c$querySelector; return (_c$querySelector = c.querySelector('[data-conflict-all]')) == null ? void 0 : _c$querySelector.checked})());android.resolveDuplicateToken(progressJob.id,cmd+(all?'All':''),c.dataset.token||'');c.hidden=true}
  });
  opBadge.onclick=()=>{if(progressJob){progressJob.minimized=false;operationOverlay.hidden=false;opBadge.hidden=true}};
  let progressTimer=null;
  function beginOperation(id,command,payload,recovered=false){
    if(!progressActions[command])return;
    progressJob={id,minimized:recovered,title:command==='trash'&&payload.confirmPermanent?'Excluindo definitivamente':command==='transfer'?(payload.move?'Movendo':'Copiando'):progressActions[command],total:((()=>{var _payload$names; return (_payload$names = payload.names) == null ? void 0 : _payload$names.length})())||((()=>{var _payload$ids; return (_payload$ids = payload.ids) == null ? void 0 : _payload$ids.length})())||((()=>{var _payload$paths; return (_payload$paths = payload.paths) == null ? void 0 : _payload$paths.length})())||0,
      route:[payload.folder?'De: '+payload.folder.join('/'):'',payload.destination?'Para: '+payload.destination.join('/'):''].filter(Boolean).join('\n')};
    progressJobs.set(id,progressJob);
    operationOverlay.hidden=recovered;opBadge.hidden=!recovered;pollOperation();
    if(!progressTimer)progressTimer=setInterval(pollOperation,250);
  }
  function endOperation(id){
    if(!progressJobs.delete(id))return;
    if((progressJob == null ? void 0 : progressJob.id)===id)progressJob=progressJobs.values().next().value||null;
    if(!progressJobs.size){clearInterval(progressTimer);progressTimer=null;operationOverlay.hidden=true;opBadge.hidden=true;op('.op-conflict').hidden=true}
    else {operationOverlay.hidden=progressJob.minimized;opBadge.hidden=!progressJob.minimized;pollOperation()}
  }
  const mutationCommands=new Set(['musicTags','create','rename','transfer','trash','archiveCreate','archiveExtract','archiveExtractSelection','archiveEdit','restore','erase','eraseBatch','restoreBatch','trashEraseBatch','moduleConvert','moduleExtract','moduleAppBackup','moduleImageEdit']);
  let operationErrors=[];
  const errorBadge=document.createElement('button');errorBadge.className='operation-error-badge';errorBadge.hidden=true;document.body.append(errorBadge);
  function refreshErrorBadge(){errorBadge.hidden=!operationErrors.length;errorBadge.innerHTML=iconLabel('info',operationErrors.length+' falha(s) · Detalhes')}
  errorBadge.addEventListener('click',()=>showOperationErrors());
  function operationError(command,response){
    if(response.ok||!mutationCommands.has(command)||response.safRequired)return;
    const entries=Array.isArray(response.errors)&&response.errors.length?response.errors:[response.message||'O Android não informou a causa da falha.'];
    operationErrors.push({command,completed:Number(response.completed||0),entries});
    if(operationErrors.length>30)operationErrors.shift();
    refreshErrorBadge();showOperationErrors();
  }
  function showOperationErrors(){
    if(!operationErrors.length)return;
    if(!$('modal').classList.contains('hidden')||!operationOverlay.hidden)return;
    const currentError=operationErrors[0];
    modal('Falha na operação','<div class="operation-error-details"><p class="operation-error-summary">'+esc(progressActions[currentError.command]||({'create':'Criar','rename':'Renomear'})[currentError.command]||'Operação')+' · '+currentError.completed+' concluído(s)</p>'+currentError.entries.map(s=>'<div class="operation-error-entry">'+icon('info')+'<span>'+esc(String(s))+'</span></div>').join('')+'</div><div class="dialog-actions"><button class="action" data-operation-error-ok>'+iconLabel('check','OK')+'</button></div>');
  }
  $('modal').addEventListener('click',e=>{
    if(!e.target.closest('[data-operation-error-ok]'))return;
    e.preventDefault();e.stopImmediatePropagation();operationErrors.shift();refreshErrorBadge();closeModal();if(operationErrors.length)showOperationErrors();
  },true);
  function perform(command, payload, onDone) {
    if(command==='moduleConvert'&&!Number.isFinite(payload.jpegQuality))payload.jpegQuality=Number(savedOption('jpeg'));
    const heavy=Boolean(progressActions[command]);
    const archiveRead=['archiveBrowse','archivePreview','archiveDirectory','archiveThumbnails','archiveVerify','archiveNested','archiveEncoding','archiveUnlock','archiveProperties','archiveSearch','archiveOpen'].includes(command);
    if(heavy&&progressJobs.size>=3){toast('Limite de 3 operações em andamento.');return false}
    if(!heavy&&!archiveRead&&quickWorking){toast('Aguarde a operação rápida.');return false}
    if(!heavy&&!archiveRead)quickWorking=true;
    const id = sessionPrefix + (++counter);
    callbacks.set(id, response => {
      if(!heavy&&!archiveRead)quickWorking=false;
      endOperation(id);
      if(mutationCommands.has(command)){
        if((command==='create'||command==='rename')&&Array.isArray(payload.folder))invalidateLocalDirectory(payload.folder);
        else if(command==='transfer'&&Array.isArray(payload.folder)&&Array.isArray(payload.destination)){
          invalidateLocalDirectory(payload.destination);
          if(payload.move)invalidateLocalDirectory(payload.folder);
        }else invalidateDirectories();
      }
      if(command==='transfer'&&payload.move&&response.destinations){
        const from=payload.folder;
        const remap=path=>{
          if(path.length<=from.length||!from.every((part,i)=>part===path[i]))return path;
          const newName=response.destinations[path[from.length]];
          return typeof newName==='string'?[...payload.destination,newName,...path.slice(from.length+1)]:path;
        };
        favorites=favorites.map(remap);saveFavorites();remapLists(remap);remapFileTags(remap);
        for(const kind of Object.keys(moduleLabels))moduleRules[kind]=hiddenRulePaths(kind).map(remap);
        persistModuleRules();
      }
      try{
        if (onDone) onDone(response);
        else { toast(response.message || (response.ok?'Operação concluída.':'Não foi possível concluir a operação.')); render(); }
      }finally{
      if(mutationCommands.has(command)&&!response.safRequired){
        // A successfully created empty folder has no indexed files. Preserve
        // both media catalogues; other mutations still reconcile with storage.
        const emptyFolder=command==='create'&&payload.kind==='folder'&&response.ok;
        if(!emptyFolder){
          galleryDirty=true;if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='gallery')requestMediaIndex(true);
          moduleDirty=true;if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='module')requestModuleIndex(true);
        }
      }
      if(Array.isArray(response.safRequired))android.requestSaf(JSON.stringify(response.safRequired));
      else operationError(command,response);
      }
    });
    try {
      android.submit(id, command, JSON.stringify(payload));
      beginOperation(id,command,payload);
      return true;
    } catch (e) {
      callbacks.delete(id);
      endOperation(id);
      if(!heavy&&!archiveRead)quickWorking=false;
      if(archiveRead&&onDone)onDone({ok:false,message:'Falha na comunicação com o Android.'});
      else toast('Falha na comunicação com o Android.');
      return false;
    }
  }
  function reconcileOperations(){
    try{
      const snapshot=asJson(android.operationList());
      for(const job of snapshot.jobs||[]){
        if(!progressJobs.has(job.id))beginOperation(job.id,job.command,job.request||{},true);
      }
      for(const done of snapshot.completed||[]){
        if(!deliverNativeResult(done.id,done.response)){
          endOperation(done.id);
          android.acknowledgeOperation(done.id);
          invalidateDirectories();galleryDirty=true;moduleDirty=true;
          if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='gallery')requestMediaIndex(true);
          if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='module')requestModuleIndex(true);
          render();toast(((()=>{var _done$response; return (_done$response = done.response) == null ? void 0 : _done$response.message})())||'Operação finalizada.');operationError(done.command,done.response||{});
        }
      }
    }catch(e){console.warn('Falha ao recuperar tarefas',e)}
  }
  function trashNativePath(path){
    if(path.length<2)return null;
    if(!trashIds.has(path[1]))getDirectory(['Lixeira']);
    const record=trashIds.get(path[1]);
    return record?['Lixeira',record.id,record.name,...path.slice(2)]:null;
  }
  function getDirectory(path) {
    if (!Array.isArray(path) || !path.length) return [];
    if (path[0] === 'Lixeira' && path.length===1) {
      const key=pathKey(path),cached=dirCache.get(key);
      if(cached&&Date.now()-cached.timestamp<15000)return cached.entries;
      const raw=asJson(android.trashList());
      trashError=raw.ok?'':raw.message||'Não foi possível consultar a Lixeira.';
      if(!raw.ok)return [];
      const entries=raw.entries.map(entry=>{
        let name=trashAliases.get(entry.id);
        if(!name){
          name=entry.name;
          const dot=entry.type==='folder'?-1:name.lastIndexOf('.');
          const stem=dot>0?name.slice(0,dot):name,ext=dot>0?name.slice(dot):'';
          for(let i=1;trashIds.has(name);i++)name=stem+' ('+String(i).padStart(2,'0')+')'+ext;
          trashAliases.set(entry.id,name);
        }
        trashIds.set(name,{id:entry.id,name:entry.name,original:entry.original,date:entry.date});
        metadataCache.set(pathKey([...path,name]),{size:Number(entry.size)||0,originalName:entry.name,thumbUrl:entry.thumbUrl||'',date:entry.date,modified:Number(entry.modified)||entry.date,created:null,available:entry.available!==false,original:typeof entry.original==='string'?entry.original:''});
        return [name,entry.type];
      });
      dirCache.set(key,{timestamp:Date.now(),entries,path:[...path],limit:entries.length,count:entries.length,truncated:false});
      return entries;
    }
    const nativePath=path[0]==='Lixeira'?trashNativePath(path):isNativeFolder(path)?path:null;
    if (!nativePath) return [];
    const key=pathKey(path),cached=dirCache.get(key);
    const tab=current(),activeFolder=(tab == null ? void 0 : tab.kind)==='folder'&&isNativeFolder(tab.path)&&pathKey(tab.path)===key;
    if(cached){
      dirCache.delete(key);dirCache.set(key,cached);
      if(Date.now()-cached.timestamp<60000&&(!activeFolder||!cached.truncated))return cached.entries;
      if(activeFolder){if(!selectionMode)requestDirectory(path);return cached.truncated?[]:cached.entries}
    }
    if(renderingExplorer&&activeFolder&&!searchQuery(tab)){
      requestDirectory(path);
      return (cached == null ? void 0 : cached.entries)||[];
    }
    if(readCount++>=MAX_DIRECTORY_READS)return (cached == null ? void 0 : cached.entries)||[];
    const response=asJson(android.listDirectory(JSON.stringify(nativePath)));
    if(!response.ok)return (cached == null ? void 0 : cached.entries)||[];
    return rememberDirectory(path,response,3000).entries;
  }
  itemsAt = getDirectory;

  const baseItemList=itemList;
  itemList=function(t,ignore=false){
    if((t == null ? void 0 : t.kind)!=='folder'||!isNativeFolder(t.path))return baseItemList(t,ignore);
    const entries=getDirectory(t.path),p=prefs(t);
    const key=JSON.stringify([p.hidden,p.sort,p.ascending,ignore?null:viewOnlyRules[pathKey(t.path)]||null]);
    const old=sortedDirectories.get(entries);
    if((old == null ? void 0 : old.key)===key)return old.items;
    const items=baseItemList(t,ignore);sortedDirectories.set(entries,{key,items});return items;
  };
  const explorerBatch=120;
  let explorerObserver=null;
  const baseBrowserHTML=browserHTML;
  function explorerMoreHTML(shown,total){
    return shown<total?progressiveMarker('data-explorer-more'):'';
  }
  browserHTML=function(t){
    if((t == null ? void 0 : t.kind)==='folder'&&t.path[0]==='Lixeira'){
      const all=itemList(t),cached=dirCache.get(pathKey(t.path));
      if(t.path.length===1&&trashError)return '<p class="explorer-notice">'+esc(trashError)+'</p><button class="explorer-more" data-trash-refresh>Atualizar</button>';
      const shown=Math.min(t._trashLimit||120,all.length);
      return (t.path.length===1?'<p class="module-note">'+all.length+' item(ns) na Lixeira · Não desinstale o Pandora antes de restaurar seus arquivos.</p>':'')+((cached == null ? void 0 : cached.truncated)?'<p class="explorer-notice">Listagem limitada: '+cached.entries.length+' de '+cached.count+' itens.</p>':'')+explorerGridHTML(t,all.slice(0,shown),prefs(t),false,'data-file','A Lixeira está vazia.')+(shown<all.length?progressiveMarker('data-trash-more'):'');
    }
    if((t == null ? void 0 : t.kind)!=='folder'||!isNativeFolder(t.path))return baseBrowserHTML(t);
    const key=pathKey(t.path),all=itemList(t),cached=dirCache.get(key);
    if(!cached||cached.truncated){
      if(directoryErrors.has(key))return '<div class="explorer-status"><p>'+esc(directoryErrors.get(key))+'</p><button class="action secondary" data-explorer-retry>'+iconLabel('refresh','Tentar novamente')+'</button></div>';
      return '<p class="empty-message explorer-status">'+iconLabel('folder','Carregando pasta…')+'</p>';
    }
    if(t._explorerKey!==key){t._explorerKey=key;t._explorerLimit=explorerBatch}
    t._explorerSnapshot=all;
    const shown=Math.min(t._explorerLimit||explorerBatch,all.length);
    const stale=directoryErrors.has(key)?'<div class="explorer-notice">'+esc(directoryErrors.get(key))+' <button class="explorer-more" data-explorer-retry>'+iconLabel('refresh','Tentar novamente')+'</button></div>':'';
    const warning=cached.truncated?'<p class="explorer-notice">'+iconLabel('info','Carregando listagem completa: '+cached.entries.length+' de '+cached.count+' itens.')+'</p>':'';
    return stale+warning+explorerGridHTML(t,all.slice(0,shown),prefs(t),false,'data-file','Pasta vazia.')+explorerMoreHTML(shown,all.length);
  };
  function appendExplorer(t){
    if(current()!==t||searchQuery(t)||t.kind!=='folder'||!isNativeFolder(t.path))return;
    const page=$('pages').querySelector('[data-page="'+t.id+'"]'),grid=(page == null ? void 0 : page.querySelector('.file-grid')),more=(page == null ? void 0 : page.querySelector('[data-explorer-more]'));
    if(!grid||!more)return;
    const all=t._explorerSnapshot||[],start=grid.children.length,end=Math.min(start+explorerBatch,all.length);
    if(end<=start){more.remove();return}
    const template=document.createElement('template');
    template.innerHTML=explorerGridHTML(t,all.slice(start,end),prefs(t),false,'data-file');
    const next=template.content.querySelector('.file-grid');if(!next)return;
    grid.append(...Array.from(next.children));t._explorerLimit=end;
    more.outerHTML=explorerMoreHTML(end,all.length);
    syncSelectionCards(t,null,true);watchExplorer(t);refreshExplorerThumbs();
  }
  window.PandoraFolderCount=function(t,f){
    if(t.kind==='archive')return f.folderCount||{error:true};
    const key=pathKey([...t.path,f.name]),found=folderCountCache.get(key);
    return found&&Date.now()-found.time<15000?found.value:null;
  };
  function countVisibleFolders(t){
    if(folderCountBusy||current()!==t||t.kind!=='folder'||searchQuery(t))return;
    const p=prefs(t);if(p.view!=='lista'||p.size==='small')return;
    const page=$('pages').querySelector('[data-page="'+t.id+'"]');
    if(!page)return;
    const boundary=page.getBoundingClientRect(),pending=[];
    for(const node of page.querySelectorAll('[data-folder-count]')){
      const rect=node.getBoundingClientRect();
      if(rect.bottom<boundary.top-140||rect.top>boundary.bottom+140)continue;
      const name=node.dataset.folderCount,key=pathKey([...t.path,name]),cached=folderCountCache.get(key);
      if(cached&&Date.now()-cached.time<15000){node.textContent=listCountText(cached.value);node.removeAttribute('data-folder-count');continue}
      const full=[...t.path,name],native=full[0]==='Lixeira'?trashNativePath(full):isNativeFolder(t.path)?full:null;
      if(!native){node.textContent='Indisponível';node.removeAttribute('data-folder-count');continue}
      pending.push({key,native,name});
      if(pending.length>=16)break;
    }
    if(!pending.length)return;
    const epoch=directoryEpoch,key=pathKey(t.path),id=sessionPrefix+(++counter);
    const snapshot=dirCache.get(key);
    folderCountBusy=true;
    callbacks.set(id,response=>{
      folderCountBusy=false;
      if(epoch!==directoryEpoch||dirCache.get(key)!==snapshot){watchFolderCounts(current());return}
      const rows=new Map((response.items||[]).map(r=>[Number(r.index),r]));
      pending.forEach((entry,i)=>{
        const r=rows.get(i),value=response.ok&&r&&!r.error?{folders:Number(r.folders),files:Number(r.files),partial:!!r.partial}:{error:true};
        folderCountCache.set(entry.key,{value,time:Date.now()});
      });
      while(folderCountCache.size>3000)folderCountCache.delete(folderCountCache.keys().next().value);
      if(current()===t&&pathKey(t.path)===key)watchFolderCounts(t);else watchFolderCounts(current());
    });
    try{android.submit(id,'folderCounts',JSON.stringify({paths:pending.map(e=>e.native)}))}
    catch(e){callbacks.delete(id);folderCountBusy=false;for(const entry of pending)folderCountCache.set(entry.key,{value:{error:true},time:Date.now()});countVisibleFolders(t);}
  }
  function watchFolderCounts(t){
    (folderCountObserver == null ? void 0 : folderCountObserver.disconnect());folderCountObserver=null;
    if((t == null ? void 0 : t.kind)!=='folder'||searchQuery(t)||prefs(t).view!=='lista'||prefs(t).size==='small')return;
    const page=$('pages').querySelector('[data-page="'+t.id+'"]');
    if(!page)return;
    countVisibleFolders(t);
    if(typeof IntersectionObserver==='undefined')return;
    folderCountObserver=new IntersectionObserver(entries=>{if(entries.some(e=>e.isIntersecting))countVisibleFolders(t)},{root:page,rootMargin:'140px'});
    page.querySelectorAll('[data-folder-count]').forEach(node=>folderCountObserver.observe(node));
  }
  function watchExplorer(t){
    watchFolderCounts(t);
    if(explorerObserver)explorerObserver();explorerObserver=null;
    if(!t||t.kind!=='folder'||searchQuery(t))return;
    const trash=t.path[0]==='Lixeira';if(!trash&&!isNativeFolder(t.path))return;
    const page=$('pages').querySelector('[data-page="'+t.id+'"]'),more=page&&page.querySelector(trash?'[data-trash-more]':'[data-explorer-more]');
    if(!more)return;
    const location=pathKey(t.path);
    explorerObserver=progressiveWatch(page,more,()=>{
      if(current()!==t||pathKey(t.path)!==location||searchQuery(t))return;
      if(deferGestureRefresh(t))return;
      if(trash){t._trashLimit=(t._trashLimit||120)+120;render()}else appendExplorer(t);
    });
  }
  $('pages').addEventListener('click',event=>{
    if(event.target.closest('[data-trash-more],[data-trash-refresh]')){event.preventDefault();event.stopImmediatePropagation();if(event.target.closest('[data-trash-refresh]'))invalidateDirectories();else current()._trashLimit=(current()._trashLimit||120)+120;render();return}
    if(event.target.closest('[data-explorer-more]')){event.preventDefault();event.stopImmediatePropagation();appendExplorer(current());return}
    if(event.target.closest('[data-explorer-retry]')){event.preventDefault();event.stopImmediatePropagation();const key=pathKey(current().path);directoryErrors.delete(key);const cached=dirCache.get(key);if(cached)cached.timestamp=0;render()}
  },true);
  const oldRender=render;
  render=function(...args){
    readCount=0;
    const t=current();
    if((t == null ? void 0 : t.kind)==='folder'&&t.path[0]==='Lixeira'){const key=pathKey(t.path);if(t._trashKey!==key){t._trashKey=key;t._trashLimit=120}}
    for(const tab of tabs)if(tab!==t)delete tab._explorerSnapshot;
    if((t == null ? void 0 : t.kind)==='folder'&&isNativeFolder(t.path)){
      const key=pathKey(t.path);
      if(t._explorerNavigation!==key){
        const positions=t._explorerPositions||(t._explorerPositions=new Map());
        const page=$('pages').querySelector('[data-page="'+t.id+'"]');
        if(t._explorerNavigation){
          const top=page&&page.childNodes.length?page.scrollTop:t._scrollTop||0;
          positions.delete(t._explorerNavigation);positions.set(t._explorerNavigation,{top,limit:t._explorerLimit||explorerBatch});
          while(positions.size>64)positions.delete(positions.keys().next().value);
        }
        const saved=positions.get(key),cached=dirCache.get(key);
        t._explorerNavigation=key;t._explorerKey=key;t._explorerLimit=saved?saved.limit:explorerBatch;
        t._scrollTop=saved?saved.top:0;t._resetScroll=true;
        delete t._explorerRestore;
        if(saved&&(!cached||cached.truncated))t._explorerRestore={key,top:saved.top};
      }
    }
    renderingExplorer=true;
    try{return oldRender(...args)}finally{renderingExplorer=false;watchExplorer(t)}
  };

  const explorerCommandBase=command;
  command=function(action){
    const t=current();
    if(action==='trash:refresh'&&(t == null ? void 0 : t.path[0])==='Lixeira'){hideMenu();invalidateDirectories();render();return}
    if(action==='explorer:refresh'&&(t == null ? void 0 : t.kind)==='folder'&&isNativeFolder(t.path)){
      hideMenu();const key=pathKey(t.path);cancelDirectory(key);directoryErrors.delete(key);removeDirectory(key);render();return;
    }
    return explorerCommandBase(action);
  };
  meta = function(name, type, folder) {
    if(Array.isArray(folder)&&folder[0]==='Lixeira')return metadataCache.get(pathKey([...folder,name]))||{size:0,date:0,modified:0};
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
    if(metadataCache.size<30000)metadataCache.set(key,result);
    return result;
  };

  aggregate = function(items, includeRoots=false, basePath=current().path) {
    if (!items.length) return {folders:0,files:0,bytes:0};
    const paths = items.map(([name]) => basePath[0]==='Lixeira'?trashNativePath(filePath(basePath,name)):filePath(basePath,name)).filter(Boolean);
    if(paths.length!==items.length)return {folders:0,files:0,bytes:0,unknown:true};
    const response = asJson(android.properties(JSON.stringify(paths)));
    if (!response.ok) return {folders:0,files:0,bytes:0,unknown:true};
    return {
      folders: response.folders + (includeRoots?items.filter(([,type])=>type==='folder').length:0),
      files: response.files,
      bytes: response.bytes,partial:Boolean(response.truncated||response.inaccessible)
    };
  };

  existingFolder = function(path) {
    if (!isNativeFolder(path)) return path.length===1 && path[0]==='Lixeira';
    const response = asJson(android.metadata(JSON.stringify(path)));
    return Boolean(response.ok && response.type==='folder');
  };

  // Fast native thumbnails: never decode full-resolution photos in the grid.
  const thumbnailFor=f=>{
    if(f.thumbUrl)return f.thumbUrl;
    const path=filePath(f.path,f.name),known=metadataCache.get(pathKey(path));
    if(known&&typeof known.thumbUrl==='string')return known.thumbUrl;
    const url=android.thumbnailUrl(JSON.stringify(path))||'';
    if(known)known.thumbUrl=url;
    return url;
  };
  window.PandoraFilePreview = (file, tab) => {
    const apk=file.type==='app'&&/\.(apk|xapk|apks)$/i.test(file.name);
    const book=file.type!=='folder'&&/\.(pdf|cbz|cbr|cb7|cbt|epub|docx)$/i.test(file.name);
    const audio=file.type==='audio'&&/\.(mp3|m4a|flac|ogg|opus)$/i.test(file.name);
    if ((!isNativeFolder(tab.path)&&tab.path[0]!=='Lixeira') ||
        (!['image','video'].includes(file.type)&&!apk&&!book&&!audio)) return iconFor(file.type);
    const path=[...tab.path,file.name],known=metadataCache.get(pathKey(path)),src=file.thumbUrl||(known&&known.thumbUrl)||'';
    const glyph=apk?'app':book?'books':audio?'music':file.type==='video'?'video':'image';
    return '<span class="file-media-thumb explorer-deferred-thumb">'+icon(glyph)+'<img class="explorer-pending-thumb" data-explorer-thumb="'+esc(pathKey(path))+'"'+(src?' data-explorer-thumb-url="'+esc(src)+'"':'')+' decoding="async" alt="">'+thumbnailTypeBadge(apk?'app':book?'doc':audio?'audio':file.type,file.name)+'</span>';
  };
  function explorerThumbFallbackUrl(key){
    try{
      const parts=JSON.parse(key),native=parts[0]==='Lixeira'?trashNativePath(parts):parts;
      if(!native)return '';
      return thumbnailFor({path:native.slice(0,-1),name:native[native.length-1]})||'';
    }catch(_){return ''}
  }
  let explorerThumbObserver=null,explorerThumbFrame=0,explorerThumbEpoch=0;
  function refreshExplorerThumbs(){
    if(explorerThumbObserver)explorerThumbObserver.disconnect();explorerThumbObserver=null;
    if(explorerThumbFrame)cancelAnimationFrame(explorerThumbFrame);explorerThumbFrame=0;
    const epoch=++explorerThumbEpoch,t=current();if(document.hidden||!t)return;
    const page=$('pages').querySelector('[data-page="'+t.id+'"]');if(!page)return;
    const pending=page.querySelectorAll('[data-explorer-thumb]'),queue=new Set();
    function pump(){explorerThumbFrame=0;if(epoch!==explorerThumbEpoch)return;let n=0;
      for(const img of queue){queue.delete(img);if(!img.isConnected||!img.hasAttribute('data-explorer-thumb'))continue;
        const key=img.dataset.explorerThumb;let url=img.dataset.explorerThumbUrl||'';img.removeAttribute('data-explorer-thumb');img.removeAttribute('data-explorer-thumb-url');
        if(!url)url=explorerThumbFallbackUrl(key);
        if(url){img.addEventListener('load',()=>{img.classList.remove('explorer-pending-thumb');if(img.parentElement)img.parentElement.classList.add('has-explorer-preview');},{once:true});img.src=url;}else img.remove();
        if(++n>=4)break;
      }
      if(queue.size)explorerThumbFrame=requestAnimationFrame(pump);
    }
    function schedule(){if(queue.size&&!explorerThumbFrame)explorerThumbFrame=requestAnimationFrame(pump);}
    if(typeof IntersectionObserver==='undefined'){pending.forEach(img=>queue.add(img));schedule();return;}
    explorerThumbObserver=new IntersectionObserver(entries=>{if(epoch!==explorerThumbEpoch)return;for(const entry of entries){if(entry.isIntersecting)queue.add(entry.target);else queue.delete(entry.target);}schedule();},{root:page,rootMargin:'120px'});
    pending.forEach(img=>explorerThumbObserver.observe(img));
  }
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
    const key=((()=>{var _$; return (_$ = $('rpgKeyInput')) == null ? void 0 : _$.value.trim()})())||'';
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
  let mediaStatus='loading',galleryDirty=true;
  let indexedMedia=[];
  let galleryRevision=0;
  let lastMediaScan=0;
  let indexRequestPending=false;
  let fullRefreshPending=false;
  const MEDIA_REFRESH_AGE=3*60*1000;
  const originalGalleryHTML=galleryHTML;
  const normalizeMedia=(rows)=>rows.map(row=>{
    const full=Array.isArray(row)?row[0]:null;
    if(!Array.isArray(full) || full.length<2 || !full.every(s=>typeof s==='string'&&s.length>0)||!['image','video'].includes(row[1])) return null;
    return {name:full.slice(-1)[0],type:row[1],path:full.slice(0,-1),
      size:Number(row[2])||0,date:Number(row[3])||0,
      thumbUrl:row[4]||'',created:null,modified:Number(row[3])||0};
  }).filter(Boolean);
  const galleryCache=new Map();
  let galleryScan=null,galleryError='',galleryTruncated=false;
  function releaseIndexSnapshot(id){try{android.releaseIndexSnapshot(id)}catch(_){}}
  function shouldPublishIndex(scan,now){return scan.publishedCount===0&&scan.rows.length>0;}
  // The native scanner publishes stable append-only offsets. Never silently skip rows or poll an invalid terminal result forever.
  function validateIndexPage(scan,batch){
    if(!batch||batch.ok!==true){if(batch&&batch.pending===true&&!scan.nativeDone)return null;throw Error(batch&&batch.message||'Página de índice indisponível.');}
    const {items,next,available}=batch;
    if(!Array.isArray(items)||!Number.isSafeInteger(next)||!Number.isSafeInteger(available)||next!==scan.offset+items.length||next>available||(next<available&&items.length===0))throw Error('Página de índice inválida.');
    if(scan.nativeDone&&scan.result&&scan.result.ok===true&&available!==scan.result.count)throw Error('Contagem final do índice inconsistente.');
    return items;
  }
  function validateIndexResult(result,offset){
    if(result&&result.ok===true&&(!Number.isSafeInteger(result.count)||result.count<offset))return {ok:false,message:'Contagem final do índice inválida.'};
    return result&&typeof result==='object'?result:{ok:false,message:'Resultado de indexação inválido.'};
  }
  function sameGalleryRows(previous,next){
    if(previous.length!==next.length)return false;
    const same=(a,b)=>a&&b&&a.name===b.name&&a.type===b.type&&a.size===b.size&&a.modified===b.modified&&
      a.thumbUrl===b.thumbUrl&&a.path.length===b.path.length&&a.path.every((part,i)=>part===b.path[i]);
    if(previous.every((row,i)=>same(row,next[i])))return true;
    // MediaStore and the filesystem may enumerate the same files in a
    // different order. The UI already applies its own sort.
    const byPath=new Map(previous.map(row=>[galleryFileKey(row),row]));
    return next.every(row=>same(byPath.get(galleryFileKey(row)),row));
  }
  function publishGalleryRows(rows,status,forceRender=false){
    const changed=!sameGalleryRows(indexedMedia,rows),statusChanged=mediaStatus!==status;
    if(changed){indexedMedia=rows;galleryRevision++;galleryCache.clear()}
    mediaStatus=status;
    if((changed||statusChanged||forceRender)&&current().kind==='gallery'&&!deferGestureRefresh(current()))render();
  }
  function pollGalleryIndex(scan){
    if(galleryScan!==scan)return;
    try{
      if(scan.result&&scan.result.ok!==true)throw Error(scan.result.message||'Indexação interrompida.');
      // Bounded read per tick; never serialize the complete index through a callback.
      for(let i=0;i<4;i++){
        const batch=asJson(android.galleryIndexPage(scan.id,scan.offset));
        const items=validateIndexPage(scan,batch);if(items===null)break;
        const normalized=normalizeMedia(items);if(normalized.length!==items.length)throw Error('Registro de mídia inválido.');
        for(const item of normalized){
          const key=pathKey([...item.path,item.name]);
          if(!scan.keys.has(key)){scan.keys.add(key);scan.rows.push(item)}
        }
        scan.offset=Number(batch.next)||0;
        if(scan.offset>=Number(batch.available||0))break;
      }
    }catch(e){scan.result={ok:false,message:e.message||'Falha na leitura da Galeria.'}}
    const now=Date.now();
    if(!scan.keepOld&&shouldPublishIndex(scan,now)&&(!scan.result||!scan.result.ok||scan.offset<Number(scan.result.count||0))){
      scan.publishedCount=scan.rows.length;scan.lastPublish=now;publishGalleryRows(scan.rows.slice(),'partial');
    }
    if(scan.result&&(!scan.result.ok||scan.offset>=Number(scan.result.count||0))){
      clearInterval(scan.timer);galleryScan=null;indexRequestPending=false;fullRefreshPending=false;
      if(scan.nativeDone)releaseIndexSnapshot(scan.id);
      galleryError=scan.result.ok?'':(scan.result.message||'Não foi possível concluir a indexação.');
      galleryTruncated=!!scan.result.truncated;
      lastMediaScan=Date.now();
      // A local operation completed during this scan. Keep the stable old
      // catalogue until its successor reconciles the new filesystem state.
      if(scan.result.ok&&galleryDirty&&scan.keepOld&&mediaStatus==='ready'){
        if(current().kind==='gallery')requestMediaIndex(true);
        return;
      }
      if(scan.result.ok)publishGalleryRows(scan.rows,'ready',scan.previousError!==galleryError||scan.previousTruncated!==galleryTruncated);
      else if(scan.rows.length&&!scan.keepOld)publishGalleryRows(scan.rows,'ready');
      else{mediaStatus=indexedMedia.length?'ready':'failed';if(current().kind==='gallery'&&!deferGestureRefresh(current()))render()}
      if(scan.result.ok&&galleryDirty&&((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='gallery')requestMediaIndex(true);
    }
  }
  function requestMediaIndex(force=false){
    if(galleryScan){return}
    if(!force&&mediaStatus==='ready'&&Date.now()-lastMediaScan<MEDIA_REFRESH_AGE)return;
    const previousError=galleryError,previousTruncated=galleryTruncated;
    galleryDirty=false;indexRequestPending=true;
    const scan={previousError,previousTruncated,id:sessionPrefix+'g'+(++counter),offset:0,rows:[],keys:new Set(),result:null,timer:null,keepOld:indexedMedia.length>0,publishedCount:0,lastPublish:0,nativeDone:false};
    galleryScan=scan;
    mediaStatus=scan.keepOld?(mediaStatus==='ready'?'ready':'partial'):'loading';
    callbacks.set(scan.id,response=>{scan.nativeDone=true;if(galleryScan===scan){scan.result=validateIndexResult(response,scan.offset);pollGalleryIndex(scan)}else releaseIndexSnapshot(scan.id)});
    try{
      // On a cold launch, display one bounded, revalidated disk snapshot first.
      // Both commands use the same native worker, so cache publication cannot
      // race the final reconciliation. No thumbnail URL is persisted in the cache.
      if(!scan.keepOld){
        const cacheId=scan.id+'c';
        callbacks.set(cacheId,result=>{
          if(galleryScan!==scan||scan.publishedCount||!result||!result.ok||!Array.isArray(result.items))return;
          const rows=normalizeMedia(result.items);
          if(rows.length){scan.keepOld=true;publishGalleryRows(rows,'partial');}
        });
        try{android.submit(cacheId,'mediaIndexCached','{}')}catch(_){callbacks.delete(cacheId)}
      }
      android.submit(scan.id,'mediaIndexProgressive',JSON.stringify({scanId:scan.id}));
      scan.timer=setInterval(()=>pollGalleryIndex(scan),450);
    }catch(e){
      callbacks.delete(scan.id);scan.result={ok:false,message:'Falha ao iniciar a indexação.'};pollGalleryIndex(scan);
    }
  }
  function buildGalleryAlbums(media){
    const albumsByPath=new Map(),hierarchyByPath=new Map(),byFolder=new Map();
    for(const f of media){
      const parts=f.path,key=pathKey(parts);
      let album=albumsByPath.get(key);
      if(!album){
        album={name:parts[parts.length-1],type:'folder',path:[...parts],count:0,size:0,cover:f,modified:f.modified,created:null};
        albumsByPath.set(key,album);byFolder.set(key,[]);
      }
      byFolder.get(key).push(f);album.count++;album.size+=f.size;
      if(f.modified>album.modified){album.modified=f.modified;album.cover=f}
    }
    // Aggregate ancestors once per distinct folder instead of once per media.
    for(const album of albumsByPath.values()){
      const parts=album.path;
      for(let i=1;i<=parts.length;i++){
        const parent=parts.slice(0,i),key=pathKey(parent);
        let ancestor=hierarchyByPath.get(key);
        if(!ancestor){
          ancestor={name:parent[parent.length-1],type:'folder',path:parent,count:0,size:0,cover:album.cover,modified:album.modified,created:null};
          hierarchyByPath.set(key,ancestor);
        }
        ancestor.count+=album.count;ancestor.size+=album.size;
        if(album.modified>ancestor.modified){ancestor.modified=album.modified;ancestor.cover=album.cover}
      }
    }
    return {media,byFolder,albums:[...albumsByPath.values()],hierarchy:[...hierarchyByPath.values()]};
  }
  function galleryPathIncluded(path){
    if(!galleryIncludedFolders.length)return true;
    return galleryIncludedFolders.some(inc=>inc.length<=path.length&&inc.every((part,i)=>path[i]===part));
  }
  galleryMedia=function(tab) {
    if (mediaStatus==='loading' || mediaStatus==='failed')
      return {media:[],albums:[],hierarchy:[]};
    const filter=Array.isArray(tab.galleryFilter)?tab.galleryFilter:allGalleryFilters();
    const p=galleryPrefs(tab);
    const key=JSON.stringify([filter,p.hidden,galleryRevision,rulesRevision,Boolean(tab.showModuleExcluded),galleryExcludedRevision,galleryIncludedRevision]);
    const cached=galleryCache.get(key);
    if(cached){galleryCache.delete(key);galleryCache.set(key,cached);return cached}
    const media=indexedMedia.filter(f=>(p.hidden||(!f.name.startsWith('.')&&!f.path.some(n=>n.startsWith('.')))) &&
      galleryAllowed(f.name,f.type,f.path,filter) &&
      !galleryFolderExcluded(f.path) &&
      galleryPathIncluded(f.path) &&
      (tab.showModuleExcluded||!hiddenInModule('gallery',filePath(f.path,f.name))));
    const result=buildGalleryAlbums(media);
    if(galleryIncludedFolders.length){
      const have=new Set(result.albums.map(a=>pathKey(a.path)));
      for(const inc of galleryIncludedFolders){
        const k=pathKey(inc);
        if(have.has(k))continue;
        const h=result.hierarchy.find(a=>pathKey(a.path)===k);
        result.albums.push({name:inc[inc.length-1],type:'folder',path:[...inc],count:h?h.count:0,size:h?h.size:0,cover:h?h.cover:null,modified:h?h.modified:0,created:null});
      }
    }
    galleryCache.set(key,result);
    while(galleryCache.size>3)galleryCache.delete(galleryCache.keys().next().value);
    return result;
  };
  galleryHTML=function(tab,query) {
    if(mediaStatus==='loading')
      return '<p class="empty-message">Procurando mídias no dispositivo…</p><p class="module-note">Os resultados aparecerão enquanto a busca continua.</p>';
    if(mediaStatus==='failed')
      return '<div class="empty-message">Não foi possível consultar a galeria. Confira o acesso aos arquivos.<p><button class="action" data-gallery-rescan>Tentar novamente</button></p></div>';
    if(!indexedMedia.length&&mediaStatus==='partial')return '<p class="empty-message">Procurando mídias nas pastas do dispositivo…</p>';
    if(!indexedMedia.length)
      return '<div class="empty-message">Nenhuma mídia localizada pelo índice. O Pandora também verificou as pastas acessíveis.<p><button class="action" data-gallery-rescan>Verificar novamente</button></p></div>';
    const html=originalGalleryHTML(tab,query);
    const banner=(mediaStatus==='partial'?'<p class="module-note">Atualizando biblioteca…</p>':'')+(galleryError?'<p class="module-note">'+esc(galleryError)+'</p>':galleryTruncated?'<p class="module-note">Busca limitada. Alguns arquivos podem não aparecer.</p>':'');
    if(tab._galleryFrame)tab._galleryFrame.banner=banner;
    return banner+html;
  };
  $('pages').addEventListener('click', event => {
    if (event.target.closest('[data-gallery-rescan]')) {
      if(galleryScan){toast('A Galeria já está sendo indexada.');return}
      galleryCache.clear();
      requestMediaIndex(true);
      render();
    }
  });
  // Native mixed-media session, retaining the visible list order.
  function openNativeMedia(queue, index=0, playQueue=false) {
    const target=queue[index];
    if(!target||!isNativeFolder(target.path)){toast('Mídia indisponível. Atualize a listagem.');return}
    const clean=queue.filter(f=>isNativeFolder(f.path));
    const targetKey=galleryFileKey(target);
    const found=clean.findIndex(f=>galleryFileKey(f)===targetKey);
    if(found<0){toast('Mídia indisponível.');return}
    const start=Math.max(0,Math.min(clean.length-20000,Math.max(0,found-10000)));
    perform('mediaViewer',{items:clean.slice(start,start+20000).map(f=>[...f.path,f.name]),index:Math.max(0,found-start),playQueue},r=>{if(!r.ok)toast(r.message||'Não foi possível abrir a mídia.')});
  }
  function nativeFolderMedia(name,path,type) {
    const t=current();
    const files=t&&pathKey(t.path)===pathKey(path)&&t.kind!=='gallery'?itemList(t):
      itemsAt(path).map(([n,k])=>({name:n,type:classifiedType(n,k)}));
    const queue=files.filter(f=>['image','video'].includes(f.type)).map(f=>({...f,path:[...path]}));
    let index=queue.findIndex(f=>f.name===name);
    if(index<0){index=queue.length;queue.push({name,type,path:[...path]})}
    openNativeMedia(queue,index);
  }
  const oldVideoQueue=openVideoQueue;
  openVideoQueue=function(queue,index=0){
    if(queue.length&&queue.every(f=>isNativeFolder(f.path)&&!f.local)){openNativeMedia(queue,index);return}
    return oldVideoQueue(queue,index);
  };
  galleryOpenMedia=function(full) {
    const key=pathKey(full),tab=current(),visible=tab&&tab._galleryVisibleMedia||[];
    const visibleIndex=visible.findIndex(f=>galleryFileKey(f)===key);
    if(visibleIndex>=0){openNativeMedia(visible,visibleIndex);return}
    const file=indexedMedia.find(f=>galleryFileKey(f)===key);
    if(!file){toast('Mídia indisponível. Atualize a Galeria.');return}
    const folder=pathKey(file.path),queue=indexedMedia.filter(f=>pathKey(f.path)===folder);
    const index=queue.indexOf(file);
    openNativeMedia(index<0?[file]:queue,index<0?0:index);
  };
  // Delay the first media scan until the gallery is opened.

  const documentTextExtensions=new Set('txt log md markdown csv tsv json jsonl xml html htm css js jsx ts tsx py lua kt kts java c h cpp hpp cs rs go rb php sh bash bat cmd ini cfg conf yaml yml toml sql srt vtt ass ssa svgcode properties gradle gitignore env rpy ks'.split(' '));
  const documentAudioExtensions=new Set('mp3 wav flac ogg oga opus aac m4a m4b amr aiff aif wma ac3 eac3'.split(' '));
  function documentKind(name,type){
    if(/\.fb2\.zip$/i.test(name))return 'fb2';
    const ext=name.split('.').pop().toLowerCase();
    if(ext==='pdf')return 'pdf';if(['cbz','cbr','cb7','cbt'].includes(ext))return 'cbz';if(['docx','epub','fb2'].includes(ext))return ext;
    if(documentTextExtensions.has(ext)||type==='text'||type==='code')return 'text';
    if(documentAudioExtensions.has(ext)||type==='audio')return 'audio';
    if(['bin','dat','hex','rom','rawbin','dump','prx','elf','pmf','at3','sfo','rpyc'].includes(ext))return 'hex';
    return null;
  }
  function openDocument(name,type,path,mode='auto'){
    const kind=mode==='auto'?documentKind(name,type):mode;
    if(!kind)return false;
    const full=path[0]==='Lixeira'?trashNativePath(filePath(path,name)):filePath(path,name);
    if(!full){toast('Item indisponível.');return true}
    const queue=kind==='audio'&&path[0]!=='Lixeira'?itemList(current()).filter(f=>documentKind(f.name,f.type)==='audio').slice(0,500).map(f=>filePath(path,f.name)):[];
    perform('documentViewer',{path:full,mode:kind,queue},r=>{if(!r.ok)toast(r.message||'Não foi possível abrir.')});
    return true;
  }
  function pspOpenDialog(name,payload,inspect){
    modal('Arquivo PSP','<div class="special-file">'+iconLabel('file',esc(name))+'</div><p class="note">A reprodução usa uma cópia temporária preparada offline; o original permanece intacto.</p><div class="dialog-actions"><button class="action secondary" data-psp-inspect>Informações</button><button class="action" data-psp-play>Reproduzir</button></div>');
    $('modalBody').querySelector('[data-psp-inspect]').onclick=()=>{closeModal();inspect()};
    $('modalBody').querySelector('[data-psp-play]').onclick=()=>{
      closeModal();toast('Preparando mídia PSP…');
      perform('pspPlayback',payload,r=>{if(!r.ok){toast(r.message||'Decodificador indisponível.');inspect()}});
    };
  }
  openInternalFile = function(name, type, path) {
    if(path[0]==='Lixeira'){
      const full=trashNativePath(filePath(path,name));if(!full){toast('Item indisponível.');return}
      if(['image','video'].includes(type)){
        const items=itemList(current()).filter(f=>['image','video'].includes(f.type)).map(f=>trashNativePath(filePath(path,f.name))).filter(Boolean);
        perform('mediaViewer',{items,index:Math.max(0,items.findIndex(p=>JSON.stringify(p)===JSON.stringify(full)))},r=>{if(!r.ok)toast(r.message)});
      }else if(!openDocument(name,type,path))perform('open',{path:full},r=>{if(!r.ok)toast(r.message)});
      return;
    }
    if (!isNativeFolder(path)) {
      toast('Este módulo ainda não tem acesso nativo a esses arquivos.');
      return;
    }
    if(/\.(pmf|at3)$/i.test(name)){pspOpenDialog(name,{path:filePath(path,name)},()=>openDocument(name,type,path,'hex'));return}
    if(isPackageContainer(name)){packageOpenDialog(name,filePath(path,name));return}
    if(/\.fb2\.zip$/i.test(name)){openDocument(name,type,path,'fb2');return}
    if(supportedArchive(name)) { nativeArchiveList(path,name);return; }
    const mediaType=PandoraFormats.identify(name,type).type;
    if(mediaType==='image'||mediaType==='video'){nativeFolderMedia(name,path,mediaType);return}
    if(openDocument(name,mediaType,path))return;
    perform('open',{path:filePath(path,name)},r=>{
      if (!r.ok) toast(r.message);
    });
  };

  /* The original action handlers mutate demo arrays. Replace them rather than
     showing success for changes that never reached the phone's filesystem. */
  operation = function(action) {
    const t=current();
    if(action==='more'){mainMenu();return}
    if (action==='cancelpaste') { nativePasteSequence++;clipboard=null; render(); return; }
    if (action==='paste') { startPaste(t); return; }
    if (!isNativeFolder(t.path) && t.path[0]!=='Lixeira') {
      toast('Abra um armazenamento real para esta operação.');
      return;
    }
    if(action==='trashselect'){command('select');return}
    if(action==='trashall'){command('selectall');return}
    if(action==='trashcancel'){exitSelection(false);return}
    if(action==='trashempty'){if(t.path.length===1)emptyTrashDialog();return}
    const names=selectedNames(t);
    if (!names.length) return;
    if (action==='copy'||action==='cut') {
      if (!isNativeFolder(t.path)) { toast('A Lixeira não pode ser copiada daqui.'); return; }
      nativePasteSequence++;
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

  function transferRetryClipboard(clip,response){
    if(response.ok)return null;
    if(response.safRequired)return clip;
    if(!Array.isArray(response.retryNames))return null;
    const remaining=new Set(response.retryNames);
    const items=clip.items.filter(([name])=>remaining.has(name));
    return items.length?{...clip,items}:null;
  }
  let nativePasteSequence=0;
  startPaste = function(t) {
    if (!clipboard || !isNativeFolder(t.path)) return;
    const clip=clipboard;
    if(pathKey(clip.sourcePath)===pathKey(t.path)){
      toast('Escolha uma pasta de destino diferente.');return;
    }
    const ticket=++nativePasteSequence;
    const names=clip.items.map(([name])=>name);
    const accepted=perform('transfer',{
      folder:[...clip.sourcePath],
      names,
      destination:[...t.path],
      move:Boolean(clip.cut)
    }, response => {
      if(ticket===nativePasteSequence&&(!clipboard||clipboard===clip)){
        clipboard=transferRetryClipboard(clip,response);
      }
      render();
      toast(response.message || 'Não foi possível transferir.');
    });
    if(accepted&&clipboard===clip){clipboard=null;render()}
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
    if (new Set(targets).size!==targets.length) { renameError('Os nomes de destino estão repetidos.'); return; }
    const t=current(),folder=[...t.path];
    const changes=names.map((old,i)=>({old,name:targets[i]})).filter(x=>x.old!==x.name);
    if(!changes.length){closeModal();exitSelection();toast('Nenhuma alteração');return}
    const renamed=new Map(changes.map(c=>[c.old,c.name]));
    ((()=>{var _document$activeEleme; return (_document$activeEleme = document.activeElement) == null || _document$activeEleme.blur == null ? void 0 : _document$activeEleme.blur()})());
    perform('rename', {
      folder,
      changes
    }, response => {
      if (!response.ok) { renameError(response.message); return; }
      const remap=path=>{
        if(path.length<=folder.length||!folder.every((n,i)=>n===path[i]))return path;
        const name=renamed.get(path[folder.length]);return name===undefined?path:[...folder,name,...path.slice(folder.length+1)];
      };
      favorites=favorites.map(remap);saveFavorites();
      remapLists(remap);remapFileTags(remap);
      for(const kind of Object.keys(moduleLabels))moduleRules[kind]=hiddenRulePaths(kind).map(remap);
      persistModuleRules();
      const renamedFilters={};
      for(const [key,rule] of Object.entries(viewOnlyRules)){try{renamedFilters[pathKey(remap(JSON.parse(key)))]=rule}catch(_){renamedFilters[key]=rule}}
      viewOnlyRules=renamedFilters;saveViewOnly();
      closeModal();
      exitSelection();
      toast(response.message);
    });
  };

  window.PandoraDeleteStats=(context,update)=>{
    const paths=context.targets||context.names.map(n=>context.path[0]==='Lixeira'?trashNativePath([...context.path,n]):[...context.path,n]);
    if(paths.some(p=>!p))return;
    const id=sessionPrefix+(++counter);
    callbacks.set(id,update);
    try{android.submit(id,'selectionStats',JSON.stringify({paths}))}catch(_){callbacks.delete(id)}
  };
  applyDelete = function() {
    if (!deleteContext || current().id!==deleteContext.tabId) return;
    const path=[...deleteContext.path], names=[...deleteContext.names];
    if (path[0]==='Lixeira') {
      const targets=names.map(n=>trashNativePath([...path,n])).filter(Boolean);
      if(targets.length!==names.length||!targets.length){toast('Seleção da Lixeira indisponível.');return}
      if(perform('trashEraseBatch',{paths:targets},r=>{render();toast(r.message||'Falha na exclusão.')})){closeModal();exitSelection()}
      return;
    }
    const choice=$('moveToTrash');
    if(!choice)return;
    const payload=deleteContext.targets?{paths:deleteContext.targets}:{folder:path,names};
    if(!choice.checked)payload.confirmPermanent=true;
    if(perform('trash',payload,r=>{render();toast(r.message)})){closeModal();exitSelection()}
  };

  applyRestore = function() {
    if (!restoreContext || current().id!==restoreContext.id) return;
    const targets=restoreContext.names.map(n=>trashNativePath([...restoreContext.path,n])).filter(Boolean);
    if(targets.length!==restoreContext.names.length||!targets.length){toast('Seleção da Lixeira indisponível.');return}
    if(perform('restoreBatch',{paths:targets},r=>{render();toast(r.message||'Falha na restauração.')})){closeModal();exitSelection()}
  };

  const baseDetail=detail;
  function nativePropertyStats(response,includeRoots){
    if(!response.ok)return {files:'Indisponível',folders:'Indisponível',bytes:'Indisponível'};
    const prefix=response.inaccessible||response.truncated?'≥ ':'';
    return {files:prefix+response.files,folders:prefix+(Number(response.folders)+(includeRoots?Number(response.selectedFolders||0):0)),
      bytes:prefix+formatBytes(Number(response.bytes)||0)};
  }
  detail=function(){
    const t=current(),inTrash=t.path[0]==='Lixeira';
    if(!inTrash&&!isNativeFolder(t.path))return baseDetail();
    const items=chosenItems(t);if(!items.length)return;
    const folder=[...t.path],single=items.length===1,name=items[0][0],type=items[0][1];
    const paths=items.map(([n])=>inTrash?trashNativePath([...folder,n]):[...folder,n]);
    if(paths.some(path=>!path)){toast('Item indisponível.');return}
    const row=(label,value)=>'<div class="property-row"><span>'+esc(label)+':</span><span>'+esc(String(value))+'</span></div>';
    let summary=single?row('Nome',name)+row('Caminho',displayPath(folder)):row('Selecionados',items.length)+row('Caminho',displayPath(folder));
    if(inTrash&&single){
      const record=trashIds.get(folder[1]||name),m=meta(name,type,folder);
      if(record)summary=row('Nome',m.originalName||name)+row('Origem',record.original+[...folder.slice(2),...(folder.length>1?[name]:[])].map(p=>'/'+p).join(''))+row('Excluído em',dateLabel(record.date));
    }
    summary+=row('Etiquetas',tagSummary(items.map(([n])=>[...folder,n])));
    modal('Propriedades',summary+'<div data-native-properties aria-live="polite"><p class="note">Calculando propriedades…</p></div><div class="dialog-actions"><button class="action" data-modal-action="close">OK</button></div>');
    const panel=$('modalBody').querySelector('[data-native-properties]'),id=sessionPrefix+(++counter);
    callbacks.set(id,r=>{
      if(!panel.isConnected||$('modal').classList.contains('hidden'))return;
      const stats=nativePropertyStats(r,!single||inTrash),m=r.metadata;
      let content=row('Arquivos',stats.files)+row('Pastas',stats.folders)+row('Tamanho',stats.bytes);
      if(!r.ok)content+='<p class="note">'+esc(r.message||'Não foi possível consultar os dados.')+'</p>';
      if(r.truncated||r.inaccessible)content+='<p class="note">Contagem parcial. Alguns itens não puderam ser conferidos.</p>';
      if(single&&m&&m.ok){
        const yesNo=v=>v===true?'Sim':v===false?'Não':'Indisponível';
        content=row('Tipo',m.type==='folder'?'Pasta':m.model||'Arquivo')+(m.category?row('Categoria',m.category):'')+content+
          row('Data de criação',m.created?dateLabel(m.created):'Indisponível')+
          row('Modificado em',m.modified?dateLabel(m.modified):'Indisponível')+
          row('Legível',yesNo(m.readable))+row('Gravável',yesNo(m.writable))+row('Escondido',name.startsWith('.')?'Sim':'Não');
      }
      panel.innerHTML=content;
    });
    try{android.submit(id,'selectionDetails',JSON.stringify({paths}))}
    catch(e){callbacks.delete(id);panel.textContent='Não foi possível consultar as propriedades.'}
  };
  let chooserContext=null;
  function chooserDialog(payload){
    const context={payload:{...payload},tab:current().id,targets:[]};
    chooserContext=context;
    const title=payload.mode==='share'?'Compartilhar':'Abrir com';
    modal(title,'<p class="empty-message">Consultando aplicativos compatíveis…</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">'+iconLabel('close','Cancelar')+'</button></div>');
    const accepted=perform('chooserTargets',payload,r=>{
      if(chooserContext!==context||current().id!==context.tab||$('modal').classList.contains('hidden'))return;
      context.targets=r.targets||[];
      const cards=context.targets.map((target,i)=>'<button class="chooser-target" data-chooser-target="'+i+'">'+icon('app')+(target.icon?'<img loading="lazy" decoding="async" src="'+esc(target.icon)+'" alt="">':'')+'<span>'+esc(target.name)+'</span></button>').join('');
      modal(title,(r.ok?(cards?'<div class="chooser-targets">'+cards+'</div>':'<p class="empty-message">Nenhum aplicativo compatível encontrado.</p>'):'<p class="note">'+esc(r.message||'Não foi possível consultar os aplicativos.')+'</p>')+
        '<button class="action secondary" data-chooser-system>'+iconLabel('open','Usar seletor do Android')+'</button><button class="action secondary" data-modal-action="close">'+iconLabel('close','Cancelar')+'</button>');
    });
    if(!accepted){chooserContext=null;closeModal()}
  }
  $('modal').addEventListener('click',e=>{
    const btn=e.target.closest('[data-chooser-target],[data-chooser-system]');
    if(!btn)return;
    e.preventDefault();e.stopImmediatePropagation();
    const c=chooserContext;if(!c||c.tab!==current().id)return;
    const system=btn.hasAttribute('data-chooser-system'),target=c.targets[Number(btn.dataset.chooserTarget)];
    if(!system&&!target)return;
    if(perform('chooserLaunch',{...c.payload,system,...(target?{package:target.package,component:target.component}:{})},r=>{
      if(!r.ok){toast(r.message);return}
      if(chooserContext===c){chooserContext=null;closeModal()}
    }))btn.disabled=true;
  },true);
  shareDialog = function() {
    const t=current(),names=selectedNames(t);
    if(!isNativeFolder(t.path)||!names.length)return;
    if(chosenItems(t).some(([,type])=>type==='folder')){toast('Compacte as pastas antes de compartilhar.');return}
    chooserDialog({mode:'share',folder:[...t.path],names});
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
    if(names.length>1&&chosenItems(t).every(x=>x[1]==='folder')){
      const input=$('archiveName');
      input.insertAdjacentHTML('afterend','<label class="archive-check"><input type="checkbox" id="archiveIndividual">Compactar individualmente</label><p id="archiveIndividualNote" class="note hidden">Cada pasta terá seu próprio compactado, com nome original e conteúdo na raiz.</p>');
      $('archiveIndividual').addEventListener('change',e=>{
        input.disabled=e.target.checked;
        $('archiveIndividualNote').classList.toggle('hidden',!e.target.checked);
      });
    }
    const formats=$('modalBody').querySelectorAll('input[name="archiveType"]');
    const level=[...$('modalBody').querySelectorAll('[data-archive-level]')].find(b=>b.dataset.archiveLevel===savedOption('compression'));
    (level == null ? void 0 : level.click());
    const password=$('archivePassword');
    password.insertAdjacentHTML('afterend','<label id="archiveConfirmLabel" for="archivePasswordConfirm">Confirmar senha</label><input id="archivePasswordConfirm" type="password" autocomplete="new-password" placeholder="Repita a senha">');
    $('archiveFormatNote').insertAdjacentHTML('beforebegin','<label for="archiveComment">Comentário do ZIP (opcional)</label><textarea id="archiveComment" maxlength="2000" rows="2" placeholder="Comentário"></textarea>');
    const note=$('archiveFormatNote');
    function sync(){
      const format=((()=>{var _$$querySelector; return (_$$querySelector = $('modalBody').querySelector('input[name="archiveType"]:checked')) == null ? void 0 : _$$querySelector.value})())||'ZIP';
      const zip=format==='ZIP',tar=format==='TAR';
      for(const el of [password,$('archivePasswordConfirm'),$('showArchivePassword'),$('archiveComment')])el.disabled=!zip;
      $('archiveLevelToggle').disabled=tar;
      if(tar)$('archiveLevelOptions').classList.add('hidden');
      $('archiveConfirmLabel').classList.toggle('hidden',!zip);
      $('archivePasswordConfirm').classList.toggle('hidden',!zip);
      note.textContent=zip?'Senha opcional: AES-256. Os nomes dos arquivos continuam visíveis.':tar?'TAR reúne arquivos sem compressão.':format==='7Z'?'LZMA2 com memória limitada; senha e volumes ainda indisponíveis.':'TAR comprimido com GZIP. Sem senha.';
      note.classList.remove('hidden');
    }
    formats.forEach(input=>input.addEventListener('change',sync));
    $('showArchivePassword').addEventListener('change',e=>{$('archivePasswordConfirm').type=e.target.checked?'text':'password'});
    sync();
    const suggested=$('archiveName');
    if(suggested)suggested.value=suggested.value.replace(/\.(tar\.gz|zip|7z|tar|tgz)$/i,'');
  };

  // ZIPs are independent, read-only Explorer tabs. Virtual paths never reach
  // the physical filesystem mutation APIs. Only metadata is loaded here.
  let archiveObserver=null, archivePreviewId=0;
  const archiveFolderCache=new Map();let archiveFolderRows=0;
  function dropArchiveFolder(key){const old=archiveFolderCache.get(key);if(old){archiveFolderRows-=old.entries.length;archiveFolderCache.delete(key)}}
  function rememberArchiveFolder(key,value){dropArchiveFolder(key);archiveFolderCache.set(key,value);archiveFolderRows+=value.entries.length;while(archiveFolderCache.size>12||archiveFolderRows>12000)dropArchiveFolder(archiveFolderCache.keys().next().value)}
  const archiveFolderKey=(z,folder)=>JSON.stringify([z.path,folder]);
  const archiveCollator=new Intl.Collator('pt-BR',{numeric:true});
  const archiveTab=t=>(t == null ? void 0 : t.kind)==='archive'&&t.archive;
  function nativeArchiveList(path,name){
    if(!isNativeFolder(path))return;
    openZipTab(filePath(path,name),name);
  }
  let externalArchiveRootKey=null;
  window.PandoraOpenGrantedArchive=function(real,name){
    if(!Array.isArray(real)||real.length!==2||real[0]!=='@nested'||typeof name!=='string')return false;
    externalArchiveRootKey=pathKey(real);openZipTab(real,name);return true;
  };
  const externalArchiveRoot=t=>archiveTab(t)&&externalArchiveRootKey===pathKey(t.archive.path);
  function openZipTab(real,name){
    const existing=tabs.find(t=>archiveTab(t)&&pathKey(t.archive.path)===pathKey(real));
    if(existing){activate(existing.id);return}
    hideMenu();clearSearch();((()=>{var _current; return (_current = current()) == null ? void 0 : _current.selected.clear()})());selectionMode=false;
    const tab={id:next++,title:name,path:['ZIP',...real],kind:'archive',selected:new Set(),
      archive:{path:real,name,origin:active,folder:'',entries:[],total:0,limit:100,loading:true,error:'',generation:0}};
    tabs.push(tab);active=tab.id;archiveLoad(tab,'');
  }
  function archiveLoad(tab,folder,refresh=false){
    const z=tab.archive,gen=++z.generation,cacheKey=archiveFolderKey(z,folder);
    if(refresh){for(const key of [...archiveFolderCache.keys()])if(pathKey(JSON.parse(key)[0])===pathKey(z.path))dropArchiveFolder(key)}
    const saved=refresh?null:archiveFolderCache.get(cacheKey);
    z.folder=folder;z.entries=[];z.byName=new Map();z.total=0;z.limit=100;z.loading=true;z.fetching=true;z.error='';z.sorted=null;
    tab.title=folder?folder.split('/').slice(-1)[0]:z.name;
    tab.path=['ZIP',...z.path,...(folder?folder.split('/'):[])];
    tab._resetScroll=true;tab._scrollTop=0;tab.selected.clear();selectionMode=false;rangeSelection=null;clearSearch();render();
    const valid=()=>tabs.includes(tab)&&z.generation===gen;
    function load(offset){
      if(!valid())return;
      perform('archiveDirectory',{path:z.path,folder,offset},r=>{
        if(!valid())return;
        if(!r.ok){z.loading=false;z.fetching=false;z.error=r.message||'Compactado indisponível.';if(active===tab.id)render();return}
        const rows=Array.isArray(r.items)?r.items:[];
        if(offset===0){z.revision=r.revision||'';z.encoding=r.encoding||'UTF-8';z.readOnly=Boolean(r.readOnly);z.encrypted=Boolean(r.encrypted);z.locked=Boolean(r.locked);}
        else if(z.revision!==(r.revision||'')){z.loading=false;z.fetching=false;z.error='O ZIP mudou durante a leitura. Atualize a pasta.';if(current()===tab)render();return}
        z.total=Number(r.count)||0;
        if(offset===0&&saved&&saved.revision===z.revision&&saved.entries.length===z.total){
          z.entries=saved.entries.slice();z.byName=new Map(z.entries.map(f=>[f.name,f]));z.sorted=null;z.loading=false;z.fetching=false;
          if(active===tab.id)render();return;
        }
        for(const row of rows){
          const name=String(row[0]),type=row[1]?'folder':classifiedType(name,'file');
          const item={name,type,path:folder?folder+'/'+name:name,size:Math.max(0,Number(row[2])||0),sizeKnown:Number(row[2])>=0,modified:Number(row[3])||0,date:Number(row[3])||0,created:null,folderCount:row[1]&&row.length>=6?{folders:Number(row[4]),files:Number(row[5])}:null};
          z.entries.push(item);z.byName.set(name,item);
        }
        const nextOffset=offset+rows.length;
        z.sorted=null;z.loading=false;
        if(nextOffset<z.total&&rows.length){
          if(active===tab.id&&(offset===0||z.limit>=offset||searchQuery(tab)))render();
          setTimeout(()=>load(nextOffset),0);return;
        }
        z.fetching=false;if(z.entries.length===z.total)rememberArchiveFolder(cacheKey,{revision:z.revision,entries:z.entries.slice()});else z.error='Listagem incompleta. Atualize o compactado.';if(active===tab.id)render();
      });
    }
    load(0);
  }
  function archiveItems(tab,query=''){
    const p=prefs(tab),q=query.toLocaleLowerCase('pt-BR');
    const z=tab.archive,key=JSON.stringify([p.hidden,p.sort,p.ascending,q,z.entries.length]);
    if(((()=>{var _z$sorted; return (_z$sorted = z.sorted) == null ? void 0 : _z$sorted.key})())===key)return z.sorted.items;
    const items=z.entries.filter(f=>(p.hidden||!f.name.startsWith('.'))&&(!q||f.name.toLocaleLowerCase('pt-BR').includes(q)))
      .sort((a,b)=>{
        const priority=Number(b.type==='folder')-Number(a.type==='folder');if(priority)return priority;
        const nameOrder=archiveCollator.compare(a.name,b.name);
        const cmp=p.sort==='Tipo'?a.type.localeCompare(b.type):p.sort==='Tamanho'?a.size-b.size:
          ['Data','Modificação'].includes(p.sort)?a.modified-b.modified:nameOrder;
        return (p.ascending?1:-1)*(cmp||nameOrder);
      });
    z.sorted={key,items};return items;
  }
  window.PandoraArchiveHTML=function(tab,query=''){
    const z=tab.archive;
    if(z.loading)return '<p class="empty-message">Carregando conteúdo do compactado…</p>';
    if(z.error)return '<div class="tool-page"><p class="empty-message">'+esc(z.error)+'</p><button class="action secondary" data-zip-retry>Tentar novamente</button></div>';
    const all=archiveItems(tab,query);
    const grid=explorerGridHTML(tab,all.slice(0,z.limit),prefs(tab),false,'data-zip-file',query?'Nenhum resultado encontrado.':'Pasta vazia.');
    return (z.locked?'<button class="action secondary archive-unlock-row" data-zip-unlock>'+iconLabel('lock','Informar senha do ZIP')+'</button>':'')+grid+(z.fetching?'<p class="note" style="text-align:center">Carregando '+z.entries.length+' / '+z.total+' itens…</p>':'')+(all.length>z.limit?progressiveMarker('data-zip-more'):'');
  };
  const zipPreviewBase=window.PandoraFilePreview;
  const archiveThumbCache=new Map(),archiveThumbPending=new Set();
  let archiveThumbBytes=0;
  let archiveThumbBudget=4*1024*1024;
  try{archiveThumbBudget=Math.min(8*1024*1024,Math.max(4*1024*1024,Number(android.archiveThumbnailMemoryBytes())||archiveThumbBudget))}catch(_){}
  function dropArchiveThumb(key){const old=archiveThumbCache.get(key);if(old!==undefined){archiveThumbBytes-=old.length*2;archiveThumbCache.delete(key)}}
  function putArchiveThumb(key,value){dropArchiveThumb(key);archiveThumbCache.set(key,value);archiveThumbBytes+=value.length*2;while(archiveThumbCache.size>192||archiveThumbBytes>archiveThumbBudget)dropArchiveThumb(archiveThumbCache.keys().next().value)}
  function getArchiveThumb(key){const value=archiveThumbCache.get(key);if(value!==undefined){archiveThumbCache.delete(key);archiveThumbCache.set(key,value)}return value}
  let archiveThumbObserver=null,archiveThumbBusy=false,archiveThumbWatch=0;
  const thumbKey=(tab,f)=>JSON.stringify([tab.archive.path,tab.archive.revision||'',f.path]);
  function thumbHTML(data,name){return '<span class="file-media-thumb"><img loading="lazy" alt="'+esc(name)+'" src="data:image/webp;base64,'+data+'">'+thumbnailTypeBadge('image',name)+'</span>'}
  window.PandoraFilePreview=(file,tab)=>{
    if(!archiveTab(tab))return zipPreviewBase(file,tab);
    if(file.type!=='image'||tab.archive.locked)return iconFor(file.type);
    const key=thumbKey(tab,file),cached=getArchiveThumb(key);
    return '<span data-zip-thumb="'+esc(file.name)+'">'+(cached?thumbHTML(cached,file.name):iconFor(file.type))+'</span>';
  };
  function watchZipThumbs(tab,page){
    if(archiveThumbObserver)archiveThumbObserver.disconnect();
    archiveThumbObserver=null;
    const watch=++archiveThumbWatch;
    if(!page||typeof IntersectionObserver==='undefined')return;
    const pending=new Set();
    let timer=null;
    const z=tab.archive,gen=z.generation;
    function flush(){
      timer=null;
      if(watch!==archiveThumbWatch||current()!==tab||z.generation!==gen)return;
      if(archiveThumbBusy){timer=setTimeout(flush,100);return}
      const batch=[...pending].slice(0,12);batch.forEach(x=>pending.delete(x));
      const files=batch.map(name=>((()=>{var _z$byName; return (_z$byName = z.byName) == null ? void 0 : _z$byName.get(name)})())).filter(Boolean)
        .filter(f=>!archiveThumbCache.has(thumbKey(tab,f))&&!archiveThumbPending.has(thumbKey(tab,f)));
      if(files.length){
        const keys=files.map(f=>thumbKey(tab,f));keys.forEach(x=>archiveThumbPending.add(x));
        archiveThumbBusy=true;
        const accepted=perform('archiveThumbnails',{path:z.path,revision:z.revision,entries:files.map(f=>f.path)},r=>{
          archiveThumbBusy=false;
          keys.forEach(x=>archiveThumbPending.delete(x));
          if(z.generation!==gen||!tabs.includes(tab))return;
          if(r.ok)for(const [path,data] of r.items||[]){
            const f=files.find(x=>x.path===path);if(!f)continue;
            const key=thumbKey(tab,f),safe=/^[A-Za-z0-9+/=]+$/.test(data||'')?data:'';
            putArchiveThumb(key,safe);
            if(safe&&current()===tab){
              for(const el of ((()=>{var _$$querySelector; return (_$$querySelector = $('pages').querySelector('[data-page="' + tab.id + '"]')) == null ? void 0 : _$$querySelector.querySelectorAll('[data-zip-thumb]')})())||[]){
                if(el.dataset.zipThumb===f.name)el.innerHTML=thumbHTML(safe,f.name);
              }
            }
          }
          if(watch===archiveThumbWatch&&pending.size&&current()===tab&&!timer)timer=setTimeout(flush,30);
        });
        if(!accepted){archiveThumbBusy=false;keys.forEach(x=>archiveThumbPending.delete(x))}
      }else if(pending.size&&!timer)timer=setTimeout(flush,30);
    }
    archiveThumbObserver=new IntersectionObserver((entries,observer)=>{
      if(watch!==archiveThumbWatch)return;
      for(const x of entries)if(x.isIntersecting){
        observer.unobserve(x.target);pending.add(x.target.dataset.zipThumb);
      }
      if(pending.size&&!timer)timer=setTimeout(flush,30);
    },{root:page,rootMargin:'100px'});
    for(const el of page.querySelectorAll('[data-zip-thumb]')){
      const f=((()=>{var _z$byName; return (_z$byName = z.byName) == null ? void 0 : _z$byName.get(el.dataset.zipThumb)})());
      if(f&&!archiveThumbCache.has(thumbKey(tab,f)))archiveThumbObserver.observe(el);
    }
  }
  const zipItemListBase=itemList;
  itemList=(t,ignore)=>archiveTab(t)?archiveItems(t,searchQuery(t)):zipItemListBase(t,ignore);
  const zipSelectionBar=document.createElement('div');
  zipSelectionBar.id='zipSelectionBottom';zipSelectionBar.className='selection-bottom hidden';
  zipSelectionBar.innerHTML='<button data-zip-action="extract">'+iconLabel('extract','Extrair')+'</button><button data-zip-action="copy">'+iconLabel('copy','Copiar')+'</button><button data-zip-action="cut">'+iconLabel('cut','Cortar')+'</button>';
  $('selectionBottom').after(zipSelectionBar);
  function zipSelected(t){return t.archive.entries.filter(f=>t.selected.has(f.name))}
  function zipExtract(clip,destination,done){
    return perform('archiveExtractSelection',{path:clip.archivePath,folder:clip.archiveFolder,names:clip.items.map(x=>x[0]),destination:[...destination],move:!!clip.cut,keepOriginalBackup:!!clip.keepOriginalBackup,revision:clip.archiveRevision||''},r=>{
      if(clip.cut&&(r.ok||r.partial)){for(const tab of tabs.filter(x=>archiveTab(x)&&pathKey(x.archive.path)===pathKey(clip.archivePath))){tab.archive.dirty=true;tab.archive.generation++}}
      if(done)done(r);render();if(r.partial||((()=>{var _r$backups; return (_r$backups = r.backups) == null ? void 0 : _r$backups.length})()))modal('Movimentação','<p>'+esc(r.message||'Confira a origem.')+'</p><button class="action" data-modal-action="close">OK</button>');else toast(r.message||'Extração concluída.');
    });
  }
  function zipWritable(t){return archiveTab(t)&&/\.zip$/i.test(t.archive.name)&&!t.archive.readOnly&&t.archive.path[0]!=='@nested'&&(!t.archive.encoding||t.archive.encoding==='UTF-8')}
  function zipEdit(t,operation,entries=[],newName='',source=null,conflict='fail'){
    if(!zipWritable(t)){toast('Este compactado está em modo somente leitura.');return false}
    const z=t.archive,folder=z.folder;
    const payload={path:[...z.path],internalFolder:folder,operation,entries,newName,conflict,revision:z.revision||''};
    if((source == null ? void 0 : source.archivePath)){payload.sourceArchive=[...source.archivePath];payload.sourceFolder=source.archiveFolder;payload.sourceRevision=source.archiveRevision||'';payload.entries=source.items.map(x=>x[0]);if(operation!=='copyZip'&&operation!=='moveZip')payload.revision=source.archiveRevision||payload.revision;}
    else if(source){payload.folder=[...source.sourcePath];payload.names=source.items.map(x=>x[0]);}
    return perform('archiveEdit',payload,r=>{
      if(r.ok||r.partial){
        if(source&&clipboard===source)clipboard=null;
        const affected=[pathKey(z.path),...(operation==='moveZip'&&(source == null ? void 0 : source.archivePath)?[pathKey(source.archivePath)]:[])];
        for(const key of [...archiveThumbCache.keys()]){try{if(affected.includes(pathKey(JSON.parse(key)[0])))dropArchiveThumb(key)}catch(_){dropArchiveThumb(key)}}
        for(const tab of tabs.filter(x=>archiveTab(x)&&affected.includes(pathKey(x.archive.path)))){
          if(current()===tab)archiveLoad(tab,tab.archive.folder,true);
          else{tab.archive.dirty=true;tab.archive.generation++}
        }
      }
      if(r.partial||((()=>{var _r$backups; return (_r$backups = r.backups) == null ? void 0 : _r$backups.length})())||(!r.ok&&String(r.message||'').includes('Pandora_backup_'))){modal(r.partial?'Movimentação parcial':r.ok?'ZIP atualizado':'Conferir recuperação', '<p>'+esc(r.message||'Confira os arquivos de recuperação.')+'</p><button class="action" data-modal-action="close">OK</button>')}
      else toast(r.message||'Não foi possível atualizar o ZIP.');
      render();
    });
  }
  function zipEditDialog(t,action,files=[]){
    const z=t.archive,gen=z.generation;
    hideMenu();
    const names=files.map(f=>f.name);
    const title=action==='delete'?'Apagar do ZIP':action==='rename'?'Renomear':'Nova pasta';
    const field=action==='delete'?'<p>Apagar definitivamente '+names.length+' item(ns) do ZIP, incluindo subpastas?</p>':
      '<input id="zipEditName" autocomplete="off" value="'+esc(action==='rename'?names[0]:'')+'" placeholder="Nome">';
    modal(title,field+'<p class="note">O ZIP será reconstruído com segurança.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-zip-edit-confirm>Confirmar</button></div>');
    $('modalBody').querySelector('[data-zip-edit-confirm]').addEventListener('click',()=>{
      if(current()!==t||z.generation!==gen)return;
      const name=((()=>{var _$; return (_$ = $('zipEditName')) == null ? void 0 : _$.value.trim()})())||'';
      if(action!=='delete'&&!validItemName(name)){toast('Nome inválido.');return}
      closeModal();
      if(zipEdit(t,action,names,name)){exitSelection()}
    });
  }
  function zipSelectionAction(action){
    const t=current();if(!archiveTab(t)||!t.selected.size)return;
    const z=t.archive,files=zipSelected(t);
    const clip={archivePath:[...z.path],archiveFolder:z.folder,archiveRevision:z.revision||'',items:files.map(f=>[f.name,f.type]),cut:action==='cut'};
    hideMenu();
    if(action==='delete'||action==='rename'){if(action==='rename'&&files.length!==1)return;zipEditDialog(t,action,files);return}
    if(action==='cut'&&!zipWritable(t)){toast('ZIP somente leitura.');return}
    if(action==='copy'&&z.locked){unlockArchive(t);return}
    if(action==='copy'||action==='cut'){nativePasteSequence++;clipboard=clip;exitSelection();toast(action==='cut'?'Escolha uma pasta comum ou outro diretório de ZIP editável.':'Itens copiados — escolha a pasta de destino.');return}
    if(action==='extract'){
      if(z.locked){unlockArchive(t);return}
      if(z.path[0]==='@nested'){nativePasteSequence++;clipboard=clip;exitSelection();toast('Escolha uma pasta real e cole para extrair a seleção.');return}
      const destination=z.path.slice(0,-1);
      modal('Extrair seleção','<p>'+files.length+' item(ns) para '+esc(displayPath(destination))+'</p><p class="note">Os arquivos originais do ZIP não serão alterados.</p><button class="action" data-zip-extract-confirm>Extrair</button>');
      $('modalBody').querySelector('[data-zip-extract-confirm]').addEventListener('click',()=>{
        closeModal();exitSelection();zipExtract(clip,destination);
      },{once:true});
    }
  }
  zipSelectionBar.addEventListener('click',e=>{const button=e.target.closest('[data-zip-action]');if(button)zipSelectionAction(button.dataset.zipAction)});
  function canZipPaste(t){
    if(!zipWritable(t)||!clipboard||t.archive.loading||t.archive.fetching||t.archive.error)return false;
    if(!clipboard.archivePath)return Boolean(clipboard.sourcePath);
    const same=pathKey(clipboard.archivePath)===pathKey(t.archive.path);
    return same?clipboard.archiveFolder!==t.archive.folder:(!clipboard.cut||clipboard.archivePath[0]!=='@nested');
  }
  const zipPasteBase=startPaste;
  startPaste=function(t){
    if(archiveTab(t)){
      const clip=clipboard;
      if(!canZipPaste(t)){toast('Escolha uma pasta de destino diferente e compatível.');return}
      const same=clip.archivePath&&pathKey(clip.archivePath)===pathKey(t.archive.path);
      if(same&&clip.archiveRevision!==t.archive.revision){toast('O ZIP foi alterado. Selecione novamente.');return}
      const op=clip.archivePath?(same?(clip.cut?'move':'copy'):(clip.cut?'moveZip':'copyZip')):(clip.cut?'moveLocal':'add');
      const collisions=clip.items.filter(x=>((()=>{var _t$archive$byName; return (_t$archive$byName = t.archive.byName) == null ? void 0 : _t$archive$byName.has(x[0])})()));
      if(collisions.length&&!same){
        const gen=t.archive.generation;
        modal('Itens já existentes','<p class="note">'+collisions.length+' item(ns) com o mesmo nome. Manter ambos cria nomes numerados.</p><div class="archive-conflict-list">'+collisions.slice(0,8).map(([name,type])=>'<div class="archive-conflict-row">'+iconFor(type)+'<span>'+esc(name)+'</span></div>').join('')+(collisions.length>8?'<p class="note">+'+(collisions.length-8)+' outros</p>':'')+'</div><div class="archive-option-list"><button class="action" data-zip-conflict="keep">Manter ambos</button>'+(!clip.cut?'<button class="action secondary" data-zip-conflict="skip">Ignorar duplicados</button>':'')+'<button class="action secondary" data-modal-action="close">Cancelar</button></div>');
        $('modalBody').querySelectorAll('[data-zip-conflict]').forEach(button=>button.addEventListener('click',()=>{if(current()!==t||t.archive.generation!==gen||clipboard!==clip)return;closeModal();zipEdit(t,op,[],'',clip,button.dataset.zipConflict)}));
      }else zipEdit(t,op,[],'',clip);
      return;
    }
    if(!(clipboard == null ? void 0 : clipboard.archivePath))return zipPasteBase(t);
    if(!isNativeFolder(t.path))return;
    const clip=clipboard;
    const destination=[...t.path];
    const execute=keepOriginalBackup=>{
      if(clipboard!==clip||current()!==t||pathKey(t.path)!==pathKey(destination))return;
      const chosen={...clip,keepOriginalBackup};
      if(zipExtract(chosen,destination,r=>{if(r.safRequired&&!clipboard)clipboard=clip;else if(!r.ok&&!r.partial&&!clipboard)clipboard=clip;})){if(clipboard===clip)clipboard=null;render()}
    };
    if(!clip.cut){execute(false);return}
    modal('Cortar do compactado','<p class="note">Os itens só serão removidos do ZIP depois de gravados no destino. Escolha se deseja conservar uma cópia de segurança do ZIP completo.</p><div class="archive-option-list"><button class="action" data-archive-cut-choice="backup">Criar cópia de segurança e cortar</button><button class="action secondary" data-archive-cut-choice="original">Cortar do original, sem cópia extra</button><button class="action secondary" data-modal-action="close">Cancelar</button></div>');
    $('modalBody').querySelectorAll('[data-archive-cut-choice]').forEach(b=>b.addEventListener('click',()=>{closeModal();execute(b.dataset.archiveCutChoice==='backup')},{once:true}));
  };
  const zipSearchBase=canSearch;
  canSearch=t=>Boolean(archiveTab(t))||zipSearchBase(t);
  // Real filesystem search never recursively calls the native bridge on the UI thread.
  const browserSearchHTML=searchResultsHTML;
  let fileSearch=null,fileSearchTimer=null,searchHidden=false,searchGeneral=false;
  const defaultSearchFilters=()=>({matchMode:'contains',extension:'',kind:'all',minBytes:0});
  let advancedSearch=defaultSearchFilters();
  function advancedSearchActive(){return advancedSearch.matchMode!=='contains'||advancedSearch.extension!==''||advancedSearch.kind!=='all'||advancedSearch.minBytes>0}
  const searchBox=$('searchBox');
  const searchButtons=[['Ocultos','eye',()=>searchHidden,v=>{searchHidden=v}],['Todos os armazenamentos','folder',()=>searchGeneral,v=>{searchGeneral=v}]];
  for(const [label,glyph,read,write] of searchButtons){
    const button=document.createElement('button');button.type='button';button.className='native-search-scope';
    button.title=label;button.setAttribute('aria-label',label);button.setAttribute('aria-pressed','false');button.innerHTML=icon(glyph);
    button.addEventListener('click',()=>{write(!read());button.setAttribute('aria-pressed',String(read()));button.style.opacity=read()?'1':'.45';render()});
    button.style.opacity='.45';searchBox.append(button);
  }
  const advancedSearchButton=document.createElement('button');
  advancedSearchButton.type='button';advancedSearchButton.className='native-search-scope';advancedSearchButton.title='Pesquisa avançada';advancedSearchButton.setAttribute('aria-label','Pesquisa avançada');advancedSearchButton.innerHTML=icon('filter');advancedSearchButton.style.opacity='.45';
  searchBox.append(advancedSearchButton);
  function searchFilterDialog(){
    const a=advancedSearch;
    modal('Pesquisa avançada','<div class="advanced-search-form"><label for="searchMatchMode">Correspondência do nome</label><select id="searchMatchMode"><option value="contains">Contém</option><option value="starts">Começa com</option><option value="exact">Nome completo</option></select><label for="searchKind">Tipo de item</label><select id="searchKind"><option value="all">Todos</option><option value="file">Somente arquivos</option><option value="folder">Somente pastas</option></select><label for="searchExtension">Extensão (opcional)</label><input id="searchExtension" maxlength="64" placeholder="Ex.: png, tar.gz" value="'+esc(a.extension)+'"><label for="searchMinSize">Tamanho mínimo em MiB (opcional)</label><input id="searchMinSize" type="number" min="0" max="1048576" step="0.1" value="'+(a.minBytes?a.minBytes/1048576:'')+'"><p class="note">Os filtros são aplicados durante a busca, antes do limite de resultados.</p><div class="rename-error hidden" id="advancedSearchError"></div><div class="dialog-actions"><button class="action secondary" data-search-reset>Limpar</button><button class="action" data-search-apply>Aplicar</button></div></div>');
    $('searchMatchMode').value=a.matchMode;$('searchKind').value=a.kind;
    $('modalBody').querySelector('[data-search-reset]').addEventListener('click',()=>{advancedSearch=defaultSearchFilters();closeModal();render()},{once:true});
    $('modalBody').querySelector('[data-search-apply]').addEventListener('click',()=>{
      const extension=$('searchExtension').value.trim().toLowerCase().replace(/^\./,'');
      const size=Number($('searchMinSize').value||0);
      if(!/^[a-z0-9._-]*$/.test(extension)||!Number.isFinite(size)||size<0||size>1048576){$('advancedSearchError').textContent='Extensão ou tamanho inválido.';$('advancedSearchError').classList.remove('hidden');return}
      const kind=$('searchKind').value;
      if(kind==='folder'&&(extension||size>0)){$('advancedSearchError').textContent='Filtros de extensão e tamanho são exclusivos de arquivos.';$('advancedSearchError').classList.remove('hidden');return}
      advancedSearch={matchMode:$('searchMatchMode').value,kind,extension,minBytes:Math.round(size*1048576)};
      closeModal();render();
    });
  }
  advancedSearchButton.addEventListener('click',searchFilterDialog);
  function cancelNativeSearch(){
    if(fileSearchTimer!==null)clearTimeout(fileSearchTimer);
    fileSearchTimer=null;
    if((fileSearch == null ? void 0 : fileSearch.id))callbacks.delete(fileSearch.id);
    fileSearch=null;
    try{android.cancelFileSearch()}catch(_){}
  }
  const baseClearSearch=clearSearch;
  clearSearch=function(){cancelNativeSearch();searchHidden=false;searchGeneral=false;advancedSearch=defaultSearchFilters();searchBox.querySelectorAll('.native-search-scope').forEach(b=>{b.setAttribute('aria-pressed','false');b.style.opacity='.45'});return baseClearSearch()};
  function searchNativeHTML(t,query){
    if(t.kind!=='home'&&!(t.kind==='folder'&&isNativeFolder(t.path)))return browserSearchHTML(t,query);
    const roots=t.kind==='home'||searchGeneral?[...rootNames].map(x=>[x]):[[...t.path]];
    const key=JSON.stringify([t.id,roots,query,searchHidden,advancedSearch]);
    if((fileSearch == null ? void 0 : fileSearch.key)!==key){
      cancelNativeSearch();
      const state={key,id:sessionPrefix+(++counter),result:null};
      fileSearch=state;
      fileSearchTimer=setTimeout(()=>{
        fileSearchTimer=null;
        if(fileSearch!==state)return;
        callbacks.set(state.id,response=>{if(fileSearch!==state)return;state.result=response;if(current()===t&&searchQuery(t)===query)render()});
        try{android.submit(state.id,'fileSearch',JSON.stringify({roots,query,hidden:searchHidden,...advancedSearch}))}catch(_){callbacks.delete(state.id);state.result={ok:false,message:'Falha ao pesquisar.'};render()}
      },220);
    }
    const result=fileSearch.result;
    if(!result)return '<p class="empty-message">Pesquisando arquivos…</p>';
    if(!result.ok)return '<p class="empty-message">'+esc(result.message||'Pesquisa indisponível.')+'</p>';
    const p=prefs(t),rows=(result.items||[]).map(r=>({...r,date:r.modified,created:null,type:classifiedType(r.name,r.type)}));
    rows.sort((a,b)=>{const folderFirst=Number(b.type==='folder')-Number(a.type==='folder');if(folderFirst)return folderFirst;const c=p.sort==='Tipo'?a.type.localeCompare(b.type):p.sort==='Tamanho'?a.size-b.size:p.sort==='Data'||p.sort==='Modificação'?a.modified-b.modified:a.name.localeCompare(b.name,'pt-BR',{numeric:true});return (p.ascending?1:-1)*c});
    return '<div class="search-results"><div class="search-result-heading"><strong>'+rows.length+' resultado(s)</strong><small>'+esc(t.kind==='home'||searchGeneral?'Todos os armazenamentos':displayPath(t.path))+'</small></div>'+(result.truncated?'<p class="module-note">Pesquisa limitada. Refine o nome ou selecione uma pasta menor.</p>':'')+(rows.length?rows.map(f=>{const ref=esc(JSON.stringify([...f.path,f.name]));return '<div class="search-result-row"><button class="search-result-open" data-search-open="'+ref+'"><span class="search-preview">'+iconFor(f.type)+thumbnailFormatBadge(f.type,f.name)+'</span><span><strong>'+esc(f.name)+'</strong><small>'+esc(displayPath(f.path))+'</small></span></button><button class="search-result-location" data-search-location="'+ref+'" aria-label="Localizar na pasta">'+icon('folder')+'</button></div>'}).join(''):'<p class="empty-message">Nenhum resultado encontrado.</p>')+'</div>';
  }
  searchResultsHTML=searchNativeHTML;
  const zipSearchHTML=searchResultsHTML;
  searchResultsHTML=(t,query)=>archiveTab(t)?window.PandoraArchiveHTML(t,query):zipSearchHTML(t,query);
  window.PandoraSelectionChrome=function(t){
     zipSelectionBar.classList.toggle('hidden',!archiveTab(t)||!selectionMode);
    $('pasteBottom').querySelector('[data-operation="paste"]').disabled=false;
    if(archiveTab(t)){
      const z=t.archive;
      $('selectionBottom').classList.add('hidden');
      if(!selectionMode&&clipboard){$('pasteBottom').classList.remove('hidden');$('pasteBottom').querySelector('[data-operation="paste"]').disabled=!canZipPaste(t)}
      zipSelectionBar.querySelectorAll('button').forEach(b=>b.disabled=!t.selected.size||(b.dataset.zipAction==='cut'&&!zipWritable(t)));
      if(!selectionMode)$('navLabel').innerHTML=esc(z.name)+(z.folder?'<small>'+esc(z.folder.split('/').join(' / '))+'</small>':'<small>'+esc(z.name.split('.').slice(-1)[0].toUpperCase())+'</small>');
       }
   };
   const zipRenderBase=render;
  render=function(...args){
    const result=zipRenderBase(...args),t=current();
    if(archiveObserver){archiveObserver();archiveObserver=null}
    if(archiveThumbObserver){archiveThumbObserver.disconnect();archiveThumbObserver=null}++archiveThumbWatch;
    if(archiveTab(t)){const z=t.archive;
       if(z.dirty){z.dirty=false;setTimeout(()=>{if(current()===t)archiveLoad(t,z.folder,true);else z.dirty=true},0)}
       const page=$('pages').querySelector('[data-page="'+t.id+'"]'),more=(page == null ? void 0 : page.querySelector('[data-zip-more]'));
      watchZipThumbs(t,page);
      if(more){
        const folder=z.folder;
        archiveObserver=progressiveWatch(page,more,()=>{
          if(current()!==t||t.archive!==z||z.folder!==folder||deferGestureRefresh(t))return;
          z.limit+=100;render();
        });
      }
    }
    return result;
  };
  const zipParentBase=parent;
  parent=function(){
    const t=current();
    if(!archiveTab(t))return zipParentBase();
    if(searchOpen){closeSearch();return}
    if(t.archive.folder){archiveLoad(t,t.archive.folder.split('/').slice(0,-1).join('/'));return}
    if(externalArchiveRoot(t)){android.closeExternalArchive();return}
    const origin=t.archive.origin;closeTab(t.id);
    if(tabs.some(x=>x.id===origin))activate(origin);
  };
  const zipMenuBase=mainMenu;
  mainMenu=function(){
    if(!archiveTab(current()))return zipMenuBase();
    if(selectionMode){const files=zipSelected(current());const options=[['Extrair','zip:extract'],['Copiar','zip:copy']];if(zipWritable(current())){options.push(['Cortar','zip:cut'],['Apagar','zip:delete']);if(files.length===1)options.push(['Renomear','zip:rename']);}if(files.length===1&&isPackageContainer(files[0].name))options.unshift(['Instalar','zip:install']);showMenu([[rangeLabel(current()),'selectrange'],...(files.length?options:[])],'Opções de seleção');return}
    showMenu([...(isPackageContainer(current().archive.name)?[['Instalar pacote','zip:package-install'],['Informações do pacote','zip:package-info'],['Descompactar pacote','zip:package-extract']]:[]),['Visualização　›','visual'],['Selecionar','select'],['Selecionar por intervalo','selectrange'],...(zipWritable(current())?[['Nova pasta','zip:mkdir']]:[]),...(/\.zip$/i.test(current().archive.name)?[['Definir caracteres','zip:encoding']]:[]),...(current().archive.encrypted?[['Informar senha','zip:unlock']]:[]),...(canZipPaste(current())?[['Colar no ZIP','zip:paste']]:[]),['Propriedades','zip:properties'],['Pesquisar em subpastas','zip:search'],['Verificar integridade','zip:verify'],['Atualizar','zip:refresh'],['Fechar janela','zip:close']]);
  };
  const zipCommandBase=command;
  command=function(action){
    const t=current();
    if(!archiveTab(t))return zipCommandBase(action);
    if(action==='select'||action==='selectrange')return zipCommandBase(action);
    if(action==='selectall'){hideMenu();if(t.archive.fetching){toast('Aguarde a listagem completa para selecionar todos.');return}selectAllVisible(t);return}
    if(['zip:copy','zip:cut','zip:extract','zip:delete','zip:rename'].includes(action)){zipSelectionAction(action.split(':')[1]);return}
    if(action==='zip:unlock'){
      hideMenu();unlockArchive(t);return;
    }
    if(action==='zip:encoding'){
      hideMenu();const z=t.archive,options=[['UTF-8','UTF-8 (padrão)'],['CP437','CP437 (ZIP clássico)'],['windows-1252','Windows-1252 (ocidental)'],['Shift_JIS','Shift_JIS (japonês)'],['GBK','GBK (chinês)']];
      modal('Definir caracteres','<p class="note">Altera a leitura de nomes sem modificar o ZIP. A edição com codificação alternativa fica bloqueada.</p>'+options.map(([value,label])=>'<button class="action secondary archive-encoding-row" aria-pressed="'+(z.encoding===value)+'" data-zip-encoding="'+value+'">'+iconLabel(z.encoding===value?'check':'unchecked',esc(label))+'</button>').join(''));
      $('modalBody').querySelectorAll('[data-zip-encoding]').forEach(button=>button.addEventListener('click',()=>{
        closeModal();perform('archiveEncoding',{path:z.path,encoding:button.dataset.zipEncoding},r=>{
          if(!r.ok){toast(r.message);return}z.encoding=button.dataset.zipEncoding;
          if(current()===t)archiveLoad(t,'',true);else{z.folder='';z.dirty=true}
        });
      }));
      return;
    }
    if(action==='zip:properties'){
      hideMenu();perform('archiveProperties',{path:t.archive.path},r=>{
        if(current()!==t)return;
        if(!r.ok){toast(r.message);return}
        const rows=[['Nome',r.name],['Formato',r.format],['Tamanho compactado',compactBytes(r.bytes)],['Tamanho original',r.expanded<0?'Desconhecido':compactBytes(r.expanded)],['Arquivos',r.files],['Pastas',r.folders],['Criptografia',r.encrypted?'Protegido':'Não indicada'],['Codificação',r.encoding],...(r.methods?[['Método',r.methods]]:[]),...(r.split!==undefined?[['Dividido em volumes',r.split?'Sim':'Não']]:[]),...(r.comment?[['Comentário',r.comment]]:[])];
        modal('Propriedades do compactado','<div class="archive-property-list">'+rows.map(([label,value])=>'<div class="archive-property-row"><span>'+esc(label)+'</span><strong>'+esc(String(value))+'</strong></div>').join('')+'</div><div class="dialog-actions"><button class="action" data-modal-action="close">OK</button></div>');
      });return;
    }
    if(action==='zip:search'){hideMenu();archiveDeepSearch(t);return}
    if(action==='zip:verify'){hideMenu();perform('archiveVerify',{path:[...t.archive.path]},r=>{if(current()===t)modal('Integridade do ZIP','<p>'+esc(r.message||'Não foi possível verificar.')+'</p>'+(r.ok?'<p>'+esc(compactBytes(r.bytes||0))+' verificados · '+Number(r.entries||0)+' entradas</p>':'')+'<button class="action" data-modal-action="close">OK</button>');else toast(r.message||'Verificação concluída.')});return}
    if(action==='zip:mkdir'){zipEditDialog(t,'mkdir');return}
    if(action==='zip:paste'){hideMenu();startPaste(t);return}
    if(action==='zip:install'){const files=zipSelected(t);hideMenu();if(files.length===1&&isPackageContainer(files[0].name))packageInstallDialog(files[0].name,{path:t.archive.path,entry:files[0].path,revision:t.archive.revision||''});return}
    if(['zip:package-install','zip:package-info','zip:package-extract'].includes(action)){
      hideMenu();const request={path:t.archive.path,revision:t.archive.revision||''},name=t.archive.name;
      if(action==='zip:package-install')packageInstallDialog(name,request);else if(action==='zip:package-info')packageDetailsDialog(name,request);else packageExtractDialog(name,request);return
    }
    if(action==='zip:refresh'){hideMenu();archiveLoad(t,t.archive.folder,true);return}
    if(action==='zip:close'){hideMenu();if(externalArchiveRoot(t))android.closeExternalArchive();else closeTab(t.id);return}
    if(action==='visual'||action==='main')return zipCommandBase(action);
    hideMenu();
  };
  function archiveDeepSearch(tab){
    const z=tab.archive;let query='',extension='',offset=0,serial=0;
    const revision=z.revision;
    modal('Pesquisar no compactado','<div class="archive-form archive-search-form"><label for="deepZipQuery">'+iconLabel('search','Nome')+'</label><div class="archive-search-fields"><input id="deepZipQuery" placeholder="Nome do arquivo"><input id="deepZipExt" placeholder="Extensão" aria-label="Extensão opcional"></div><label class="archive-check"><input type="checkbox" id="deepZipHere">Somente esta pasta e subpastas</label><div class="dialog-actions"><button class="action" data-deep-search>Pesquisar</button><button class="action secondary" data-modal-action="close">Fechar</button></div><div id="deepZipResults"></div></div>');
    const panel=$('deepZipResults');
    function load(next){
      const token=++serial;offset=next;
      panel.textContent='Pesquisando…';
      perform('archiveSearch',{path:z.path,query,extension,folder:$('deepZipHere').checked?z.folder:'',offset},r=>{
        if(current()!==tab||z.revision!==revision||!panel.isConnected||token!==serial)return;
        if(!r.ok){panel.textContent=r.message||'Pesquisa indisponível.';return}
        const rows=r.items||[];
        panel.innerHTML='<p class="note">'+Number(r.count)+' resultado(s) · '+(rows.length?offset+1:0)+'–'+(offset+rows.length)+'</p>'+rows.map((row,i)=>{const parts=String(row[0]).split('/'),name=parts.pop(),type=row[1]?'folder':classifiedType(name,'file');return '<div class="search-result-row"><button class="search-result-open archive-result-open" data-deep-result="'+i+'">'+iconFor(type)+'<span><strong>'+esc(name)+'</strong><small>'+esc(parts.join(' / ')||'Raiz')+'</small></span>'+icon('chevron')+'</button></div>'}).join('')+'<div class="dialog-actions">'+(offset>0?'<button class="action secondary" data-deep-prev>Anterior</button>':'')+(offset+rows.length<r.count?'<button class="action secondary" data-deep-next>Mais resultados</button>':'')+'</div>';
        panel.querySelectorAll('[data-deep-result]').forEach(button=>button.addEventListener('click',()=>{
          const row=rows[Number(button.dataset.deepResult)],path=row[0];
          closeModal();archiveLoad(tab,row[1]?path:path.split('/').slice(0,-1).join('/'));
          if(!row[1])toast('Pasta do resultado: '+path.split('/').slice(-1)[0]);
        }));
        ((()=>{var _panel$querySelector; return (_panel$querySelector = panel.querySelector('[data-deep-prev]')) == null ? void 0 : _panel$querySelector.addEventListener('click', () => load(Math.max(0, offset - 200)))})());
        ((()=>{var _panel$querySelector; return (_panel$querySelector = panel.querySelector('[data-deep-next]')) == null ? void 0 : _panel$querySelector.addEventListener('click', () => load(offset + rows.length))})());
      });
    }
    $('modalBody').querySelector('[data-deep-search]').addEventListener('click',()=>{query=$('deepZipQuery').value.trim();extension=$('deepZipExt').value.trim();load(0)});
  }
  function unlockArchive(tab){
    const z=tab.archive;
    modal('Senha do ZIP','<div class="archive-form"><label for="zipPassword">'+iconLabel('lock','Senha')+'</label><input type="password" id="zipPassword" autocomplete="off" placeholder="Senha"><label class="archive-check"><input type="checkbox" id="zipShowPassword">Mostrar senha</label><p class="note">Senha usada apenas nesta sessão.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-unlock-confirm>Desbloquear</button></div></div>');
    $('zipShowPassword').addEventListener('change',e=>{$('zipPassword').type=e.target.checked?'text':'password'});
    $('modalBody').querySelector('[data-unlock-confirm]').addEventListener('click',()=>{
      const input=$('zipPassword'),password=input.value;
      if(!password){toast('Informe a senha.');return}
      input.value='';closeModal();
      perform('archiveUnlock',{path:z.path,password},r=>{
        if(r.ok){z.locked=false;if(current()===tab)archiveLoad(tab,z.folder,true);else z.dirty=true}
        else toast(r.message||'Não foi possível desbloquear.');
      });
    },{once:true});
  }
  function openNestedArchive(tab,entry){
    const z=tab.archive;
    perform('archiveNested',{path:z.path,entry:entry.path,revision:z.revision||''},r=>{if(r.ok&&Array.isArray(r.path))openZipTab(r.path,entry.name);else toast(r.message||'Não foi possível abrir o conteúdo interno.')});
  }
  function zipPreview(tab,entry){
    const z=tab.archive;
    if(z.locked){unlockArchive(tab);return}
    if(/\.(pmf|at3)$/i.test(entry.name)){const request={path:z.path,entry:entry.path,revision:z.revision||''};pspOpenDialog(entry.name,{archivePath:z.path,entry:entry.path,revision:z.revision||''},()=>perform('archiveOpen',request,r=>{if(!r.ok)toast(r.message)}));return}
    if(isPackageContainer(entry.name)){
      const request={path:z.path,entry:entry.path,revision:z.revision||''};
      packageActionDialog(entry.name,()=>openNestedArchive(tab,entry),()=>packageInstallDialog(entry.name,request),()=>packageExtractDialog(entry.name,request),()=>packageDetailsDialog(entry.name,request));
      return;
    }
    if(supportedArchive(entry.name)){openNestedArchive(tab,entry);return}
    if(['image','video'].includes(entry.type)){
      const queue=archiveItems(tab,searchQuery(tab)).filter(f=>['image','video'].includes(f.type));
      let index=queue.findIndex(f=>f.path===entry.path);
      if(index<0){index=0;queue.unshift(entry)}
      const start=Math.max(0,index-10000);
      const items=queue.slice(start,start+20000).map(f=>['@archive',JSON.stringify(z.path),f.path,z.revision||'',f.name]);
      perform('mediaViewer',{items,index:index-start},r=>{if(!r.ok)toast(r.message||'Não foi possível abrir mídia.')});
      return;
    }
    perform('archiveOpen',{path:z.path,entry:entry.path,revision:z.revision||''},r=>{if(!r.ok)toast(r.message||'Não foi possível abrir arquivo.')});
  }

  $('pages').addEventListener('click',event=>{
    const t=current(),button=event.target.closest('[data-zip-file],[data-zip-more],[data-zip-retry],[data-zip-unlock]');
    if(!archiveTab(t)||!button)return;
    event.preventDefault();event.stopImmediatePropagation();
    if(button.hasAttribute('data-zip-unlock')){unlockArchive(t);return}
    if(button.hasAttribute('data-zip-more')){t.archive.limit+=100;render();return}
    if(button.hasAttribute('data-zip-retry')){archiveLoad(t,t.archive.folder,true);return}
    const entry=((()=>{var _t$archive$byName; return (_t$archive$byName = t.archive.byName) == null ? void 0 : _t$archive$byName.get(button.dataset.zipFile)})());
    if(entry){if(selectionMode){selectionTap(t,entry.name);return}if(entry.type==='folder')archiveLoad(t,entry.path);else zipPreview(t,entry)}
  },true);

  applyExtract = function() {
    const c=specialContext;
    if(!c||c.action!=='extract'||current().id!==c.id)return;
    if(!isNativeFolder(c.path)){toast('Abra uma pasta real.');return}
    const names=c.items.map(item=>item.name);
    const password=((()=>{var _$; return (_$ = $('extractPassword')) == null ? void 0 : _$.value})())||'';
    if(password){toast('Abra o ZIP, informe a senha em Opções e extraia os itens selecionados.');return}
    if(names.some(n=>!supportedArchive(n))){
      toast('Selecione arquivos compactados compatíveis.');return;
    }
    const separate=Boolean(((()=>{var _$; return (_$ = $('extractFolders')) == null ? void 0 : _$.checked})()));
    closeModal();exitSelection();
    perform('archiveExtract',{folder:[...c.path],names,destination:[...c.path],separate},r=>{
      render()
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
    const format=((()=>{var _$$querySelector; return (_$$querySelector = $('modalBody').querySelector('input[name="archiveType"]:checked')) == null ? void 0 : _$$querySelector.value})());
    const extensions={'ZIP':'.zip','7Z':'.7z','TAR':'.tar','TAR.GZ':'.tar.gz'};
    const ext=extensions[format];if(!ext){toast('Formato indisponível.');return}
    const password=format==='ZIP'?$('archivePassword').value:'';
    if(password&&password!==$('archivePasswordConfirm').value){toast('As senhas não coincidem.');return}
    if(password.length>1024){toast('Senha muito longa.');return}
    const comment=format==='ZIP'?$('archiveComment').value:'';
    if(new TextEncoder().encode(comment).length>4096){toast('Comentário muito longo.');return}
    const individual=Boolean(((()=>{var _$; return (_$ = $('archiveIndividual')) == null ? void 0 : _$.checked})()));
    let name=((()=>{var _$; return (_$ = $('archiveName')) == null ? void 0 : _$.value.trim()})())||'';
    if(individual)name='';
    if(!individual&&!name){toast('Informe um nome para o compactado.');return}
    if(!individual){
      name=name.replace(/\.(tar\.gz|zip|7z|tar|tgz)$/i,'')+ext;
      if(name===ext||!validItemName(name)){toast('Nome inválido.');return}
    }
    const levels={'Guardar':0,'Rápido':1,'Standard':6,'Melhor':9};
    const level=format==='TAR'?0:((()=>{var _levels$$$value, _$; return (_levels$$$value = levels[(_$ = $('archiveLevel')) == null ? void 0 : _$.value]) != null ? _levels$$$value : 6})());
    $('archivePassword').value='';$('archivePasswordConfirm').value='';
    closeModal();exitSelection();
    perform('archiveCreate',{folder:[...c.path],names:[...c.names],name,format,level,individual,password,comment},r=>{
      render();toast(r.message||'Não foi possível compactar.');
    });
  },true);

  window.PandoraSafResult=(ok,message)=>{
    invalidateDirectories();render();toast(message);
  };
  const storageSettingsBase=()=>'<button class="settings-storage-button" data-saf-settings>'+iconLabel('folder','Autorizar escrita no cartão SD')+'</button><p class="module-note">'+(rootNames.has('Cartão SD')?(android.sdWriteAuthorized()?'Raiz do cartão autorizada.':'Raiz sem autorização completa; permissões de subpastas podem estar ativas.'):'Cartão SD não encontrado.')+'</p><p class="settings-sd-help">A autorização permite criar, renomear, mover e apagar arquivos no cartão SD somente nos locais escolhidos no seletor do Android. Escolha a raiz do cartão ou a pasta desejada e confirme “Usar esta pasta”. O Android pode restringir algumas pastas.</p>';
  const thumbnailLimits=[0,32,64,128,256];
  function thumbnailLimit(){try{const n=Number(android.thumbnailCacheLimitMb());return thumbnailLimits.includes(n)?n:64}catch(_){return 64}}
  window.PandoraStorageSettings=()=>{
    const selected=thumbnailLimit();
    return storageSettingsBase()+settingsGroupStart('cache','image','Cache de miniaturas')+'<div class="theme-font-choices" role="group" aria-label="Limite do cache em disco">'+thumbnailLimits.map(n=>'<button data-thumb-cache-limit="'+n+'" aria-pressed="'+(selected===n)+'">'+(n===0?'Desativado':n+' MiB')+'</button>').join('')+'</div><p class="note">Limite do cache de miniaturas em disco. Desativar libera esse cache; as miniaturas podem ser recriadas sob demanda. Seus arquivos originais não são alterados.</p></div></details>';
  };
  $('pages').addEventListener('click',e=>{
    const button=e.target.closest('[data-thumb-cache-limit]');if(!button)return;
    e.preventDefault();e.stopImmediatePropagation();
    const n=Number(button.dataset.thumbCacheLimit);if(!thumbnailLimits.includes(n))return;
    try{if(android.setThumbnailCacheLimitMb(n)){render();toast(n===0?'Cache em disco desativado.':'Limite de miniaturas: '+n+' MiB.')}else toast('Não foi possível alterar o limite.')}
    catch(_){toast('Não foi possível alterar o limite.')}
  },true);
  $('pages').addEventListener('click',e=>{
    if(!e.target.closest('[data-saf-settings]'))return;
    e.preventDefault();e.stopImmediatePropagation();
    if(!rootNames.has('Cartão SD')){toast('Cartão SD não encontrado.');return}
    android.requestSaf(JSON.stringify(['Cartão SD']));
  },true);
  const originalCommand = command;
  command = function(action) {
    if(action==='saf:authorize'){
      hideMenu();android.requestSaf(JSON.stringify(['Cartão SD']));return;
    }
    if(action==='extract'){
      const t=current(),names=selectedNames(t);
      if(!isNativeFolder(t.path)||!names.length){toast('Selecione arquivos ZIP reais.');return}
      hideMenu();specialSelectionAction('extract');return;
    }
    if(action==='openarchive'){
      const t=current(),name=selectedNames(t)[0];
      if(name)nativeArchiveList(t.path,name);
      hideMenu();return;
    }
    if(action==='openas'){
      if(!selectedNames(current()).length)return;
      showMenu([['Texto / código','openas:text'],['PDF','openas:pdf'],['DOCX','openas:docx'],['E-book EPUB','openas:epub'],['E-book FB2','openas:fb2'],['Áudio','openas:audio'],['Quadrinhos CBZ / CBR','openas:cbz'],['Hexadecimal','openas:hex'],['Outro aplicativo','openas:other']],'Abrir como');return;
    }
    if(['openas:text','openas:audio','openas:pdf','openas:cbz','openas:hex','openas:docx','openas:epub','openas:fb2','openas:other'].includes(action)){
      const t=current(),name=selectedNames(t)[0];hideMenu();if(!name)return;
      if(action==='openas:other'){const path=t.path[0]==='Lixeira'?trashNativePath(filePath(t.path,name)):filePath(t.path,name);if(path)chooserDialog({mode:'open',path});else toast('Arquivo indisponível.');return}
      openDocument(name,classifiedType(name),t.path,action.split(':')[1]);return;
    }
    if (action==='install') {
      const t=current(),name=selectedNames(t)[0];
      if (!name) return;
      openInternalFile(name,classifiedType(name),t.path);
      hideMenu();return;
    }
    if(action==='playsequence'){
      const t=current(),queue=itemList(t).filter(f=>t.selected.has(f.name)&&f.type==='video').map(f=>({name:f.name,path:[...t.path]}));
      hideMenu();exitSelection();openVideoQueue(queue);return;
    }
    if(action==='playlist'){
      const t=current();hideMenu();
      if(!isNativeFolder(t.path)){toast('Abra uma pasta do armazenamento.');return}
      const queue=itemList(t).filter(f=>t.selected.has(f.name)&&documentKind(f.name,f.type)==='audio').map(f=>filePath(t.path,f.name));
      if(!queue.length){toast('Selecione músicas para reproduzir.');return}
      if(queue.length>500){toast('Selecione até 500 músicas por fila.');return}
      perform('documentViewer',{path:queue[0],mode:'audio',queue,shuffle:false},r=>{if(r.ok){if(current()===t)exitSelection()}else toast(r.message||'Não foi possível abrir a fila.')});return;
    }
    return originalCommand(action);
  };
  galleryCapture = function(file) {
    if (file) {
      openStandaloneImage(file);
      toast('Prévia da captura. O arquivo ainda não foi salvo no armazenamento.');
    }
  };

  const modalRoot = $('modal');
  // Keep the focused input from moving the dialog during a confirmation tap.
  modalRoot.addEventListener('pointerdown',event=>{
    if(event.target.closest('[data-confirm-create],[data-confirm-rename]')&&editableTarget(document.activeElement))event.preventDefault();
  },true);
  modalRoot.addEventListener('keydown',event=>{
    if(event.key!=='Enter'||event.isComposing||event.target.tagName!=='INPUT'||event.target.type==='checkbox'||event.target.type==='radio')return;
    const button=modalRoot.querySelector('[data-confirm-create],[data-confirm-rename]');
    if(button&&!button.disabled){event.preventDefault();event.stopPropagation();button.click()}
  },true);
  modalRoot.addEventListener('click', event=>{
    const button=event.target.closest('[data-confirm-create]');
    if(!button) return;
    // Intercept demo mutation in app.js.
    event.stopPropagation();
    event.preventDefault();
    const t=current(), kind=button.dataset.confirmCreate;
    let name=((()=>{var _$; return (_$ = $('newName')) == null ? void 0 : _$.value.trim()})())||'';
    if(kind==='text' && !name.toLowerCase().endsWith('.txt')) name+='.txt';
    if(!validItemName(name)) { toast('Informe um nome válido.'); return; }
    if(!isNativeFolder(t.path)) { toast('Abra uma pasta real.'); return; }
    ((()=>{var _document$activeEleme; return (_document$activeEleme = document.activeElement) == null || _document$activeEleme.blur == null ? void 0 : _document$activeEleme.blur()})());
    perform('create',{
      folder:[...t.path],name,kind,
      content:kind==='text'?((()=>{var _$; return (_$ = $('newContent')) == null ? void 0 : _$.value})())||'':''
    }, response => {
      if(response.ok)closeModal();
      render();toast(response.message);
    });
  }, true);

  // The native viewer returns an authorized file path to the existing Explorer
  // actions; clipboard/transfer semantics stay identical to ordinary selection.
  window.PandoraViewerReturn = function(raw) {
    const request=asJson(raw),path=request.path;
    if(!Array.isArray(path)||path.length<2||!['copy','cut','locate'].includes(request.action))return;
    const folder=path.slice(0,-1),name=path.slice(-1)[0];
    if(!isNativeFolder(folder))return;
    const items=getDirectory(folder);
    if(!items.some(([n])=>n===name)){toast('Arquivo não encontrado.');return}
    exitSelection();clearSearch();makeTab(folder.slice(-1)[0],folder);
    current().selected.add(name);selectionMode=true;
    if(request.action==='locate'){render();return}
    operation(request.action);
  };

  window.PandoraBatchResize=function(picked){
    if(!picked.length||picked.length>100){toast('Selecione de 1 a 100 imagens.');return}
    if(!picked.every(f=>f.type==='image'&&isNativeFolder(f.path)&&/\.(jpg|jpeg|jpe|png|bmp|webp)$/i.test(f.name))){toast('Selecione imagens estáticas compatíveis.');return}
    const paths=picked.map(f=>[...f.path,f.name]);
    modal('Redimensionar imagens','<p class="note">'+paths.length+' arquivo(s). Preserva proporção e não amplia imagens menores. Salva cópias em Documents/Pandora/Imagens Editadas, sem modificar originais ou copiar metadados.</p><label for="resizeLimit">Maior lado (pixels)</label><select id="resizeLimit">'+[480,720,1080,1920,2560,4096].map(n=>'<option value="'+n+'" '+(n===1920?'selected':'')+'>'+n+'</option>').join('')+'</select><label for="resizeFormat">Formato da saída</label><select id="resizeFormat"><option value="png">PNG sem perdas</option><option value="jpg">JPEG</option></select><label for="resizeQuality">Qualidade JPEG (1 a 100)</label><input id="resizeQuality" type="number" min="1" max="100" value="90"><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-resize-start>Salvar cópias</button></div>');
    $('modalBody').querySelector('[data-resize-start]').onclick=()=>{
      const quality=Number($('resizeQuality').value);
      if(!Number.isInteger(quality)||quality<1||quality>100){toast('Qualidade inválida.');return}
      if(perform('moduleImageEdit',{paths,mode:'resize',limit:Number($('resizeLimit').value),ext:$('resizeFormat').value,quality},r=>{toast(r.message);render()})){closeModal();exitSelection()}
    };
  };
  const baseGalleryAction=gallerySelectionAction;
  gallerySelectionAction=function(action){
    if(action==='resize'){window.PandoraBatchResize(gallerySelected(current()));return}
    if(!['copy','cut','rename','delete','share'].includes(action))return baseGalleryAction(action);
    const picked=gallerySelected(current());
    if(!picked.length)return;
    if(action==='delete')return deleteDialog(picked.map(f=>[...f.path,f.name]));
    const folder=picked[0].path;
    if(!picked.every(f=>pathKey(f.path)===pathKey(folder))){toast('Para esta operação, selecione arquivos da mesma pasta.');return}
    exitSelection();clearSearch();makeTab(folder.slice(-1)[0],folder);
    picked.forEach(f=>current().selected.add(f.name));selectionMode=true;render();
    if(action==='share')command('share');else operation(action);
  };
  window.pandoraAndroidRefresh = function(forceMedia=false) {
    refreshStorageIndicator();invalidateDirectories();
    if(forceMedia){galleryDirty=true;moduleDirty=true;if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='gallery')requestMediaIndex(true);if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='module')requestModuleIndex(true);render()}
    else if (((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='gallery') requestMediaIndex(false);
    else render();
  };
  window.PandoraOpenVideoExternal = (name,path) =>
    perform('open',{path:filePath(path,name)},r=>{
      if(!r.ok)toast(r.message||'Nenhum aplicativo disponível para este vídeo.');
    });
  window.pandoraAndroidBack = function() {
    if(typeof gallerySlideState!=='undefined'&&gallerySlideState){stopGallerySlide();return true}
    if(progressJob&&!operationOverlay.hidden){progressJob.minimized=true;operationOverlay.hidden=true;opBadge.hidden=false;return true}
    if(typeof videoViewerState!=='undefined'&&videoViewerState){
      vpBack();return true;
    }
    if (typeof imageViewerState!=='undefined'&&imageViewerState) {
      if(!$('ivDialog').classList.contains('hidden')){$('ivDialog').classList.add('hidden');return true}
      if(!$('ivMenu').classList.contains('hidden')){$('ivMenu').classList.add('hidden');return true}
      ivClose();return true;
    }
    if (!$('modal').classList.contains('hidden')) { closeModal();return true; }
    if (!$('menu').classList.contains('hidden')) {
      if($('menu').querySelector('.menu-heading [data-menu="main"]'))mainMenu();else hideMenu();
      return true;
    }
    if (selectionMode) { exitSelection(false);return true; }
    if (searchOpen) { closeSearch();return true; }
    if(current().kind==='home'||(externalArchiveRoot(current())&&!current().archive.folder)) return false;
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
    const newName=((()=>{var _$; return (_$ = $('ivRenameInput')) == null ? void 0 : _$.value.trim()})())||'';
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
    const oldPath=[...file.path,file.name];
    perform('rename',{
      folder:[...file.path],
      changes:[{old:file.name,name:newName}]
    },result=>{
      if(!result.ok) { fail(result.message);return; }
      const remap=path=>pathKey(path)===pathKey(oldPath)?[...file.path,newName]:path;
      favorites=favorites.map(remap);saveFavorites();remapLists(remap);remapFileTags(remap);
      for(const kind of Object.keys(moduleLabels))moduleRules[kind]=hiddenRulePaths(kind).map(remap);
      persistModuleRules();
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

  const browserImageMenu=ivMenu;
  ivMenu = function(type) {
    browserImageMenu(type);
    const file=ivCurrent();
    if(type!=='more'||!file||!isNativeFolder(file.path))return;
    for(const action of ['print','define']){
      const button=$('ivMenu').querySelector('[data-iv-action="'+action+'"]');
      if(button)button.remove();
    }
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
    if(image.classList.contains('explorer-pending-thumb')){image.remove();return;}
    if(image.closest('.book-cover,.module-app-icon,.chooser-target')){const holder=image.parentElement;((()=>{var _holder$querySelector; return holder == null || (_holder$querySelector = holder.querySelector('.file-type-badge')) == null ? void 0 : _holder$querySelector.remove()})());image.remove();return}
    const container=image.closest('.file-media-thumb,.gallery-cover');
    if(!container) return;
    image.insertAdjacentHTML('afterend',
      icon(container.querySelector('.gallery-video-badge')?'video':'image'));
    ((()=>{var _container$querySelec; return (_container$querySelec = container.querySelector('.file-type-badge')) == null ? void 0 : _container$querySelec.remove()})());
    image.remove();
  }, true);


  // Native module catalogue: one bounded background scan, shared by all tabs.
  let moduleRows=[],moduleState='idle',moduleDirty=true,moduleRevision=0,moduleError='',moduleDataRevision=0,moduleVisibleMemo=null;
  let appRows=[],appState='idle',appError='';
  let moduleDialogRow=null,metadataBusy=false;
  const metadataAttempts=new Set(),metadataCacheLocal=new Map();
  const moduleOptions={
    'Música':['Todos','Playlists','Favoritos','Recentes','Mais ouvidas','Pastas','Álbum','Artista','Gênero','Músicas','Outros','Adicionadas','Modificadas'],
    'Vídeo':['Todos','Pastas','Filmes','Episódios','Curtos','Continuar','Histórico','Playlists','Formato','Resolução','Sem duração'],
    'Biblioteca':['Todos','Continuar','Histórico','Coleções','Não lidos','Concluídos','Documentos','Pastas','PDF','DOCX','E-books','Quadrinhos','TXT'],
    'Aplicativos':['Arquivos','APK','XAPK','APKS','Instalados'],
    'Compactados':['Todos','ZIP','RAR','7Z','TAR','Discos / PSP','Ren’Py','Outros'],
    'Conversor':[]
  };
  const conversions=[
    {id:'rpgmvp-png',from:'RPGMVP',to:'PNG',ext:['rpgmvp'],note:'RPG Maker MV · PNG original',legacy:true},
    {id:'mz-png',from:'PNG_',to:'PNG',ext:['png_'],note:'RPG Maker MZ · PNG original',legacy:true},
    {id:'jpg-png',from:'JPG / JPEG',to:'PNG',ext:['jpg','jpeg'],note:'Imagem sem perdas adicionais',legacy:true},
    {id:'png-jpg',from:'PNG',to:'JPG',ext:['png'],note:'Fundo branco em áreas transparentes',legacy:true},
    {id:'webp-png',from:'WebP',to:'PNG',ext:['webp'],note:'Primeiro quadro se animado',legacy:true},
    {id:'webp-jpg',from:'WebP',to:'JPG',ext:['webp'],note:'Primeiro quadro · fundo branco',legacy:true},
    {id:'bmp-png',from:'BMP',to:'PNG',ext:['bmp'],note:'Imagem estática',legacy:true},
    {id:'gif-png',from:'GIF',to:'PNG',ext:['gif'],note:'Somente primeiro quadro',legacy:true},
    {id:'image-png',from:'Imagens',to:'PNG',ext:['jpg','jpeg','jpe','webp','bmp','gif','heic','heif','avif','svg','svgz','psd','psb','ipv','rpgmvp','png_'],note:'Transparência preservada · camadas compostas · primeiro quadro se animado'},
    {id:'image-jpg',from:'Imagens',to:'JPG',ext:['png','webp','bmp','gif','heic','heif','avif','svg','svgz','psd','psb','ipv','rpgmvp','png_'],note:'Qualidade ajustável · fundo branco · primeiro quadro se animado'},
    {id:'image-webp',from:'Imagens',to:'WebP',ext:['jpg','jpeg','jpe','png','bmp','gif','heic','heif','avif','svg','svgz','psd','psb','ipv','rpgmvp','png_'],note:'Qualidade ajustável · primeiro quadro se animado'},
    {id:'pdf-png',from:'PDF',to:'PNG',ext:['pdf'],note:'Todas as páginas em pasta própria · até 500 páginas'},
    {id:'pdf-jpg',from:'PDF',to:'JPG',ext:['pdf'],note:'Todas as páginas em pasta própria · até 500 páginas'},
    {id:'images-pdf',from:'Imagens',to:'PDF',ext:['jpg','jpeg','png','webp','bmp','gif'],note:'Um PDF · uma imagem por página · GIF usa o primeiro quadro'},
    {id:'images-cbz',from:'Imagens',to:'CBZ',ext:['jpg','jpeg','png','webp','bmp','gif'],note:'Um CBZ · páginas na ordem selecionada · GIF vira PNG'},
    {id:'pdf-cbz',from:'PDF',to:'CBZ',ext:['pdf'],note:'Todas as páginas em PNG · até 500 páginas',single:true},
    {id:'comic-pdf',from:'CBZ / CBR',to:'PDF',ext:['cbz','cbr'],note:'Páginas em ordem natural · até 5000 páginas',single:true},
    {id:'media-wav',from:'Áudio / vídeo',to:'WAV',ext:['mp3','flac','m4a','aac','ogg','opus','mp4','mkv','mov','webm','avi','3gp','m4v'],note:'Áudio PCM · primeira faixa de áudio'},
    {id:'media-flac',from:'Áudio / vídeo',to:'FLAC',ext:['mp3','wav','m4a','aac','ogg','opus','mp4','mkv','mov','webm','avi','3gp','m4v'],note:'Compressão sem perdas adicionais · primeira faixa de áudio'},
    {id:'media-m4a',from:'Áudio / vídeo',to:'M4A',ext:['mp3','wav','flac','aac','ogg','opus','mp4','mkv','mov','webm','avi','3gp','m4v'],note:'AAC estéreo · 192 kbps · primeira faixa de áudio'}
  ];
  const convertCategories=[['all','Todos','files'],['image','Imagens','image'],['doc','Documentos','books'],['audio','Áudio','music'],['video','Vídeo','video']];
  function conversionOptions(rows,preferred){
    if(!rows.length||rows.length>100)return [];
    const compatible=conversions.filter(c=>(!c.legacy||c.id===preferred)&&(!c.single||rows.length===1)&&rows.every(r=>c.ext.includes(r.ext)));
    return compatible.sort((a,b)=>Number(b.id===preferred)-Number(a.id===preferred));
  }
  let videoHistory={},videoHistoryRevision=0,videoPlaylists=[];
  const playlistKey='pandora.video.playlists.v1';
  try{const data=JSON.parse(localStorage.getItem(playlistKey)||'[]');if(Array.isArray(data))videoPlaylists=data.filter(p=>p&&typeof p.name==='string'&&Array.isArray(p.paths)).slice(0,100)}catch(_){}
  function syncVideoHistory(){let data={};try{data=asJson(android.videoHistory())||{}}catch(_){}const value=JSON.stringify(data);if(value!==JSON.stringify(videoHistory)){videoHistory=data;videoHistoryRevision++}}
  function historyFor(r){return videoHistory[JSON.stringify(r.path)]||null}
  let musicPlaylists=[];const musicPlaylistKey='pandora.music.playlists.v1';
  try{const data=JSON.parse(localStorage.getItem(musicPlaylistKey)||'[]');if(Array.isArray(data))musicPlaylists=data.filter(p=>p&&typeof p.name==='string'&&Array.isArray(p.paths)).slice(0,100)}catch(_){}
  let musicHistory={},musicHistoryRevision=0;
  function syncMusicHistory(){
    try{const data=asJson(android.musicHistory())||{};if(JSON.stringify(data)!==JSON.stringify(musicHistory)){musicHistory=data;musicHistoryRevision++}}catch(_){}
  }
  function listeningFor(row){return musicHistory[row.musicKey]||null}
  function musicHistorySort(rows,mode){
    if(mode==='Adicionadas')return rows.filter(r=>Number(r.added)>0).sort((a,b)=>Number(b.added)-Number(a.added));
    if(mode==='Modificadas')return rows.sort((a,b)=>Number(b.modified)-Number(a.modified));
    if(mode!=='Recentes'&&mode!=='Mais ouvidas')return rows;
    return rows.filter(r=>listeningFor(r)).sort((a,b)=>{
      const x=listeningFor(a),y=listeningFor(b);
      return (mode==='Mais ouvidas'?y.count-x.count:0)||y.time-x.time;
    });
  }
  function saveMusicPlaylists(next){
    try{localStorage.setItem(musicPlaylistKey,JSON.stringify(next));musicPlaylists=next;moduleDataRevision++;return true}
    catch(_){toast('Não foi possível salvar as playlists. Nenhuma alteração foi aplicada.');return false}
  }
  function musicPlaylist(t){return musicPlaylists.find(p=>p.name===t.moduleGroup)}
  function updateMusicPlaylist(t,paths){
    const p=musicPlaylist(t);if(!p)return false;
    if(paths.length>2000){toast('Limite de 2.000 faixas por playlist.');return false}
    return saveMusicPlaylists(musicPlaylists.map(x=>x===p?{name:p.name,paths:[...new Set(paths)]}:x));
  }
  function moveMusicPlaylistPath(paths,key,direction){
    const next=paths.slice(),i=next.indexOf(key),j=i+direction;
    if(i>=0&&j>=0&&j<next.length){next[i]=next[j];next[j]=key}
    return next;
  }
  function playlistsFor(t){return t.title==='Música'?musicPlaylists:videoPlaylists}
  function playlistSave(t){try{localStorage.setItem(t.title==='Música'?musicPlaylistKey:playlistKey,JSON.stringify(playlistsFor(t)))}catch(_){}moduleDataRevision++;}
  function isMediaModule(t){return ['Música','Vídeo'].includes(t.title)}
  function videoResolution(r){const w=Number(r.width)||0,h=Number(r.height)||0;if(w<=0||h<=0)return 'Desconhecida';const short=Math.min(w,h);return short>=2160?'4K ou superior':short>=1080?'1080p':short>=720?'720p':short>=480?'480p':'Abaixo de 480p'}
  let moduleScan=null;
  function publishModuleRows(rows){
    rows.forEach(row=>mergeLibraryReading(row,libraryReadingUpdates.get(row.readingKey)));
    moduleRows=rows;moduleDataRevision++;
  }
  function moduleRenderIfVisible(){const t=current();if(t&&t.kind==='module'&&!deferGestureRefresh(t))render()}
  function pollModuleIndex(scan){
    if(moduleScan!==scan)return;
    try{
      if(scan.result&&scan.result.ok!==true)throw Error(scan.result.message||'Indexação interrompida.');
      // Bound main-thread work per tick; stable IDs are offsets, not array sort order.
      for(let i=0;i<4;i++){
        const batch=asJson(android.moduleIndexPage(scan.id,scan.offset));
        const items=validateIndexPage(scan,batch);if(items===null)break;
        if(items.some(row=>!row||!Array.isArray(row.path)||row.path.length<2||!row.path.every(s=>typeof s==='string'&&s.length>0)||typeof row.kind!=='string'))throw Error('Registro do módulo inválido.');
        for(const row of items){
          const id=scan.rows.length;
          const item={...row,...(metadataCacheLocal.get(pathKey(row.path)+'|'+row.modified)||{}),id,name:row.name||row.path.slice(-1)[0],folder:row.path.slice(0,-1)};
          mergeLibraryReading(item,libraryReadingUpdates.get(item.readingKey));
          scan.rows.push(item);
        }
        scan.offset=Number(batch.next)||0;
        if(scan.offset>=Number(batch.available||0))break;
      }
    }catch(e){scan.result={ok:false,message:e.message||'Falha na leitura do índice.'}}
    const now=Date.now();
    if(!scan.keepOld&&scan.rows.length>scan.publishedCount&&(scan.publishedCount===0||now-scan.lastPublish>=1200)){scan.publishedCount=scan.rows.length;scan.lastPublish=now;publishModuleRows(scan.rows.slice());moduleRenderIfVisible()}
    if(scan.result&&(!scan.result.ok||scan.offset>=Number(scan.result.count||0))){
      clearInterval(scan.timer);moduleScan=null;
      if(scan.nativeDone)releaseIndexSnapshot(scan.id);
      if(scan.result.ok){publishModuleRows(scan.rows);moduleState='ready';moduleError=scan.result.truncated?'Índice limitado: algumas pastas ou arquivos podem não aparecer.':''}
      else{moduleState='failed';moduleError=scan.result.message||'Não foi possível indexar o armazenamento.';moduleDirty=true}
      moduleRenderIfVisible();
      if(scan.result.ok&&moduleDirty)requestModuleIndex(true);
    }
  }
  function requestModuleIndex(force=false){
    if(moduleState==='loading'){if(force)moduleDirty=true;return}
    if(!force&&!moduleDirty&&moduleState==='ready')return;
    moduleState='loading';moduleDirty=false;moduleError='';
    const id=sessionPrefix+'m'+(++counter),revision=++moduleRevision;
    const scan={id,offset:0,rows:[],result:null,timer:null,keepOld:moduleRows.length>0,publishedCount:0,lastPublish:0,nativeDone:false};
    moduleScan=scan;
    callbacks.set(id,r=>{
      scan.nativeDone=true;
      if(revision!==moduleRevision||moduleScan!==scan){releaseIndexSnapshot(id);return}
      scan.result=validateIndexResult(r,scan.offset);pollModuleIndex(scan);
    });
    try{
      android.submit(id,'moduleIndex',JSON.stringify({scanId:id}));
      scan.timer=setInterval(()=>pollModuleIndex(scan),300);
    }catch(e){
      callbacks.delete(id);clearInterval(scan.timer);moduleScan=null;moduleState='failed';moduleError='Falha na indexação.';moduleDirty=true;
    }
  }
  function requestModuleMetadata(t){
    if(metadataBusy||moduleState==='loading'){toast('Aguarde a indexação.');return}
    const kind=t.title==='Música'?'audio':t.title==='Vídeo'?'video':null;
    if(!kind)return;
    const rows=moduleRows.filter(r=>r.kind===kind&&(t.moduleHidden||!r.path.some(s=>s.startsWith('.')))&&
      (kind==='video'?(!r.duration||!r.width||!r.height):!r.duration||!r.artist||!r.album||!r.genre)&&!metadataAttempts.has(pathKey(r.path)+'|'+r.modified)).slice(0,60);
    if(!rows.length){toast('Nenhum metadado pendente nesta sessão.');return}
    metadataBusy=true;
    const id=sessionPrefix+'t'+(++counter);const expected=new Map(rows.map(r=>[pathKey(r.path),r.modified]));
    callbacks.set(id,r=>{
      metadataBusy=false;let done=0;
      if(r.ok)for(const entry of r.items||[]){
        const key=pathKey(entry.path),modified=expected.get(key);if(modified===undefined)continue;
        const cacheKey=key+'|'+modified;metadataAttempts.add(cacheKey);
        if(!entry.metadata)continue;
        const row=moduleRows.find(x=>pathKey(x.path)===key&&x.modified===modified);if(!row)continue;
        const fields={};const m=entry.metadata;
        if(m.duration){fields.duration=m.duration;fields.videoClass=m.videoClass}
        if(m.width>0&&m.height>0){fields.width=m.width;fields.height=m.height}
        for(const field of ['title','artist','album','genre','year'])if(m[field])fields[field]=m[field];
        Object.assign(row,fields);metadataCacheLocal.set(cacheKey,fields);done++;
      }
      if(done){moduleDataRevision++;while(metadataCacheLocal.size>3000)metadataCacheLocal.delete(metadataCacheLocal.keys().next().value);while(metadataAttempts.size>6000)metadataAttempts.delete(metadataAttempts.values().next().value)}
      toast(r.ok?done+' arquivo(s) com metadados analisados.':r.message||'Falha na análise.');
      if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='module')render();
    });
    try{android.submit(id,'moduleMetadata',JSON.stringify({paths:rows.map(r=>r.path)}));render()}
    catch(e){callbacks.delete(id);metadataBusy=false;toast('Falha ao iniciar análise.')}
  }
  function requestApps(force=false){
    if(appState==='loading'||(!force&&appState==='ready'))return;
    appState='loading';appError='';const id=sessionPrefix+'a'+(++counter);
    callbacks.set(id,r=>{appState=r.ok?'ready':'failed';appRows=r.apps||[];appError=r.ok?'':r.message||'Aplicativos indisponíveis.';if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='module')render()});
    try{android.submit(id,'moduleApps','{}')}catch(e){callbacks.delete(id);appState='failed';appError='Falha ao consultar aplicativos.'}
  }
  const modulePrefKey='pandora.modules.v1';
  let modulePrefs={};try{modulePrefs=JSON.parse(localStorage.getItem(modulePrefKey)||'{}')||{}}catch(_){}
  function loadModulePrefs(t){
    if(t._modulePrefsLoaded)return;
    const p=modulePrefs[t.title]||{};
    t.moduleMode=((()=>{var _moduleOptions$t$titl; return (_moduleOptions$t$titl = moduleOptions[t.title]) == null ? void 0 : _moduleOptions$t$titl.includes(p.mode)})())?p.mode:undefined;
    t.moduleHidden=p.hidden===undefined?Boolean(globalPrefs.hidden):Boolean(p.hidden);
    t.moduleSort=['name','type','size','date','duration'].includes(p.sort)?p.sort:'name';t.moduleAscending=p.ascending===undefined?t.moduleSort==='name':Boolean(p.ascending);
    t.moduleView=['grid','compact','list'].includes(p.view)?p.view:['Biblioteca','Conversor'].includes(t.title)?'grid':'list';
    t.moduleSize=['small','medium','large'].includes(p.size)?p.size:'medium';t.moduleNames=p.names!==false;t.moduleRatio=p.ratio==='square'?'square':'original';
    t._modulePrefsLoaded=true;
  }
  function saveModulePrefs(t){
    modulePrefs[t.title]={mode:moduleMode(t),hidden:!!t.moduleHidden,sort:t.moduleSort,ascending:t.moduleAscending,view:t.moduleView,size:t.moduleSize,names:t.moduleNames,ratio:t.moduleRatio};
    try{localStorage.setItem(modulePrefKey,JSON.stringify(modulePrefs))}catch(_){}
  }
  function moduleMode(t){return t.moduleMode||((()=>{var _moduleOptions$t$titl; return (_moduleOptions$t$titl = moduleOptions[t.title]) == null ? void 0 : _moduleOptions$t$titl[0]})())||''}
  const moduleCategoryIcons={'ZIP':'archive','RAR':'archive','7Z':'archive','TAR':'archive','Discos / PSP':'disc','Ren’Py':'archive','Recentes':'date','Mais ouvidas':'music','Adicionadas':'date','Modificadas':'date','Histórico':'date','Favoritos':'star','Playlists':'playlist','Documentos':'text','Coleções':'books','Não lidos':'books','Concluídos':'check','Continuar':'play','Todos':'list','Músicas':'music','Álbum':'album','Artista':'artist','Gênero':'genre','Outros':'file','Pastas':'folder','Filmes':'video','Episódios':'playlist','Curtos':'play','Sem duração':'info','PDF':'text','DOCX':'text','E-books':'books','Quadrinhos':'books','TXT':'text','Arquivos':'file','Instalados':'app','ZIP':'archive'};
  const moduleSortChoices=[['name','Nome','name'],['type','Tipo','type'],['size','Tamanho','size'],['date','Modificação','date'],['duration','Duração','info']];
  function moduleVisualMenu(t){
    if(current()!==t)return;
    const section=(title,ico,choices,field)=>menuChoiceGroup(title,ico,field,choices,t[{sort:'moduleSort',ascending:'moduleAscending',view:'moduleView',size:'moduleSize',ratio:'moduleRatio'}[field]],value=>'data-menu="module:pref:'+field+':'+esc(value)+'"');
    const body=menuHeading('Visualização','eye',true)+
      section('Visualizar','eye',[['grid','Grade','grid'],['compact','Compacto','compact'],['list','Lista','list']],'view')+
      section('Tamanho','size',[['large','Grande','large'],['medium','Médio','medium'],['small','Pequeno','small']],'size')+
      section('Ordenar','sort',moduleSortChoices.filter(([v])=>t.title==='Aplicativos'&&moduleMode(t)==='Instalados'?v==='name':v!=='duration'||['Música','Vídeo'].includes(t.title)),'sort')+
      section('Direção','sort',[['true','Crescente','asc'],['false','Decrescente','desc']],'ascending')+
      (t.title==='Biblioteca'?section('Capas','image',[['original','Original','originalratio'],['square','Quadrado','squarecrop']],'ratio')+
        '<button class="submenu-row" data-menu="module:pref:names:toggle">'+iconLabel(t.moduleNames?'check':'unchecked','Exibir nomes')+'</button>':'')+
      '<button class="submenu-row" data-menu="module:pref:hidden:toggle">'+iconLabel(t.moduleHidden?'check':'unchecked','Mostrar arquivos ocultos')+'</button>';
    openMenu(body,'visual-menu',true);
  }
  function moduleToggleView(t){moduleVisualMenu(t)}
  function moduleSortDialog(t){moduleVisualMenu(t)}
  function moduleLoadButton(){return progressiveMarker('data-module-load')}
  function appIconHTML(url,name=''){return '<span class="module-thumb module-app-icon'+(url?' explorer-deferred-thumb':'')+'">'+icon('app')+(url?'<img class="explorer-pending-thumb" data-explorer-thumb="[]" data-explorer-thumb-url="'+esc(url)+'" decoding="async" alt="">':'')+(name?(url?thumbnailTypeBadge('app',name):'')+thumbnailFormatBadge('app',name):'')+'</span>'}
  function cleanTag(value,label){const s=String(value||'').trim();return !s||s==='<unknown>'||s==='Unknown'?label:s}
  const fmtDuration=ms=>{const n=Math.floor(Number(ms||0)/1000);return !n?'':(n>=3600?Math.floor(n/3600)+':':'')+String(Math.floor(n/60)%60).padStart(2,'0')+':'+String(n%60).padStart(2,'0')};
  // The library tracks paths, never copies the book when grouping it.
  const collectionKey='pandora.books.collections.v1';
  let collections=[];
  try{
    const saved=JSON.parse(localStorage.getItem(collectionKey)||'[]');
    if(Array.isArray(saved))collections=saved.filter(c=>typeof (c == null ? void 0 : c.name)==='string'&&Array.isArray(c.paths)).slice(0,100);
  }catch(_){}
  function remapLists(remap){
    const update=list=>list.map(c=>({...c,paths:c.paths.map(key=>{
      try{return pathKey(remap(JSON.parse(key)))}catch(_){return key}
    })}));
    musicPlaylists=update(musicPlaylists);playlistSave({title:'Música'});
    videoPlaylists=update(videoPlaylists);playlistSave({title:'Vídeo'});
    saveCollections(update(collections));
  }
  function saveCollections(next){
    try{localStorage.setItem(collectionKey,JSON.stringify(next))}
    catch(_){toast('Não foi possível salvar as coleções.');return false}
    collections=next;moduleDataRevision++;return true;
  }
  const libraryReadingUpdates=new Map();
  let libraryReadingSince=Date.now();
  function libraryCompleted(row){
    return row.completed===true||Number(row.pages)>0&&Math.max(Number(row.page)||0,Number(row.through)||0)>=Number(row.pages);
  }
  function libraryReadingFilter(row,mode){
    if(mode==='Continuar')return Number(row.page)>0&&!libraryCompleted(row);
    if(mode==='Histórico')return Number(row.page)>0||Number(row.readAt)>0;
    if(mode==='Concluídos')return libraryCompleted(row);
    if(mode==='Não lidos')return !Number(row.page)&&!Number(row.through);
    return true;
  }
  function mergeLibraryReading(row,update){
    if(!row||row.kind!=='book'||!update||row.readingKey!==update.readingKey||
        Number(update.readAt)<(Number(row.readAt)||0))return false;
    for(const key of ['page','pages','through','completed','readAt'])if(update[key]!==undefined)row[key]=update[key];
    return true;
  }
  function progressCaption(r){
    if(!r.page)return '';
    if(libraryCompleted(r))return 'Concluído · Pág. '+r.page+' / '+r.pages;
    return r.pages?'Pág. '+r.page+' / '+r.pages:'Pág. '+r.page;
  }
  function progressBar(r){
    if(!r.page)return '';
    const reached=Math.min(Number(r.pages)||0,Math.max(Number(r.page)||0,Number(r.through)||0));
    return '<span class="reading-caption">'+progressCaption(r)+'</span>'+
      (r.pages?'<progress class="reading-bar" aria-label="Progresso de leitura" value="'+reached+'" max="'+Number(r.pages)+'"></progress>':'');
  }
  window.PandoraResumeReading=()=>{
    let updates=[];
    try{
      if(typeof android.readingUpdates==='function'){
        let since=Math.min(libraryReadingSince,Date.now()-1000);
        const value=asJson(android.readingUpdates(since));
        if(Array.isArray(value.items))updates=value.items;
      }else{
        const last=asJson(android.readingStatus());if(last.readingKey)updates=[last];
      }
    }catch(_){return}
    let changed=false;
    for(const update of updates){
      if(!update||typeof update.readingKey!=='string'||!Number.isFinite(Number(update.readAt)))continue;
      const previous=libraryReadingUpdates.get(update.readingKey);
      if(previous&&Number(previous.readAt)>Number(update.readAt))continue;
      libraryReadingUpdates.set(update.readingKey,update);
      libraryReadingSince=Math.max(libraryReadingSince,Number(update.readAt));
      changed=true;
    }
    if(!changed)return;
    for(const rows of new Set([moduleRows,(moduleScan&&moduleScan.rows)]))if(rows)for(const row of rows)mergeLibraryReading(row,libraryReadingUpdates.get(row.readingKey));
    moduleDataRevision++;
    if(current()&&current().title==='Biblioteca')render();
  };
  function collectionList(rows){
    const byPath=new Map(rows.map(r=>[pathKey(r.path),r]));
    return '<button class="module-primary" data-collection-new>'+iconLabel('plus','Nova coleção')+'</button>'+
      collections.map(c=>{
        const books=c.paths.map(p=>byPath.get(p)).filter(Boolean);
        const finished=books.filter(libraryCompleted).length;
        const cover=books.find(b=>b.thumb);
        return '<button class="module-group" data-module-group="'+esc(c.name)+'">'+
          (cover?moduleIcon(cover):icon('books'))+'<span><strong>'+esc(c.name)+'</strong><small>'+
          books.length+' disponível(is) · '+finished+' concluído(s)'+(c.paths.length>books.length?' · '+(c.paths.length-books.length)+' fora da lista':'')+'</small></span>'+icon('chevron')+'</button>';
      }).join('');
  }
  function addToCollection(row){
    const key=pathKey(row.path);
    modal('Coleções','<div class="collection-editor">'+collections.map((c,i)=>
      '<label class="delete-check"><input type="checkbox" data-collection-index="'+i+'" '+(c.paths.includes(key)?'checked':'')+'>'+esc(c.name)+'</label>').join('')+
      '<input maxlength="70" id="newCollection" placeholder="Nova coleção" aria-label="Nova coleção">'+
      '<button class="action" data-collection-save>Salvar</button></div>');
    $('modalBody').querySelector('[data-collection-save]').onclick=()=>{
      const name=$('newCollection').value.trim();
      if(name&&(collections.length>=100||collections.some(c=>c.name===name))){toast('Nome repetido ou limite de coleções atingido.');return}
      const next=collections.map((c,i)=>{
        const checked=$('modalBody').querySelector('[data-collection-index="'+i+'"]').checked;
        return {name:c.name,paths:checked?[...new Set(c.paths.concat(key))]:c.paths.filter(p=>p!==key)};
      });
      if(name)next.push({name,paths:[key]});
      if(saveCollections(next)){closeModal();render()}
    };
  }
  function collectionUpdatePaths(existing,visible,checked){
    const visibleSet=new Set(visible),selected=new Set(checked);
    return [...new Set(existing.filter(key=>!visibleSet.has(key)||selected.has(key)).concat(visible.filter(key=>selected.has(key))))];
  }
  function collectionBatch(rows,query,page,size=100){
    const q=searchKey(query),filtered=q?rows.filter(r=>[r.name,...r.path].some(v=>searchKey(v).includes(q))):rows;
    const pages=Math.max(1,Math.ceil(filtered.length/size)),at=Math.max(0,Math.min(page,pages-1));
    return {rows:filtered.slice(at*size,(at+1)*size),page:at,pages,total:filtered.length};
  }
  function manageCollectionBooks(t){
    const name=t.moduleGroup,collection=collections.find(c=>c.name===name);
    if(!collection)return;
    const available=moduleVisible({...t,moduleGroup:null},false,'');
    const draft=new Set(collection.paths);
    modal('Organizar coleção','<input id="collectionSearch" placeholder="Buscar livro ou pasta" aria-label="Buscar livro ou pasta">'+
      '<label class="delete-check"><input type="checkbox" data-collection-all>Marcar todos desta página</label>'+
      '<div class="archive-conflict-list" data-collection-results></div>'+
      '<div class="collection-nav"><button class="module-back" data-collection-prev>Anterior</button><span data-collection-page></span><button class="module-back" data-collection-next>Próxima</button></div>'+
      '<small data-collection-count></small><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-collection-apply>Salvar</button></div>');
    const body=$('modalBody'),all=body.querySelector('[data-collection-all]'),input=$('collectionSearch'),results=body.querySelector('[data-collection-results]');
    const prev=body.querySelector('[data-collection-prev]'),next=body.querySelector('[data-collection-next]');
    let page=0,batch=null;
    function sync(){
      const keys=batch.rows.map(r=>pathKey(r.path)),n=keys.filter(key=>draft.has(key)).length;
      all.checked=keys.length>0&&n===keys.length;all.indeterminate=n>0&&n<keys.length;all.disabled=!keys.length;
      body.querySelector('[data-collection-count]').textContent=draft.size+' livro(s) na coleção';
    }
    function draw(){
      batch=collectionBatch(available,input.value,page);page=batch.page;
      results.innerHTML=batch.rows.length?batch.rows.map((r,i)=>'<label class="extension-choice"><input type="checkbox" data-collection-book="'+i+'" '+(draft.has(pathKey(r.path))?'checked':'')+'><span>'+esc(r.name)+'<small> · '+esc(displayPath(r.folder))+'</small></span></label>').join(''):'<p class="empty-message">Nenhum livro encontrado.</p>';
      results.scrollTop=0;body.querySelector('[data-collection-page]').textContent=(page+1)+' / '+batch.pages+' · '+batch.total;
      prev.disabled=page===0;next.disabled=page+1>=batch.pages;
      [...results.querySelectorAll('[data-collection-book]')].forEach(box=>box.onchange=()=>{
        const key=pathKey(batch.rows[Number(box.dataset.collectionBook)].path);
        if(box.checked)draft.add(key);else draft.delete(key);sync();
      });sync();
    }
    all.onchange=()=>{for(const row of batch.rows){const key=pathKey(row.path);if(all.checked)draft.add(key);else draft.delete(key)}draw()};
    input.oninput=()=>{page=0;draw()};prev.onclick=()=>{page--;draw()};next.onclick=()=>{page++;draw()};draw();
    body.querySelector('[data-collection-apply]').onclick=()=>{
      const currentCollection=collections.find(c=>c.name===name);
      if(!currentCollection){closeModal();toast('Coleção indisponível.');return}
      // Membership of unavailable books is preserved; only shown choices change.
      const paths=collectionUpdatePaths(currentCollection.paths,available.map(r=>pathKey(r.path)),[...draft]);
      if(saveCollections(collections.map(c=>c===currentCollection?{...c,paths}:c))){closeModal();render()}
    };
  }
  function renameCollection(t){
    const old=t.moduleGroup,collection=collections.find(c=>c.name===old);
    if(!collection)return;
    modal('Renomear coleção','<input maxlength="70" id="collectionRename" value="'+esc(old)+'" aria-label="Nome da coleção"><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-collection-rename-save>Salvar</button></div>');
    $('modalBody').querySelector('[data-collection-rename-save]').onclick=()=>{
      const name=$('collectionRename').value.trim();
      if(!name||collections.some(c=>c.name===name&&c.name!==old)){toast('Informe um nome único.');return}
      if(!collections.some(c=>c.name===old)){closeModal();toast('Coleção indisponível.');return}
      if(saveCollections(collections.map(c=>c.name===old?{...c,name}:c))){t.moduleGroup=name;closeModal();render()}
    };
  }
  function editCollection(t,remove){
    const selected=t.moduleGroup;
    modal(remove?'Excluir coleção':'Nova coleção', (remove?'<p>Excluir apenas a coleção? Os arquivos e o progresso serão mantidos.</p>':
      '<input id="newCollection" maxlength="70" placeholder="Nome da coleção">')+
      '<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-collection-submit>'+(remove?'Excluir':'Criar')+'</button></div>');
    $('modalBody').querySelector('[data-collection-submit]').onclick=()=>{
      const name=((()=>{var _$; return (_$ = $('newCollection')) == null ? void 0 : _$.value.trim()})());
      if(!remove&&(!name||collections.some(c=>c.name===name)||collections.length>=100)){toast('Informe um nome único. Limite de 100 coleções.');return}
      const next=remove?collections.filter(c=>c.name!==selected):collections.concat({name,paths:[]});
      if(saveCollections(next)){t.moduleGroup=null;closeModal();render()}
    };
  }

  const tagFields={title:'Título',artist:'Artista',album:'Álbum',albumArtist:'Artista do álbum',track:'Faixa',disc:'Disco',year:'Ano',genre:'Gênero',composer:'Compositor',copyright:'Direitos autorais',comment:'Comentário',lyrics:'Letra incorporada'};
  function musicNameTags(name,pattern){
    const base=String(name).replace(/\.[^.]+$/,'').trim();
    if(!base)return null;
    if(pattern==='title')return {title:base};
    const split=base.indexOf(' - ');
    if(split<1)return null;
    const left=base.slice(0,split).trim(),title=base.slice(split+3).trim();
    if(!left||!title)return null;
    if(pattern==='artist')return {artist:left,title};
    if(pattern==='track'&&/^\d{1,5}$/.test(left))return {track:left,title};
    return null;
  }
  function musicTagFilename(metadata,name,pattern){
    const title=String(metadata.title||'').trim(),artist=String(metadata.artist||'').trim();
    const track=String(metadata.track||'').trim().match(/^(\d{1,5})(?:\/\d{1,5})?$/);
    if(!title)return '';
    let base=title;
    if(pattern==='artist'){if(!artist)return '';base=artist+' - '+title}
    else if(pattern==='track'){if(!track)return '';base=track[1].padStart(2,'0')+' - '+title}
    else if(pattern!=='title')return '';
    base=base.replace(/[\\/:*?"<>|\u0000-\u001f\u007f]/g,'_').replace(/^[. ]+|[. ]+$/g,'');
    if(!base)return '';
    const extension=String(name).match(/\.[a-zA-Z0-9]{1,12}$/);
    if(!extension)return '';
    let limited='',bytes=0;
    for(const ch of base){
      const cp=ch.codePointAt(0),n=cp<=127?1:cp<=2047?2:cp<=65535?3:4;
      if(bytes+n+extension[0].length>255)break;
      limited+=ch;bytes+=n;
    }
    return limited.replace(/[. ]+$/g,'')+extension[0];
  }
  function editTags(row){
    const path=row.path;
    modal('Editar MP3','<div class="music-tag-form"><p role="status">Lendo metadados…</p></div>');
    const form=$('modalBody').querySelector('.music-tag-form');
    if(!perform('moduleMetadata',{paths:[path],editableTags:true},response=>{
      if(!form.isConnected||$('modal').classList.contains('hidden'))return;
      const metadata=((()=>{var _response$items; return (_response$items = response.items) == null || (_response$items = _response$items[0]) == null ? void 0 : _response$items.metadata})());
      if(!metadata){form.textContent='Não foi possível ler os metadados desta faixa.';return}
      form.innerHTML='<div class="tag-cover"><img alt="Capa" '+(row.thumb?'src="'+esc(row.thumb)+'"':'hidden')+'><span data-cover-placeholder '+(row.thumb?'hidden':'')+'>'+icon('music')+'</span>'+
        '<div><label class="tag-pick">Escolher capa<input type="file" accept="image/png,image/jpeg"></label>'+
        '<label class="delete-check"><input type="checkbox" data-remove-cover>Retirar capas</label></div></div>'+
        '<div class="dialog-actions"><select data-name-tag-pattern aria-label="Formato do nome"><option value="title">Título</option><option value="artist">Artista - Título</option><option value="track">Faixa - Título</option></select><button class="action secondary" data-name-to-tags>Tags do nome</button></div>'+
        Object.entries(tagFields).map(([key,label])=>'<label>'+label+(['comment','lyrics'].includes(key)?
          '<textarea rows="'+(key==='lyrics'?6:3)+'" maxlength="'+(key==='lyrics'?32768:2048)+'" data-tag="'+key+'" style="width:100%;resize:vertical;box-sizing:border-box">'+esc(metadata[key]||'')+'</textarea>':
          '<input maxlength="512" data-tag="'+key+'" value="'+esc(metadata[key]||'')+'">')+'</label>').join('')+
        '<p class="note">Salva em Documents/Pandora/Músicas Editadas sem alterar o original. Uma nova imagem substitui todas as capas. Alterar comentário ou letra substitui os respectivos quadros ID3; não altera o áudio.</p>'+
        '<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-save-mp3>Salvar cópia</button></div>';
      form.querySelector('[data-name-to-tags]').onclick=()=>{
        const fields=musicNameTags(row.name,form.querySelector('[data-name-tag-pattern]').value);
        if(!fields){toast('O nome não corresponde ao formato escolhido.');return}
        for(const [key,value] of Object.entries(fields))form.querySelector('[data-tag="'+key+'"]').value=value.slice(0,512);
        toast('Confira os campos antes de salvar.');
      };
      const picker=form.querySelector('[type=file]'),remove=form.querySelector('[data-remove-cover]'),save=form.querySelector('[data-save-mp3]');
      let cover;
      const preview=form.querySelector('img'),placeholder=form.querySelector('[data-cover-placeholder]');
      const showCover=visible=>{preview.hidden=!visible;placeholder.hidden=visible};
      preview.onerror=()=>showCover(false);
      remove.onchange=()=>{picker.disabled=remove.checked;showCover(!remove.checked&&!!preview.getAttribute('src'))};
      picker.onchange=()=>{
        const file=picker.files[0];if(!file)return;
        if(file.size>2097152||!['image/jpeg','image/png'].includes(file.type)){toast('Use JPEG ou PNG de até 2 MB.');picker.value='';return}
        const reader=new FileReader();save.disabled=true;
        reader.onload=()=>{
          cover=reader.result.split(',')[1];save.disabled=false;
          preview.src=reader.result;showCover(!remove.checked);
        };
        reader.onerror=()=>{save.disabled=false;toast('Erro ao ler capa.')};
        reader.readAsDataURL(file);
      };
      save.onclick=()=>{
        const fields={};
        for(const input of form.querySelectorAll('[data-tag]')){
          if(input.value!==input.defaultValue)fields[input.dataset.tag]=input.value;
        }
        if(!Object.keys(fields).length&&!remove.checked&&cover===undefined){toast('Nenhuma alteração.');return}
        const payload={path,modified:row.modified,size:row.size,fields,cover:remove.checked?'':cover};
        if(perform('musicTags',payload,result=>{toast(result.message);render()}))closeModal();
      };
    }))closeModal();
  }

  function renameMusicFromTags(row){
    modal('Renomear por tags','<div data-music-rename-form><p role="status">Lendo metadados…</p></div>');
    const form=$('modalBody').querySelector('[data-music-rename-form]');
    if(!perform('moduleMetadata',{paths:[row.path]},response=>{
      if(!form.isConnected||$('modal').classList.contains('hidden'))return;
      const metadata=response.items&&response.items[0]&&response.items[0].metadata;
      if(!metadata){form.textContent='Metadados indisponíveis.';return}
      form.innerHTML='<label>Formato<select data-music-name-pattern><option value="artist">Artista - Título</option><option value="title">Título</option><option value="track">Faixa - Título</option></select></label>'+
        '<label>Novo nome<input data-music-new-name maxlength="255"></label><p class="note">Apenas o nome será alterado. O áudio será mantido. Arquivos LRC externos não são renomeados automaticamente; confira a letra depois. Feche a reprodução antes de renomear.</p>'+
        '<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-music-rename-save>Renomear</button></div>';
      const pattern=form.querySelector('[data-music-name-pattern]'),input=form.querySelector('[data-music-new-name]'),save=form.querySelector('[data-music-rename-save]');
      const refresh=()=>{input.value=musicTagFilename(metadata,row.name,pattern.value);if(!input.value)input.placeholder='Tags insuficientes'};
      pattern.onchange=refresh;refresh();
      save.onclick=()=>{
        const name=input.value.trim(),extension=row.name.slice(row.name.lastIndexOf('.'));
        if(!name||!validItemName(name)||!name.endsWith(extension)){toast('Informe um nome válido mantendo a extensão.');return}
        if(name===row.name){closeModal();toast('Nenhuma alteração.');return}
        if(perform('rename',{folder:row.folder,changes:[{old:row.name,name,modified:row.modified,size:row.size}]},r=>{
          if(!r.ok){save.disabled=false;toast(r.message);return}
          const remap=path=>pathKey(path)===pathKey(row.path)?[...row.folder,name]:path;
          favorites=favorites.map(remap);saveFavorites();remapLists(remap);remapFileTags(remap);
          for(const kind of Object.keys(moduleLabels))moduleRules[kind]=hiddenRulePaths(kind).map(remap);
          persistModuleRules();closeModal();toast(r.message);render();
        }))save.disabled=true;
        // A failed rename must not leave the dialog permanently disabled.
        if(!form.isConnected)return;
      };
    }))closeModal();
  }

  function archiveFamily(name){
    if(/\.zip$/i.test(name))return 'ZIP';
    if(/\.rar$/i.test(name))return 'RAR';
    if(/\.7z$/i.test(name))return '7Z';
    if(/\.(?:tar|tgz|tbz2|txz|tlz|tar\.(?:gz|bz2|xz|lzma))$/i.test(name))return 'TAR';
    if(/\.(iso|cso|pbp)$/i.test(name))return 'Discos / PSP';
    if(/\.rpa$/i.test(name))return 'Ren’Py';
    return 'Outros';
  }
  function moduleVisible(t,group=true,query=searchQuery(t)){
    const mode=moduleMode(t),kind=({'Música':'audio','Vídeo':'video','Biblioteca':'book','Aplicativos':'app','Compactados':'archive','Conversor':'convert'})[t.title];
    const cacheKey=JSON.stringify([mode==='Favoritos'?favorites:null,moduleDataRevision,rulesRevision,videoHistoryRevision,musicHistoryRevision,kind,mode,t.moduleHidden,t.showModuleExcluded,t.moduleSort,t.moduleAscending,query,t.conversion,t.convertCategory,group?t.moduleGroup:null]);
    if((moduleVisibleMemo == null ? void 0 : moduleVisibleMemo.key)===cacheKey)return moduleVisibleMemo.rows;
    let rows=moduleRows.filter(r=>r.kind===kind&&(t.showModuleExcluded||!hiddenInModule(kind,r.path)));
    if(!t.moduleHidden)rows=rows.filter(r=>!r.path.some(s=>s.startsWith('.')));
    if(t.title==='Música'){
      if(mode==='Favoritos'){const saved=new Set(favorites.map(pathKey));rows=rows.filter(r=>saved.has(pathKey(r.path)))}
      if(mode==='Músicas')rows=rows.filter(r=>r.music);
      if(mode==='Outros')rows=rows.filter(r=>!r.music);
    }
    if(t.title==='Música'&&mode==='Playlists'&&t.moduleGroup!=null){const keys=new Set(((()=>{var _playlistsFor$find; return (_playlistsFor$find = playlistsFor(t).find(p => p.name === t.moduleGroup)) == null ? void 0 : _playlistsFor$find.paths})())||[]);rows=rows.filter(r=>keys.has(JSON.stringify(r.path)))}
    if(t.title==='Vídeo'){
      const k=({'Filmes':'film','Episódios':'episode','Curtos':'short','Sem duração':'unknown'})[mode];
      if(k)rows=rows.filter(r=>r.videoClass===k);
      if(mode==='Histórico')rows=rows.filter(r=>historyFor(r));
      if(mode==='Continuar')rows=rows.filter(r=>{const h=historyFor(r);return h&&!h.completed&&h.position>=3000&&h.duration-h.position>=2000});
      if(mode==='Playlists'&&t.moduleGroup!=null){const p=playlistsFor(t).find(p=>p.name===t.moduleGroup);const keys=new Set((p == null ? void 0 : p.paths)||[]);rows=rows.filter(r=>keys.has(JSON.stringify(r.path)))}
    }
    if(t.title==='Biblioteca'){
      rows=rows.filter(r=>libraryReadingFilter(r,mode));
      if(mode==='Coleções'&&t.moduleGroup!=null){
        const paths=new Set(((()=>{var _collections$find; return (_collections$find = collections.find(c => c.name === t.moduleGroup)) == null ? void 0 : _collections$find.paths})())||[]);
        rows=rows.filter(r=>paths.has(pathKey(r.path)));
      }
      if(mode==='Documentos')rows=rows.filter(r=>['pdf','docx','text'].includes(r.bookClass));
      const k=({'PDF':'pdf','DOCX':'docx','E-books':'ebook','Quadrinhos':'comic','TXT':'text'})[mode];if(k)rows=rows.filter(r=>r.bookClass===k);
    }
    if(t.title==='Aplicativos'&&['APK','XAPK','APKS'].includes(mode))rows=rows.filter(r=>r.ext===mode.toLowerCase());
    if(t.title==='Compactados'&&mode!=='Todos')rows=rows.filter(r=>archiveFamily(r.name)===mode);
    if(t.title==='Conversor'){
      const c=conversions.find(c=>c.id===t.conversion);
      if(c)rows=rows.filter(r=>c.ext.includes(r.ext));
      const type=t.convertCategory||'all';
      if(type!=='all')rows=rows.filter(r=>r.type===type);
    }
    const q=searchKey(query);
    if(q)rows=rows.filter(r=>[r.name,r.title,r.artist,r.album,r.genre,...r.path].some(v=>searchKey(v||'').includes(q)));
    if(group&&t.moduleGroup!=null&&mode!=='Playlists'&&mode!=='Coleções')rows=rows.filter(r=>mode==='Pastas'&&isMediaModule(t)?r.folder.join('/')===t.moduleGroup||r.folder.join('/').startsWith(t.moduleGroup+'/'):moduleGroupKey(t,r)===t.moduleGroup);
    const collator=new Intl.Collator('pt-BR',{numeric:true,sensitivity:'base'});
    rows.sort((a,b)=>{
      const byName=collator.compare(a.title||a.name,b.title||b.name);
      const cmp=t.moduleSort==='size'?a.size-b.size:t.moduleSort==='date'?a.modified-b.modified:t.moduleSort==='duration'?(a.duration||0)-(b.duration||0):t.moduleSort==='type'?collator.compare(a.ext,b.ext):byName;
      return (t.moduleAscending?1:-1)*(cmp||byName);
    });
    if(t.title==='Música')rows=musicHistorySort(rows,mode);
    if(t.title==='Biblioteca'&&['Continuar','Histórico'].includes(mode))rows.sort((a,b)=>(Number(b.readAt)||0)-(Number(a.readAt)||0));
    if(t.title==='Vídeo'&&['Histórico','Continuar'].includes(mode))rows.sort((a,b)=>(((()=>{var _historyFor; return (_historyFor = historyFor(b)) == null ? void 0 : _historyFor.time})())||0)-(((()=>{var _historyFor; return (_historyFor = historyFor(a)) == null ? void 0 : _historyFor.time})())||0));
    if(isMediaModule(t)&&mode==='Playlists'&&t.moduleGroup!=null){const order=new Map((((()=>{var _playlistsFor$find; return (_playlistsFor$find = playlistsFor(t).find(p => p.name === t.moduleGroup)) == null ? void 0 : _playlistsFor$find.paths})())||[]).map((key,i)=>[key,i]));rows.sort((a,b)=>order.get(JSON.stringify(a.path))-order.get(JSON.stringify(b.path)))}
    moduleVisibleMemo={key:cacheKey,rows};return rows;
  }
  function moduleGroupKey(t,r){
    const mode=moduleMode(t);
    if(mode==='Álbum')return cleanTag(r.album,'Sem álbum')+' · '+cleanTag(r.albumArtist||r.artist,'Sem artista');
    if(mode==='Artista')return cleanTag(r.artist,'Sem artista');
    if(mode==='Gênero')return cleanTag(r.genre,'Sem gênero');
    if(mode==='Pastas')return r.folder.join('/');
    if(mode==='Formato')return String(r.ext||'Sem extensão').toUpperCase();
    if(mode==='Resolução')return videoResolution(r);
    return '';
  }
  function moduleToolbar(t){
    const options=moduleOptions[t.title]||[];
    return options.length?'<nav class="module-filters" aria-label="Categorias">'+options.map(o=>'<button data-module-mode="'+esc(o)+'" aria-pressed="'+(moduleMode(t)===o)+'">'+iconLabel(moduleCategoryIcons[o]||'list',esc(o))+'</button>').join('')+'</nav>':'';
  }
  function moduleIcon(r){
    if(r.kind==='app')return appIconHTML(r.thumb,r.name);
    const type=r.kind==='convert'?r.type:classifiedType(r.name,{video:'video',audio:'audio',book:'doc',archive:'archive'}[r.kind]||'file');
    const glyph=r.kind==='book'?'books':type==='video'?'film':mediaGlyph(type);
    const src=['video','book','audio','convert'].includes(r.kind)?r.thumb:'';
    return '<span class="module-thumb'+(src?' file-media-thumb explorer-deferred-thumb':'')+'">'+icon(glyph)+(src?'<img class="explorer-pending-thumb" data-explorer-thumb="'+esc(pathKey(r.path))+'" data-explorer-thumb-url="'+esc(src)+'" decoding="async" alt="">'+thumbnailTypeBadge(type,r.name):'')+thumbnailFormatBadge(type,r.name)+'</span>';
  }
  function moduleRow(r,t){
    const title=r.kind==='audio'?cleanTag(r.title,r.name):r.name;
    const extra=r.kind==='audio'?[cleanTag(r.artist,'Artista desconhecido'),cleanTag(r.album,'Sem álbum')].join(' · '):displayPath(r.folder);
    const list=t.moduleView==='list';
    const history=r.kind==='video'?historyFor(r):null;
    const secondary=[r.kind==='app'?compactBytes(Number(r.size)||0):'',showFormatBadge?'':String(r.ext||'').toUpperCase(),r.kind==='book'&&!libraryReaderKind(r.name)?'Leitor externo':'',r.kind==='archive'&&!supportedArchive(r.name)?'Leitor externo':'',fmtDuration(r.duration),r.kind==='audio'?String(r.year||''):'',r.kind==='audio'&&moduleMode(t)==='Mais ouvidas'&&listeningFor(r)?listeningFor(r).count+' reprodução(ões)':'',r.kind==='video'&&r.width>0&&r.height>0?r.width+' × '+r.height:'',history&&!history.completed&&history.position>=3000?'Visto '+Math.round(history.position/history.duration*100)+'%':''].filter(Boolean).join(' · ');
    const details=r.kind==='book'&&r.page?progressBar(r):list&&r.kind!=='audio'?listDetailHTML({type:classifiedType(r.name,r.type),size:r.size,modified:r.modified},t,{view:'lista',size:t.moduleSize}):'';
    return '<article class="module-row '+(hiddenInModule(r.kind,r.path)?'module-hidden-mark':'')+'"><button class="module-open" data-module-open="'+r.id+'" data-module-key="'+esc(pathKey(r.path))+'">'+moduleIcon(r)+'<span class="module-row-label"><strong>'+esc(title)+'</strong>'+fileTagBadge(r.path)+(t.moduleView==='compact'?'':'<small>'+esc(extra)+'</small>'+(secondary?'<small>'+esc(secondary)+'</small>':'')+'')+'</span>'+details+'</button><button class="module-more" data-module-more="'+r.id+'" aria-label="Opções de '+esc(r.name)+'">'+icon('more')+'</button></article>';
  }
  function moduleBooks(rows,t){
    return '<div class="module-books">'+rows.map(r=>'<article class="module-book '+(hiddenInModule(r.kind,r.path)?'module-hidden-mark':'')+'"><button data-module-open="'+r.id+'" data-module-key="'+esc(pathKey(r.path))+'"><span class="book-cover'+(r.thumb?' explorer-deferred-thumb':'')+'">'+icon('books')+'<strong>'+esc(r.name.replace(/\.[^.]+$/,''))+'</strong>'+(!showFormatBadge?'<small>'+esc(r.ext.toUpperCase())+'</small>':'')+(r.thumb?'<img class="explorer-pending-thumb" data-explorer-thumb="'+esc(pathKey(r.path))+'" data-explorer-thumb-url="'+esc(r.thumb)+'" decoding="async" alt="">'+thumbnailTypeBadge('doc',r.name):'')+thumbnailFormatBadge('doc',r.name)+'</span><span class="book-caption">'+esc(r.name)+'</span>'+(!libraryReaderKind(r.name)?'<small class="book-external">Leitor externo</small>':'')+fileTagBadge(r.path)+progressBar(r)+'</button><button class="book-options" data-module-more="'+r.id+'" aria-label="Opções">'+icon('more')+'</button></article>').join('')+'</div>';
  }
  function conversionRow(r,t){
    const details=[String(r.ext).toUpperCase(),compactBytes(Number(r.size)||0),fmtDuration(r.duration)].filter(Boolean).join(' · ');
    return '<article class="module-row converter-row '+(hiddenInModule(r.kind,r.path)?'module-hidden-mark':'')+'"><button class="module-open" data-module-open="'+r.id+'" data-module-key="'+esc(pathKey(r.path))+'">'+moduleIcon(r)+
      '<span class="module-row-label"><strong>'+esc(r.name)+'</strong><small>'+esc(details)+'</small>'+(t.moduleView==='grid'?'':'<small>'+esc(displayPath(r.folder))+'</small>')+'</span></button>'+
      (selectionMode?'':'<div class="converter-row-actions"><button class="module-more" data-convert-preview="'+r.id+'" aria-label="Visualizar '+esc(r.name)+'">'+icon('eye')+'</button><button class="module-more" data-module-more="'+r.id+'" aria-label="Opções de '+esc(r.name)+'">'+icon('more')+'</button></div>')+'</article>';
  }
  function conversionWorkspace(t){
    let rows=moduleVisible(t),visible=rows.slice(0,t.moduleLimit||80);
    const c=conversions.find(x=>x.id===t.conversion);
    t._moduleSelectionRows=rows;
    let html='<div class="module-page converter-page module-size-'+t.moduleSize+' module-view-'+t.moduleView+'"><div class="converter-head"><div><strong>Conversão local</strong><small>Offline · originais preservados</small></div>'+(selectionMode?'':'<button data-convert-output class="converter-button">'+iconLabel('folder','Resultados')+'</button>')+'</div>';
    if(!selectionMode)html+='<div class="converter-tools"><button data-convert-routes class="converter-button">'+iconLabel('convert',c?c.from+' → '+c.to:'Formatos')+'</button>'+
      (c?'<button data-module-back class="converter-button" aria-label="Limpar filtro">'+icon('close')+'</button>':'')+
      '<button data-module-view class="converter-button">'+iconLabel(t.moduleView==='grid'?'grid':'list','Visualização')+'</button>'+
      '<button data-convert-batch class="converter-primary" '+(!rows.length?'disabled':'')+'>'+iconLabel('check','Selecionar')+'</button></div>'+
      '<nav class="module-filters converter-categories" aria-label="Tipos de arquivo">'+convertCategories.map(([key,label,glyph])=>'<button data-convert-category="'+key+'" aria-pressed="'+((t.convertCategory||'all')===key)+'">'+iconLabel(glyph,label)+'</button>').join('')+'</nav>';
    html+='<div class="module-summary">'+rows.length+' arquivo(s)'+(moduleState==='loading'?' · Buscando…':'')+'</div>';
    if(moduleError)html+='<p class="module-note">'+esc(moduleError)+'</p>';
    if(!rows.length)return html+'<p class="empty-message">'+(moduleState==='loading'||moduleState==='idle'?'Buscando arquivos locais…':'Nenhum arquivo compatível com este filtro.')+'</p></div>';
    html+='<div class="'+(t.moduleView==='grid'?'module-grid converter-grid':'converter-list')+'">'+visible.map(r=>conversionRow(r,t)).join('')+'</div>';
    if(rows.length>visible.length)html+=moduleLoadButton();
    return html+'</div>';
  }
  function conversionRoutes(t){
    const rows=moduleVisible({...t,conversion:null,convertCategory:'all'},false,'');
    const cards=conversions.filter(c=>!c.legacy).map(c=>'<button class="converter-route" data-converter-route="'+esc(c.id)+'"><span><strong>'+esc(c.from)+' → '+esc(c.to)+'</strong><small>'+esc(c.note)+'</small></span><small>'+rows.filter(r=>c.ext.includes(r.ext)).length+'</small>'+icon('chevron')+'</button>').join('');
    modal('Formatos de conversão','<div class="converter-route-list">'+cards+'</div>');
    $('modalBody').querySelectorAll('[data-converter-route]').forEach(b=>b.onclick=()=>{t.conversion=b.dataset.converterRoute;t.convertCategory='all';t.moduleLimit=80;t._scrollTop=0;t._resetScroll=true;clearSearch();closeModal();render()});
  }
  function previewConversion(r){
    if(!r)return;
    if(['image','video'].includes(r.type)){openNativeMedia([{name:r.name,type:r.type,path:r.folder}],0);return}
    const kind=documentKind(r.name,r.type);
    if(kind){perform('documentViewer',{path:r.path,mode:kind,queue:[r.path]},result=>{if(!result.ok)toast(result.message||'Não foi possível visualizar o original.')});return}
    openInternalFile(r.name,r.type,r.folder);
  }
  function conversionDialog(rows,preferred){
    if(rows.length>100){toast('Selecione até 100 arquivos por conversão.');return}
    const options=conversionOptions(rows,preferred);
    if(!options.length){toast('Nenhum formato de saída em comum. Selecione arquivos compatíveis.');return}
    const first=rows[0],single=rows.length===1,hasThumb=single&&Boolean(first.thumb);
    const preview=single?'<div class="converter-preview"><div class="converter-preview-art">'+icon(mediaGlyph(first.type))+(hasThumb?'<img src="'+esc(first.thumb)+'" alt="" decoding="async" data-converter-preview-image>':'')+'</div><div><strong>'+esc(first.name)+'</strong><small>'+esc(compactBytes(Number(first.size)||0))+' · '+esc(displayPath(first.folder))+'</small><button class="converter-button" data-conversion-preview>'+iconLabel('eye','Visualizar original')+'</button></div></div>':
      '<div class="converter-queue"><strong>'+rows.length+' arquivos selecionados</strong>'+rows.slice(0,5).map(r=>'<div>'+esc(r.name)+'</div>').join('')+(rows.length>5?'<small>e mais '+(rows.length-5)+'</small>':'')+'</div>';
    modal('Converter arquivo'+(single?'':'s'),preview+'<div class="converter-output-label">Formato de saída</div><div class="converter-targets">'+options.map((c,i)=>'<label class="converter-target"><input type="radio" name="converterTarget" value="'+esc(c.id)+'" '+(!i?'checked':'')+'><span><strong>'+esc(c.to)+'</strong><small>'+esc(c.note)+'</small></span></label>').join('')+'</div>'+
      '<div class="converter-quality" hidden><label>Qualidade <select data-conversion-quality>'+[70,80,90,95,100].map(q=>'<option value="'+q+'" '+(q===Number(savedOption('jpeg'))?'selected':'')+'>'+q+'%</option>').join('')+'</select></label></div>'+
      '<p class="module-note">Destino: Documents/Pandora/Cópia de Conversão. O arquivo original permanece intacto.</p>'+
      '<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-conversion-submit>'+iconLabel('convert','Converter offline')+'</button></div>');
    const body=$('modalBody'),selection=()=>options.find(c=>body.querySelector('[name="converterTarget"]:checked').value===c.id);
    const thumb=body.querySelector('[data-converter-preview-image]');if(thumb){thumb.onerror=()=>thumb.remove();thumb.onload=()=>thumb.parentElement.classList.add('has-preview');if(thumb.complete&&thumb.naturalWidth)thumb.parentElement.classList.add('has-preview')}
    const update=()=>{const c=selection();body.querySelector('.converter-quality').hidden=!c||!['JPG','WebP'].includes(c.to)};
    body.querySelectorAll('[name="converterTarget"]').forEach(input=>input.onchange=update);update();
    body.querySelectorAll('[data-conversion-preview]').forEach(button=>button.onclick=()=>{closeModal();previewConversion(first)});
    body.querySelector('[data-conversion-submit]').onclick=()=>{
      const c=selection();if(!c)return;
      const payload={paths:rows.map(r=>r.path),conversion:c.id,jpegQuality:Number(body.querySelector('[data-conversion-quality]').value)};
      if(perform('moduleConvert',payload,result=>{toast(result.message);render()})){closeModal();if(selectionMode)exitSelection()}
    };
  }
  window.PandoraModuleHTML=function(t){
    t._moduleSelectionRows=[];const mode=moduleMode(t);
    if(t.title==='Vídeo')syncVideoHistory();
    if(t.title==='Música')syncMusicHistory();
    if(t.title==='Conversor')return conversionWorkspace(t);
    let html='<div class="module-page module-size-'+t.moduleSize+' module-view-'+t.moduleView+' module-ratio-'+t.moduleRatio+(t.moduleNames?'':' module-no-names')+'">'+(t.conversion?'<button class="module-back" data-module-back>'+icon('back')+' Conversores</button>':'')+moduleToolbar(t);
    if(t.title==='Aplicativos'&&mode==='Instalados'){
      const q=searchKey(searchQuery(t)),rows=appRows.filter(r=>[r.name,r.package].some(x=>searchKey(x||'').includes(q))).sort((a,b)=>(t.moduleAscending?1:-1)*String(a.name).localeCompare(String(b.name),'pt-BR',{numeric:true}));
      html+='<p class="module-note">Aplicativos instalados disponíveis neste perfil do Android.</p>';
      if(appState==='loading'||appState==='idle')return html+'<p class="empty-message">Consultando aplicativos…</p></div>';
      if(appError)return html+'<p class="empty-message">'+esc(appError)+'</p></div>';
      const visible=rows.slice(0,t.moduleLimit||80);
      return html+'<div class="module-summary">'+rows.length+' aplicativo(s)</div><div class="'+(t.moduleView==='grid'?'module-grid':'')+'">'+visible.map(r=>'<article class="module-row"><button class="module-open" data-module-app="'+esc(r.package)+'" data-launch="'+r.launchable+'">'+appIconHTML(r.icon)+'<span class="module-row-label"><strong>'+esc(r.name)+'</strong><small>'+esc(r.package)+'</small><small>'+esc((r.version||'')+(r.system?' · Sistema':''))+'</small></span></button><button class="module-more" data-module-appinfo="'+esc(r.package)+'" aria-label="Informações">'+icon('info')+'</button></article>').join('')+'</div>'+(rows.length>visible.length?moduleLoadButton():'')+'</div>';
    }
    
    
    if(moduleState==='idle'||moduleState==='loading'&&!moduleRows.length)return html+'<p class="empty-message">Buscando arquivos no armazenamento interno e cartão SD…</p></div>';
    if(moduleError)html+='<p class="module-note">'+esc(moduleError)+'</p>';
    let rows=moduleVisible(t);
    if(t.title==='Biblioteca'&&mode==='Coleções'){
      if(t.moduleGroup==null)return html+collectionList(rows)+'</div>';
      html+='<div class="collection-nav"><button class="module-back" data-module-back>'+iconLabel('back','Coleções')+'</button><button class="module-back" data-collection-manage>'+iconLabel('check','Organizar')+'</button><button class="module-back" data-collection-rename>'+iconLabel('edit','Renomear')+'</button><button class="module-back" data-collection-delete>'+iconLabel('trash','Excluir')+'</button></div>';
    }
    if(t.title==='Vídeo'&&mode==='Histórico')html+='<button class="module-primary" data-video-clear-history>'+iconLabel('trash','Limpar histórico')+'</button>';
    if(isMediaModule(t)&&mode==='Playlists'&&t.moduleGroup==null){return html+'<button class="module-primary" data-video-playlist-new>'+iconLabel('plus','Nova playlist')+'</button>'+(t.title==='Música'?'<div class="collection-nav"><button class="module-back" data-music-playlist-export>'+iconLabel('extract','Exportar playlists')+'</button><button class="module-back" data-music-playlist-import>'+iconLabel('folder','Importar playlists')+'</button></div>':'')+playlistsFor(t).map(p=>'<button class="module-group" data-module-group="'+esc(p.name)+'">'+icon('playlist')+'<span><strong>'+esc(p.name)+'</strong><small>'+p.paths.length+(t.title==='Música'?' faixa(s)':' vídeo(s)')+'</small></span>'+icon('chevron')+'</button>').join('')+'</div>'}
    if(t.title==='Música'&&mode==='Adicionadas')html+='<p class="module-note">Ordenadas pela data de inclusão registrada no Android. Arquivos ainda não indexados ficam em Todos.</p>';
    if(t.title==='Música'&&['Recentes','Mais ouvidas'].includes(mode))html+='<button class="module-back" data-music-clear-history>'+iconLabel('trash','Limpar histórico')+'</button>';
    if(t.title==='Música'&&mode==='Playlists'&&t.moduleGroup!=null){
      const p=musicPlaylist(t);if(p){
        const indexed=new Set(moduleVisible({...t,moduleGroup:null},false,'').map(r=>pathKey(r.path))),unavailable=p.paths.filter(k=>!indexed.has(k)).length;
        html+='<div class="collection-nav"><button class="module-back" data-module-back>'+iconLabel('back','Playlists')+'</button><button class="module-back" data-music-playlist-manage>'+iconLabel('check','Organizar faixas')+'</button><button class="module-back" data-music-playlist-rename>'+iconLabel('edit','Renomear')+'</button><button class="module-back" data-video-playlist-delete>'+iconLabel('trash','Excluir')+'</button></div>'+
          (unavailable?'<p class="module-note">'+unavailable+' faixa(s) indisponível(is) ou excluída(s) da visualização; mantidas na playlist.</p>':'');
      }
    }else if(isMediaModule(t)&&mode==='Playlists'&&t.moduleGroup!=null)html+='<button class="module-back" data-module-back>'+iconLabel('back','Voltar às playlists')+'</button><button class="module-primary" data-video-playlist-delete>'+iconLabel('trash','Excluir playlist')+'</button>';
    if(isMediaModule(t)&&mode==='Pastas'){
      const prefix=t.moduleGroup?t.moduleGroup+'/':'',depth=t.moduleGroup?t.moduleGroup.split('/').length:0,groups=new Map();
      for(const r of rows){if(r.folder.length<=depth)continue;const key=r.folder.slice(0,depth+1).join('/');groups.set(key,(groups.get(key)||0)+1)}
      if(t.moduleGroup)html+='<button class="module-back" data-module-back>'+iconLabel('back','Voltar')+'</button>';
      const entries=[...groups].sort((a,b)=>a[0].localeCompare(b[0],'pt-BR',{numeric:true}));
      html+=entries.slice(0,t.moduleLimit||80).map(([key,count])=>'<button class="module-group" data-module-group="'+esc(key)+'">'+icon('folder')+'<span><strong>'+esc(key.split('/').slice(-1)[0])+'</strong><small>'+count+(t.title==='Música'?' faixa(s)':' vídeo(s)')+'</small></span>'+icon('chevron')+'</button>').join('');
      if(entries.length>(t.moduleLimit||80))html+=moduleLoadButton();
      rows=rows.filter(r=>r.folder.join('/')===(t.moduleGroup||''));
      if(!rows.length&&entries.length)return html+'</div>';
    }
    const grouping=['Álbum','Artista','Gênero','Pastas','Formato','Resolução'].includes(mode)&&!(isMediaModule(t)&&mode==='Pastas');
    if(grouping&&t.moduleGroup==null){
      const groups=new Map();for(const r of rows){const key=moduleGroupKey(t,r),g=groups.get(key)||{n:0,cover:null};g.n++;if(!g.cover&&r.thumb)g.cover=r;groups.set(key,g)}
      const entries=[...groups.entries()].sort((a,b)=>a[0].localeCompare(b[0],'pt-BR',{numeric:true}));const limit=t.moduleLimit||80;
      return html+'<div class="module-summary">'+entries.length+' grupo(s)</div>'+entries.slice(0,limit).map(([key,g])=>'<button class="module-group" data-module-group="'+esc(key)+'">'+(t.title==='Música'&&mode==='Álbum'&&g.cover?moduleIcon(g.cover):icon(moduleCategoryIcons[mode]||'list'))+'<span><strong>'+esc(mode==='Pastas'?key.split('/').slice(-1)[0]:key)+'</strong><small>'+esc(mode==='Pastas'?key+' · ':'')+g.n+' arquivo(s)</small></span>'+icon('chevron')+'</button>').join('')+(entries.length>limit?moduleLoadButton():'')+'</div>';
    }
    if(grouping)html+='<button class="module-back" data-module-back>'+iconLabel('back','Voltar aos grupos')+'</button>';
    html+='<div class="module-summary">'+rows.length+' arquivo(s)'+(moduleState==='loading'?' · Atualizando…':'')+'</div>';
    if(!rows.length)return html+'<p class="empty-message">'+(moduleState==='loading'?'Buscando arquivos desta categoria…':'Nenhum arquivo encontrado nesta categoria.')+'</p></div>';
    if(t.title==='Música')html+='<div class="music-actions"><button class="module-primary" data-module-random>'+iconLabel('shuffle','Aleatório')+'</button><button class="module-primary" data-module-play>'+iconLabel('play','Reproduzir')+'</button>'+(rows.some(r=>r.ext==='mp3')?'<button class="module-primary" data-music-tags-batch>'+iconLabel('edit','Editar tags em lote')+'</button>':'')+'</div>';
    else if(isMediaModule(t)&&mode==='Playlists')html+='<button class="module-primary" data-module-play>'+iconLabel('play','Reproduzir fila')+'</button>';
    if(t.title==='Conversor'&&t.conversion)html+=(['pdf-cbz','comic-pdf'].includes(t.conversion)?'':'<button class="module-primary" data-convert-batch>'+iconLabel('check','Converter em lote')+'</button>')+'<button class="module-back" data-convert-output>'+iconLabel('folder','Abrir pasta de resultados')+'</button>';
    t._moduleSelectionRows=rows;const visible=rows.slice(0,t.moduleLimit||80);
    html+=t.title==='Biblioteca'&&t.moduleView==='grid'?moduleBooks(visible,t):'<div class="'+(t.moduleView==='grid'?'module-grid':'')+'">'+visible.map(r=>moduleRow(r,t)).join('')+'</div>';
    if(rows.length>visible.length)html+=moduleLoadButton();
    return html+'</div>';
  };
  function moduleExtractDialog(r){
    modal('Descompactar','<p>'+esc(r.name)+'</p><p>Destino: Documents/Pandora/Compactados/'+esc(archiveOutputName(r.name))+'</p><label class="delete-check"><input id="moduleTrashOriginal" type="checkbox"> Enviar o original à Lixeira após extrair</label><button class="action" data-module-confirm-extract="'+r.id+'">Descompactar</button>');
  }
  function libraryReaderKind(name){
    const kind=documentKind(name,'doc');
    return ['cbz','pdf','epub','docx','fb2','text'].includes(kind)?kind:null;
  }
  function libraryQueue(rows,current,limit=500){
    const kind=libraryReaderKind(current.name),seen=new Set(),same=[];
    for(const row of rows){
      const key=pathKey(row.path);
      if(libraryReaderKind(row.name)===kind&&!seen.has(key)){seen.add(key);same.push(row)}
    }
    const index=same.findIndex(row=>pathKey(row.path)===pathKey(current.path));
    if(index<0)return [current.path];
    const start=Math.max(0,Math.min(index-Math.floor(limit/2),same.length-limit));
    return same.slice(start,start+limit).map(row=>row.path);
  }
  function moduleOpen(r,t,playQueue=false,shuffle=false){
    if(!r)return;
    if(t.title==='Conversor'){conversionDialog([r],t.conversion);return}
    if(t.title==='Compactados'){
      moduleDialogRow=r;
      if(supportedArchive(r.name)){openZipTab(r.path,r.name);return}
      modal('Compactado','<p>'+esc(r.name)+'</p><p>Formato indisponível no leitor interno.</p><button class="action" data-module-external="'+r.id+'">Abrir com outro aplicativo</button>');return;
    }
    if(t.title==='Biblioteca'&&r.kind==='book'){
      const kind=libraryReaderKind(r.name);
      if(kind){
        perform('documentViewer',{path:r.path,mode:kind,queue:libraryQueue(moduleVisible(t),r)},result=>{if(!result.ok)toast(result.message||'Não foi possível abrir o livro.')});
      }else perform('open',{path:r.path},result=>{if(!result.ok)toast(result.message||'Formato sem leitor interno. Use um aplicativo compatível.')});
      return;
    }
    if(r.kind==='audio'){
      const rows=moduleVisible(t).filter(x=>moduleMode(t)!=='Pastas'||x.folder.join('/')===t.moduleGroup),found=rows.findIndex(x=>x.id===r.id),start=Math.max(0,Math.min(rows.length-500,Math.max(0,found-250)));
      perform('documentViewer',{path:r.path,mode:'audio',shuffle:playQueue?shuffle:undefined,queue:rows.slice(start,start+500).map(x=>x.path)},result=>{if(!result.ok)toast(result.message)});return;
    }
    if(r.kind==='video'){
      const rows=moduleVisible(t).filter(x=>moduleMode(t)!=='Pastas'||x.folder.join('/')===t.moduleGroup).map(x=>({name:x.name,path:x.folder,type:'video'}));const index=rows.findIndex(x=>pathKey([...x.path,x.name])===pathKey(r.path));openNativeMedia(index<0?[{name:r.name,path:r.folder,type:'video'}]:rows,Math.max(0,index),playQueue);return;
    }
    openInternalFile(r.name,r.type,r.folder);
  }
  function moduleFavoriteLabel(rows){return allFavoritePaths(rows.map(r=>r.path))?'Remover dos favoritos':'Adicionar aos favoritos'}
  function moduleOptionsDialog(r){
    if(!r)return;moduleDialogRow=r;
    modal('Opções','<p>'+esc(r.name)+'</p><div class="module-dialog-actions">'+(r.kind==='app'&&isPackageContainer(r.name)?'<button class="action" data-module-package>'+iconLabel('app','Abrir pacote')+'</button>':'')+(r.kind==='book'?'<button class="action" data-book-collections>'+iconLabel('books','Coleções')+'</button>':'')+(r.kind==='audio'&&r.ext==='mp3'?'<button class="action" data-edit-mp3>'+iconLabel('edit','Editar tags e capa')+'</button>':'')+(r.kind==='audio'?'<button class="action secondary" data-music-rename>'+iconLabel('edit','Renomear por tags')+'</button>':'')+(r.kind==='archive'&&supportedArchive(r.name)?'<button class="action secondary" data-module-confirm-extract="'+r.id+'" data-module-extract-dialog>'+iconLabel('extract','Descompactar')+'</button>':'')+'<button class="action secondary" data-module-delete="'+r.id+'">'+iconLabel('trash','Apagar')+'</button><button class="action secondary" data-module-locate="'+r.id+'">'+icon('folder')+' Localizar na pasta</button><button class="action secondary" data-module-favorite="'+r.id+'">'+icon('star')+' '+moduleFavoriteLabel([r])+'</button><button class="action secondary" data-module-tags="'+r.id+'">'+iconLabel('edit','Etiquetas')+'</button><button class="action secondary" data-module-hide="'+r.id+'">'+icon('eye')+' Esconder deste módulo</button><button class="action secondary" data-module-external="'+r.id+'">'+icon('open')+' Abrir com</button>'+(['video','audio'].includes(r.kind)?'<button class="action secondary" data-video-playlist-add>'+iconLabel('playlist','Adicionar à playlist')+'</button>'+(moduleMode(current())==='Playlists'&&current().moduleGroup?'<button class="action secondary" data-video-playlist-remove>'+iconLabel('trash','Remover da playlist')+'</button>':''):'')+'</div>');
    if(r.kind==='app'&&isPackageContainer(r.name))$('modalBody').querySelector('[data-module-package]').onclick=()=>{closeModal();packageOpenDialog(r.name,r.path)};
    const t=current(),p=t.title==='Música'&&moduleMode(t)==='Playlists'?musicPlaylist(t):null;
    if(p&&r.kind==='audio'){
      const key=pathKey(r.path),i=p.paths.indexOf(key),container=$('modalBody').querySelector('.module-dialog-actions');
      if(i>=0&&container){
        [-1,1].forEach(direction=>{const b=document.createElement('button');b.className='action secondary';b.textContent=direction<0?'Mover uma posição acima':'Mover uma posição abaixo';b.disabled=i+direction<0||i+direction>=p.paths.length;b.onclick=()=>{if(updateMusicPlaylist(t,moveMusicPlaylistPath(p.paths,key,direction))){closeModal();render()}};container.appendChild(b)});
      }
    }

  }
  function conversionBatch(t){
    if(!moduleVisible(t).length)return;
    beginSelection(t);render();
  }
  function musicTagsBatch(t){
    const available=moduleVisible(t).filter(r=>r.kind==='audio'&&r.ext==='mp3'&&(moduleMode(t)!=='Pastas'||r.folder.join('/')===t.moduleGroup));
    const rows=available.slice(0,100);
    if(!rows.length){toast('Nenhum MP3 nesta lista.');return}
    modal('Editar tags em lote','<p class="note">Selecione até 100 MP3 na ordem da lista atual.'+
      (available.length>rows.length?' Use a pesquisa ou abra um álbum para reduzir a lista.':'')+'</p>'+
      '<label class="delete-check"><input type="checkbox" data-tags-all>Marcar todos</label><div class="archive-conflict-list">'+
      rows.map((r,i)=>'<label class="extension-choice"><input type="checkbox" data-tags-index="'+i+'"><span>'+esc(r.name)+'<small> · '+esc(r.folder.join('/'))+'</small></span></label>').join('')+
      '</div><p class="note">Somente os campos marcados serão alterados. Campo marcado e vazio remove a tag.</p>'+
      '<div class="music-tag-form">'+['artist','album','albumArtist','genre','year','disc','composer','copyright','comment'].map(key=>
        '<div><label class="delete-check"><input type="checkbox" data-tags-enable="'+key+'">'+esc(tagFields[key])+'</label>'+
        (key==='comment'?'<textarea rows="2" maxlength="2048" data-tags-value="'+key+'" disabled></textarea>':'<input maxlength="512" data-tags-value="'+key+'" disabled>')+'</div>').join('')+
      '<label class="delete-check"><input type="checkbox" data-tags-number>Numerar faixas na ordem exibida</label><input type="number" min="1" max="9999" value="1" data-tags-first disabled>'+
      '<label class="tag-pick">Escolher capa comum<input type="file" accept="image/png,image/jpeg" data-tags-cover></label>'+
      '<label class="delete-check"><input type="checkbox" data-tags-remove-cover>Retirar capas</label></div>'+
      '<p class="note">Salva cópias em Documents/Pandora/Músicas Editadas. Originais mantidos.</p>'+
      '<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-tags-save>Salvar cópias</button></div>');
    const body=$('modalBody'),save=body.querySelector('[data-tags-save]'),number=body.querySelector('[data-tags-number]'),first=body.querySelector('[data-tags-first]');
    const picker=body.querySelector('[data-tags-cover]'),remove=body.querySelector('[data-tags-remove-cover]');
    let cover,reading=false,coverGeneration=0;
    body.querySelector('[data-tags-all]').onchange=e=>body.querySelectorAll('[data-tags-index]').forEach(x=>x.checked=e.target.checked);
    body.querySelectorAll('[data-tags-enable]').forEach(x=>x.onchange=()=>{body.querySelector('[data-tags-value="'+x.dataset.tagsEnable+'"]').disabled=!x.checked});
    number.onchange=()=>{first.disabled=!number.checked};
    remove.onchange=()=>{picker.disabled=remove.checked};
    picker.onchange=()=>{
      const ticket=++coverGeneration;cover=undefined;reading=false;save.disabled=false;
      const file=picker.files[0];if(!file)return;
      if(file.size>2097152||!['image/jpeg','image/png'].includes(file.type)){picker.value='';toast('Use JPEG ou PNG de até 2 MB.');return}
      const reader=new FileReader();reading=true;save.disabled=true;
      reader.onload=()=>{if(ticket!==coverGeneration)return;cover=String(reader.result).split(',')[1];reading=false;save.disabled=false};
      reader.onerror=()=>{if(ticket!==coverGeneration)return;reading=false;save.disabled=false;picker.value='';toast('Erro ao ler capa.')};
      reader.readAsDataURL(file);
    };
    save.onclick=()=>{
      if(reading)return;
      const items=[...body.querySelectorAll('[data-tags-index]:checked')].map(x=>rows[Number(x.dataset.tagsIndex)]).map(r=>({path:r.path,modified:r.modified,size:r.size}));
      if(!items.length){toast('Selecione as músicas.');return}
      const fields={};
      body.querySelectorAll('[data-tags-enable]:checked').forEach(x=>{const key=x.dataset.tagsEnable;fields[key]=body.querySelector('[data-tags-value="'+key+'"]').value});
      const payload={items,fields};
      if(number.checked){const n=Number(first.value);if(!Number.isInteger(n)||n<1||n>9999){toast('Informe um número inicial de 1 a 9999.');return}payload.firstTrack=n}
      if(remove.checked)payload.cover='';else if(cover!==undefined)payload.cover=cover;
      if(!Object.keys(fields).length&&!number.checked&&payload.cover===undefined){toast('Marque os campos a alterar.');return}
      if(perform('musicTags',payload,r=>{toast(r.message);render()}))closeModal();
    };
  }
  function validateMusicPlaylistBackup(data){
    if(!data||data.format!=='pandora.music.playlists'||data.version!==1||!Array.isArray(data.playlists)||data.playlists.length>100)throw Error('Formato de backup inválido.');
    return data.playlists.map(p=>{
      if(!p||typeof p.name!=='string'||!p.name.trim()||p.name.length>80||!Array.isArray(p.paths)||p.paths.length>2000)throw Error('Playlist inválida.');
      const paths=p.paths.map(k=>{
        if(typeof k!=='string'||k.length>8192)throw Error('Caminho inválido.');
        let path;try{path=JSON.parse(k)}catch(_){throw Error('Caminho inválido.')}
        if(!Array.isArray(path)||path.length<2||path.length>128||path.some(part=>typeof part!=='string'||!part||part==='.'||part==='..'||part.includes('/')||part.includes(String.fromCharCode(92))||part.includes(String.fromCharCode(0))))throw Error('Caminho inválido.');
        return pathKey(path);
      });
      return {name:p.name.trim(),paths:[...new Set(paths)]};
    });
  }
  function mergeMusicPlaylistBackup(existing,imported){
    if(existing.length+imported.length>100)throw Error('A importação ultrapassa o limite de 100 playlists.');
    const next=existing.slice(),names=new Set(next.map(p=>searchKey(p.name)));
    for(const p of imported){
      let name=p.name,n=2;while(names.has(searchKey(name))){const suffix=' ('+(n++)+')';name=p.name.slice(0,80-suffix.length)+suffix}
      names.add(searchKey(name));next.push({name,paths:p.paths});
    }
    return next;
  }
  function importMusicPlaylists(){
    modal('Importar playlists','<p class="note">Selecione um backup JSON do Pandora. As playlists serão acrescentadas, sem substituir as atuais. Os arquivos de música não são copiados.</p><input type="file" accept=".json,application/json" data-playlist-file><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-playlist-import-save disabled>Importar</button></div><small data-playlist-import-state></small>');
    const body=$('modalBody'),file=body.querySelector('[data-playlist-file]'),save=body.querySelector('[data-playlist-import-save]'),info=body.querySelector('[data-playlist-import-state]');
    let imported=null,request=0;
    file.onchange=()=>{
      const id=++request,f=file.files[0];save.disabled=true;imported=null;info.textContent='';
      if(!f)return;if(f.size>2000000){info.textContent='Backup excede 2 MB.';return}
      const reader=new FileReader();reader.onload=()=>{if(id!==request||!file.isConnected)return;try{imported=validateMusicPlaylistBackup(JSON.parse(String(reader.result)));info.textContent=imported.length+' playlist(s) · '+imported.reduce((sum,p)=>sum+p.paths.length,0)+' faixa(s) referenciada(s)';save.disabled=!imported.length}catch(e){info.textContent=e.message||'Backup inválido.'}};reader.onerror=()=>{if(id===request)info.textContent='Não foi possível ler o backup.'};reader.readAsText(f);
    };
    save.onclick=()=>{if(!imported)return;try{if(saveMusicPlaylists(mergeMusicPlaylistBackup(musicPlaylists,imported))){closeModal();render();toast('Playlists importadas.')}}catch(e){toast(e.message)}};
  }
  function manageMusicPlaylist(t){
    const p=musicPlaylist(t);if(!p)return;
    const available=moduleVisible({...t,moduleGroup:null},false,''),draft=new Set(p.paths);
    const byKey=new Map(available.map(r=>[pathKey(r.path),r]));
    modal('Organizar faixas','<input id="musicPlaylistSearch" placeholder="Buscar título, artista ou álbum" aria-label="Buscar faixas">'+
      '<label class="delete-check"><input type="checkbox" data-playlist-selected>Somente faixas da playlist</label>'+
      '<label class="delete-check"><input type="checkbox" data-playlist-all>Marcar todas desta página</label>'+
      '<div class="archive-conflict-list" data-playlist-results></div>'+
      '<div class="collection-nav"><button class="module-back" data-playlist-prev>Anterior</button><span data-playlist-page></span><button class="module-back" data-playlist-next>Próxima</button></div>'+
      '<small data-playlist-count></small><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-playlist-save>Salvar</button></div>');
    const body=$('modalBody'),q=$('musicPlaylistSearch'),chosen=body.querySelector('[data-playlist-selected]'),all=body.querySelector('[data-playlist-all]'),results=body.querySelector('[data-playlist-results]'),prev=body.querySelector('[data-playlist-prev]'),next=body.querySelector('[data-playlist-next]');
    let page=0,keys=[];
    function draw(){
      const query=searchKey(q.value),source=chosen.checked?[...draft]:available.map(r=>pathKey(r.path));
      const filtered=source.filter(k=>{const r=byKey.get(k);return !query||(r?[r.name,r.title,r.artist,r.album,...r.path].some(v=>searchKey(v||'').includes(query)):searchKey(k).includes(query))});
      const pages=Math.max(1,Math.ceil(filtered.length/60));page=Math.max(0,Math.min(page,pages-1));keys=filtered.slice(page*60,page*60+60);
      results.innerHTML=keys.length?keys.map((k,i)=>{const r=byKey.get(k);let name=r?cleanTag(r.title,r.name):k;try{if(!r)name=JSON.parse(k).slice(-1)[0]}catch(_){}
        return '<label class="extension-choice"><input type="checkbox" data-playlist-track="'+i+'" '+(draft.has(k)?'checked':'')+'><span>'+esc(name)+'<small> · '+esc(r?cleanTag(r.artist,'Artista desconhecido')+' · '+cleanTag(r.album,'Sem álbum'):'Indisponível')+'</small></span></label>';
      }).join(''):'<p class="empty-message">Nenhuma faixa encontrada.</p>';
      const count=keys.filter(k=>draft.has(k)).length;all.checked=keys.length>0&&count===keys.length;all.indeterminate=count>0&&count<keys.length;all.disabled=!keys.length;
      body.querySelector('[data-playlist-page]').textContent=(page+1)+' / '+pages+' · '+filtered.length;body.querySelector('[data-playlist-count]').textContent=draft.size+' faixa(s) na playlist';
      prev.disabled=page===0;next.disabled=page+1===pages;
      [...results.querySelectorAll('[data-playlist-track]')].forEach(box=>box.onchange=()=>{const k=keys[Number(box.dataset.playlistTrack)];if(box.checked){if(draft.size>=2000&&!draft.has(k))toast('Limite de 2.000 faixas.');else draft.add(k)}else draft.delete(k);draw()});
    }
    all.onchange=()=>{const checked=all.checked;if(checked&&new Set([...draft,...keys]).size>2000){toast('Limite de 2.000 faixas.');draw();return}keys.forEach(k=>checked?draft.add(k):draft.delete(k));draw()};
    q.oninput=()=>{page=0;draw()};chosen.onchange=()=>{page=0;draw()};prev.onclick=()=>{page--;draw()};next.onclick=()=>{page++;draw()};draw();
    body.querySelector('[data-playlist-save]').onclick=()=>{if(musicPlaylist(t)!==p){toast('A playlist mudou. Abra novamente.');return}if(updateMusicPlaylist(t,[...draft])){closeModal();render()}};
  }
  function renameMusicPlaylist(t){
    const p=musicPlaylist(t);if(!p)return;
    modal('Renomear playlist','<input id="musicPlaylistName" maxlength="80" value="'+esc(p.name)+'" aria-label="Nome da playlist"><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-playlist-save>Salvar</button></div>');
    $('modalBody').querySelector('[data-playlist-save]').onclick=()=>{
      const name=$('musicPlaylistName').value.trim();
      if(!name||musicPlaylists.some(x=>x!==p&&searchKey(x.name)===searchKey(name))){toast('Informe um nome único.');return}
      if(musicPlaylist(t)!==p){toast('A playlist mudou. Abra novamente.');return}
      if(saveMusicPlaylists(musicPlaylists.map(x=>x===p?{name,paths:p.paths}:x))){t.moduleGroup=name;closeModal();render()}
    };
  }
  function moduleHandle(e){
    const t=current();if(t.kind!=='module')return;
    const button=e.target.closest('[data-music-playlist-export],[data-music-playlist-import],[data-music-clear-history],[data-music-playlist-manage],[data-music-playlist-rename],[data-music-tags-batch],[data-module-random],[data-collection-new],[data-collection-delete],[data-collection-manage],[data-collection-rename],[data-convert-batch],[data-convert-output],[data-convert-category],[data-convert-routes],[data-convert-preview],[data-module-mode],[data-module-group],[data-module-back],[data-module-refresh],[data-module-sort],[data-module-hidden],[data-module-clear],[data-module-conversion],[data-module-open],[data-module-more],[data-module-load],[data-module-play],[data-module-app],[data-module-appinfo],[data-module-metadata],[data-module-view],[data-video-playlist-new],[data-video-playlist-delete],[data-video-clear-history]');
    if(!button)return;e.preventDefault();e.stopImmediatePropagation();
    const d=button.dataset;
    if(selectionMode&&d.moduleOpen!==undefined){selectionTap(t,button.dataset.moduleKey);return;}
    if(selectionMode&&d.moduleLoad===undefined)return;
    if(d.collectionManage!==undefined){if(t.title==='Biblioteca')manageCollectionBooks(t);return}
    if(d.collectionRename!==undefined){if(t.title==='Biblioteca')renameCollection(t);return}
    if(d.collectionNew!==undefined||d.collectionDelete!==undefined){editCollection(t,d.collectionDelete!==undefined);return}
    if(t.title==='Música'&&d.musicPlaylistExport!==undefined){
      if(!musicPlaylists.length){toast('Nenhuma playlist para exportar.');return}
      try{const result=asJson(android.exportMusicPlaylists(JSON.stringify({format:'pandora.music.playlists',version:1,playlists:musicPlaylists})));toast(result.message||'Não foi possível exportar.')}catch(_){toast('Não foi possível exportar.')}return;
    }
    if(t.title==='Música'&&d.musicPlaylistImport!==undefined){importMusicPlaylists();return}
    if(t.title==='Música'&&d.musicPlaylistManage!==undefined){manageMusicPlaylist(t);return}
    if(t.title==='Música'&&d.musicPlaylistRename!==undefined){renameMusicPlaylist(t);return}
    if(t.title==='Música'&&d.musicClearHistory!==undefined){
      modal('Limpar histórico','<p>Apagar o histórico de reprodução e as contagens? As músicas, favoritos e playlists serão preservados.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-clear-music-confirm>Limpar</button></div>');
      $('modalBody').querySelector('[data-clear-music-confirm]').onclick=()=>{android.clearMusicHistory();syncMusicHistory();closeModal();render()};return;
    }
    if(d.musicTagsBatch!==undefined){if(t.title==='Música')musicTagsBatch(t);return}
    if(d.convertBatch!==undefined){conversionBatch(t);return}
    if(d.convertRoutes!==undefined){conversionRoutes(t);return}
    if(d.convertCategory!==undefined){t.convertCategory=d.convertCategory;t.moduleLimit=80;t._scrollTop=0;t._resetScroll=true;render();return}
    if(d.convertPreview!==undefined){previewConversion(moduleRows[Number(d.convertPreview)]);return}
    if(d.convertOutput!==undefined){makeTab('Cópia de Conversão',['Armazenamento interno','Documents','Pandora','Cópia de Conversão']);return}
    if(d.videoClearHistory!==undefined){modal('Limpar histórico','<p>Limpar o histórico de vídeos? Arquivos e posições salvas não serão apagados.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-video-confirm-clear-history>Limpar</button></div>');return}
    if(d.videoPlaylistNew!==undefined){modal('Nova playlist','<input id="videoPlaylistName" maxlength="80" placeholder="Nome da playlist"><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-video-playlist-create>Criar</button></div>');return}
    if(d.videoPlaylistDelete!==undefined){modal('Excluir playlist','<p>Excluir apenas a playlist? Os arquivos serão mantidos.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-video-playlist-confirm-delete>Excluir</button></div>');return}
    if(d.moduleView!==undefined){moduleToggleView(t);return}
    if(d.moduleMode!==undefined){t.moduleMode=d.moduleMode;t.moduleGroup=null;t.moduleLimit=80;saveModulePrefs(t);render();return}
    if(d.moduleGroup!==undefined){t.moduleGroup=d.moduleGroup;t.moduleLimit=80;clearSearch();t._scrollTop=0;t._resetScroll=true;render();return}
    if(d.moduleBack!==undefined){if(t.conversion){t.conversion=null;t.convertCategory='all';}else t.moduleGroup=isMediaModule(t)&&moduleMode(t)==='Pastas'&&((()=>{var _t$moduleGroup; return (_t$moduleGroup = t.moduleGroup) == null ? void 0 : _t$moduleGroup.includes('/')})())?t.moduleGroup.split('/').slice(0,-1).join('/'):null;clearSearch();t.moduleLimit=80;render();return}
    if(d.moduleMetadata!==undefined){requestModuleMetadata(t);return}
    if(d.moduleRefresh!==undefined){if(t.title==='Aplicativos'&&moduleMode(t)==='Instalados')requestApps(true);else requestModuleIndex(true);render();return}
    if(d.moduleSort!==undefined){moduleSortDialog(t);return}
    if(d.moduleHidden!==undefined){t.moduleHidden=!t.moduleHidden;t.moduleLimit=80;saveModulePrefs(t);render();return}
    if(d.moduleClear!==undefined){t.moduleSearch='';t.moduleLimit=80;render();return}
    if(d.moduleConversion!==undefined){t.conversion=d.moduleConversion;t.moduleSearch='';t.moduleLimit=80;render();return}
    if(d.moduleLoad!==undefined){t.moduleLimit=(t.moduleLimit||80)+80;render();return}
    if(d.moduleMore!==undefined){moduleOptionsDialog(moduleRows[Number(d.moduleMore)]);return}
    if(d.moduleOpen!==undefined){moduleOpen(moduleRows[Number(d.moduleOpen)],t);return}
    if(d.moduleRandom!==undefined){
      const rows=moduleVisible(t).filter(r=>moduleMode(t)!=='Pastas'||r.folder.join('/')===t.moduleGroup);
      if(rows.length)moduleOpen(rows[Math.floor(Math.random()*rows.length)],t,true,true);
      return;
    }
    if(d.modulePlay!==undefined){moduleOpen(moduleVisible(t).find(r=>moduleMode(t)!=='Pastas'||r.folder.join('/')===t.moduleGroup),t,true);return}
    if(d.moduleApp!==undefined||d.moduleAppinfo!==undefined){
      if(d.moduleAppinfo!==undefined||d.launch==='false'){installedAppDetails(d.moduleAppinfo||d.moduleApp);return}
      perform('moduleAppOpen',{package:d.moduleApp},r=>{if(!r.ok)toast(r.message)});return
    }
  }
  $('pages').addEventListener('click',moduleHandle,true);
  $('modal').addEventListener('click',e=>{
    const button=e.target.closest('[data-music-rename],[data-edit-mp3],[data-book-collections],[data-module-confirm-convert],[data-module-confirm-extract],[data-module-delete],[data-module-locate],[data-module-favorite],[data-module-tags],[data-module-external],[data-module-hide],[data-module-sort-value],[data-video-playlist-create],[data-video-playlist-add],[data-video-playlist-pick],[data-video-playlist-remove],[data-video-playlist-confirm-delete],[data-video-confirm-clear-history]');
    if(!button)return;e.preventDefault();e.stopImmediatePropagation();
    const d=button.dataset,t=current();
    if(d.bookCollections!==undefined&&(moduleDialogRow == null ? void 0 : moduleDialogRow.kind)==='book')return addToCollection(moduleDialogRow);
    if(d.musicRename!==undefined&&(moduleDialogRow == null ? void 0 : moduleDialogRow.kind)==='audio')return renameMusicFromTags(moduleDialogRow);
    if(d.editMp3!==undefined&&(moduleDialogRow == null ? void 0 : moduleDialogRow.kind)==='audio')return editTags(moduleDialogRow);
    if(d.videoConfirmClearHistory!==undefined){android.clearVideoHistory();syncVideoHistory();closeModal();render();return}
    if(d.videoPlaylistCreate!==undefined){const name=((()=>{var _$; return (_$ = $('videoPlaylistName')) == null ? void 0 : _$.value.trim()})());if(!name||playlistsFor(t).some(p=>p.name===name)||playlistsFor(t).length>=100){toast('Nome inválido, repetido ou limite de playlists.');return}if(t.title==='Música'){if(saveMusicPlaylists(musicPlaylists.concat({name,paths:[]}))){t.moduleGroup=name;closeModal();render();manageMusicPlaylist(t)}return}playlistsFor(t).push({name,paths:[]});playlistSave(t);closeModal();render();return}
    if(d.videoPlaylistConfirmDelete!==undefined){if(t.title==='Música'){if(saveMusicPlaylists(musicPlaylists.filter(p=>p.name!==t.moduleGroup))){t.moduleGroup=null;closeModal();render()}return}const list=playlistsFor(t),i=list.findIndex(p=>p.name===t.moduleGroup);if(i>=0)list.splice(i,1);t.moduleGroup=null;playlistSave(t);closeModal();render();return}
    if(d.videoPlaylistAdd!==undefined){modal('Adicionar à playlist',playlistsFor(t).length?playlistsFor(t).map((p,i)=>'<button class="action secondary" data-video-playlist-pick="'+i+'">'+esc(p.name)+'</button>').join(''):'<p>Crie uma playlist na categoria Playlists primeiro.</p>');return}
    if(d.videoPlaylistPick!==undefined){const p=playlistsFor(t)[Number(d.videoPlaylistPick)],r=moduleDialogRow;if(!p||(r == null ? void 0 : r.kind)!==(t.title==='Música'?'audio':'video'))return;const key=JSON.stringify(r.path);if(!p.paths.includes(key)){if(p.paths.length>=2000){toast('Playlist cheia.');return}if(t.title==='Música'){if(!saveMusicPlaylists(musicPlaylists.map(x=>x===p?{name:p.name,paths:p.paths.concat(key)}:x)))return}else{p.paths.push(key);playlistSave(t)}}closeModal();toast('Adicionado à playlist.');render();return}
    if(d.videoPlaylistRemove!==undefined){const p=playlistsFor(t).find(p=>p.name===t.moduleGroup);if(p&&moduleDialogRow){const paths=p.paths.filter(key=>key!==JSON.stringify(moduleDialogRow.path));if(t.title==='Música'){if(!updateMusicPlaylist(t,paths))return}else{p.paths=paths;playlistSave(t)}}closeModal();render();return}
    if(d.moduleSortValue!==undefined){t.moduleSort=d.moduleSortValue;saveModulePrefs(t);closeModal();render();return}
    if(d.moduleTags!==undefined){const tagRow=moduleDialogRow;if(tagRow)tagsDialog([tagRow.path]);return;}
    const idx=Number(((()=>{var _ref, _ref2, _ref3, _ref4, _ref5, _d$moduleDelete; return (_ref = (_ref2 = (_ref3 = (_ref4 = (_ref5 = (_d$moduleDelete = d.moduleDelete) != null ? _d$moduleDelete : d.moduleConfirmConvert) != null ? _ref5 : d.moduleConfirmExtract) != null ? _ref4 : d.moduleLocate) != null ? _ref3 : d.moduleFavorite) != null ? _ref2 : d.moduleExternal) != null ? _ref : d.moduleHide})()));
    const r=moduleDialogRow;
    if(!r||r.id!==idx){closeModal();toast('Arquivo indisponível.');return}
    if(d.moduleDelete!==undefined)return deleteDialog([r.path]);
    if(d.moduleConfirmConvert!==undefined){if(perform('moduleConvert',{path:r.path,conversion:d.conversion},res=>{toast(res.message);render()}))closeModal();return}
    if(d.moduleConfirmExtract!==undefined){if(d.moduleExtractDialog!==undefined){moduleExtractDialog(r);return}if(perform('moduleExtract',{path:r.path,trashOriginal:Boolean(((()=>{var _$; return (_$ = $('moduleTrashOriginal')) == null ? void 0 : _$.checked})()))},res=>{toast(res.message);render()}))closeModal();return}
    if(d.moduleLocate!==undefined){closeModal();makeTab(r.folder.slice(-1)[0],r.folder);return}
    if(d.moduleFavorite!==undefined){const remove=toggleFavoritePaths([r.path]);closeModal();toast(remove?'Removido dos favoritos. Nenhum arquivo foi apagado.':'Adicionado aos favoritos.');render();return}
    if(d.moduleHide!==undefined){closeModal();hideFromModule(r.kind,[r.path]);return}
    if(d.moduleExternal!==undefined){closeModal();chooserDialog({mode:'open',path:r.path});return}
  },true);
  const moduleBaseRender=render;
  let lastModuleTab=null,moduleLoadObserver=null,moduleLoadGeneration=0;
  function watchModuleLoad(t){
    if(moduleLoadObserver)moduleLoadObserver();moduleLoadObserver=null;
    const generation=++moduleLoadGeneration;
    if(!t||t.kind!=='module'||moduleState==='loading')return;
    const page=$('pages').querySelector('[data-page="'+t.id+'"]'),more=page&&page.querySelector('[data-module-load]');
    if(!more)return;
    moduleLoadObserver=progressiveWatch(page,more,()=>{
      if(generation!==moduleLoadGeneration||current()!==t||deferGestureRefresh(t))return;
      t.moduleLimit=(t.moduleLimit||80)+80;render();
    });
  }
  render=function(...args){
    const t=current();
    const oldCategoryBar=$('pages').querySelector('[data-page="'+active+'"] .module-filters');
    if((t == null ? void 0 : t.kind)==='module'&&oldCategoryBar)t._moduleCategoryScroll=oldCategoryBar.scrollLeft;
    if((t == null ? void 0 : t.kind)==='module'&&searchQuery(t)!==t._moduleQuery){t._moduleQuery=searchQuery(t);t.moduleLimit=80;t._scrollTop=0;t._resetScroll=true}
    if((t == null ? void 0 : t.kind)==='gallery'&&galleryDirty&&!indexRequestPending&&!fullRefreshPending)requestMediaIndex(true);
    if((t == null ? void 0 : t.kind)==='module'){
      loadModulePrefs(t);
      const entering=lastModuleTab!==t.id;
      if(t.title==='Aplicativos'&&moduleMode(t)==='Instalados'){if(appState==='idle'||entering)requestApps(entering)}
      else if(moduleState==='idle'||moduleDirty&&moduleState==='ready'||entering&&moduleState==='failed')requestModuleIndex();
    }
    lastModuleTab=(t == null ? void 0 : t.kind)==='module'?t.id:null;
    const result=moduleBaseRender(...args);
    $('pasteNew').hidden=(t == null ? void 0 : t.kind)!=='folder'||!isNativeFolder(t.path);
    if((t == null ? void 0 : t.kind)==='module'&&!selectionMode){
      const sub=t.conversion?((()=>{var _conversions$find; return (_conversions$find = conversions.find(c => c.id === t.conversion)) == null ? void 0 : _conversions$find.from})())+' → '+((()=>{var _conversions$find; return (_conversions$find = conversions.find(c => c.id === t.conversion)) == null ? void 0 : _conversions$find.to})()):t.moduleGroup!=null?String(t.moduleGroup).split('/').join(' / '):'';
      $('navLabel').innerHTML=esc(t.title)+(sub?'<small>'+esc(sub)+'</small>':'');
      const categories=$('pages').querySelector('[data-page="'+active+'"] .module-filters');
      if(categories){categories.scrollLeft=t._moduleCategoryScroll||0;if(t._moduleLastMode!==moduleMode(t)){const selected=categories.querySelector('[aria-pressed="true"]');if(selected){const a=selected.getBoundingClientRect(),b=categories.getBoundingClientRect();if(a.left<b.left)categories.scrollLeft-=b.left-a.left;else if(a.right>b.right)categories.scrollLeft+=a.right-b.right}t._moduleLastMode=moduleMode(t)}}
    }
    searchBox.querySelectorAll('.native-search-scope').forEach(b=>{b.hidden=!((t == null ? void 0 : t.kind)==='home'||(t == null ? void 0 : t.kind)==='folder'&&isNativeFolder(t.path))});
    advancedSearchButton.style.opacity=advancedSearchActive()?'1':'.45';
    advancedSearchButton.setAttribute('aria-pressed',String(advancedSearchActive()));
    if(fileSearch&&!searchQuery(t))cancelNativeSearch();
    watchModuleLoad(t);
    return result;
  };
  const moduleParent=parent;
  parent=function(){
    const t=current();
    if(searchOpen)return moduleParent();
    if((t == null ? void 0 : t.kind)==='module'&&(t.moduleGroup!=null||t.conversion)){t.moduleGroup=isMediaModule(t)&&moduleMode(t)==='Pastas'&&((()=>{var _t$moduleGroup; return (_t$moduleGroup = t.moduleGroup) == null ? void 0 : _t$moduleGroup.includes('/')})())?t.moduleGroup.split('/').slice(0,-1).join('/'):null;t.conversion=null;t.moduleSearch='';t.moduleLimit=80;render();return}
    if((t == null ? void 0 : t.kind)==='module'){closeToHome(t);return}
    return moduleParent();
  };
  // File rows in modules use full paths (different folders can share names).
  function modulePicked(t){const byKey=selectionModel(t).byKey;return [...t.selected].map(k=>byKey.get(k)).filter(Boolean);}
  function moduleSameFolder(rows){return rows.length>0&&rows.every(r=>pathKey(r.folder)===pathKey(rows[0].folder));}
  function moduleSelectionAction(action){
    const t=current(),rows=modulePicked(t);if(!rows.length)return;
    if(action==='convert'&&t.title==='Conversor'){conversionDialog(rows,t.conversion);return;}
    if(action==='delete'){deleteDialog(rows.map(r=>r.path));return;}
    if(action==='favorite'){const remove=toggleFavoritePaths(rows.map(r=>r.path));exitSelection();toast(remove?'Removido dos favoritos. Nenhum arquivo foi apagado.':'Adicionado aos favoritos.');return;}
    if(action==='tags'){tagsDialog(rows.map(r=>r.path));return;}
    if(action==='info'){modal('Propriedades','<p>'+rows.length+' arquivo(s)</p><p>'+esc(compactBytes(rows.reduce((sum,r)=>sum+(Number(r.size)||0),0)))+'</p>'+(rows.length===1?'<p>'+esc(displayPath(rows[0].path))+'</p>':'')+'<div class="property-row"><span>Etiquetas:</span><span>'+esc(tagSummary(rows.map(r=>r.path)))+'</span></div><button class="action" data-modal-action="close">OK</button>');return;}
    if(!moduleSameFolder(rows)){toast('Selecione arquivos da mesma pasta.');return;}
    const folder=rows[0].folder;exitSelection();makeTab(folder.slice(-1)[0],folder);const target=current();rows.forEach(r=>target.selected.add(r.name));selectionMode=true;render();

  }
  const moduleSelectionBar=document.createElement('div');moduleSelectionBar.id='moduleSelectionBottom';moduleSelectionBar.className='selection-bottom hidden';
  moduleSelectionBar.innerHTML=[['convert','convert','Converter'],['info','info','Detalhes'],['locate','folder','Localizar'],['favorite','star','Favoritar'],['delete','trash','Apagar']].map(([action,glyph,label])=>'<button data-module-selection="'+action+'">'+iconLabel(glyph,label)+'</button>').join('');
  $('selectionBottom').after(moduleSelectionBar);
  moduleSelectionBar.addEventListener('click',e=>{const button=e.target.closest('[data-module-selection]');if(button&&!button.disabled)moduleSelectionAction(button.dataset.moduleSelection);});
  const baseSelectionChrome=window.PandoraSelectionChrome;
  window.PandoraSelectionChrome=t=>{baseSelectionChrome(t);const enabled=t.kind==='module'&&selectionMode;moduleSelectionBar.classList.toggle('hidden',!enabled);moduleSelectionBar.classList.toggle('converter-selecting',enabled&&t.title==='Conversor');if(enabled){const rows=modulePicked(t),favoriteLabel=moduleFavoriteLabel(rows);moduleSelectionBar.querySelectorAll('button').forEach(button=>{button.hidden=button.dataset.moduleSelection==='convert'&&t.title!=='Conversor';button.disabled=!rows.length||(button.dataset.moduleSelection==='locate'&&!moduleSameFolder(rows));if(button.dataset.moduleSelection==='favorite'){button.innerHTML=iconLabel('star',favoriteLabel.startsWith('Remover')?'Desfavoritar':'Favoritar');button.setAttribute('aria-label',favoriteLabel);}});}};
  const moduleMainMenu=mainMenu;
  mainMenu=function(){
    if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='gallery'){
      const t=current();
      moduleMainMenu();
      if(selectionMode){
        if(window.PandoraAndroid&&gallerySelected(t).length)$('menu').insertAdjacentHTML('beforeend','<button class="submenu-row" data-menu="modulehide">'+iconLabel('eye','Esconder do módulo')+'</button>');
        return;
      }
      if(!selectionMode){
        $('menu').insertAdjacentHTML('beforeend','<button class="submenu-row" data-menu="modulehidden:menu">'+iconLabel('eye','Escondidos ('+hiddenRulePaths('gallery').length+')')+icon('chevron')+'</button>');
        const first=$('menu').querySelector('.submenu-row');
        (first == null ? void 0 : first.insertAdjacentHTML('beforebegin', '<button class="submenu-row" data-menu="gallery:refresh">' + iconLabel('refresh', 'Atualizar') + '</button>'));
      }
      return;
    }
    if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='module'){
      const t=current(),installed=t.title==='Aplicativos'&&moduleMode(t)==='Instalados';
      if(selectionMode){const rows=modulePicked(t),canHide=window.PandoraAndroid&&rows.some(r=>Array.isArray(r.path)&&isNativeFolder(r.path));showMenu([[rangeLabel(t),'selectrange'],...(canHide?[['Esconder do módulo','modulehide']]:[]),...(rows.length?[['Propriedades','module:selected:info'],['Etiquetas','module:selected:tags'],[moduleFavoriteLabel(rows),'module:selected:favorite'],['Apagar','module:selected:delete'],...(moduleSameFolder(rows)?[['Localizar na pasta','module:selected:locate']]:[])]:[])],'Opções de seleção');return;}
      showMenu(installed?[['Visualização ›','module:view'],['Atualizar','module:refresh']]:[['Visualização ›','module:view'],['Atualizar','module:refresh'],['Escondidos ›','modulehidden:menu'],...((t._moduleSelectionRows||[]).length?[['Selecionar','select'],['Selecionar por intervalo','selectrange']]:[]),...(['Música','Vídeo'].includes(t.title)?[[metadataBusy?'Analisando metadados…':'Analisar metadados','module:metadata']]:[])]);return
    }
    return moduleMainMenu();
  };
  const moduleCommand=command;
  command=function(action){
    if(action.startsWith('module:selected:')&&current().kind==='module'){hideMenu();moduleSelectionAction(action.split(':')[2]);return;}
    if(action==='gallery:refresh'&&((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='gallery'){hideMenu();galleryDirty=true;requestMediaIndex(true);render();return}
    if(action==='modulehide'){
      const t=current();
      if(!t.selected.size)return;
      moduleHideMenu();return;
    }
    if(action==='modulehide:apply'){
      const c=moduleHideContext,t=current();
      if(!c||c.id!==t.id||c.path!==pathKey(t.path))return;
      const kinds=[...$('menu').querySelectorAll('[data-module-hide-choice]:checked')].map(x=>x.value).filter(k=>moduleLabels[k]);
      for(const k of Object.keys(moduleLabels)){
        if(kinds.includes(k))addModuleRules(k,c.paths);
        else moduleRules[k]=hiddenRulePaths(k).filter(rule=>!c.paths.some(path=>pathKey(path)===pathKey(rule)));
      }
      persistModuleRules();moduleHideContext=null;hideMenu();exitSelection();
      toast(c.paths.some(path=>Object.keys(moduleLabels).some(k=>!kinds.includes(k)&&hiddenInModule(k,path)))?'A pasta superior continua escondida.':'Visibilidade atualizada.');return;
    }
    if(action.startsWith('modulehide:')){
      const t=current(),kind=action.split(':')[1];
      hideFromModule(kind,selectedNames(t).map(n=>filePath(t.path,n)));return;
    }
    if(action==='modulehidden:menu'){const t=current();showMenu([[t.showModuleExcluded?'Ocultar escondidos':'Mostrar escondidos','modulehidden'],['Gerenciar escondidos','modulehidden:manage']],'Escondidos',true);return}
    if(action==='modulehidden'||action==='modulehidden:manage'){
      const t=current(),kind=t.kind==='gallery'?'gallery':({'Música':'audio','Vídeo':'video','Biblioteca':'book','Aplicativos':'app','Compactados':'archive','Conversor':'convert'})[t.title];
      if(!kind)return;
      hideMenu();
      if(action==='modulehidden:manage'){moduleRulesDialog(kind);return}
      t.showModuleExcluded=!t.showModuleExcluded;galleryCache.clear();render();command('modulehidden:menu');return;
    }
    if(action.startsWith('module:')){
      const t=current();if(!action.startsWith('module:pref:'))hideMenu();
      if(action.startsWith('module:pref:')){
        const [, ,field,value]=action.split(':');
        if(field==='view'&&['grid','compact','list'].includes(value))t.moduleView=value;
        if(field==='size'&&['large','medium','small'].includes(value))t.moduleSize=value;
        if(field==='sort'&&moduleSortChoices.some(([v])=>v===value))t.moduleSort=value;
        if(field==='ascending')t.moduleAscending=value==='true';
        if(field==='ratio'&&['original','square'].includes(value))t.moduleRatio=value;
        if(field==='hidden')t.moduleHidden=!t.moduleHidden;
        if(field==='names')t.moduleNames=!t.moduleNames;
        t.moduleLimit=80;saveModulePrefs(t);render();moduleVisualMenu(t);return;
      }
      if(action==='module:refresh'){if(t.title==='Aplicativos'&&moduleMode(t)==='Instalados')requestApps(true);else requestModuleIndex(true);render()}
      if(action==='module:metadata'){requestModuleMetadata(t)}
      if(action==='module:hidden'){t.moduleHidden=!t.moduleHidden;saveModulePrefs(t);render()}
      if(action==='module:view'){moduleToggleView(t)}
      if(action==='module:sort'){moduleSortDialog(t)}
      return;
    }
    return moduleCommand(action);
  };

  // Central views for the existing tab and clipboard state. No persistent file copies.
  function windowsDialog(){
    const rows=tabs.map((t,i)=>'<div class="advanced-manager-row'+(t.id===active?' is-current':'')+'"><button class="advanced-manager-name" data-window-open="'+t.id+'">'+icon(labelIcon(t.title))+'<span>'+esc(t.title)+'</span></button><button data-window-up="'+t.id+'" aria-label="Mover para esquerda" '+(i===0?'disabled':'')+'>'+icon('back')+'</button><button data-window-down="'+t.id+'" aria-label="Mover para direita" '+(i===tabs.length-1?'disabled':'')+'>'+icon('chevron')+'</button>'+(t.kind==='home'?'':'<button data-window-close="'+t.id+'" aria-label="Fechar">'+icon('close')+'</button>')+'</div>').join('');
    modal('Gerenciar janelas','<p class="note">'+tabs.length+' janela(s) aberta(s). A janela inicial é preservada.</p><div class="advanced-manager-list">'+rows+'</div><div class="dialog-actions"><button class="action secondary" data-window-new>Nova janela</button><button class="action" data-window-close-others>Fechar outras</button></div>');
    $('modalBody').querySelectorAll('[data-window-open],[data-window-close],[data-window-up],[data-window-down],[data-window-new],[data-window-close-others]').forEach(b=>b.addEventListener('click',windowManagerClick));
  }
  function windowManagerClick(e){
    const b=e.target.closest('button');
    if(!b||b.disabled)return;
    const id=Number(b.dataset.windowOpen||b.dataset.windowClose||b.dataset.windowUp||b.dataset.windowDown);
    if(b.hasAttribute('data-window-open')&&tabs.some(t=>t.id===id)){closeModal();activate(id);return}
    if(b.hasAttribute('data-window-new')){closeModal();command('new');return}
    if(b.hasAttribute('data-window-close-others')){closeModal();for(const t of [...tabs])if(t.id!==active&&t.kind!=='home')closeTab(t.id);render();return}
    if(b.hasAttribute('data-window-close')&&tabs.some(t=>t.id===id&&t.kind!=='home')){closeModal();closeTab(id);windowsDialog();return}
    if(b.hasAttribute('data-window-up')||b.hasAttribute('data-window-down')){
      const i=tabs.findIndex(t=>t.id===id),j=i+(b.hasAttribute('data-window-up')?-1:1);
      if(i>=0&&j>=0&&j<tabs.length){[tabs[i],tabs[j]]=[tabs[j],tabs[i]];render()}windowsDialog();return
    }
  }
  function clipboardDialog(){
    const clip=clipboard;
    if(!clip){modal('Área de transferência','<p class="note">Nenhum item copiado ou recortado.</p><button class="action" data-modal-action="close">OK</button>');return}
    const source=clip.archivePath?displayPath(clip.archivePath)+(clip.archiveFolder?' / '+clip.archiveFolder:''):displayPath(clip.sourcePath||[]);
    const rows=clip.items.slice(0,200).map(([name,type],i)=>'<div class="advanced-manager-row">'+iconFor(type)+'<span class="advanced-manager-name"><span>'+esc(name)+'</span></span><button data-clip-remove="'+i+'" aria-label="Remover da transferência">'+icon('close')+'</button></div>').join('');
    modal('Área de transferência','<p class="note">'+(clip.cut?'Recortar':'Copiar')+' · '+clip.items.length+' item(ns)</p><p class="note">'+esc(source)+'</p><div class="advanced-manager-list">'+rows+'</div>'+(clip.items.length>200?'<p class="note">Primeiros 200 itens. Os demais permanecem na seleção.</p>':'')+'<div class="dialog-actions"><button class="action secondary" data-clip-clear>Limpar</button><button class="action" data-modal-action="close">OK</button></div>');
    $('modalBody').querySelectorAll('[data-clip-remove]').forEach(b=>b.addEventListener('click',()=>{if(clipboard!==clip)return;const i=Number(b.dataset.clipRemove);const items=clip.items.filter((_,j)=>j!==i);clipboard=items.length?{...clip,items}:null;render();clipboardDialog()},{once:true}));
    $('modalBody').querySelector('[data-clip-clear]').addEventListener('click',()=>{if(clipboard===clip){nativePasteSequence++;clipboard=null}closeModal();render();toast('Área de transferência limpa. Nenhum arquivo foi apagado.')},{once:true});
  }
  const managerMainMenu=mainMenu;
  mainMenu=function(){
    managerMainMenu();if(selectionMode)return;
    $('menu').insertAdjacentHTML('beforeend','<button class="submenu-row" data-menu="manager:windows">'+iconLabel('window','Gerenciar janelas')+'</button><button class="submenu-row" data-menu="manager:clipboard">'+iconLabel('paste','Área de transferência'+(clipboard?' ('+clipboard.items.length+')':''))+'</button>');
  };
  function openClassicExplorer(){
    const android=window.PandoraAndroid;
    if(!android){toast('O explorador clássico está disponível apenas no Android.');return}
    let alias=null;
    try{
      const t=current();
      if(t&&Array.isArray(t.path)&&rootNames.has(t.path[0]))alias=t.path[0];
      if(!alias){const r=readNativeRoots();if(r.ok&&r.roots.length)alias=r.roots[0].name}
    }catch(_){}
    if(!alias){toast('Nenhum armazenamento disponível.');return}
    const id='classicExplorer';
    callbacks.set(id,response=>{if(!response.ok)toast(response.message||'Não foi possível abrir o explorador clássico.');});
    try{android.submit(id,'classic',JSON.stringify({path:[alias]}));}
    catch(e){callbacks.delete(id);toast('Falha na comunicação com o Android.');}
  }
  const managerCommand=command;
  command=function(action){if(action==='manager:windows'){windowsDialog();return}if(action==='manager:clipboard'){clipboardDialog();return}if(action==='classic:explorer'){hideMenu();openClassicExplorer();return}return managerCommand(action)};
  // Storage analysis: read-only results, explicit navigation; never auto-delete duplicates.
  let storageScan=null,storageOptions={root:'',mode:'summary',min:100};
  const storageModes=[['summary','Analisar armazenamento'],['large','Arquivos grandes'],['duplicates','Arquivos duplicados'],['empty','Pastas vazias']];
  function stopStorageScan(){
    if(storageScan){callbacks.delete(storageScan.id);storageScan=null;try{android.cancelStorageAnalysis()}catch(_){}}
  }
  function storageAnalysisDialog(){
    stopStorageScan();
    const o=storageOptions;
    modal('Analisador de armazenamento','<div class="advanced-search-form"><label>Armazenamento</label><select id="storageScope"><option value="">Todos</option>'+[...rootNames].map(r=>'<option value="'+esc(r)+'">'+esc(r)+'</option>').join('')+'</select><label>Ferramenta</label><select id="storageMode">'+storageModes.map(([k,v])=>'<option value="'+k+'">'+v+'</option>').join('')+'</select><label id="storageMinLabel">Tamanho mínimo (MiB)</label><input id="storageMin" type="number" min="0" max="1048576" step="1" value="'+o.min+'"><p class="note">A análise é somente leitura. Pastas restritas e caches são ignorados. Duplicados são comparados pelo conteúdo (SHA-256), não pelo nome.</p><button class="action" data-storage-start>Iniciar análise</button></div>');
    $('storageScope').value=o.root;$('storageMode').value=o.mode;
    function sync(){const visible=['large','duplicates'].includes($('storageMode').value);$('storageMin').hidden=!visible;$('storageMinLabel').hidden=!visible}
    $('storageMode').addEventListener('change',()=>{if($('storageMode').value==='duplicates')$('storageMin').value=0;else if($('storageMode').value==='large')$('storageMin').value=100;sync()});sync();
    $('modalBody').querySelector('[data-storage-start]').addEventListener('click',()=>{
      const mode=$('storageMode').value,min=Number($('storageMin').value||0);
      if(!Number.isFinite(min)||min<0||min>1048576){toast('Tamanho inválido.');return}
      storageOptions={root:$('storageScope').value,mode,min};
      runStorageAnalysis();
    });
  }
  function runStorageAnalysis(){
    stopStorageScan();const o={...storageOptions},id=sessionPrefix+(++counter);
    const scan={id};storageScan=scan;
    modal('Analisador de armazenamento','<p class="note" data-storage-wait>Verificando os arquivos acessíveis…</p><button class="action secondary" data-storage-cancel>Cancelar</button>');
    $('modalBody').querySelector('[data-storage-cancel]').addEventListener('click',()=>{stopStorageScan();storageAnalysisDialog()});
    callbacks.set(id,r=>{
      if(storageScan!==scan)return;storageScan=null;
      if(!$('modalBody').querySelector('[data-storage-wait]')||$('modal').classList.contains('hidden'))return;
      if(!r.ok){modal('Analisador de armazenamento','<p class="note">'+esc(r.message||'Análise cancelada ou indisponível.')+'</p><button class="action" data-storage-again>Voltar</button>');$('modalBody').querySelector('[data-storage-again]').onclick=storageAnalysisDialog;return}
      showStorageAnalysis(o,r);
    });
    try{android.submit(id,'storageAnalysis',JSON.stringify({root:o.root,mode:o.mode,minBytes:['large','duplicates'].includes(o.mode)?Math.round(o.min*1048576):0}))}
    catch(_){stopStorageScan();storageAnalysisDialog();toast('Não foi possível iniciar a análise.')}
  }
  function showStorageAnalysis(o,r){
    const locations=[];
    const row=item=>{
      const path=item.path;if(!Array.isArray(path)||path.length<2)return '';
      const i=locations.push(path)-1;
      return '<div class="storage-analysis-row"><div><strong>'+esc(path.slice(-1)[0])+'</strong><small>'+esc(displayPath(path.slice(0,-1)))+'</small></div><span>'+esc(compactBytes(item.size||0))+'</span><button data-storage-locate="'+i+'" aria-label="Localizar">'+icon('folder')+'</button></div>';
    };
    const labels={image:'Imagens',video:'Vídeos',audio:'Áudios',doc:'Documentos',app:'Aplicativos',archive:'Compactados',file:'Outros',text:'Textos'};
    let body='<p class="note">'+Number(r.files||0).toLocaleString('pt-BR')+' arquivo(s) · '+Number(r.directories||0).toLocaleString('pt-BR')+' pasta(s) · '+esc(compactBytes(r.bytes||0))+' analisados.</p>';
    if(r.limited||r.inaccessible)body+='<p class="module-note">Resultado parcial: limites de análise ou pastas inacessíveis. Não representa todo o armazenamento.</p>';
    if(o.mode==='summary')body+=(r.categories||[]).map(c=>'<div class="storage-category"><div><strong>'+esc(labels[c.type]||c.type)+'</strong><span>'+esc(compactBytes(c.bytes))+' · '+c.count+'</span></div><progress max="100" value="'+(r.bytes?100*c.bytes/r.bytes:0)+'"></progress></div>').join('');
    else if(o.mode==='duplicates')body+='<p class="note">Somente grupos com conteúdo verificado. Confira os arquivos antes de qualquer exclusão. Arquivos vazios não são comparados.</p>'+((r.groups||[]).length?r.groups.map((g,i)=>'<section class="storage-duplicate-group"><strong>Grupo '+(i+1)+' · '+esc(compactBytes(g.size))+' por arquivo</strong>'+g.items.map(row).join('')+'</section>').join(''):'<p class="note">Nenhum grupo confirmado nesta análise.</p>');
    else body+=(r.items||[]).length?r.items.map(row).join(''):'<p class="note">Nenhum item encontrado nesta análise.</p>';
    modal(storageModes.find(x=>x[0]===o.mode)[1],'<div class="storage-analysis-results">'+body+'</div><div class="dialog-actions"><button class="action secondary" data-storage-again>Nova análise</button><button class="action" data-modal-action="close">Fechar</button></div>');
    $('modalBody').querySelector('[data-storage-again]').onclick=storageAnalysisDialog;
    $('modalBody').querySelectorAll('[data-storage-locate]').forEach(b=>b.onclick=()=>{
      const path=locations[Number(b.dataset.storageLocate)];if(!path)return;
      closeModal();const folder=path.slice(0,-1);makeTab(folder.slice(-1)[0],folder);selectionMode=true;current().selected.add(path.slice(-1)[0]);render();
    });
  }
  const analysisCloseModal=closeModal;
  closeModal=function(){stopStorageScan();return analysisCloseModal()};
  const analysisCommand=command;
  command=function(action){if(action==='storage:analysis'){storageAnalysisDialog();return}return analysisCommand(action)};
  const analysisMenu=mainMenu;
  mainMenu=function(){analysisMenu();if(!selectionMode)$('menu').insertAdjacentHTML('beforeend','<button class="submenu-row" data-menu="storage:analysis">'+iconLabel('storage','Analisador de armazenamento')+'</button>')};
  // Optional retention, only for the app-owned trash. Disabled by default.
  function retentionDays(){try{return Number(android.trashRetentionDays())||0}catch(_){return 0}}
  let retentionPending=false;
  function runTrashRetention(){
    if(document.hidden||retentionPending||!retentionDays())return;
    const id=sessionPrefix+(++counter);retentionPending=true;
    callbacks.set(id,r=>{retentionPending=false;if(r.completed){invalidateDirectories();render();toast(r.message)}else if(!r.ok)toast(r.message||'Não foi possível limpar a lixeira.')});
    try{android.submit(id,'trashRetention','{}')}catch(_){callbacks.delete(id);retentionPending=false}
  }
  const retentionSettings=window.PandoraStorageSettings;
  window.PandoraStorageSettings=()=>retentionSettings()+settingsGroupStart('trash-retention','trash','Limpeza automática da Lixeira')+'<div class="theme-font-choices">'+[0,7,30,90].map(d=>'<button data-trash-retention="'+d+'" aria-pressed="'+(retentionDays()===d)+'">'+(d?d+' dias':'Desativada')+'</button>').join('')+'</div><p class="note">Ao abrir o Pandora, verifica até uma vez ao dia os itens antigos da Lixeira. A exclusão é definitiva e não pode ser desfeita. Desativada por padrão.</p></div></details>';
  $('pages').addEventListener('click',e=>{
    const button=e.target.closest('[data-trash-retention]');if(!button)return;
    e.preventDefault();e.stopImmediatePropagation();
    const days=Number(button.dataset.trashRetention);if(![0,7,30,90].includes(days))return;
    const save=()=>{try{if(android.setTrashRetentionDays(days)){render();toast(days?'Limpeza automática ativada.':'Limpeza automática desativada.');if(days)runTrashRetention()}else toast('Não foi possível salvar.')}catch(_){toast('Não foi possível salvar.')}};
    if(!days){save();return}
    modal('Limpeza automática da Lixeira','<p class="note">Excluir definitivamente itens da Lixeira com '+days+' dias ou mais? Isso também se aplica aos itens já existentes. Não será possível restaurá-los.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-retention-confirm>Ativar</button></div>');
    $('modalBody').querySelector('[data-retention-confirm]').onclick=()=>{closeModal();save()};
  },true);
  document.addEventListener('visibilitychange',()=>{if(!document.hidden){runTrashRetention();const t=current();if(t&&t.kind==='module'&&t.title==='Aplicativos'&&moduleMode(t)==='Instalados')requestApps(true)}});
  setTimeout(runTrashRetention,1200);
  function isPackageContainer(name){return /\.(apk|xapk|apks)$/i.test(name)}
  function packageActionDialog(name,explore,install,extract,inspect){
    modal('Abrir pacote','<div class="package-summary">'+icon('app')+'<div><strong>'+esc(name)+'</strong><small>'+esc(name.split('.').pop().toUpperCase())+'</small></div></div><div class="archive-option-list package-actions"><button class="action" data-package-choose-install>'+iconLabel('app','Instalar aplicativo')+'</button><button class="action secondary" data-package-explore>'+iconLabel('folder','Explorar conteúdo')+'</button>'+(extract?'<button class="action secondary" data-package-extract>'+iconLabel('extract','Descompactar')+'</button>':'')+(inspect?'<button class="action secondary" data-package-inspect>'+iconLabel('info','Informações do pacote')+'</button>':'')+'<button class="action secondary" data-modal-action="close">Cancelar</button></div>');
    const body=$('modalBody');
    body.querySelector('[data-package-explore]').onclick=()=>{closeModal();explore()};
    body.querySelector('[data-package-choose-install]').onclick=()=>{closeModal();install()};
    if(extract)body.querySelector('[data-package-extract]').onclick=()=>{closeModal();extract()};
    if(inspect)body.querySelector('[data-package-inspect]').onclick=()=>{closeModal();inspect()};
  }
  function packageOpenDialog(name,path){
    const request={path};
    packageActionDialog(name,()=>openZipTab(path,name),()=>packageInstallDialog(name,request),()=>packageExtractDialog(name,request),()=>packageDetailsDialog(name,request));
  }
  function packageExtractDialog(name,request){
    modal('Descompactar pacote','<p>'+esc(name)+'</p><p class="note">Destino: Documents/Pandora/Compactados. O pacote original permanece intacto.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-package-extract-confirm>Descompactar</button></div>');
    $('modalBody').querySelector('[data-package-extract-confirm]').onclick=()=>{if(perform('moduleExtract',{...request,trashOriginal:false},r=>{toast(r.message);render()}))closeModal()};
  }
  function packageInfoMarkup(r){
    const fields=[['Pacote',r.package],['Versão',(r.version||'')+' ('+r.versionCode+')'],['Android mínimo','API '+r.minSdk],['Android alvo','API '+r.targetSdk],['Tamanho',compactBytes(Number(r.fileSize)||0)],['APKs complementares',r.splits],['Arquiteturas',(r.abis||[]).join(', ')||'Sem código nativo declarado']];
    if(r.installedCode!==undefined)fields.push(['Versão instalada',(r.installedVersion||'')+' ('+r.installedCode+')']);
    return '<div class="package-summary">'+icon('app')+'<div><strong>'+esc(r.name||r.package)+'</strong><small>'+esc(r.version||'')+'</small></div></div><div class="package-fields">'+fields.map(([key,value])=>'<div class="property-row"><span>'+esc(key)+'</span><strong>'+esc(String(value))+'</strong></div>').join('')+'</div>'+
      (r.issue?'<p class="package-warning">'+esc(r.issue)+'</p>':'<p class="module-note">Estrutura compatível com o aparelho. O Android ainda verificará as assinaturas e a instalação.</p>')+
      ((r.obb||[]).length?'<p class="package-warning">Contém '+r.obb.length+' arquivo(s) OBB. A instalação automática dos dados OBB não está disponível; use Descompactar. Instalar somente os APKs pode deixar o aplicativo incompleto.</p>':'')+
      ((r.skipped||[]).length?'<p class="module-note">Módulos de arquitetura não selecionados: '+esc(r.skipped.join(', '))+'</p>':'')+
      '<details><summary>APKs internos ('+(r.entries||[]).length+')</summary>'+ (r.entries||[]).map(p=>'<div class="package-part"><strong>'+esc(p.name)+'</strong><small>'+esc(p.split||'Principal')+' · '+esc(compactBytes(Number(p.size)||0))+'</small></div>').join('')+'</details>'+
      ((r.signatures||[]).length?'<details><summary>Certificado SHA-256 do APK</summary>'+(r.signatureSource==='declared'?'<p class="module-note">Certificado declarado no bloco de assinatura; não é uma verificação de integridade. O Android verificará o pacote na instalação.</p>':'')+r.signatures.map(x=>'<p class="package-part">'+esc(x)+'</p>').join('')+'</details>':'')+
      ((r.permissions||[]).length?'<details><summary>Permissões declaradas ('+r.permissions.length+')</summary>'+r.permissions.map(x=>'<p class="package-part">'+esc(x)+'</p>').join('')+'</details>':'');
  }
  function packageDetailsDialog(name,request,install=false){
    if(!perform('packageDetails',request,r=>{
      if(!r.ok){modal('Pacote indisponível','<p>'+esc(name)+'</p><p class="package-warning">'+esc(r.message||'Não foi possível verificar este pacote.')+'</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Fechar</button><button class="action" data-package-extract>Descompactar</button></div>');$('modalBody').querySelector('[data-package-extract]').onclick=()=>packageExtractDialog(name,request);return}
      const hasObb=(r.obb||[]).length>0;
      modal(install?'Confirmar instalação':'Informações do pacote',packageInfoMarkup(r)+(hasObb&&r.installable?'<label class="archive-check"><input type="checkbox" data-package-apk-only> Entendo: instalar somente os APKs, sem os dados OBB.</label>':'')+
        '<div class="dialog-actions"><button class="action secondary" data-package-extract>Descompactar</button><button class="action" data-package-install '+(!r.installable||hasObb?'disabled':'')+'>Instalar</button></div>');
      const body=$('modalBody'),button=body.querySelector('[data-package-install]'),ack=body.querySelector('[data-package-apk-only]');
      body.querySelector('[data-package-extract]').onclick=()=>packageExtractDialog(name,request);
      if(ack)ack.onchange=()=>{button.disabled=!ack.checked||!r.installable};
      button.onclick=()=>{if(button.disabled)return;if(perform('packageInstall',{...request,apkOnly:Boolean(ack&&ack.checked)},result=>{toast(result.message||'Confira a confirmação do Android.')}))closeModal()};
    }))return;
    toast('Verificando manifesto e APKs do pacote…');
  }
  function packageInstallDialog(name,request){packageDetailsDialog(name,request,true)}
  function installedAppDetails(pkg){
    perform('moduleAppDetails',{package:pkg},r=>{
      if(!r.ok){toast(r.message);return}
      const fields=[['Pacote',r.package],['Versão',r.version+' ('+r.versionCode+')'],['Tamanho dos APKs',compactBytes(r.size||0)],['APKs complementares',r.splits],['Android SDK mínimo / alvo',r.minSdk+' / '+r.targetSdk],['Instalação',new Date(r.installedAt).toLocaleString('pt-BR')],['Atualização',new Date(r.updatedAt).toLocaleString('pt-BR')],['Tipo',r.system?'Sistema':'Usuário']];
      const rows=fields.map(([k,v])=>'<p class="note"><strong>'+esc(k)+'</strong><br>'+esc(v)+'</p>').join('');
      const permissions=(r.permissions||[]).map(p=>'<p class="note" style="overflow-wrap:anywhere">'+esc(p.name)+' — '+(p.granted?'Concedida':'Não concedida')+'</p>').join('');
      const signatures=(r.signatures||[]).map(s=>'<p class="note" style="overflow-wrap:anywhere">'+esc(s)+'</p>').join('');
      modal('Informações do aplicativo','<h3>'+esc(r.name)+'</h3><div class="storage-analysis-results">'+rows+'<details><summary>Permissões ('+(r.permissions||[]).length+')</summary>'+permissions+'</details><details><summary>Assinatura SHA-256</summary>'+signatures+'</details></div><div class="dialog-actions"><button class="action secondary" data-app-system>Configurações Android</button><button class="action" data-app-backup>Backup</button></div>');
      $('modalBody').querySelector('[data-app-system]').onclick=()=>{closeModal();perform('moduleAppInfo',{package:pkg},x=>{if(!x.ok)toast(x.message)})};
      $('modalBody').querySelector('[data-app-backup]').onclick=()=>{
        modal('Backup do aplicativo','<p>'+esc(r.name)+'</p><p class="note">Salvar os APKs em Documents/Pandora/Backup de Aplicativos. Dados pessoais, contas e configurações não são incluídos. O aplicativo original será mantido.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-app-backup-confirm>Salvar backup</button></div>');
        $('modalBody').querySelector('[data-app-backup-confirm]').onclick=()=>{closeModal();perform('moduleAppBackup',{package:pkg},x=>{toast(x.message);render()})};
      };
    });
  }
  // Resolve native thumbnail URLs only near the viewport. This also works on
  // Android 10 WebViews that do not implement native lazy image loading.
  window.PandoraDeferredGalleryPreview=f=>isNativeFolder(f.path)&&['image','video'].includes(f.type);
  let galleryThumbState=null;
  const GALLERY_LIVE_THUMBNAILS=320;
  function loadGalleryThumb(img){
    if(!img.hasAttribute('data-gallery-thumb'))return img.dataset.gifStatic||img.getAttribute('src')||'';
    const key=img.dataset.galleryThumb;img.removeAttribute('data-gallery-thumb');
    img.dataset.galleryThumbKey=key;
    let src=img.dataset.galleryThumbUrl||'';
    img.removeAttribute('data-gallery-thumb-url');
    if(!src)try{
      const parts=JSON.parse(key);
      if(Array.isArray(parts)&&parts.length>=2)src=thumbnailFor({path:parts.slice(0,-1),name:parts[parts.length-1]})||'';
    }catch(_){}
    if(!src)return '';
    img.dataset.galleryThumbSource=src;
    if(img.hasAttribute('data-gallery-gif'))img.dataset.gifStatic=src;
    if(!img._pandoraThumbHandlers){
      img._pandoraThumbHandlers=true;
      img.addEventListener('load',()=>{
        if(!img.isConnected||!img.getAttribute('src'))return;
        img.classList.remove('gallery-pending-thumb');
        const cover=img.closest('.gallery-cover');if(cover)cover.classList.add('has-preview');
      });
      img.addEventListener('error',()=>{
        if(!img.getAttribute('src')||gifPlaying.has(img))return;
        img.classList.add('gallery-pending-thumb');
        const cover=img.closest('.gallery-cover');if(cover)cover.classList.remove('has-preview');
      });
    }
    img.src=src;
    return src;
  }
  function releaseGalleryThumb(img){
    if(!img.dataset.galleryThumbSource||!img.dataset.galleryThumbKey)return;
    img.dataset.galleryThumb=img.dataset.galleryThumbKey;
    img.dataset.galleryThumbUrl=img.dataset.galleryThumbSource;
    img.removeAttribute('src');
    img.classList.add('gallery-pending-thumb');
    const cover=img.closest('.gallery-cover');if(cover)cover.classList.remove('has-preview');
  }
  function pruneGalleryThumbs(state){
    // Keep decoded images both on screen and well outside it. Older,
    // distant tiles retain their layout and can reload from the disk cache.
    if(state.loaded.size<=GALLERY_LIVE_THUMBNAILS)return;
    for(const img of state.loaded){
      if(state.loaded.size<=GALLERY_LIVE_THUMBNAILS)break;
      if(state.near.has(img)||gifPlaying.has(img))continue;
      state.loaded.delete(img);releaseGalleryThumb(img);
    }
  }
  function stopGalleryThumbs(){
    const state=galleryThumbState;if(!state)return;
    if(state.observer)state.observer.disconnect();
    if(state.frame)cancelAnimationFrame(state.frame);
    galleryThumbState=null;
  }
  function refreshGalleryThumbnails(){
    const t=current(),page=!document.hidden&&t&&t.kind==='gallery'&&$('pages').querySelector('[data-page="'+t.id+'"]');
    if(!page){stopGalleryThumbs();return}
    if(!galleryThumbState||galleryThumbState.page!==page){
      stopGalleryThumbs();
      const state={page,observer:null,frame:0,observed:new Set(),near:new Set(),queue:new Set(),loaded:new Set()};
      galleryThumbState=state;
      function pump(){
        state.frame=0;if(galleryThumbState!==state)return;let n=0;
        for(const img of state.queue){
          state.queue.delete(img);
          if(!img.isConnected||!img.hasAttribute('data-gallery-thumb'))continue;
          if(loadGalleryThumb(img)){state.loaded.delete(img);state.loaded.add(img)}
          if(++n>=4)break;
        }
        pruneGalleryThumbs(state);schedule();
      }
      function schedule(){if(state.queue.size&&!state.frame)state.frame=requestAnimationFrame(pump)}
      state.schedule=schedule;
      if(typeof IntersectionObserver!=='undefined')state.observer=new IntersectionObserver(entries=>{
        if(galleryThumbState!==state)return;
        for(const entry of entries){
          const img=entry.target;if(!state.observed.has(img))continue;
          if(entry.isIntersecting){state.near.add(img);if(img.hasAttribute('data-gallery-thumb'))state.queue.add(img)}
          else{state.near.delete(img);state.queue.delete(img)}
        }
        pruneGalleryThumbs(state);schedule();
      },{root:page,rootMargin:'400px'});
    }
    const state=galleryThumbState;
    for(const img of state.observed)if(!page.contains(img)){
      if(state.observer)state.observer.unobserve(img);
      state.observed.delete(img);state.near.delete(img);state.queue.delete(img);state.loaded.delete(img);
    }
    for(const img of page.querySelectorAll('[data-gallery-thumb],[data-gallery-thumb-key]')){
      if(state.observed.has(img))continue;
      state.observed.add(img);
      if(img.getAttribute('src')&&img.dataset.galleryThumbSource)state.loaded.add(img);
      if(state.observer)state.observer.observe(img);
      else{state.near.add(img);if(img.hasAttribute('data-gallery-thumb'))state.queue.add(img)}
    }
    state.schedule();
  }
  // GIFs: opt-in, limited to four visible small animations. Offscreen images revert to static cache.
  window.PandoraAnimatedGifSource=path=>{try{return android.galleryGifUrl(JSON.stringify(path))||''}catch(_){return ''}};
  let gifObserver=null,gifVisible=new Set(),gifPlaying=new Map(),gifGeneration=0,gifObservedPage=null,gifObservedNodes=[];
  function refreshGalleryGifs(){
    const t=current(),nextPage=!document.hidden&&t&&t.kind==='gallery'&&$('pages').querySelector('[data-page="'+t.id+'"]');
    const nextNodes=nextPage?Array.from(nextPage.querySelectorAll('[data-gallery-gif]')):[];
    if(gifObserver&&gifObservedPage===nextPage&&gifObservedNodes.length===nextNodes.length&&gifObservedNodes.every((node,i)=>node===nextNodes[i]))return;
    gifObservedPage=nextPage;gifObservedNodes=nextNodes;
    if(gifObserver)gifObserver.disconnect();gifObserver=null;
    const generation=++gifGeneration;
    gifVisible.clear();
    for(const [img,src] of gifPlaying){if(img.isConnected)img.src=src}
    gifPlaying.clear();
    if(document.hidden||((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())!=='gallery'||typeof IntersectionObserver==='undefined')return;
    const page=$('pages').querySelector('[data-page="'+current().id+'"]');
    if(!page)return;
    gifObserver=new IntersectionObserver(entries=>{
      if(generation!==gifGeneration)return;
      for(const e of entries){if(e.isIntersecting)gifVisible.add(e.target);else gifVisible.delete(e.target)}
      for(const [img,src] of gifPlaying)if(!gifVisible.has(img)){img.src=src;gifPlaying.delete(img)}
      for(const img of gifVisible){
        if(gifPlaying.size>=4)break;
        if(gifPlaying.has(img)||img.dataset.gifFailed==='true')continue;
        try{
          const fallback=loadGalleryThumb(img);
          if(!fallback){img.dataset.gifFailed='true';continue}
          const path=JSON.parse(img.dataset.galleryGif),src=window.PandoraAnimatedGifSource(path);
          if(src){gifPlaying.set(img,fallback);img.src=src;
            img.addEventListener('error',()=>{if(gifPlaying.has(img)){gifPlaying.delete(img);img.dataset.gifFailed='true';img.src=fallback}},{once:true});
          }else img.dataset.gifFailed='true';
        }catch(_){img.dataset.gifFailed='true'}
      }
    },{root:page,threshold:.15});
    page.querySelectorAll('[data-gallery-gif]').forEach(img=>gifObserver.observe(img));
  }
  const gifRender=render;
  render=function(...args){const result=gifRender(...args);refreshExplorerThumbs();refreshGalleryThumbnails();refreshGalleryGifs();return result};
  document.addEventListener('visibilitychange',()=>{refreshExplorerThumbs();refreshGalleryThumbnails();refreshGalleryGifs()});
  // Background session mini-player: only visible while service owns a video.
  const videoMini=document.createElement('div');videoMini.className='background-video-mini hidden';videoMini.setAttribute('aria-label','Vídeo em segundo plano');$('normalBottom').before(videoMini);
  let miniSignature='',miniKind='video',miniState={},miniSeeking=false;
  function refreshVideoMini(){
    if(document.hidden)return;let state={};try{state=asJson(android.backgroundVideoStatus())||{};if(!state.active)state=asJson(android.backgroundMusicStatus())||{}}catch(_){}
    miniState=state;miniKind=state.kind==='music'?'music':'video';
    const signature=JSON.stringify([state.active,miniKind,state.title,state.artist,state.playing,state.previous,state.next,state.seekable]);
    if(signature!==miniSignature&&!miniSeeking){
      miniSignature=signature;videoMini.setAttribute('aria-label',miniKind==='music'?'Música em segundo plano':'Vídeo em segundo plano');videoMini.classList.toggle('hidden',!state.active);
      videoMini.innerHTML=state.active?'<div class="mini-transport"><button data-bg-video="open" class="bg-video-title">'+icon(miniKind==='music'?'music':'video')+'<span><strong>'+esc(state.title||'Pandora')+'</strong>'+(state.artist?'<small>'+esc(state.artist)+'</small>':'')+'</span></button>'+
        (miniKind==='music'?'<button data-bg-video="previous" aria-label="Faixa anterior" '+(state.previous?'':'disabled')+'>'+icon('previous')+'</button>':'')+
        '<button data-bg-video="toggle" aria-label="'+(state.playing?'Pausar':'Reproduzir')+'">'+icon(state.playing?'pause':'play')+'</button>'+
        (miniKind==='music'?'<button data-bg-video="next" aria-label="Próxima faixa" '+(state.next?'':'disabled')+'>'+icon('next')+'</button>':'')+
        '<button data-bg-video="stop" aria-label="Encerrar">'+icon('close')+'</button></div>'+
        (miniKind==='music'?'<div class="mini-progress"><small data-mini-time></small><input type="range" min="0" max="1000" value="0" aria-label="Posição da música" '+(state.seekable?'':'disabled')+'><small data-mini-duration></small><small data-mini-sleep></small></div>':''):'';
    }
    const bar=videoMini.querySelector('input[type=range]');if(!bar||miniSeeking)return;
    bar.value=state.duration>0?Math.round(1000*Math.min(state.position,state.duration)/state.duration):0;
    videoMini.querySelector('[data-mini-time]').textContent=fmtDuration(state.position)||'0:00';
    videoMini.querySelector('[data-mini-duration]').textContent=fmtDuration(state.duration)||'—';
    videoMini.querySelector('[data-mini-sleep]').textContent=state.sleepRemaining>0?'Pausa '+Math.ceil(state.sleepRemaining/60000)+' min':'';
  }
  videoMini.addEventListener('pointerdown',e=>{if(e.target.matches('input[type=range]'))miniSeeking=true});
  videoMini.addEventListener('input',e=>{if(e.target.matches('input[type=range]')){miniSeeking=true;videoMini.querySelector('[data-mini-time]').textContent=fmtDuration(Number(e.target.value)*miniState.duration/1000)||'0:00'}});
  videoMini.addEventListener('change',e=>{if(e.target.matches('input[type=range]')){if(miniState.seekable&&miniKind==='music')android.backgroundMusicSeek(Math.round(miniState.duration*Number(e.target.value)/1000));miniSeeking=false}});
  document.addEventListener('pointercancel',()=>{miniSeeking=false});
  document.addEventListener('pointerup',()=>{setTimeout(()=>{miniSeeking=false},150)});
  videoMini.addEventListener('click',e=>{const b=e.target.closest('[data-bg-video]');if(!b)return;const action=b.dataset.bgVideo;if(miniKind==='music'){if(action==='open')android.resumeBackgroundMusic();else android.backgroundMusicControl(action)}else if(action==='open')android.resumeBackgroundVideo();else android.backgroundVideoControl(action)});
  setInterval(refreshVideoMini,1000);document.addEventListener('visibilitychange',()=>{if(!document.hidden){syncVideoHistory();syncMusicHistory();refreshVideoMini();if(current()&&current().title==='Música')render()}});refreshVideoMini();
  const sectionOptions={
    Arquivos:[['format','Mostrar extensão nas miniaturas']],
    Galeria:[['imageOneFingerZoom','Zoom com um dedo'],['imageDismissGesture','Deslizar para cima para fechar']],
    Biblioteca:[['rtl_cbz','Ler quadrinhos da direita para a esquerda']],
    Música:[['musicShuffle','Reprodução aleatória'],['musicBackground','Continuar em segundo plano'],['musicEqualizer','Equalizador ao iniciar a reprodução']],
    Vídeo:[['remember','Retomar posição'],['videoGesturesEnabled','Gestos de reprodução']],
    Conversor:[['jpeg','Qualidade JPEG',['70','80','90','95','100']]],
    Compactados:[['compression','Compressão padrão',['Guardar','Rápido','Standard','Melhor']]]
  };
  const defaults={jpeg:'95',compression:'Standard'};
  function savedOption(key){
    try{return localStorage.getItem('pandora.option.'+key)||defaults[key]}catch(_){return defaults[key]}
  }
  function modulePreferences(title){
    const rows=sectionOptions[title].map(([key,name,items])=>{
      if(items)return '<label class="delete-check">'+name+'<select data-option="'+key+'">'+items.map(item=>'<option '+(savedOption(key)===item?'selected':'')+'>'+item+'</option>').join('')+'</select></label>';
      const checked=key==='format'?showFormatBadge:android.moduleFlag(key);
      return '<label class="delete-check"><input data-option="'+key+'" type="checkbox" '+(checked?'checked':'')+'>'+name+'</label>';
    });
    modal(title,rows.join('')+'<button class="action" data-modal-action="close">Concluído</button>');
  }
  $('modal').addEventListener('change',event=>{
    const control=event.target,key=control.dataset.option;
    if(!key)return;
    if(key==='format')setFormatBadge(control.checked);
    else if(key in defaults)localStorage.setItem('pandora.option.'+key,control.value);
    else android.changeModuleFlag(key,control.checked);
    render();
  });
  const settingsBeforeModules=window.PandoraStorageSettings;
  window.PandoraStorageSettings=()=>settingsBeforeModules()+settingsGroupStart('modules','settings','Módulos')+Object.keys(sectionOptions).map(title=>'<button class="settings-storage-button" data-options-for="'+title+'">'+iconLabel(labelIcon(title),title)+'</button>').join('')+'</div></details>';
  const menuBeforeModules=mainMenu;
  mainMenu=function(){
    menuBeforeModules();
    const t=current(),title=t.kind==='folder'?'Arquivos':t.kind==='gallery'?'Galeria':t.title;
    if(!selectionMode&&sectionOptions[title])$('menu').insertAdjacentHTML('beforeend','<button data-options-for="'+title+'">'+iconLabel('settings','Configurações de '+title)+'</button>');
  };
  document.addEventListener('click',event=>{
    const title=((()=>{var _event$target$closest; return (_event$target$closest = event.target.closest('[data-options-for]')) == null ? void 0 : _event$target$closest.dataset.optionsFor})());
    if(title&&sectionOptions[title]){event.stopImmediatePropagation();modulePreferences(title)}
  },true);

  // Module and app indexes are initialized on first entry, not on startup.
  reconcileOperations();
  setInterval(reconcileOperations,1000);
  setInterval(refreshStorageIndicator,15000);
  document.addEventListener('visibilitychange',()=>{if(!document.hidden)refreshStorageIndicator()});
  document.addEventListener('visibilitychange',()=>{if(!document.hidden)reconcileOperations()});
  // The initial HTML was rendered with demo roots by app.js. Immediately
  // replace it with actual device roots, before the user interacts.
  render();
})();
