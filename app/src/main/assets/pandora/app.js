/* Pandora Android · syntax compatible with the Android 10 stock WebView. */
if(!Element.prototype.replaceChildren){
 Object.defineProperty(Element.prototype,'replaceChildren',{configurable:true,writable:true,value:function(...nodes){
  this.textContent='';
  if(nodes.length)this.append(...nodes);
 }});
}
const $ = id => document.getElementById(id);
const DEMO = Object.create(null);
let tabs=[{id:1,title:'Início',path:[],kind:'home',selected:new Set(),sort:'Nome',ascending:true,list:false}];
let active=1, next=2, selectionMode=false, toastTimer, swStart=null;
const current=()=>tabs.find(t=>t.id===active);
let rangeSelection=null;
let favorites=[];
try{const saved=JSON.parse(localStorage.getItem('pandora.favorites.v1')||'[]');if(Array.isArray(saved))favorites=saved.filter(x=>Array.isArray(x)&&x.length>0&&x.every(p=>typeof p==='string'))}catch(e){}
function saveFavorites(){try{localStorage.setItem('pandora.favorites.v1',JSON.stringify(favorites))}catch(e){}}
function classifiedType(name,type){return PandoraFormats.identify(name,type).type}
function chosenItems(t=current()){return folderItems(t).filter(([n])=>t.selected.has(n)).map(([n,type])=>[n,classifiedType(n,type)])}
function mixedSelection(t=current()){const a=chosenItems(t);return a.some(x=>x[1]==='folder')&&a.some(x=>x[1]!=='folder')}
function folderSelection(){const a=chosenItems();return a.length>0&&a.every(x=>x[1]==='folder')}
function multipleFileSelection(){const a=chosenItems();return a.length>1&&a.every(x=>x[1]!=='folder')}
function sharedSelectionOptions(){return chosenItems().length>0}
function uniformSelection(type,minimum=1){const a=chosenItems();return a.length>=minimum&&a.every(x=>x[1]===type)}
function supportedArchive(name){return /\.(zip|rar|tar|gz|tgz|7z|bz2|tbz2|xz|txz|lzma|tlz|jar|war|rpa|iso|cso|pbp|cbz|cbr|cb7|cbt)$/i.test(String(name||''))}
function archiveOutputName(name){return String(name).replace(/(?:\.tar\.(?:gz|bz2|xz|lzma)|\.[^.]+)$/i,'')}
function selectionActions(t=current()){
 const items=chosenItems(t);if(!items.length)return [];
 const singleFile=items.length===1&&items[0][1]!=='folder',options=[];
 if(items.every(([name,type])=>type==='app'&&PandoraFormats.identify(name,type).installable))options.push(['Instalar','install']);
 if(singleFile)options.push(['Abrir como　›','openas']);
 if(uniformSelection('video',2))options.push(['Reproduzir em sequência','playsequence']);
 if(uniformSelection('audio',2))options.push(['Reproduzir playlist','playlist']);
 if(uniformSelection('image',2))options.push(['Reproduzir slide','slideshow']);
 options.push(['Compartilhar','share']);
 if(items.length)options.push(allChosenFavorites()?['Remover dos favoritos','favoriteRemove']:['Adicionar aos favoritos','favorite']);
 options.push(['Compactar','archiveSelection']);
 if(items.every(([name,type])=>type!=='folder'&&supportedArchive(name))){options.push(['Extrair','extract']);if(singleFile)options.push(['Abrir','openarchive'])}
 if(t.kind==='folder'&&!isTrash(t))options.push(['Etiquetas','tags']);
 options.push(['Esconder do módulo　›','modulehide'],['Propriedades','properties']);return options
}
function displayPath(parts){if(!parts.length)return '/';const root=parts[0]==='Armazenamento interno'?'0':parts[0]==='Cartão SD'?'SD':parts[0];return [root,...parts.slice(1)].join('/')}
function allChosenFavorites(t=current()){
 const items=chosenItems(t);return items.length>0&&items.every(([name])=>favorites.some(path=>pathKey(path)===pathKey([...t.path,name])));
}
function removeChosenFavorites(){
 const t=current();if(!allChosenFavorites(t))return;
 const keys=new Set(chosenItems(t).map(([name])=>pathKey([...t.path,name])));
 favorites=favorites.filter(path=>!keys.has(pathKey(path)));saveFavorites();hideMenu();exitSelection();toast(keys.size+' item(ns) removido(s) dos favoritos.');
}
function addFavorites(){const t=current();let added=0;for(const [name,type] of chosenItems(t)){const path=[...t.path,name];if(!favorites.some(x=>JSON.stringify(x)===JSON.stringify(path))){favorites.push(path);added++}}saveFavorites();hideMenu();exitSelection();toast(added?added+' item(ns) adicionado(s) aos favoritos':'Os itens já estão nos favoritos')}
function allFavoritePaths(paths){const saved=new Set(favorites.map(pathKey)),keys=new Set(paths.map(pathKey));return keys.size>0&&[...keys].every(key=>saved.has(key))}
function toggleFavoritePaths(paths,remove=allFavoritePaths(paths)){
 if(!paths.length)return false;
 const keys=new Set(paths.map(pathKey)),saved=new Set(favorites.map(pathKey));
 if(remove)favorites=favorites.filter(path=>!keys.has(pathKey(path)));
 else for(const path of paths){const key=pathKey(path);if(!saved.has(key)){saved.add(key);favorites.push([...path])}}
 saveFavorites();return remove
}
const fileTagsStorageKey='pandora.file-tags.v1';
const fileTagsLimits={paths:5000,tags:20,length:40,input:1200};
let fileTags={};
try{
 const saved=JSON.parse(localStorage.getItem(fileTagsStorageKey)||'{}');
 if(saved&&typeof saved==='object'&&!Array.isArray(saved))for(const [key,value] of Object.entries(saved).slice(0,fileTagsLimits.paths)){
  if(!Array.isArray(value))continue;
  const tags=normalizeFileTags(value);if(tags.length)fileTags[key]=tags;
 }
}catch(_){}
function normalizeFileTag(value){return typeof value==='string'?value.replace(/\s+/g,' ').trim().slice(0,fileTagsLimits.length):''}
function normalizeFileTags(values){
 const result=[],seen=new Set();if(!Array.isArray(values))return result;
 for(const value of values){
  const tag=normalizeFileTag(value),key=tag.toLocaleLowerCase('pt-BR');
  if(tag&&!seen.has(key)&&result.length<fileTagsLimits.tags){seen.add(key);result.push(tag)}
 }
 return result;
}
function parseFileTags(value){
 if(typeof value!=='string'||value.length>fileTagsLimits.input)return {tags:[],error:'A lista de etiquetas é muito longa.'};
 const tags=[],seen=new Set();
 for(const part of value.split(',')){
  const source=part.replace(/\s+/g,' ').trim();if(!source)continue;
  if(source.length>fileTagsLimits.length)return {tags:[],error:'Cada etiqueta pode ter no máximo 40 caracteres.'};
  const tag=normalizeFileTag(source),key=tag.toLocaleLowerCase('pt-BR');if(seen.has(key))continue;
  if(tags.length>=fileTagsLimits.tags)return {tags:[],error:'Use no máximo 20 etiquetas por item.'};
  seen.add(key);tags.push(tag);
 }
 return {tags};
}
function writeFileTags(next){try{localStorage.setItem(fileTagsStorageKey,JSON.stringify(next));fileTags=next;return true}catch(_){toast('Não foi possível salvar as etiquetas locais.');return false}}
function tagsFor(path){return Array.isArray(path)&&path.length?normalizeFileTags(fileTags[pathKey(path)]||[]):[]}
function commonTagsFor(paths){
 if(!Array.isArray(paths)||!paths.length)return [];
 const sets=paths.map(path=>new Set(tagsFor(path).map(tag=>tag.toLocaleLowerCase('pt-BR'))));
 return tagsFor(paths[0]).filter(tag=>sets.every(set=>set.has(tag.toLocaleLowerCase('pt-BR'))));
}
function tagSummary(paths){const tags=commonTagsFor(paths);return tags.length?tags.join(', '):paths.length>1?'Diferentes ou nenhuma':'Nenhuma'}
function setTagsForPaths(paths,tags){
 const valid=(paths||[]).filter(path=>Array.isArray(path)&&path.length&&path[0]!=='Lixeira');
 if(!valid.length){toast('Selecione um item fora da Lixeira.');return false}
 const normalized=normalizeFileTags(tags),next={...fileTags};
 for(const path of valid){const key=pathKey(path);if(normalized.length)next[key]=[...normalized];else delete next[key]}
 if(Object.keys(next).length>fileTagsLimits.paths){toast('Limite de itens com etiquetas atingido.');return false}
 return writeFileTags(next);
}
function remapFileTags(remap){
 const next={};
 for(const [key,tags] of Object.entries(fileTags)){
  let path;try{path=JSON.parse(key)}catch(_){next[key]=normalizeFileTags((next[key]||[]).concat(tags));continue}
  const target=pathKey(remap(path));next[target]=normalizeFileTags((next[target]||[]).concat(tags));
 }
 return writeFileTags(next);
}
function fileTagBadge(path){
 const tags=tagsFor(path);if(!tags.length)return '';
 const label=tags[0]+(tags.length>1?' +'+(tags.length-1):'');
 return '<span class="file-tag-badge" title="Etiquetas: '+esc(tags.join(', '))+'">'+icon('star')+esc(label)+'</span>';
}
let fileTagsContext=null;
function tagsDialog(paths){
 const valid=(paths||[]).filter(path=>Array.isArray(path)&&path.length&&path[0]!=='Lixeira');
 if(!valid.length){toast('Selecione um item fora da Lixeira.');return}
 fileTagsContext={paths:valid.map(path=>[...path]),tabId:current().id};
 const initial=commonTagsFor(valid).join(', ');
 modal('Etiquetas','<div class="file-tags-form"><p class="note">Etiquetas locais do Pandora. Não alteram os nomes nem o conteúdo dos arquivos.</p><label for="fileTagsInput">Etiquetas separadas por vírgula</label><textarea id="fileTagsInput" rows="3" maxlength="'+fileTagsLimits.input+'" placeholder="Ex.: viagem, importante, 2026">'+esc(initial)+'</textarea><p class="note">Ao salvar, a lista substitui as etiquetas dos '+valid.length+' item(ns) selecionado(s). Deixe vazio para remover.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-confirm-tags>Salvar</button></div></div>');
}
function applyFileTags(){
 const context=fileTagsContext;if(!context||current().id!==context.tabId)return;
 const input=$('fileTagsInput');if(!input)return;
 const parsed=parseFileTags(input.value);if(parsed.error){toast(parsed.error);input.focus();return}
 if(!setTagsForPaths(context.paths,parsed.tags))return;
 fileTagsContext=null;closeModal();if(selectionMode)exitSelection();else render();toast(parsed.tags.length?'Etiquetas salvas.':'Etiquetas removidas.');
}
function favoriteType(path,parents=null){if(path.length===1)return 'folder';const parent=path.slice(0,-1),name=path.slice(-1)[0];if(!parents){const row=itemsAt(parent).find(x=>x[0]===name);return row?row[1]:null}const key=pathKey(parent);if(!parents.has(key))parents.set(key,new Map(itemsAt(parent)));return parents.get(key).get(name)||null}
function favoriteHTML(){const parents=new Map();return favorites.length?'<div class="favorite-list">'+favorites.map((path,i)=>{const type=favoriteType(path,parents);return '<div class="favorite-row"><button data-favorite-open="'+i+'" data-favorite-key="'+esc(pathKey(path))+'" class="favorite-open" aria-pressed="false">'+'<span class="favorite-preview">'+iconFor(type||'file')+(type?thumbnailFormatBadge(type,path.slice(-1)[0]):'')+'</span><span><strong>'+esc(path.slice(-1)[0])+'</strong>'+fileTagBadge(path)+'<small>'+esc(displayPath(path)+(type?'':' · Indisponível'))+'</small></span></button><button data-favorite-remove="'+i+'" class="favorite-remove" aria-label="Remover dos favoritos">'+icon('close')+'</button></div>'}).join('')+'</div>':'<p class="empty-message">Nenhum favorito. Selecione uma pasta ou arquivo e use Adicionar aos favoritos.</p>'}


const defaultPrefs={view:'grade',size:'medium',sort:'Nome',ascending:true,hidden:false};
const pandoraThemes=[{"id":"light","label":"Claro","colors":["#f3ede3","#fff9f0","#382e25","#8c7254"]},{"id":"dark","label":"Preto e dourado","colors":["#090a0c","#191b1e","#f5f3ed","#eac16d"]},{"id":"graphite","label":"Grafite","colors":["#17191d","#252930","#edf0f5","#aebcd2"]},{"id":"ocean","label":"Oceano","colors":["#10242f","#193746","#e2f2fa","#82c9e9"]},{"id":"forest","label":"Floresta","colors":["#1a2821","#283d31","#e4f2e7","#a4d4ad"]},{"id":"vibe","label":"Vibe preto e dourado","colors":["#121212","#24221D","#E8E0D0","#C6A45E"]}];
let pandoraTheme='dark';
const systemThemeQuery=typeof matchMedia==='function'?matchMedia('(prefers-color-scheme: dark)'):null;
try{const saved=localStorage.getItem('pandora.theme.v1');if(saved==='system'||pandoraThemes.some(t=>t.id===saved))pandoraTheme=saved}catch(_){}
function resolvedTheme(){if(pandoraTheme!=='system')return pandoraTheme;try{const value=((()=>{var _window$PandoraAndroi; return (_window$PandoraAndroi = window.PandoraAndroid) == null ? void 0 : _window$PandoraAndroi.systemTheme()})());if(value==='light'||value==='dark')return value}catch(_){}return (systemThemeQuery == null ? void 0 : systemThemeQuery.matches)?'dark':'light'}
function setPandoraTheme(value){
 pandoraTheme=value==='system'||pandoraThemes.some(t=>t.id===value)?value:'dark';
 const effective=resolvedTheme();document.documentElement.dataset.theme=effective;
 const colors=pandoraThemes.find(t=>t.id===effective).colors;
 ((()=>{var _document$querySelect; return (_document$querySelect = document.querySelector('meta[name="theme-color"]')) == null ? void 0 : _document$querySelect.setAttribute('content', colors[0])})());
 try{localStorage.setItem('pandora.theme.v1',pandoraTheme)}catch(_){}
 try{((()=>{var _window$PandoraAndroi; return (_window$PandoraAndroi = window.PandoraAndroid) == null ? void 0 : _window$PandoraAndroi.setViewerTheme(pandoraTheme)})())}catch(_){}
}
setPandoraTheme(pandoraTheme);
window.PandoraSystemThemeChanged=()=>{if(pandoraTheme==='system')setPandoraTheme('system')};
if((systemThemeQuery == null ? void 0 : systemThemeQuery.addEventListener))systemThemeQuery.addEventListener('change',window.PandoraSystemThemeChanged);else (systemThemeQuery == null ? void 0 : systemThemeQuery.addListener(window.PandoraSystemThemeChanged));
const textScaleKey='pandora.ui.textscale.v1';
let pandoraTextScale='normal';
try{const saved=localStorage.getItem(textScaleKey);if(['tiny','small','normal','large','larger'].includes(saved))pandoraTextScale=saved}catch(_){}
function setTextScale(value){pandoraTextScale=['tiny','small','normal','large','larger'].includes(value)?value:'normal';document.documentElement.dataset.textScale=pandoraTextScale;try{localStorage.setItem(textScaleKey,pandoraTextScale)}catch(_){}try{((()=>{var _window$PandoraAndroi; return (_window$PandoraAndroi = window.PandoraAndroid) == null ? void 0 : _window$PandoraAndroi.setUiTextScale(pandoraTextScale)})())}catch(_){}}
setTextScale(pandoraTextScale);
const formatBadgeKey='pandora.thumbnail.format.v1';
let showFormatBadge=false;
try{showFormatBadge=localStorage.getItem(formatBadgeKey)==='true'}catch(_){}
function setFormatBadge(value){showFormatBadge=!!value;document.documentElement.dataset.formatBadge=String(showFormatBadge);try{localStorage.setItem(formatBadgeKey,String(showFormatBadge))}catch(_){}}
document.documentElement.dataset.formatBadge=String(showFormatBadge);
const settingsExpanded=new Set();
function settingsGroupStart(id,glyph,label){return '<details class="settings-section settings-disclosure" data-settings-group="'+esc(id)+'"'+(settingsExpanded.has(id)?' open':'')+'><summary>'+iconLabel(glyph,esc(label))+icon('chevron')+'</summary><div class="settings-group-body">'}
function settingsContentHTML(){return '<div class="tool-page settings-page">'+(typeof window.PandoraStorageSettings==='function'?window.PandoraStorageSettings():'')+settingsGroupStart('appearance','eye','Aparência')+'<div class="theme-choice" role="radiogroup" aria-label="Tema"><button data-app-theme="system" role="radio" aria-checked="'+(pandoraTheme==='system')+'">'+icon(pandoraTheme==='system'?'check':'unchecked')+'<span>Automático (sistema)</span>'+icon('settings')+'</button>'+pandoraThemes.map(t=>'<button data-app-theme="'+t.id+'" role="radio" aria-checked="'+(pandoraTheme===t.id)+'">'+icon(pandoraTheme===t.id?'check':'unchecked')+'<span>'+esc(t.label)+'</span><span class="theme-swatches" aria-hidden="true">'+t.colors.map(color=>'<i style="background:'+color+'"></i>').join('')+'</span></button>').join('')+'</div></div></details>'+settingsGroupStart('font','text','Tamanho do texto')+'<div class="appearance-font"><div class="theme-font-choices" role="group" aria-label="Tamanho do texto">'+[['tiny','Extra pequena'],['small','Pequena'],['normal','Padrão'],['large','Grande'],['larger','Extra grande']].map(([v,l])=>'<button data-ui-text-scale="'+v+'" aria-pressed="'+(pandoraTextScale===v)+'">'+esc(l)+'</button>').join('')+'</div><p class="note">Ajusta a interface sem alterar o zoom das mídias.</p></div></div></details>'+settingsGroupStart('thumbnails','image','Miniaturas')+'<button class="settings-toggle" data-format-badge-toggle role="switch" aria-checked="'+showFormatBadge+'">'+icon(showFormatBadge?'check':'unchecked')+'<span>Exibir formato do arquivo na miniatura<small>Identifica a extensão no canto inferior esquerdo.</small></span></button></div></details></div>'}
function settingsHTML(){return settingsContentHTML()}
$('pages').addEventListener('click',e=>{
 const summary=e.target.closest('summary');
 const group=(summary == null ? void 0 : summary.parentElement);
 if(!(group == null ? void 0 : group.matches('[data-settings-group]')))return;
 e.preventDefault();group.open=!group.open;
 if(group.open)settingsExpanded.add(group.dataset.settingsGroup);else settingsExpanded.delete(group.dataset.settingsGroup);
});
let globalPrefs={...defaultPrefs},applyAll=false,folderPrefs={},clipboard=null;
// Persist file-view choices, including hidden files, across app restarts.
try{
 const saved=JSON.parse(localStorage.getItem('pandora.explorer.preferences.v2')||'null');
 if(saved&&typeof saved==='object'){
  if(saved.global&&typeof saved.global==='object')globalPrefs={...defaultPrefs,...saved.global};
  if(saved.folders&&typeof saved.folders==='object'&&!Array.isArray(saved.folders))
   folderPrefs=Object.fromEntries(Object.entries(saved.folders).slice(0,300).map(([p,v])=>[p,{...defaultPrefs,...v}]));
  applyAll=saved.applyAll===true;
 }
}catch(e){}
function saveExplorerPrefs(){
 try{localStorage.setItem('pandora.explorer.preferences.v2',
  JSON.stringify({global:globalPrefs,applyAll,folders:folderPrefs}))}catch(e){}
}
const key=t=>t.path.join('/');
function prefs(t){return t.kind==='gallery'?galleryPrefs(t):applyAll?globalPrefs:(folderPrefs[key(t)]||globalPrefs)}
function setPref(k,v){const t=current();if(rangeSelection)rangeSelection.anchor=null;if(t.kind==='gallery'){setGalleryPref(t,k,v);render();visualMenu();return}if(applyAll)globalPrefs[k]=v;else folderPrefs[key(t)]={...prefs(t),[k]:v};saveExplorerPrefs();render();visualMenu()}
function rangeNames(names,first,last){
 const a=names.indexOf(first),b=names.indexOf(last);
 return a<0||b<0?[]:names.slice(Math.min(a,b),Math.max(a,b)+1);
}
function galleryAlbumMode(t){return t.kind==='gallery'&&selectionMode&&t.gallerySelectionKind==='album';}
function pathSelectionMode(t){return t.kind==='favorites'||galleryAlbumMode(t);}
function selectionLocation(t){return JSON.stringify([t.id,t.kind,t.path,t.archive&&t.archive.folder,t.moduleMode,t.moduleGroup,t.conversion,galleryAlbumMode(t)]);}
function rebuildSelectionModel(t){const rows=t.kind==='favorites'?favorites.map(path=>({path,name:path.slice(-1)[0]})):t.kind==='gallery'?(galleryAlbumMode(t)?t._galleryVisibleAlbums||[]:t._galleryVisibleMedia||[]):t.kind==='module'?(t._moduleSelectionRows||[]):['folder','archive'].includes(t.kind)?itemList(t):[];const key=pathSelectionMode(t)||t.kind==='module'?r=>pathKey(r.path):t.kind==='gallery'?galleryFileKey:r=>r.name;const keys=rows.map(key);t._selectionModel={location:selectionLocation(t),keys,rows,byKey:new Map(rows.map((r,i)=>[keys[i],r])),order:new Map(keys.map((k,i)=>[k,i]))};return t._selectionModel;}
function selectionModel(t){const m=t._selectionModel;return m&&m.location===selectionLocation(t)?m:rebuildSelectionModel(t);}
function selectionKeys(t){return selectionModel(t).keys;}
function selectionMixed(t){let folders=false,files=false;const byKey=selectionModel(t).byKey;for(const key of t.selected){const item=byKey.get(key);if(!item)continue;if(item.type==='folder')folders=true;else files=true;if(folders&&files)return true;}return false;}
function rangeActive(t){return !!(selectionMode&&rangeSelection&&rangeSelection.location===selectionLocation(t));}
function rangeLabel(t){return rangeActive(t)?'Desativar seleção por intervalo':'Selecionar por intervalo';}
function selectRangeTap(t,name){
 if(!rangeActive(t))return false;
 const state=rangeSelection;
 if(state.anchor===null){state.anchor=name;t.selected.add(name);toast('Agora selecione o último item do intervalo.');return true}
 const names=selectionKeys(t),picked=rangeNames(names,state.anchor,name);
 if(!picked.length){state.anchor=name;t.selected.add(name);toast('A lista mudou. Selecione o último item novamente.');return true}
 picked.forEach(n=>t.selected.add(n));state.anchor=null;
 toast(picked.length+' item(ns) no intervalo. Selecione outro início ou desative o modo.');return true;
}
function exitSelection(refresh=true){const t=current(),reload=refresh||!!(t.gallerySelectionQuery||t.moduleSelectionQuery);t.selected.clear();delete t.gallerySelectionQuery;delete t.gallerySelectionKind;delete t.moduleSelectionQuery;selectionMode=false;rangeSelection=null;if(reload)render();else refreshSelection(t);}
function meta(name,type,path){let hash=[...name].reduce((a,c)=>(a*31+c.charCodeAt(0))>>>0,0);const local=path?galleryLocalFiles.get(pathKey([...path,name])):null;const date=(local == null ? void 0 : local.lastModified)||Date.UTC(2025,0,1)+hash%31536000000;return {size:type==='folder'?0:((()=>{var _local$size; return (_local$size = local == null ? void 0 : local.size) != null ? _local$size : 1000 + hash % 18000000})()),date,created:local?null:date-86400000*(1+hash%7),modified:date}}
const folderOverrides=new Map();
const pathKey=path=>JSON.stringify(path);
function itemsAt(path){return folderOverrides.get(pathKey(path))||DEMO[path.slice(-1)[0]]||[]}
function folderItems(t){return itemsAt(t.path)}
/* Biblioteca única de ícones Pandora — SVG locais, sem dependências. */
const ICONS={layers:'<path d="m12 3 9 5-9 5-9-5 9-5zM3 12l9 5 9-5M3 16l9 5 9-5"/>',vector:'<path d="M5 19 19 5M8 3h8l5 5-5 8-8 5-5-5 5-8z"/><circle cx="12" cy="12" r="1.5"/>',wave:'<path d="M3 12h2l2-5 3 10 3-14 3 18 2-9h3"/>',film:'<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 4v16M17 4v16M3 9h4M3 15h4M17 9h4M17 15h4"/>',sheet:'<rect x="4" y="3" width="16" height="18" rx="2"/><path d="M4 9h16M4 15h16M10 9v12"/>',code:'<path d="m8 7-5 5 5 5m8-10 5 5-5 5M14 4l-4 16"/>',refresh:'<path d="M20 11a8 8 0 1 0-2 6M20 4v7h-7"/>',artist:'<circle cx="12" cy="8" r="3"/><path d="M5 21v-3a7 7 0 0 1 14 0v3"/>',album:'<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2"/>',genre:'<path d="M4 4h9l7 7-9 9-7-7z"/><circle cx="8" cy="8" r="1"/>',rotatecw:'<path d="M20 7v6h-6M20 13a8 8 0 1 0-2 5"/>',rotateccw:'<path d="M4 7v6h6M4 13a8 8 0 1 1 2 5"/>',printer:'<path d="M7 8V3h10v5M7 17H4V8h16v9h-3M7 14h10v7H7zM16 11h1"/>',
 names:'<path d="M4 5h16M12 5v14M8 19h8M4 5v3M20 5v3"/>',
 namesoff:'<path d="M4 5h16M12 5v5m0 5v4M8 19h8M3 3l18 18"/>',
 squarecrop:'<rect x="4" y="4" width="16" height="16" rx="2"/><path d="M4 9V4h5m6 16h5v-5"/>',
 originalratio:'<rect x="3" y="6" width="18" height="12" rx="2"/><path d="M7 10h10m-10 4h6"/>',
 pause:'<path d="M9 5v14M15 5v14"/>',
camera:'<path d="M4 7h4l2-3h4l2 3h4v13H4z"/><circle cx="12" cy="13" r="4"/>',filter:'<path d="M3 5h18l-7 8v6l-4 2v-8z"/>',
 arrowright:'<path d="M4 12h16m-7-7 7 7-7 7"/>',
 open:'<path d="M13 4h7v7m0-7-11 11M20 14v6H4V4h6"/>',
 extract:'<rect x="4" y="3" width="16" height="8" rx="2"/><path d="M12 4v13m-4-4 4 4 4-4M4 17v4h16v-4"/>',
 install:'<path d="M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5"/>',
 play:'<path d="m8 4 12 8-12 8z"/>',
 playlist:'<path d="M3 5h18M3 10h18M3 15h9m3 0 6 4-6 4z"/>',
 slides:'<rect x="3" y="4" width="18" height="15" rx="2"/><path d="m9 8 7 4-7 4zM8 22h8"/>',
 previous:'<path d="M6 5v14m13-14-10 7 10 7z"/>',
 next:'<path d="M18 5v14M5 5l10 7-10 7z"/>',
 restore:'<path d="M3 11a9 9 0 1 1 3 7M3 4v7h7"/><path d="m9 12 3-3 3 3m-3-3v7"/>',
 usb:'<rect x="7" y="8" width="10" height="13" rx="2"/><path d="M9 8V3h6v5M11 5v1m2-1v1M10 17h4"/>',
 star:'<path d="m12 3 2.8 5.8 6.4.9-4.6 4.5 1.1 6.4-5.7-3-5.7 3 1.1-6.4L2.8 9.7l6.4-.9z"/>',
 share:'<circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 10.5 6.8-4m-6.8 7 6.8 4"/>',
 files:'<path d="M4 7h10l4 4v10H4zM14 7v5h4M8 3h9l4 4v10"/>',
 lock:'<rect x="4" y="10" width="16" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3M12 14v3"/>',

 back:'<path d="m12 19-7-7 7-7M5 12h14"/>',chevron:'<path d="m9 18 6-6-6-6"/>',close:'<path d="m18 6-12 12M6 6l12 12"/>',
 search:'<circle cx="11" cy="11" r="7"/><path d="m16 16 4 4"/>',more:'<circle cx="12" cy="5" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="12" cy="19" r="1"/>',
 plus:'<path d="M12 5v14M5 12h14"/>',window:'<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M3 9h18M8 14h8m-4-4v8"/>',
 home:'<path d="m3 10 9-7 9 7v10H3zM9 20v-7h6v7"/>',folder:'<path d="M3 7a2 2 0 0 1 2-2h5l2 2h7a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
 file:'<path d="M6 3h8l4 4v14H6zM14 3v5h5"/>',text:'<path d="M6 3h8l4 4v14H6zM14 3v5h5M9 12h6M9 16h6"/>',
 storage:'<rect x="3" y="5" width="18" height="14" rx="3"/><path d="M3 14h18M7 16.5h.01M10 16.5h.01"/>',sd:'<path d="M7 3h10l4 4v14H4V6zM8 3v6m4-6v6m4-6v6"/>',
 music:'<path d="M9 18V5l12-2v13M9 9l12-2"/><ellipse cx="6" cy="18" rx="3" ry="2"/><ellipse cx="18" cy="16" rx="3" ry="2"/>',
 video:'<rect x="3" y="5" width="18" height="14" rx="2"/><path d="m10 9 5 3-5 3z"/>',
 image:'<rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8" cy="8" r="1.5"/><path d="m3 17 5-5 4 4 4-6 5 6"/>',
 books:'<rect x="3" y="4" width="5" height="16" rx="1"/><rect x="9" y="4" width="5" height="16" rx="1"/><path d="m16 5 4-1 4 15-4 1z"/>',
 convert:'<path d="M4 7h16m-4-4 4 4-4 4M20 17H4m4-4-4 4 4 4"/>',
 app:'<rect x="3" y="3" width="18" height="18" rx="4"/><path d="M8 8h3v3H8zM13 8h3v3h-3zM8 13h3v3H8zM13 13h3v3h-3z"/>',
 archive:'<rect x="5" y="3" width="14" height="18" rx="2"/><path d="M12 3v3m0 2v3m0 2v3m-2 2h4"/>',
 cloud:'<path d="M7 19a5 5 0 1 1-1-10 6 6 0 0 1 11-2 5 5 0 0 1 0 12z"/>',
 backup:'<path d="M7 19a5 5 0 1 1-1-10 6 6 0 0 1 11-2 5 5 0 0 1 0 12M12 20v-9m-4 4 4-4 4 4"/>',
 trash:'<path d="M4 7h16M9 7V4h6v3M6 7l1 14h10l1-14M10 10v7m4-7v7"/>',
 settings:'<path d="m10 3-.6 3-2 .9-2.5-1.5-2 3.4 2.2 2v2.4l-2.2 2 2 3.4 2.5-1.5 2 .9.6 3h4l.6-3 2-.9 2.5 1.5 2-3.4-2.2-2v-2.4l2.2-2-2-3.4-2.5 1.5-2-.9-.6-3z"/><circle cx="12" cy="12" r="3"/>',
 utilities:'<rect x="3" y="3" width="18" height="18" rx="2"/><path d="M9 3v18m6-18v18M3 9h18M3 15h18"/>',
 grid:'<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/>',
 compact:'<path d="M3 5h7v4H3zM14 5h7v4h-7zM3 13h7v4H3zM14 13h7v4h-7z"/>',
 list:'<path d="M8 5h13M8 12h13M8 19h13M3 5h1M3 12h1M3 19h1"/>',
 large:'<rect x="3" y="3" width="18" height="18" rx="2"/>',medium:'<rect x="5" y="5" width="14" height="14" rx="2"/>',small:'<rect x="8" y="8" width="8" height="8" rx="1"/>',
 name:'<path d="m3 17 5-12 5 12M5 13h6M15 5h6l-6 12h6"/>',type:'<circle cx="7" cy="7" r="4"/><path d="M13 13h8v8h-8z"/>',
 size:'<path d="M4 19 19 4l2 2L6 21zM8 15l2 2m2-6 2 2m2-6 2 2"/>',
 date:'<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M7 3v4m10-4v4M3 10h18M8 14h2m4 0h2m-8 3h2"/>',
 asc:'<path d="M8 20V4m-5 5 5-5 5 5M15 6h6m-6 5h4m-4 5h2"/>',desc:'<path d="M8 4v16m-5-5 5 5 5-5M15 6h2m-2 5h4m-4 5h6"/>',
 sort:'<path d="M7 4v16m-4-4 4 4 4-4M17 20V4m-4 4 4-4 4 4"/>',
 eye:'<path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>',
 check:'<rect x="3" y="3" width="18" height="18" rx="2"/><path d="m7 12 3 3 7-7"/>',unchecked:'<rect x="3" y="3" width="18" height="18" rx="2"/>',
 copy:'<rect x="8" y="8" width="13" height="13" rx="2"/><path d="M16 8V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h3"/>',
 cut:'<circle cx="6" cy="6" r="3"/><circle cx="6" cy="18" r="3"/><path d="m8 8 12 12M8 16 20 4"/>',
 edit:'<path d="m4 16 12-12 4 4L8 20H4zM13 7l4 4"/>',
 paste:'<rect x="5" y="5" width="14" height="16" rx="2"/><rect x="9" y="3" width="6" height="4" rx="1"/><path d="M8 12h8M8 16h8"/>',
 save:'<path d="M4 3h13l3 3v15H4zM8 3v6h8V3M8 21v-7h8v7"/>',
 info:'<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7h.01"/>'
};
function icon(name){return '<svg class="p-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+(ICONS[name]||ICONS.file)+'</svg>'}
const shortcutIcons={'imagens':'image','documentos':'text','pendrive usb':'usb','favoritos':'star','música':'music','vídeos':'video','galeria':'image','biblioteca':'books','conversor':'convert','aplicativo':'app','compactar descompactar':'archive','nuvens':'cloud','lixeira':'trash','backup':'backup','config.':'settings','configurações':'settings','utilidades':'utilities','armazenamento interno':'storage','cartão sd':'sd','compactar / descompactar':'archive','início':'home','aplicativos':'app','vídeo':'video','compactados':'archive','nuvem':'cloud'};
const actionIcons={'favoriteRemove':'star','viewOnly':'filter','modulehide':'eye','modulehidden':'eye','modulehidden:manage':'restore','modulehide:gallery':'image','modulehide:video':'video','modulehide:audio':'music','modulehide:book':'books','modulehide:app':'app','modulehide:convert':'convert','modulehide:archive':'archive','module:refresh':'refresh','module:hidden':'eye','module:sort':'sort','module:metadata':'info','module:view':'eye','saf:authorize':'folder','openas:pdf':'text','openas:cbz':'books','openas:hex':'file','galleryslide':'slides','galleryfilter':'filter','gallerycreate':'folder','galleryhidden':'eye','selectextension':'check','selectrange':'check','selectoptions':'check','openas':'open','openas:text':'text','openas:audio':'music','openas:video':'video','openas:image':'image','openas:other':'file','extract':'extract','openarchive':'open','install':'install','playsequence':'play','playlist':'playlist','slideshow':'slides','restore':'restore','emptytrash':'trash','trashproperties':'info','share':'share','favorite':'star','tags':'edit','foldertags':'edit','archiveSelection':'archive','properties':'info','new':'window','newmenu':'plus','main':'back','visual':'eye','select':'check','selectall':'check','selecttoggle':'check','selectinvert':'sort','selectclear':'close','settings':'settings','create:folder':'folder','create:text':'text','create:file':'file','copy':'copy','cut':'cut','delete':'trash','rename':'edit','paste':'paste','cancelpaste':'close'};
Object.assign(actionIcons,{'zip:extract':'extract','zip:copy':'copy','zip:cut':'cut','zip:delete':'trash','zip:rename':'edit','zip:install':'install','zip:mkdir':'folder','zip:encoding':'names','zip:unlock':'lock','zip:paste':'paste','zip:properties':'info','zip:search':'search','zip:verify':'check','zip:refresh':'refresh','zip:close':'close','explorer:refresh':'refresh','openas:docx':'text','openas:epub':'books','openas:fb2':'books','galleryselected:info':'info','galleryselected:locate':'folder','galleryselected:play':'play','galleryselected:slide':'slides','galleryselected:copy':'copy','galleryselected:cut':'cut','galleryselected:rename':'edit','galleryselected:share':'share','galleryselected:delete':'trash','galleryselected:favorite':'star','galleryselected:unfavorite':'star','galleryselected:tags':'edit','pathselected:tags':'edit','module:selected:tags':'edit'});
const prefIcons={'Modificação':'date',grade:'grid',compactar:'compact',lista:'list',large:'large',medium:'medium',small:'small',Nome:'name',Tipo:'type',Tamanho:'size',Data:'date',true:'asc',false:'desc'};
function labelIcon(key){return shortcutIcons[String(key).toLocaleLowerCase('pt-BR')]||'folder'}
const deferredUiLabels=new Set(['nuvem','nuvens','editor de vídeo','editor de texto','armazenamento em nuvem']);
function uiItemHidden(label){return deferredUiLabels.has(String(label).toLocaleLowerCase('pt-BR'))}
function nativeOperationsAvailable(){return typeof window.PandoraNativeResult==='function'}
function nativeOperationUnavailable(message){if(nativeOperationsAvailable())return false;toast(message);return true}
function iconLabel(name,label){return icon(name)+'<span>'+label+'</span>'}
const searchIcon=icon('search');
const esc=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
function makeTab(title,path,kind='folder'){
 hideMenu();clearSearch();
 const existing=tabs.find(t=>t.kind===kind&&pathKey(t.path)===pathKey(path)&&(kind!=='gallery'||t.title===title));
 if(existing){activate(existing.id);return;}((()=>{var _current; return (_current = current()) == null ? void 0 : _current.selected.clear()})());selectionMode=false;rangeSelection=null;
 const tab={id:next++,origin:active,title,path:[...path],kind,selected:new Set(),sort:'Nome',ascending:true,list:false};tabs.push(tab);active=tab.id;render();
}
function activate(id){if(!tabs.some(t=>t.id===id))return;((()=>{var _current; return (_current = current()) == null ? void 0 : _current.selected.clear()})());active=id;selectionMode=false;rangeSelection=null;clearSearch();render()}
function closeTab(id){if(!tabs.some(t=>t.id===id))return;if(tabs.length===1){tabs=[{id:next++,title:'Início',path:[],kind:'home',selected:new Set(),sort:'Nome',ascending:true,list:false}];active=tabs[0].id}
 else{const i=tabs.findIndex(t=>t.id===id);tabs.splice(i,1);if(active===id)active=tabs[Math.min(i,tabs.length-1)].id}
 selectionMode=false;rangeSelection=null;clearSearch();render()}
function closeToHome(t){
 const home=tabs.find(x=>x.kind==='home');
 if(!home||!t||t.kind==='home')return;
 t.selected.clear();tabs=tabs.filter(x=>x.id!==t.id);active=((()=>{var _tabs$find$id, _tabs$find; return (_tabs$find$id = (_tabs$find = tabs.find(x => x.id === t.origin)) == null ? void 0 : _tabs$find.id) != null ? _tabs$find$id : home.id})());selectionMode=false;rangeSelection=null;clearSearch();render();
}
function parent(){const t=current();if(searchOpen){closeSearch();return}if(t.kind==='gallery'){if(t.path.length){galleryNavigate(galleryGrouping==='subfolders'&&t.path.length>2?t.path.slice(0,-1):[]);return}closeToHome(t);return}if(t.kind==='home'){return}if(t.path.length>1){t.path.pop();t.title=t.path.slice(-1)[0]}else{closeToHome(t);return}t.selected.clear();selectionMode=false;rangeSelection=null;render()}
function mediaGlyph(type){return {video:'play',image:'image',app:'app',audio:'music',archive:'archive',doc:'books'}[type]||'file'}
function thumbnailTypeBadge(type,name=''){
 if(type==='folder')return '';
 const kind=mediaGlyph(type);
 return '<span class="'+(type==='video'?'gallery-video-badge':'file-type-badge')+'" aria-hidden="true">'+icon(kind)+'</span>';
}
function formatGlyph(ext,type){
 if(['psd','psb','xcf','kra','ora','ipv','ai'].includes(ext))return 'layers';
 if(['svg','svgz','eps'].includes(ext))return 'vector';
 if(['wav','flac','aiff','aif','opus','ogg','m4a'].includes(ext))return 'wave';
 if(['gif','apng','webm','mkv','avi','mov','mp4','m4v'].includes(ext))return 'film';
 if(['xls','xlsx','ods','csv','tsv'].includes(ext))return 'sheet';
 if(['js','ts','html','css','json','xml','py','kt','java','sh','ini','yaml','yml'].includes(ext))return 'code';
 if(['pdf','doc','docx','rtf','odt','txt','md'].includes(ext))return 'text';
 if(['epub','fb2','cbr','cbz','cb7','cbt','mobi','azw3'].includes(ext))return 'books';
 return type==='video'?'film':type==='doc'?'text':mediaGlyph(type);
}
function thumbnailFormatBadge(type,name){
 if(!showFormatBadge||type==='folder'||!name)return '';
 const ext=fileExtension(name),label=ext?ext.toUpperCase():'SEM EXT.';
 const full='Extensão: '+(ext?'.'+ext:'sem extensão');
 return '<span class="file-format-badge" title="'+esc(full)+'" aria-label="'+esc(full)+'">'+icon(formatGlyph(ext,type))+'<span>'+esc(label)+'</span></span>';
}
function iconFor(type){const name={folder:'folder',doc:'text',image:'image',video:'film',audio:'music',archive:'archive',app:'app'}[type]||'file';return '<span class="file-icon file-'+esc(type)+'">'+icon(name)+'</span>'}
const viewOnlyStorageKey='pandora.view-only.v1';
let viewOnlyRules={},viewOnlyLocation=null;
try{
 const saved=JSON.parse(localStorage.getItem(viewOnlyStorageKey)||'{}');
 if(saved&&typeof saved==='object'&&!Array.isArray(saved))for(const [path,rule] of Object.entries(saved).slice(0,300)){
  try{
   const parts=JSON.parse(path);
   if(!Array.isArray(parts)||!parts.every(part=>typeof part==='string')||!rule||typeof rule!=='object'||!Array.isArray(rule.extensions))continue;
   const extensions=[...new Set(rule.extensions.filter(extension=>typeof extension==='string'))];
   if(extensions.length)viewOnlyRules[path]={extensions,folders:rule.folders!==false};
  }catch(_){}
 }
}catch(_){}
function saveViewOnly(){try{localStorage.setItem(viewOnlyStorageKey,JSON.stringify(viewOnlyRules))}catch(_){}}
function syncViewOnlyLocation(){const t=current(),location=(t == null ? void 0 : t.kind)==='folder'&&!isTrash(t)?t.id+':'+pathKey(t.path):null;if(location!==viewOnlyLocation){viewOnlyContext=null;viewOnlyLocation=location}}
let viewOnlyContext=null;
function extensionPicker(t,viewOnly){
 const path=pathKey(t.path),rule=viewOnly?viewOnlyRules[path]:null,groups=groupExtensions(itemList(t,viewOnly));
 extensionContext={id:t.id,path:[...t.path],groups,viewOnly};
 if(viewOnly)viewOnlyContext={tab:t.id,path};
 const chosen=new Set((rule == null ? void 0 : rule.extensions)||[]);
 const options=groups.map((g,i)=>'<label class="extension-choice"><input type="checkbox" data-extension-index="'+i+'" '+(chosen.has(g.ext)?'checked':'')+'><span>'+esc(g.ext?'.'+g.ext:'Sem extensão')+'</span><small>'+g.names.length+' '+(g.names.length===1?'arquivo':'arquivos')+'</small></label>').join('');
 modal(viewOnly?'Visualizar Apenas':'Selecionar por extensão','<div class="extension-form">'+(viewOnly?'<p class="note">Filtro salvo nesta pasta. Pastas continuam visíveis.</p>':'')+(groups.length?'<label class="extension-choice extension-all"><input type="checkbox" id="extensionAll"><span>Marcar todas</span></label>':'')+'<div class="extension-options">'+(options||'<p class="empty-message">Nenhum arquivo nesta pasta.</p>')+'</div><div class="extension-summary" id="extensionSummary"></div><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-confirm-extension disabled>OK</button></div>'+(rule?'<button class="action secondary extension-reset" data-view-only-reset>'+iconLabel('list','Mostrar todos')+'</button>':'')+'</div>');
 updateExtensionCount();
}
function viewOnlyDialog(){const t=current();if(t.kind==='folder'&&!isTrash(t))extensionPicker(t,true)}
function applyViewOnly(reset=false){
 const t=current(),c=viewOnlyContext;if(!c||c.tab!==t.id||c.path!==pathKey(t.path))return;
 if(reset)delete viewOnlyRules[c.path];
 else{
   const extensions=chosenExtensions();
   if(!extensions.length)return;
   viewOnlyRules[c.path]={extensions,folders:true};
 }
 saveViewOnly();t.selected.clear();selectionMode=false;rangeSelection=null;viewOnlyContext=null;extensionContext=null;closeModal();render();
}
function itemList(t,ignoreViewOnly=false){
 const p=prefs(t);
 let a=folderItems(t).map(([name,type],index)=>{const metadata=meta(name,type,t.path);return {name,type:classifiedType(metadata.originalName||name,type),index,...metadata}});
 if(!p.hidden&&!isTrash(t))a=a.filter(x=>!x.name.startsWith('.'));
 const only=!ignoreViewOnly&&t.kind==='folder'&&!isTrash(t)?viewOnlyRules[pathKey(t.path)]:null;
 if(only)a=a.filter(x=>x.type==='folder'?only.folders:only.extensions.includes(fileExtension(x.name)));

 a.sort((a,b)=>{const folderPriority=Number(b.type==='folder')-Number(a.type==='folder');if(folderPriority)return folderPriority;let c=p.sort==='Tipo'?a.type.localeCompare(b.type):p.sort==='Tamanho'?a.size-b.size:p.sort==='Data'?(((()=>{var _a$created; return (_a$created = a.created) != null ? _a$created : a.date})()))-(((()=>{var _b$created; return (_b$created = b.created) != null ? _b$created : b.date})())):p.sort==='Modificação'?a.modified-b.modified:a.name.localeCompare(b.name,'pt-BR',{numeric:true});return (p.ascending?1:-1)*(c||a.name.localeCompare(b.name))});
 return a;
}
const DEMO_STORAGE=[];
/* Galeria — álbuns e mídias utilizam a mesma árvore do gerenciador. */
const galleryDefaults={...defaultPrefs,columns:3,showNames:true,originalRatio:false,animateGifs:false},galleryFolderPrefs=new Map(),galleryEmptyAlbums=new Map();
function normalizeGalleryPrefs(saved){
 const p={...galleryDefaults,...saved};
 const n=Number(saved.portraitColumns===undefined?saved.columns:saved.portraitColumns);
 p.columns=Number.isFinite(n)?Math.max(1,Math.min(8,Math.round(n))):3;
 p.animateGifs=saved.animateGifs===true;
 p.originalRatio=saved.originalRatio===true;
 p.showNames=saved.showNames!==false;
 delete p.portraitColumns;delete p.landscapeColumns;
 return p;
}
let galleryGlobalPrefs={...galleryDefaults},galleryApplyAll=false,galleryGrouping='folders';
try{
 const saved=JSON.parse(localStorage.getItem('pandora.gallery.preferences.v2')||'null');
 if(saved&&typeof saved==='object'){
  if(saved.global&&typeof saved.global==='object')galleryGlobalPrefs=normalizeGalleryPrefs(saved.global);
  galleryApplyAll=saved.applyAll===true;
  if(Array.isArray(saved.folders))for(const entry of saved.folders.slice(0,300))
   if(Array.isArray(entry)&&typeof entry[0]==='string'&&entry[1]&&typeof entry[1]==='object')
    galleryFolderPrefs.set(entry[0],normalizeGalleryPrefs(entry[1]));
 }
}catch(e){}
function saveGalleryPrefs(){
 try{localStorage.setItem('pandora.gallery.preferences.v2',
  JSON.stringify({global:galleryGlobalPrefs,applyAll:galleryApplyAll,folders:[...galleryFolderPrefs].slice(-300)}))}catch(e){}
}
try{if(localStorage.getItem('pandora.gallery.grouping')==='subfolders')galleryGrouping='subfolders'}catch(e){}
let galleryExcludedFolders=[],galleryExcludedRevision=0;
try{
 const savedExcluded=JSON.parse(localStorage.getItem('pandora.gallery.excludedFolders')||'null');
 if(Array.isArray(savedExcluded))galleryExcludedFolders=savedExcluded.filter(x=>Array.isArray(x)&&x.length&&x.every(part=>typeof part==='string')).slice(0,200);
}catch(e){}
function saveGalleryExcludedFolders(){
 try{localStorage.setItem('pandora.gallery.excludedFolders',JSON.stringify(galleryExcludedFolders))}catch(e){}
 galleryExcludedRevision++;
}
let galleryIncludedFolders=[],galleryIncludedRevision=0;
try{
 const savedIncluded=JSON.parse(localStorage.getItem('pandora.gallery.includedFolders')||'null');
 if(Array.isArray(savedIncluded))galleryIncludedFolders=savedIncluded.filter(x=>Array.isArray(x)&&x.length&&x.every(part=>typeof part==='string')).slice(0,200);
}catch(e){}
function saveGalleryIncludedFolders(){
 try{localStorage.setItem('pandora.gallery.includedFolders',JSON.stringify(galleryIncludedFolders))}catch(e){}
 galleryIncludedRevision++;
}
function galleryFolderExcluded(path){
 for(const excluded of galleryExcludedFolders){
  if(excluded.length<=path.length&&excluded.every((part,index)=>path[index]===part))return true;
 }
 return false;
}
const galleryLocalFiles=new Map(),galleryObjectURLs=new Map(),galleryDimensions=new Map();
const galleryPins=new Set(),galleryCovers=new Map();
try{
 const v=JSON.parse(localStorage.getItem('pandora.gallery.albums.v1')||'{}');
 if(Array.isArray(v.pins))v.pins.slice(0,300).filter(x=>typeof x==='string').forEach(x=>galleryPins.add(x));
 if(Array.isArray(v.covers))for(const e of v.covers.slice(0,300))if(Array.isArray(e)&&typeof e[0]==='string'&&typeof e[1]==='string')galleryCovers.set(e[0],e[1]);
}catch(_){}
function saveGalleryAlbums(){
 try{localStorage.setItem('pandora.gallery.albums.v1',JSON.stringify({pins:[...galleryPins].slice(-300),covers:[...galleryCovers].slice(-300)}))}catch(_){}
}
function galleryColumns(p){const n=Number(p.columns);return Number.isFinite(n)?Math.max(1,Math.min(8,Math.round(n))):3}
function gallerySpacing(){return 4}
// One-shot continuation with a scroll fallback for older WebViews.
function progressiveWatch(root,marker,advance){
 if(!root||!marker)return ()=>{};
 let observer=null,frame=0,stopped=false;
 function stop(){stopped=true;if(frame)cancelAnimationFrame(frame);if(observer)observer.disconnect();root.removeEventListener('scroll',check);}
 function check(){
  if(stopped||frame)return;
  frame=requestAnimationFrame(()=>{
   frame=0;
   if(stopped)return;
   if(!root.isConnected||!root.contains(marker)){stop();return}
   if(marker.getBoundingClientRect().top<=root.getBoundingClientRect().bottom+300){stop();advance();}
  });
 }
 root.addEventListener('scroll',check,{passive:true});
 if(typeof IntersectionObserver!=='undefined'){observer=new IntersectionObserver(check,{root,rootMargin:'300px'});observer.observe(marker)}
 check();return stop;
}
function progressiveMarker(attribute){return '<div '+attribute+' aria-hidden="true" style="height:1px;min-height:1px;pointer-events:none"></div>'}
let albumCoverCleanup=null;
function stopAlbumCoverContinuation(){if(albumCoverCleanup)albumCoverCleanup();albumCoverCleanup=null;}
function galleryAlbumSettings(t){
 if(t.kind!=='gallery'||!t.path.length)return;
 const key=pathKey(t.path),data=galleryMedia(t);
 const files=data.media.filter(f=>f.type==='image'&&(galleryGrouping==='subfolders'?t.path.every((x,i)=>f.path[i]===x):pathKey(f.path)===key));
 const sorted=gallerySort(files,galleryPrefs(t));
 const batch=80;
 function draw(){
  modal('Organizar pasta','<p class="note">'+esc(t.path.slice(-1)[0])+'</p><div class="dialog-actions"><button class="action" data-album-pin>'+(galleryPins.has(key)?'Desafixar pasta':'Fixar no topo')+'</button><button class="action secondary" data-album-reset>Restaurar capa</button></div><label for="galleryCoverQuery">Escolher capa entre as imagens desta pasta</label><input id="galleryCoverQuery" placeholder="Pesquisar imagem" autocomplete="off"><div class="advanced-manager-list" id="galleryCoverChoices"></div>');
  const input=$('galleryCoverQuery');
  const list=$('galleryCoverChoices');
  let matches=[],shown=0;
   function append(){
    stopAlbumCoverContinuation();
    if(!list.isConnected||$('modal').classList.contains('hidden'))return;
    const old=list.querySelector('[data-album-more]');if(old)old.remove();
    const end=Math.min(shown+batch,matches.length);
    list.insertAdjacentHTML('beforeend',matches.slice(shown,end).map((f,i)=>'<button class="album-cover-choice" data-album-cover-index="'+(shown+i)+'"><span class="gallery-cover">'+galleryCover(f)+'</span><span>'+esc(f.name)+(galleryCovers.get(key)===galleryFileKey(f)?' · Capa atual':'')+'</span></button>').join(''));
    shown=end;
    if(shown<matches.length){list.insertAdjacentHTML('beforeend',progressiveMarker('data-album-more'));albumCoverCleanup=progressiveWatch(list,list.querySelector('[data-album-more]'),append);}
   }
   function update(){
    stopAlbumCoverContinuation();
    const q=searchKey(input.value);matches=sorted.filter(f=>!q||searchKey(f.name).includes(q));
    shown=0;list.innerHTML=matches.length?'':'<p class="note">Nenhuma imagem disponível.</p>';list.scrollTop=0;append();
   }
   list.addEventListener('click',e=>{
    const b=e.target.closest('[data-album-cover-index]');if(!b||!list.contains(b))return;
    const f=matches[Number(b.dataset.albumCoverIndex)];if(!f)return;
    if(!galleryCovers.has(key)&&galleryCovers.size>=300)galleryCovers.delete(galleryCovers.keys().next().value);
    galleryCovers.set(key,galleryFileKey(f));saveGalleryAlbums();closeModal();render();toast('Capa personalizada salva.');
   });
   input.addEventListener('input',update);
   $('modalBody').querySelector('[data-album-pin]').onclick=()=>{
   if(galleryPins.has(key))galleryPins.delete(key);else{if(galleryPins.size>=300)galleryPins.delete(galleryPins.values().next().value);galleryPins.add(key)}
   saveGalleryAlbums();closeModal();render();
  };
  $('modalBody').querySelector('[data-album-reset]').onclick=()=>{galleryCovers.delete(key);saveGalleryAlbums();closeModal();render()};
  update();
 }
 draw();
}
function galleryGroupedMedia(items){return items}
const GALLERY_FILTERS=[['image','Imagens','image'],['video','Vídeos','video'],['gif','GIFs','image'],['raw','Imagens RAW','camera'],['svg','SVGs','image'],['portrait','Retratos','image']];
const allGalleryFilters=()=>GALLERY_FILTERS.map(x=>x[0]);
function galleryPrefs(t){return galleryApplyAll?galleryGlobalPrefs:galleryFolderPrefs.get(pathKey(t.path))||galleryGlobalPrefs}
function setGalleryPref(t,k,v){
 if(k==='columns')v=galleryColumns({columns:v});
 if(['animateGifs','showNames','originalRatio'].includes(k))v=v===true||v==='true';
 if(k==='grouping'){galleryGrouping=v==='subfolders'?'subfolders':'folders';try{localStorage.setItem('pandora.gallery.grouping',galleryGrouping)}catch(e){}saveGalleryPrefs();return}
 if(galleryApplyAll)galleryGlobalPrefs[k]=v;else galleryFolderPrefs.set(pathKey(t.path),{...galleryPrefs(t),[k]:v});
 saveGalleryPrefs()
}
function galleryRoots(t){return t.path.length?[t.path]:DEMO_STORAGE.map(d=>[d.name])}
function galleryCategory(name,type,path=[]){
 if(type==='video')return 'video';
 if(type!=='image')return null;
 const format=PandoraFormats.identify(name,type);
 if(format.ext==='gif')return 'gif';
 if(format.viewer==='raw')return 'raw';
 if(['svg','svgz'].includes(format.ext))return 'svg';
 const d=galleryDimensions.get(pathKey([...path,name]));
 if(d&&d.height>d.width)return 'portrait';
 return 'image'
}
function galleryAllowed(name,type,path,filter){
 const category=galleryCategory(name,type,path);
 const selected=Array.isArray(filter)?filter:allGalleryFilters();
 return category!==null&&(selected.includes(category)||selected.includes(category+':'+PandoraFormats.extension(name)))
}
function measureGalleryImage(file,key){
 if(typeof Image==='undefined')return;
 const url=URL.createObjectURL(file),img=new Image();
 img.onload=()=>{galleryDimensions.set(key,{width:img.naturalWidth,height:img.naturalHeight});URL.revokeObjectURL(url);if(((()=>{var _current; return (_current = current()) == null ? void 0 : _current.kind})())==='gallery')render()};
 img.onerror=()=>URL.revokeObjectURL(url);img.src=url
}
function galleryMedia(t){
 const p=galleryPrefs(t),media=[],albums=[],hierarchy=[];
 function walk(path,ancestors){
  if(galleryFolderExcluded(path))return {count:0,size:0,cover:null};
  const base=path.slice(-1)[0];
  if(!folderOverrides.has(pathKey(path))&&ancestors.has(base))return {count:0,size:0,cover:null};
  const next=new Set(ancestors);next.add(base);
  const direct=[],children=[];
  for(const [name,stored] of itemsAt(path)){
   if(!p.hidden&&name.startsWith('.'))continue;
   if(stored==='folder'){children.push(name);continue}
   const type=classifiedType(name,stored);if(!galleryAllowed(name,type,path,t.galleryFilter))continue;
   const f={name,type,path:[...path],...meta(name,type,path)};direct.push(f);media.push(f)
  }
  const album={name:base,type:'folder',path:[...path],count:direct.length,cover:direct[0],...meta(base,'folder',path.slice(0,-1)),size:direct.reduce((n,x)=>n+x.size,0)};
  if(direct.length||galleryEmptyAlbums.has(pathKey(path))||galleryIncludedFolders.length)albums.push(album);
  let total={count:album.count,size:album.size,cover:album.cover||null};
  for(const n of children){const child=walk([...path,n],next);total.count+=child.count;total.size+=child.size;if(!total.cover)total.cover=child.cover}
  if(total.count||galleryEmptyAlbums.has(pathKey(path)))hierarchy.push({...album,...total});
  return total
 }
 for(const root of (galleryIncludedFolders.length?galleryIncludedFolders.map(x=>[...x]):galleryRoots(t)))walk(root,new Set());
 return {media,albums,hierarchy}
}
function galleryVisibleAlbums(t,data){
 if(galleryIncludedFolders.length&&!t.path.length)return data.albums;
 if(galleryGrouping==='folders')return t.path.length?[]:data.albums;
 if(!t.path.length){
  // Pastas imediatamente abaixo dos armazenamentos, mais mídias soltas na raiz.
  return data.hierarchy.filter(a=>a.path.length===2).concat(data.albums.filter(a=>a.path.length===1));
 }
 if(t.path.length===1)return []; // Álbum reservado aos arquivos soltos do armazenamento.
 return data.hierarchy.filter(a=>a.path.length===t.path.length+1&&t.path.every((part,i)=>a.path[i]===part));
}
const galleryNameCollator=new Intl.Collator('pt-BR',{numeric:true});
function gallerySort(items,p){
 const keys=new Map();const key=f=>{if(!keys.has(f))keys.set(f,pathKey(f.path));return keys.get(f)};
 return [...items].sort((a,b)=>{let c=p.sort==='Tipo'?a.type.localeCompare(b.type):p.sort==='Tamanho'?a.size-b.size:p.sort==='Data'?(((()=>{var _a$created; return (_a$created = a.created) != null ? _a$created : a.date})()))-(((()=>{var _b$created; return (_b$created = b.created) != null ? _b$created : b.date})())):p.sort==='Modificação'?a.modified-b.modified:galleryNameCollator.compare(a.name,b.name);return (p.ascending?1:-1)*(c||galleryNameCollator.compare(a.name,b.name)||a.name.localeCompare(b.name)||key(a).localeCompare(key(b)))})
}
const exampleImageNames=new Set(['Imagem exemplo.jpg','Imagem de exemplo.png','Foto_001.jpg','Foto_002.jpg','Captura_001.png','Imagem.jpg']);
function sampleImage(name){
 if(!exampleImageNames.has(name))return '';
 const n=Array.from(name).reduce((a,c)=>a+c.charCodeAt(0),0),h=n%360;
 const svg='<svg xmlns="http://www.w3.org/2000/svg" width="640" height="480" viewBox="0 0 640 480"><defs><linearGradient id="sky" x2="0" y2="1"><stop stop-color="hsl('+h+',42%,39%)"/><stop offset="1" stop-color="hsl('+((h+46)%360)+',47%,76%)"/></linearGradient></defs><rect width="640" height="480" fill="url(#sky)"/><circle cx="'+(120+n%350)+'" cy="123" r="48" fill="#f2d9a4"/><path d="M0 370 165 174 312 338 445 199 640 354V480H0Z" fill="#4d635d"/><path d="M0 425 140 300 300 403 463 288 640 405V480H0Z" fill="#354842"/><path d="M0 455Q150 390 340 447T640 420V480H0Z" fill="#72877a"/></svg>';
 return 'data:image/svg+xml,'+encodeURIComponent(svg)
}
function galleryFileKey(f){return pathKey([...f.path,f.name])}
function galleryPreview(f){
 if(!f)return '';if(typeof imageViewerSampleOverrides!=='undefined'&&imageViewerSampleOverrides.has(galleryFileKey(f)))return imageViewerSampleOverrides.get(galleryFileKey(f));
 const key=galleryFileKey(f),file=galleryLocalFiles.get(key);
 if(file&&f.type==='image'){if(!galleryObjectURLs.has(key))galleryObjectURLs.set(key,URL.createObjectURL(file));return galleryObjectURLs.get(key)}
 return f.type==='image'?sampleImage(f.name):''
}
window.PandoraFilePreview = function(file, tab) {
 if(!['image','video'].includes(file.type))return iconFor(file.type);
 const src=galleryPreview({...file,path:[...tab.path]});
 return src?'<span class="file-media-thumb"><img loading="lazy" src="'+esc(src)+'" alt="">'+thumbnailTypeBadge(file.type,file.name)+'</span>':iconFor(file.type)
};
function galleryCover(f,eager=false,format=false,animate=false,defer=false){
 const deferred=Boolean(defer&&f&&typeof window.PandoraDeferredGalleryPreview==='function'&&window.PandoraDeferredGalleryPreview(f));
 const src=deferred?'':galleryPreview(f);
 const gif=animate&&f&&/\.gif$/i.test(f.name)&&f.size>0&&f.size<=2097152&&(src||deferred)&&typeof window.PandoraAnimatedGifSource==='function';
 const gifAttrs=gif?' data-gallery-gif="'+esc(galleryFileKey(f))+'"'+(src?' data-gif-static="'+esc(src)+'"':''):'';
 const placeholder=icon((f == null ? void 0 : f.type)==='video'?'video':f?'image':'folder');
 return (deferred?'<img class="gallery-pending-thumb" data-gallery-thumb="'+esc(galleryFileKey(f))+'"'+(f.thumbUrl?' data-gallery-thumb-url="'+esc(f.thumbUrl)+'"':'')+' alt="" decoding="async"'+gifAttrs+'>'+placeholder:src?'<img src="'+esc(src)+'" alt="" decoding="async" loading="'+(eager?'eager':'lazy')+'"'+gifAttrs+'>':placeholder)+(f&&(src||deferred||f.type==='video')?thumbnailTypeBadge(f.type,f.name):'')+(format&&f?thumbnailFormatBadge(f.type,f.name):'');
}
function galleryHTML(t,query=''){
 const p=galleryPrefs(t),data=galleryMedia(t),flat=Boolean(t.galleryFlat),q=searchKey(query),inAlbum=t.path.length>0;
 const matches=f=>!q||searchKey(f.name).includes(q)||searchKey(f.path.join('/')).includes(q);
 const albums=gallerySort(galleryVisibleAlbums(t,data).filter(matches),p).sort((a,b)=>Number(galleryPins.has(pathKey(b.path)))-Number(galleryPins.has(pathKey(a.path))));
 const media=(flat||q||inAlbum)?galleryGroupedMedia(gallerySort((inAlbum&&!flat&&!q&&data.byFolder?data.byFolder.get(pathKey(t.path))||[]:data.media).filter(f=>matches(f)&&(flat||q||inAlbum&&pathKey(f.path)===pathKey(t.path))),p),p):[];
 const customFiles=new Map();
 if(galleryCovers.size){const wanted=new Set(galleryCovers.values());for(const f of data.media)if(wanted.has(galleryFileKey(f)))customFiles.set(galleryFileKey(f),f)}
 t._galleryVisibleMedia=media;t._galleryVisibleAlbums=flat||q?[]:albums;
 const showNames=!inAlbum||p.showNames!==false,original=inAlbum&&p.originalRatio===true;
 const visibleLimit=Math.max(48,Number(t.galleryPageLimit)||48);
 const visibleAlbums=flat||q?[]:albums.slice(0,visibleLimit);
 const cards=visibleAlbums.map(a=>'<button class="gallery-tile album-tile '+(a.name.startsWith('.')?'is-hidden':'')+'" data-gallery-album="'+esc(pathKey(a.path))+'" aria-pressed="false"><span class="gallery-cover">'+galleryCover(customFiles.get(galleryCovers.get(pathKey(a.path)))||a.cover,false,false,false,true)+(galleryPins.has(pathKey(a.path))?'<span class="gallery-pin-marker" aria-label="Fixada">'+icon('star')+'</span>':'')+'</span><span class="gallery-name">'+esc(a.name)+'</span>'+fileTagBadge(a.path)+'<small class="gallery-count">'+a.count+(p.view==='lista'?' mídias':'')+'</small></button>').concat(media.slice(0,Math.max(0,visibleLimit-visibleAlbums.length)).map((f,i)=>'<button class="gallery-tile media-tile '+(f.name.startsWith('.')?'is-hidden ':'')+'" data-gallery-media="'+esc(galleryFileKey(f))+'" aria-pressed="false"><span class="gallery-cover">'+galleryCover(f,i<20,true,p.animateGifs===true,true)+'</span>'+(showNames?'<span class="gallery-name">'+esc(f.name)+'</span>':'')+fileTagBadge([...f.path,f.name])+listDetailHTML(f,t,p)+'</button>'));
 const crumb=inAlbum?'<div class="gallery-breadcrumb"><button data-gallery-root>'+icon('image')+'<span>Galeria</span></button>'+icon('chevron')+'<span>'+esc(t.path.slice(1).join(' / ')||t.path[0])+'</span></div>':'';
 const heading=q?'<div class="search-result-heading"><strong>'+media.length+' '+(media.length===1?'resultado':'resultados')+'</strong></div>':'';
 const remaining=Math.max(0,(flat||q?0:albums.length)+media.length-visibleLimit);
 const more=remaining>0?'<div data-gallery-more aria-hidden="true" style="height:1px;pointer-events:none"></div>':'';
 const prefix=crumb+heading+'<div class="gallery-grid gallery-'+p.view+' gallery-size-'+p.size+(original?' gallery-original':'')+'" style="--gallery-columns:'+galleryColumns(p)+';--gallery-gap:'+gallerySpacing(p)+'px">';
 const suffix='</div>'+more+(cards.length?'':'<p class="empty-message">'+(q?'Nenhum resultado encontrado.':'Nenhuma mídia encontrada.')+'</p>')
 t._galleryFrame={prefix,cards,suffix};
 return prefix+cards.join('')+suffix
}
function galleryNavigate(path){
 const t=current();if(!t||t.kind!=='gallery'||!Array.isArray(path)||!path.every(s=>typeof s==='string'&&s.length>0))return;
 const page=$('pages').querySelector('[data-page="'+t.id+'"]');
 const positions=t._galleryPositions||(t._galleryPositions=new Map());
 if(!searchQuery(t)){
  const oldKey=pathKey(t.path);
  positions.delete(oldKey);positions.set(oldKey,{top:((()=>{var _ref, _page$scrollTop; return (_ref = (_page$scrollTop = page == null ? void 0 : page.scrollTop) != null ? _page$scrollTop : t._scrollTop) != null ? _ref : 0})()),limit:t.galleryPageLimit||48,flat:!!t.galleryFlat});
  while(positions.size>64)positions.delete(positions.keys().next().value);
 }
 t.selected.clear();selectionMode=false;rangeSelection=null;delete t.gallerySelectionQuery;clearSearch();t.path=[...path];
 const saved=positions.get(pathKey(path));t.galleryFlat=!!(saved == null ? void 0 : saved.flat);t.galleryPageLimit=(saved == null ? void 0 : saved.limit)||48;
 t._scrollTop=(saved == null ? void 0 : saved.top)||0;t._resetScroll=true;render();
}
function galleryToggle(){const t=current();if(t.kind!=='gallery')return;if(t.path.length){setGalleryPref(t,'originalRatio',!galleryPrefs(t).originalRatio);render();return}clearSearch();t.galleryFlat=!t.galleryFlat;render()}
function galleryCameraAction(){const t=current();if(t.kind!=='gallery')return;if(t.path.length){setGalleryPref(t,'showNames',galleryPrefs(t).showNames===false);render();return}$('galleryCameraInput').click()}
function galleryExtensionGroups(){
 const groups=new Map(GALLERY_FILTERS.map(([key])=>[key,new Set()]));
 for(const c of PandoraFormats.categories)for(const f of c.formats){
  if(!['image','video'].includes(c.type))continue;
  const type=PandoraFormats.identify('file.'+f.ext,c.type).type;
  const category=galleryCategory('file.'+f.ext,type);
  if(groups.has(category))groups.get(category).add(f.ext);
 }
 for(const ext of groups.get('image'))groups.get('portrait').add(ext);
 return GALLERY_FILTERS.map(([key,label,glyph])=>({key,label,glyph,extensions:[...groups.get(key)].sort()}));
}
function galleryFilterDialog(){
 const t=current();if(t.kind!=='gallery')return;
 const selected=Array.isArray(t.galleryFilter)?t.galleryFilter:allGalleryFilters();
 const rows=galleryExtensionGroups().map(g=>{
  const values=g.extensions.length?g.extensions.map(x=>g.key+':'+x):[g.key];
  return '<details class="gallery-extension-group" data-gallery-group="'+esc(g.key)+'"><summary>'+icon(g.glyph)+'<span>'+esc(g.label)+'</span><small data-gallery-count></small>'+icon('chevron')+'</summary><label class="extension-choice"><input type="checkbox" data-gallery-group-all><strong>Marcar grupo</strong></label>'+values.map(v=>'<label class="extension-choice"><input type="checkbox" name="galleryFilter" value="'+esc(v)+'" '+(selected.includes(g.key)||selected.includes(v)?'checked':'')+'><span>'+esc(v.includes(':')?'.'+v.split(':')[1].toUpperCase():g.label)+'</span></label>').join('')+'</details>';
 }).join('');
 modal('Filtrar mídia','<div class="extension-form"><label class="extension-choice extension-all"><input type="checkbox" data-gallery-all><span>Marcar todas</span></label><div class="extension-options">'+rows+'</div><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-gallery-filter-confirm>OK</button></div></div>');
 const body=$('modalBody');
 function sync(){
  for(const g of body.querySelectorAll('[data-gallery-group]')){
   const boxes=[...g.querySelectorAll('input[name="galleryFilter"]')],count=boxes.filter(b=>b.checked).length,all=g.querySelector('[data-gallery-group-all]');
   all.checked=count===boxes.length;all.indeterminate=count>0&&count<boxes.length;g.querySelector('[data-gallery-count]').textContent=count+'/'+boxes.length;
  }
  const boxes=[...body.querySelectorAll('input[name="galleryFilter"]')],count=boxes.filter(b=>b.checked).length,all=body.querySelector('[data-gallery-all]');
  if(all){all.checked=count===boxes.length;all.indeterminate=count>0&&count<boxes.length}
 }
 body.querySelector('[data-gallery-all]').addEventListener('change',e=>{for(const b of body.querySelectorAll('input[name="galleryFilter"]'))b.checked=e.target.checked;sync()});
 for(const group of body.querySelectorAll('[data-gallery-group]')){
  group.querySelector('[data-gallery-group-all]').addEventListener('change',e=>{for(const b of group.querySelectorAll('input[name="galleryFilter"]'))b.checked=e.target.checked;sync()});
  for(const b of group.querySelectorAll('input[name="galleryFilter"]'))b.addEventListener('change',sync);
 }
 sync();
}

function galleryFoldersDialog(){
 const t=current();if(t.kind!=='gallery')return;
 const includedRows=galleryIncludedFolders.map(inc=>'<div class="extension-choice"><span>'+esc(inc.join(' / '))+'</span><button class="action secondary" data-gallery-uninclude-folder="'+esc(pathKey(inc))+'">Remover</button></div>').join('');
 const rows=galleryExcludedFolders.map(ex=>'<div class="extension-choice"><span>'+esc(ex.join(' / '))+'</span><button class="action secondary" data-gallery-include-folder="'+esc(pathKey(ex))+'">Remover</button></div>').join('');
 const currentRow=t.path.length?'<div class="extension-choice"><span>Excluir “'+esc(t.path[t.path.length-1])+'” e subpastas da galeria</span><button class="action" data-gallery-exclude-current>Excluir pasta</button></div>':'<p class="note">Navegue até uma pasta para excluí-la da galeria.</p>';
 const includeCurrent=t.path.length?'<div class="extension-choice"><span>Mostrar “'+esc(t.path[t.path.length-1])+'” e subpastas somente nesta visão</span><button class="action" data-gallery-include-current>Incluir pasta</button></div>':'<p class="note">Navegue até uma pasta para incluí-la na galeria.</p>';
 modal('Pastas da galeria','<div class="extension-form"><div class="visual-heading">Pastas incluídas</div><p class="note">Com pastas incluídas, a galeria exibe somente elas e suas subpastas.</p>'+(includedRows||'<p class="note">Nenhuma pasta incluída — todo o armazenamento aparece.</p>')+includeCurrent+'<div class="visual-heading">Pastas excluídas</div>'+(rows||'<p class="note">Nenhuma pasta excluída.</p>')+currentRow+'<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Fechar</button></div></div>');
}

/* Apresentação de um álbum — fila independente dos filtros da grade. */
const slideDefaults={interval:5,animation:'none',images:true,videos:true,gifs:true,shuffle:false,reverse:false,loop:false,videoToEnd:true,muted:false};
try{
 const saved=JSON.parse(localStorage.getItem('pandora.gallery.slide.v2')||'null');
 if(saved&&typeof saved==='object'){
  if(Number.isInteger(saved.interval)&&saved.interval>=1&&saved.interval<=3600)slideDefaults.interval=saved.interval;
  if(['none','slide','fade'].includes(saved.animation))slideDefaults.animation=saved.animation;
  for(const k of ['images','videos','gifs','shuffle','reverse','loop','videoToEnd','muted'])if(typeof saved[k]==='boolean')slideDefaults[k]=saved[k];
 }
}catch(_){}
let gallerySlideState=null,gallerySlideTimer=null,gallerySlideURL=null,gallerySlideWatchdog=null;
// Keep only two decoded pictures. A small thumbnail is displayed instantly
// while the next original is decoded completely offscreen.
const gallerySlideDecoded=new Map();
function slideFullSource(f){
 return typeof window.PandoraFullImageSource==='function'
  ?window.PandoraFullImageSource(f):galleryPreview(f);
}
function slideDecodedImage(f){
 const key=galleryFileKey(f);
 const existing=gallerySlideDecoded.get(key);
 if(existing)return existing;
 const img=new Image();img.alt=f.name;img.decoding='async';img.src=slideFullSource(f);
 const ready=typeof img.decode==='function'?img.decode():new Promise((resolve,reject)=>{
  if(img.complete&&img.naturalWidth){resolve();return}
  img.onload=resolve;img.onerror=reject;
 });
 const item={img,ready};
 gallerySlideDecoded.set(key,item);
 while(gallerySlideDecoded.size>2){
  const first=gallerySlideDecoded.keys().next().value;
  if(first===key)break;
  gallerySlideDecoded.delete(first);
 }
 return item;
}
function slidePreloadNext(c){
 const n=(c.index+1)%c.queue.length;
 if(n!==c.index && (n>c.index || c.loop) && ((()=>{var _c$queue$n; return (_c$queue$n = c.queue[n]) == null ? void 0 : _c$queue$n.type})())==='image'){
  slideDecodedImage(c.queue[n]).ready.catch(()=>{});
 }
}
function gallerySlideDialog(){
 const t=current();if(t.kind!=='gallery'||(!t.path.length&&!selectionMode))return;
 const s=slideDefaults;
 const checks=[['images','Incluir imagens'],['videos','Incluir vídeos'],['gifs','Incluir GIFs'],['shuffle','Ordem aleatória'],['reverse','Ordem inversa'],['loop','Apresentação em ciclo'],['videoToEnd','Reproduzir vídeos até o fim'],['muted','Silenciar vídeos']];
 modal('Reproduzir slider','<div class="gallery-slide-form"><label for="slideInterval">Intervalo</label><div class="slide-interval"><input type="number" id="slideInterval" min="1" max="3600" step="1" value="'+s.interval+'"><span>segundos</span></div><label>Animação</label><div class="slide-animations">'+[['none','Nenhum'],['slide','Deslizar'],['fade','Esmaecer']].map(([v,n])=>'<label><input type="radio" name="slideAnimation" value="'+v+'" '+(s.animation===v?'checked':'')+'><span>'+n+'</span></label>').join('')+'</div><div class="slide-checks">'+checks.map(([k,n])=>'<label><input type="checkbox" id="slide-'+k+'" '+(s[k]?'checked':'')+'><span>'+n+'</span></label>').join('')+'</div><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-start-gallery-slide>OK</button></div></div>')
}
function buildGallerySlideQueue(t,s,random=Math.random){
 const p=galleryPrefs(t);
 const items=(selectionMode?gallerySelected(t):galleryMedia(t).media.filter(f=>pathKey(f.path)===pathKey(t.path)&&(p.hidden||!f.name.startsWith('.')))).filter(f=>{
  const cat=galleryCategory(f.name,f.type,f.path);
  return cat==='video'?s.videos:cat==='gif'?s.gifs:cat!==null&&s.images
 });
 const queue=gallerySort(items,p);
 if(s.shuffle)for(let i=queue.length-1;i>0;i--){const j=Math.floor(random()*(i+1));[queue[i],queue[j]]=[queue[j],queue[i]]}
 if(s.reverse)queue.reverse();
 return queue
}
function startGallerySlide(){
 const t=current();if(t.kind!=='gallery'||(!t.path.length&&!selectionMode))return;
 const interval=Number($('slideInterval').value);
 if(!Number.isInteger(interval)||interval<1||interval>3600){toast('Informe um intervalo de 1 a 3600 segundos.');return}
 const s={interval,animation:((()=>{var _$$querySelector; return (_$$querySelector = $('modalBody').querySelector('input[name="slideAnimation"]:checked')) == null ? void 0 : _$$querySelector.value})())||'none'};
 for(const k of ['images','videos','gifs','shuffle','reverse','loop','videoToEnd','muted'])s[k]=$('slide-'+k).checked;
 const queue=buildGallerySlideQueue(t,s);
 if(!queue.length){toast('Nenhuma mídia disponível para a apresentação.');return}
 Object.assign(slideDefaults,s);try{localStorage.setItem('pandora.gallery.slide.v2',JSON.stringify(s))}catch(_){}
 closeModal();clearSearch();if(selectionMode)exitSelection();else render();
 gallerySlideState={...s,queue,index:0,paused:false,ended:false};
 $('gallerySlideshow').classList.remove('hidden');$('gallerySlideshow').classList.remove('show-controls');renderGallerySlide()
}
function clearGallerySlideMedia(){
 clearTimeout(gallerySlideWatchdog);gallerySlideWatchdog=null;
 clearTimeout(gallerySlideTimer);gallerySlideTimer=null;
 const video=$('gallerySlideStage').querySelector('video');if(video){video.pause();video.removeAttribute('src');video.load()}
 if(gallerySlideURL){URL.revokeObjectURL(gallerySlideURL);gallerySlideURL=null}
 $('gallerySlideStage').replaceChildren()
}
function stopGallerySlide(){
 if(!gallerySlideState)return;
 clearGallerySlideMedia();gallerySlideState=null;gallerySlideDecoded.clear();$('gallerySlideshow').classList.add('hidden')
}
function scheduleGallerySlide(){
 clearTimeout(gallerySlideTimer);gallerySlideTimer=null;
 const c=gallerySlideState;if(!c||c.paused||c.ended)return;
 const video=$('gallerySlideStage').querySelector('video');
 if(video&&c.videoToEnd&&!video.ended)return;
 gallerySlideTimer=setTimeout(()=>stepGallerySlide(1,true),c.interval*1000)
}
function updateGallerySlideControls(){
 const c=gallerySlideState;if(!c)return;
 $('gallerySlidePause').innerHTML=icon(c.paused||c.ended?'play':'pause');$('gallerySlidePause').setAttribute('aria-label',c.ended?'Reiniciar':c.paused?'Continuar':'Pausar');
 $('gallerySlidePrevious').disabled=!c.loop&&c.index===0;
 $('gallerySlideNext').disabled=!c.loop&&c.index===c.queue.length-1;
 $('gallerySlideCount').textContent=(c.index+1)+' / '+c.queue.length;
}
function renderGallerySlide(){
 const c=gallerySlideState;if(!c)return;
 clearGallerySlideMedia();
 const f=c.queue[c.index],stage=$('gallerySlideStage');
 $('gallerySlideName').textContent=f.name;
 const entry=document.createElement('div');entry.className='slide-entry slide-'+c.animation;
 const file=galleryLocalFiles.get(galleryFileKey(f));
 const nativeVideo=f.type==='video'&&typeof window.PandoraVideoSource==='function'
  ?window.PandoraVideoSource(f):'';
 const active=()=>gallerySlideState===c&&c.queue[c.index]===f&&entry.isConnected;
 const fallback=()=>{if(!active())return;clearTimeout(gallerySlideWatchdog);gallerySlideWatchdog=null;const v=entry.querySelector('video');if(v){v.pause();v.removeAttribute('src');v.load()}entry.replaceChildren();
  entry.innerHTML='<div class="slide-fallback">'+icon(f.type==='video'?'video':'image')+
   '<span>'+esc(f.name)+'</span></div>';scheduleGallerySlide()};
 if(f.type==='video'&&(file||nativeVideo)){
  const video=document.createElement('video');video.playsInline=true;
  video.controls=true;video.preload='metadata';video.muted=!!c.muted;
  gallerySlideURL=file?URL.createObjectURL(file):null;
  video.src=gallerySlideURL||nativeVideo;
  video.addEventListener('error',fallback,{once:true});
  video.addEventListener('playing',()=>{if(active()){clearTimeout(gallerySlideWatchdog);gallerySlideWatchdog=null;if(!c.videoToEnd)scheduleGallerySlide()}});
  video.addEventListener('ended',()=>{if(active()&&!c.paused&&c.videoToEnd)stepGallerySlide(1,true)});
  entry.appendChild(video);
  gallerySlideWatchdog=setTimeout(()=>{if(active()&&!c.paused&&video.readyState<2)fallback()},15000);
  if(!c.paused)video.play().catch(()=>{if(active())fallback()});
 }else if(f.type==='image'){
  // A low-cost picture appears first. The original will replace it only
  // AFTER decode(), preventing the progressive top-to-bottom JPEG painting.
  const preview=galleryPreview(f);
  if(preview){
   const placeholder=document.createElement('img');
   placeholder.alt=f.name;placeholder.src=preview;
   placeholder.className='slide-placeholder';
   entry.appendChild(placeholder);
  }
  const {img,ready}=slideDecodedImage(f);
  ready.then(()=>{
   if(!active())return;
   clearTimeout(gallerySlideWatchdog);gallerySlideWatchdog=null;
   entry.replaceChildren(img);scheduleGallerySlide();slidePreloadNext(c);
  }).catch(fallback);
  gallerySlideWatchdog=setTimeout(()=>{if(active())fallback()},15000);
 }else {
  entry.innerHTML='<div class="slide-fallback">'+icon(f.type==='video'?'video':'image')+
   '<span>'+esc(f.name)+'</span></div>';
 }
 stage.appendChild(entry);updateGallerySlideControls();
 if(f.type!=='image')scheduleGallerySlide();
}
function stepGallerySlide(delta,automatic=false){
 const c=gallerySlideState;if(!c)return;
 let next=c.index+delta;
 if(next<0||next>=c.queue.length){
  if(c.loop)next=(next+c.queue.length)%c.queue.length;
  else{if(automatic){c.ended=true;c.paused=true;clearTimeout(gallerySlideTimer);gallerySlideTimer=null;((()=>{var _$$querySelector; return (_$$querySelector = $('gallerySlideStage').querySelector('video')) == null ? void 0 : _$$querySelector.pause()})());updateGallerySlideControls()}return}
 }
 c.index=next;c.ended=false;renderGallerySlide()
}
function toggleGallerySlide(){
 const c=gallerySlideState;if(!c)return;
 if(c.ended){c.index=0;c.ended=false;c.paused=false;renderGallerySlide();return}
 c.paused=!c.paused;const v=$('gallerySlideStage').querySelector('video');if(v){if(c.paused)v.pause();else if(c.videoToEnd&&v.ended){stepGallerySlide(1,true);return}else v.play().catch(()=>{})}
 updateGallerySlideControls();scheduleGallerySlide()
}

function galleryOpenMedia(full){
 const path=full.slice(0,-1),name=full.slice(-1)[0],entry=itemsAt(path).find(x=>x[0]===name);if(!entry)return;
 openInternalFile(name,entry[1],path)
}
function galleryCapture(file){
 if(!file)return;
 const root=['Armazenamento interno','DCIM','Camera'],folder=mutableFolder({path:root});
 const name=nextConflictNameIfNeeded(file.name||'Foto.jpg','image',folder);
 folder.push([name,'image']);galleryLocalFiles.set(pathKey([...root,name]),file);measureGalleryImage(file,pathKey([...root,name]));render();openImageViewer(name,root)
}
function nextConflictNameIfNeeded(name,type,items){return items.some(x=>x[0]===name)?nextConflictName(name,type,items):name}

function storageIndicatorHTML(){
 const d=DEMO_STORAGE.find(x=>x.name==='Armazenamento interno');
 const m=d&&Number(d.total)>0?storageMetrics(d):null;
 const value=m?m.percent+'%':'—';
 return '<span class="storage-remaining" style="--free:'+(m?m.ratio:0)+'%" title="Espaço livre no armazenamento interno" aria-label="Armazenamento interno: '+esc(value)+' livre"><span>'+esc(value)+'</span></span>';
}
function storageMetrics(d){const total=Math.max(0,d.total),free=Math.min(total,Math.max(0,d.free)),used=total-free;return {total,free,used,percent:total?Math.round(free/total*100):0,ratio:total?free/total*100:0}}
const storageGB=n=>n.toLocaleString('pt-BR',{minimumFractionDigits:2,maximumFractionDigits:2})+' GB';
function storageCard(d){
 const m=storageMetrics(d);
 const amount=(cls,label,n)=>'<span class="storage-amount '+cls+'"><span>'+label+'</span><strong>'+storageGB(n)+'</strong></span>';
 return '<button class="storage-tile storage-meter" data-open="'+esc(d.name)+'" aria-label="'+esc(d.label+', '+m.percent+'% restante, '+storageGB(m.free)+' livres, '+storageGB(m.used)+' ocupados, '+storageGB(m.total)+' no total')+'"><span class="storage-heading">'+icon(d.icon)+'<span>'+esc(d.label)+'</span></span><span class="storage-ring-wrap"><span class="storage-ring" style="--free:'+m.ratio+'%"><span class="storage-ring-inner"><strong>'+m.percent+'%</strong><span>restante</span></span></span><span class="storage-values">'+amount('free','Restante',m.free)+amount('used','Ocupado',m.used)+amount('total','Total',m.total)+'</span></span></button>';
}
function utilitiesHTML(){return '<div class="tool-page utilities-page"><h2>'+iconLabel('utilities','Utilidades')+'</h2><div class="utility-storage-heading">'+iconLabel('usb','Dispositivos USB / OTG')+'</div><div class="utility-storage">'+DEMO_STORAGE.slice(2).map(storageCard).join('')+'</div><div class="utility-actions">'+(window.PandoraAndroid?'<button data-action="storage:analysis">'+iconLabel('storage','Analisador de armazenamento')+'</button>':'')+'<button data-action="localfile">'+iconLabel('open','Abrir arquivo do dispositivo')+'</button><button data-action="formatcatalog">'+iconLabel('list','Formatos de arquivos')+'</button><button data-shortcut="Conversor">'+iconLabel('convert','Conversor')+'</button><button data-shortcut="Compactados">'+iconLabel('archive','Compactados')+'</button></div></div>'}
function searchKey(value){return String(value).normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLocaleLowerCase('pt-BR').trim()}
function searchRoots(t){return t.kind==='home'?DEMO_STORAGE.map(d=>[d.name]):t.kind==='folder'?[t.path]:[]}
function canSearch(t){return t.kind==='home'||t.kind==='folder'||t.kind==='gallery'||t.kind==='module'}
let searchOpen=false;
function searchQuery(t){if(t.kind==='module'&&selectionMode&&t.id===active)return t.moduleSelectionQuery||'';return searchOpen&&t.id===active&&!selectionMode&&canSearch(t)?$('searchInput').value.trim():''}
function clearSearch(){searchOpen=false;$('searchInput').value='';$('searchInput').blur()}
function openSearch(){if(!canSearch(current())||selectionMode)return;hideMenu();searchOpen=true;render();$('searchInput').focus()}
function closeSearch(){clearSearch();render()}
function recursiveSearch(roots,query,showHidden=false){
 const q=searchKey(query),results=[];if(!q)return results;
 function visit(path,ancestors){
  const name=path.slice(-1)[0];
  if(!folderOverrides.has(pathKey(path))&&ancestors.has(name))return;
  const next=new Set(ancestors);next.add(name);
  for(const [name,type] of itemsAt(path)){
   if(!showHidden&&name.startsWith('.'))continue;
   if(searchKey(name).includes(q))results.push({name,type:classifiedType(name,type),path:[...path],...meta(name,type,path)});
   if(type==='folder')visit([...path,name],next)
  }
 }
 for(const root of roots)visit(root,new Set());
 return results
}
function searchResultsHTML(t,query){
 const p=prefs(t),results=recursiveSearch(searchRoots(t),query,p.hidden);
 results.sort((a,b)=>{const priority=Number(b.type==='folder')-Number(a.type==='folder');if(priority)return priority;let c=p.sort==='Tipo'?a.type.localeCompare(b.type):p.sort==='Tamanho'?a.size-b.size:p.sort==='Data'?(((()=>{var _a$created; return (_a$created = a.created) != null ? _a$created : a.date})()))-(((()=>{var _b$created; return (_b$created = b.created) != null ? _b$created : b.date})())):p.sort==='Modificação'?a.modified-b.modified:a.name.localeCompare(b.name,'pt-BR',{numeric:true});return (p.ascending?1:-1)*(c||displayPath(a.path).localeCompare(displayPath(b.path),'pt-BR'))});
 return '<div class="search-results"><div class="search-result-heading"><strong>'+results.length+' '+(results.length===1?'resultado':'resultados')+'</strong><small>'+esc(t.kind==='home'?'Todos os armazenamentos':displayPath(t.path))+'</small></div>'+(results.length?results.map(f=>{const ref=esc(JSON.stringify([...f.path,f.name]));return '<div class="search-result-row"><button class="search-result-open" data-search-open="'+ref+'">'+'<span class="search-preview">'+iconFor(f.type)+thumbnailFormatBadge(f.type,f.name)+'</span><span><strong>'+esc(f.name)+'</strong><small>'+esc(displayPath(f.path))+'</small></span></button><button class="search-result-location" data-search-location="'+ref+'" aria-label="Localizar na pasta" title="Localizar na pasta">'+icon('folder')+'</button></div>'}).join(''):'<p class="empty-message">Nenhum resultado encontrado.</p>')+'</div>'
}
function handleSearchResult(button,locate){
 let full;try{full=JSON.parse(locate?button.dataset.searchLocation:button.dataset.searchOpen)}catch(e){return}
 const path=full.slice(0,-1),name=full.slice(-1)[0],item=itemsAt(path).find(x=>x[0]===name);if(!item)return;
 const type=item[1];
 if(locate||type==='folder'){
  const destination=locate?path:full;clearSearch();$('searchInput').blur();makeTab(destination.slice(-1)[0],destination);
  if(locate){selectionMode=true;current().selected.add(name);render()}return
 }
 $('searchInput').blur();openInternalFile(name,type,path)
}
// Shared video player — local media only; codecs remain dependent on WebView.
let videoViewerState=null,videoViewerBlob=null,videoHideTimer=null,videoTapTimer=null,videoPointer=null,videoLastSave=0,videoStallTimer=null,videoLoadingTimer=null;
const vpPointers=new Map();let vpPinch=null;
const vpMedia=$('videoMedia'),vpRoot=$('videoViewer'),vpPanel=$('videoPanel');
const vpSpeedOptions=[0.25,0.5,0.75,1,1.25,1.5,1.75,2];
const vpMenuOutside=$('videoMenuOutside');
function vpRead(key,fallback){try{return ((()=>{var _JSON$parse; return (_JSON$parse = JSON.parse(localStorage.getItem(key))) != null ? _JSON$parse : fallback})())}catch(_){return fallback}}
function vpWrite(key,value){try{localStorage.setItem(key,JSON.stringify(value))}catch(_){}}
const vpPrefs=Object.assign({speed:1,fit:'contain',repeat:'none',resume:true,autoplay:true},vpRead('pandora.video.settings.v1',{}));
function vpCurrent(){return (videoViewerState == null ? void 0 : videoViewerState.queue[videoViewerState.index])}
function vpKey(f){return JSON.stringify(f.local?['import',f.name,f.local.size,f.local.lastModified]:f.path.concat(f.name))}
function vpTime(seconds){if(!Number.isFinite(seconds)||seconds<0)return '00:00';const s=Math.floor(seconds),h=Math.floor(s/3600),m=Math.floor(s/60)%60;return (h?h+':':'')+String(m).padStart(2,'0')+':'+String(s%60).padStart(2,'0')}
function vpSave(force=false){
 const s=videoViewerState,f=vpCurrent();if(!s||!f||!s.ready||!vpPrefs.resume||!Number.isFinite(vpMedia.duration))return;
 if(!force&&Date.now()-videoLastSave<5000)return;videoLastSave=Date.now();
 const raw=vpRead('pandora.video.positions.v1',{}),map=raw&&typeof raw==='object'&&!Array.isArray(raw)?raw:{},key=vpKey(f);
 delete map[key];if(vpMedia.currentTime>3&&vpMedia.currentTime<vpMedia.duration-0.3&&!vpMedia.ended)map[key]={time:vpMedia.currentTime,duration:vpMedia.duration};
 const entries=Object.entries(map).slice(-200);vpWrite('pandora.video.positions.v1',Object.fromEntries(entries));
}
function vpShow(show=true){
 const s=videoViewerState;if(!s)return;clearTimeout(videoHideTimer);
 vpRoot.classList.toggle('vp-controls-visible',show&&!s.locked&&!s.pip);
 if(show&&!s.locked&&!s.pip&&s.wantPlay&&!s.finished&&!vpMedia.paused&&!s.panel&&!s.seeking)videoHideTimer=setTimeout(()=>vpShow(false),3500);
}
function vpClosePanel(){if(!videoViewerState)return;videoViewerState.panel='';vpPanel.classList.add('hidden');vpMenuOutside.classList.add('hidden');vpPanel.replaceChildren();vpShow(true)}
function vpBack(){const s=videoViewerState;if(!s)return;if(s.panel){vpClosePanel();return}if(s.locked){vpLock(false);return}closeVideoViewer()}
function vpLock(value){const s=videoViewerState;if(!s)return;s.locked=value;vpClosePanel();vpRoot.classList.toggle('vp-locked',value);vpShow(!value)}
function vpReleaseMedia(){
 vpMedia.pause();if(vpMedia.hasAttribute('src')){vpMedia.removeAttribute('src');vpMedia.load()}
 if(videoViewerBlob){URL.revokeObjectURL(videoViewerBlob);videoViewerBlob=null}
}
function closeVideoViewer(){
 if(!videoViewerState)return;vpSave(true);videoViewerState=null;vpClearTimers();vpPointers.clear();vpPinch=null;
 if(typeof window.PandoraVideoResetRotation==='function')window.PandoraVideoResetRotation();
 clearTimeout(videoHideTimer);clearTimeout(videoTapTimer);videoPointer=null;
 vpReleaseMedia();vpPanel.replaceChildren();vpPanel.classList.add('hidden');
 vpRoot.classList.add('hidden');vpRoot.classList.remove('vp-controls-visible','vp-locked','vp-frame-ready','vp-pip');vpMenuOutside.classList.add('hidden');$('videoRetry').classList.add('hidden');
 if(document.fullscreenElement===vpRoot)(document.exitFullscreen == null ? void 0 : document.exitFullscreen().catch(() => {}));
}
function vpClearTimers(){clearTimeout(videoStallTimer);clearTimeout(videoLoadingTimer);videoStallTimer=null;videoLoadingTimer=null}
function vpSetRate(rate){
 if(!vpSpeedOptions.includes(Number(rate)))rate=1;
 try{if(vpMedia.playbackRate!==Number(rate))vpMedia.playbackRate=Number(rate);return true}catch(_){return false}
}
function vpApplyPrefs(){
 vpMedia.style.objectFit=['contain','cover','fill'].includes(vpPrefs.fit)?vpPrefs.fit:'contain';
}
function vpNotice(message,retry=false){
 $('videoViewerStatus').textContent=message;$('videoRetry').classList.toggle('hidden',!retry);
}
function vpZoomApply(){
 const s=videoViewerState;if(!s)return;
 const w=vpStage.clientWidth,h=vpStage.clientHeight,vw=vpMedia.videoWidth,vh=vpMedia.videoHeight;
 let baseW=w,baseH=h;
 if(vw&&vh&&vpPrefs.fit!=='fill'){const ratio=vpPrefs.fit==='cover'?Math.max(w/vw,h/vh):Math.min(w/vw,h/vh);baseW=vw*ratio;baseH=vh*ratio}
 const mx=Math.max(0,(baseW*s.zoom-w)/2),my=Math.max(0,(baseH*s.zoom-h)/2);
 s.x=Math.max(-mx,Math.min(mx,s.x));s.y=Math.max(-my,Math.min(my,s.y));
 vpMedia.style.transform='translate('+s.x+'px,'+s.y+'px) scale('+s.zoom+')';
}
function vpZoomReset(){const s=videoViewerState;if(!s)return;s.zoom=1;s.x=0;s.y=0;vpZoomApply()}
function vpRotate(){
 const s=videoViewerState;if(!s)return;vpClosePanel();vpZoomReset();
 if(typeof window.PandoraVideoRotate==='function'){window.PandoraVideoRotate();return}
 const orientation=screen.orientation;
 if((orientation == null ? void 0 : orientation.lock)){orientation.lock(innerWidth>innerHeight?'portrait':'landscape').catch(()=>vpNotice('A rotação depende do navegador.'))}
 else vpNotice('Use a rotação do dispositivo.');
}
function vpPip(){
 const s=videoViewerState;if(!(s == null ? void 0 : s.ready))return;vpClosePanel();vpZoomReset();
 if(typeof window.PandoraVideoPip==='function'){vpShow(false);window.PandoraVideoPip(vpMedia.videoWidth,vpMedia.videoHeight);return}
 if(document.pictureInPictureEnabled&&vpMedia.requestPictureInPicture){vpMedia.requestPictureInPicture().catch(()=>vpNotice('Janela pequena indisponível neste navegador.'));return}
 vpNotice('Janela pequena indisponível neste dispositivo.');
}
window.PandoraVideoPipChanged=function(active){
 const s=videoViewerState;if(!s)return;s.pip=Boolean(active);vpRoot.classList.toggle('vp-pip',s.pip);vpShow(!s.pip);
};
window.PandoraVideoPipFailed=function(){if(videoViewerState){window.PandoraVideoPipChanged(false);vpNotice('Janela pequena indisponível neste dispositivo.')}};
function vpWatchStall(){
 const s=videoViewerState;if(!s||!s.wantPlay||s.finished||s.seeking||vpMedia.seeking)return;
 clearTimeout(videoStallTimer);const at=vpMedia.currentTime;
 videoStallTimer=setTimeout(()=>{
  if(videoViewerState!==s||!s.wantPlay||s.finished||s.seeking||vpMedia.seeking||Math.abs(vpMedia.currentTime-at)>.2)return;
  if(vpMedia.playbackRate!==1&&!s.rateRecovered){
   s.rateRecovered=true;vpSetRate(1);vpPrefs.speed=1;vpWrite('pandora.video.settings.v1',vpPrefs);vpMedia.play().catch(()=>{});vpNotice('Velocidade restaurada para 1×.');vpWatchStall();return;
  }
  vpNotice('Reprodução interrompida. Toque para tentar novamente.',true);vpShow(true);
 },4000);
}
function vpUpdate(){
 const s=videoViewerState;if(!s)return;
 const d=Number.isFinite(vpMedia.duration)?vpMedia.duration:0,t=vpMedia.currentTime||0;
 if(!s.seeking)$('videoElapsed').textContent=vpTime(t);$('videoDuration').textContent=vpTime(d);
 $('videoSeek').disabled=!s.ready||!d;$('videoSeek').max=d||1;if(!s.seeking)$('videoSeek').value=t;
 const stopped=vpMedia.paused||s.finished||vpMedia.ended;const action=stopped?'play':'pause';if($('videoToggle').dataset.icon!==action){$('videoToggle').innerHTML=icon(action);$('videoToggle').dataset.icon=action}$('videoToggle').setAttribute('aria-label',s.finished?'Reproduzir novamente':stopped?'Reproduzir':'Pausar');
 $('videoToggle').disabled=!s.ready;$('videoPip').disabled=!s.ready;$('videoRewind').disabled=!s.ready;$('videoForward').disabled=!s.ready;
 $('videoPrevious').disabled=s.index===0&&vpPrefs.repeat!=='all';
 $('videoNext').disabled=s.index===s.queue.length-1&&vpPrefs.repeat!=='all';
 $('videoViewerCount').textContent=(s.index+1)+' / '+s.queue.length;
 $('videoMute').textContent=vpMedia.muted?'Sem som':'Som';$('videoMute').setAttribute('aria-pressed',String(vpMedia.muted));
 $('videoSpeed').textContent=vpMedia.playbackRate+'×';
}
function vpPlay(){
 const s=videoViewerState;if(!(s == null ? void 0 : s.ready))return;s.wantPlay=true;
 if(s.finished||vpMedia.ended){s.finished=false;try{vpMedia.currentTime=0}catch(_){}}
 vpMedia.play().then(()=>{if(videoViewerState===s)vpWatchStall()}).catch(()=>{if(videoViewerState===s){s.wantPlay=false;vpNotice('Não foi possível iniciar a reprodução.',true);vpUpdate();vpShow(true)}});
}
function vpToggle(){
 const s=videoViewerState;if(!(s == null ? void 0 : s.ready))return;
 if(s.finished||vpMedia.ended||vpMedia.paused)vpPlay();else{s.wantPlay=false;clearTimeout(videoStallTimer);vpMedia.pause()}
 vpShow(true);
}
function vpSeek(delta){
 const s=videoViewerState;if(!(s == null ? void 0 : s.ready)||!Number.isFinite(vpMedia.duration))return;
 s.finished=false;try{vpMedia.currentTime=Math.max(0,Math.min(vpMedia.duration,vpMedia.currentTime+delta))}catch(_){}
 vpUpdate();vpShow(true);
}
function loadVideoViewer(){
 const s=videoViewerState;if(!s)return;
 vpClearTimers();s.ready=false;s.seeking=false;s.finished=false;s.wantPlay=true;s.rateRecovered=false;s.resumeApplied=false;videoLastSave=0;vpZoomReset();vpRoot.classList.remove('vp-frame-ready');clearTimeout(videoTapTimer);videoTapTimer=null;
 const previousBlob=videoViewerBlob;videoViewerBlob=null;vpMedia.pause();
 const f=vpCurrent();$('videoViewerName').textContent=f.name;
 s.external=typeof window.PandoraOpenVideoExternal==='function'&&!f.local;
 vpNotice('');vpApplyPrefs();vpUpdate();vpShow(true);
 const nativeSource=!f.local&&typeof window.PandoraVideoSource==='function'?window.PandoraVideoSource(f):'';
 const imported=f.local||galleryLocalFiles.get(pathKey([...f.path,f.name]));
 if(!nativeSource&&imported)videoViewerBlob=URL.createObjectURL(imported);
 const src=nativeSource||videoViewerBlob;
 if(!src){vpReleaseMedia();if(previousBlob)URL.revokeObjectURL(previousBlob);vpNotice('Vídeo indisponível.',true);return}
 vpMedia.src=src;if(previousBlob)URL.revokeObjectURL(previousBlob);
 videoLoadingTimer=setTimeout(()=>{if(videoViewerState===s&&!s.ready){vpNotice('Demora ao carregar o vídeo.',true);vpShow(true)}},8000);
 vpMedia.play().catch(()=>{if(videoViewerState===s)vpShow(true)});
}
function openVideoQueue(queue,index=0){
 if(!queue.length)return;if(videoViewerState)closeVideoViewer();
 videoViewerState={queue:[...queue],original:[...queue],index:Math.max(0,Math.min(index,queue.length-1)),ready:false,seeking:false,locked:false,panel:'',shuffled:false,zoom:1,x:0,y:0,pip:false,finished:false,wantPlay:true};
 vpRoot.classList.remove('hidden');loadVideoViewer();
}
function openVideoViewer(name,path){
 const entries=itemsAt(path).filter(([n,t])=>classifiedType(n,t)==='video').map(([n])=>({name:n,path:[...path]}));
 let index=entries.findIndex(f=>f.name===name);
 if(index<0){index=entries.length;entries.push({name,path:[...path]})}
 openVideoQueue(entries,index);
}
function openStandaloneVideo(file){openVideoQueue([{name:file.name,path:[],local:file}])}
function vpSelect(index){
 const s=videoViewerState;if(!s||index<0||index>=s.queue.length)return;
 vpSave(true);s.index=index;vpClosePanel();loadVideoViewer();
}
function vpStep(delta,automatic=false){
 const s=videoViewerState;if(!s)return;
 if(automatic&&vpPrefs.repeat==='one'){s.finished=true;vpPlay();return}
 let n=s.index+delta;
 if(n<0||n>=s.queue.length){if(vpPrefs.repeat==='all')n=(n+s.queue.length)%s.queue.length;else{vpShow(true);return}}
 if(n===s.index){s.finished=true;vpPlay();return}vpSelect(n);
}
function vpShuffle(){
 const s=videoViewerState;if(!s)return;const f=vpCurrent();
 if(s.shuffled){s.queue=[...s.original];s.index=s.queue.indexOf(f);s.shuffled=false}
 else{const rest=s.queue.filter(x=>x!==f);for(let i=rest.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[rest[i],rest[j]]=[rest[j],rest[i]]}s.queue=[f,...rest];s.index=0;s.shuffled=true}
 vpUpdate();vpOpenPanel('queue');
}
function vpOpenPanel(kind){
 const s=videoViewerState;if(!s||s.locked)return;if(s.panel===kind&&kind!=='queue'){vpClosePanel();return}
 s.panel=kind;vpPanel.dataset.kind=kind;vpPanel.replaceChildren();vpPanel.classList.remove('hidden');vpMenuOutside.classList.remove('hidden');vpShow(true);
 const title=document.createElement('h3');title.textContent={queue:'Fila de reprodução',settings:'Opções',info:'Propriedades',speed:'Velocidade',fit:'Proporção',repeat:'Repetição'}[kind];vpPanel.append(title);
 const button=(label,key,fn,selected=false)=>{const b=document.createElement('button');b.type='button';b.innerHTML=icon(key)+'<span>'+esc(label)+'</span>';if(selected)b.classList.add('vp-active');b.onclick=fn;vpPanel.append(b);return b};
 const row=(label,value)=>{const el=document.createElement('div');el.className='vp-info-row';el.textContent=label+': '+value;vpPanel.append(el)};
 const setting=(key,value)=>{if(key==='speed'){s.rateRecovered=false;if(!vpSetRate(value)){vpClosePanel();vpNotice('Velocidade não suportada neste aparelho.');return}if(s.wantPlay)vpWatchStall()}vpPrefs[key]=value;vpWrite('pandora.video.settings.v1',vpPrefs);if(key==='fit'){vpApplyPrefs();vpZoomReset()}vpUpdate();vpClosePanel()};
 const choice=(label,key,field,value)=>button(label,key,()=>setting(field,value),vpPrefs[field]===value);
 if(kind==='queue'){
  button(s.shuffled?'Aleatório: ligado':'Aleatório: desligado','sort',vpShuffle,s.shuffled);
  s.queue.forEach((f,i)=>button((i+1)+'. '+f.name,'video',()=>vpSelect(i),i===s.index));
 }else if(kind==='speed'){
  vpSpeedOptions.forEach(rate=>choice(rate+'×',rate===vpMedia.playbackRate?'check':'unchecked','speed',rate));
 }else if(kind==='fit'){
  choice('Ajustar','originalratio','fit','contain');choice('Preencher','squarecrop','fit','cover');choice('Esticar','size','fit','fill');
 }else if(kind==='repeat'){
  choice('Desligada','unchecked','repeat','none');choice('Um vídeo','video','repeat','one');choice('Toda a fila','playlist','repeat','all');
 }else if(kind==='info'){
  const f=vpCurrent();row('Nome',f.name);row('Formato',f.name.split('.').pop().toUpperCase());
  row('Duração',s.ready?vpTime(vpMedia.duration):'Indisponível');row('Resolução',vpMedia.videoWidth?vpMedia.videoWidth+' × '+vpMedia.videoHeight:'Indisponível');
  if(f.path.length)row('Pasta',displayPath(f.path));if(f.local)row('Tamanho',compactBytes(f.local.size));
 }else{
  button('Velocidade ›','play',()=>vpOpenPanel('speed'));button('Proporção ›','originalratio',()=>vpOpenPanel('fit'));
  button('Repetição ›','playlist',()=>vpOpenPanel('repeat'));button('Fila de reprodução','list',()=>vpOpenPanel('queue'));
  button(vpMedia.muted?'Ativar som':'Silenciar','music',()=>{vpMedia.muted=!vpMedia.muted;vpUpdate();vpClosePanel()});
  button('Retomar posição',vpPrefs.resume?'check':'unchecked',()=>setting('resume',!vpPrefs.resume));
  button('Próximo automático',vpPrefs.autoplay?'check':'unchecked',()=>setting('autoplay',!vpPrefs.autoplay));
  if(s.external)button('Abrir com','open',()=>{$('videoOpenExternal').click();vpClosePanel()});
 }
 if(['speed','fit','repeat'].includes(kind))button('Voltar','back',()=>vpOpenPanel('settings'));
}
for(const [id,key] of [['videoBack','back'],['videoInfo','info'],['videoOptions','more'],['videoRotate','rotatecw'],['videoPip','window'],['videoQueue','list'],['videoPrevious','previous'],['videoNext','next'],['videoLock','lock'],['videoUnlock','lock']])$(id).innerHTML=icon(key);
vpMenuOutside.onclick=vpClosePanel;$('videoRotate').onclick=vpRotate;$('videoPip').onclick=vpPip;$('videoRetry').onclick=()=>{if(!videoViewerState)return;const at=vpMedia.currentTime;videoViewerState.retryAt=Number.isFinite(at)?at:0;loadVideoViewer()};
$('videoBack').onclick=vpBack;$('videoPrevious').onclick=()=>vpStep(-1);$('videoNext').onclick=()=>vpStep(1);
$('videoToggle').onclick=vpToggle;$('videoRewind').onclick=()=>vpSeek(-10);$('videoForward').onclick=()=>vpSeek(10);
$('videoMute').onclick=()=>{vpMedia.muted=!vpMedia.muted;vpUpdate();vpShow(true)};
$('videoSpeed').onclick=()=>vpOpenPanel('speed');$('videoQueue').onclick=()=>vpOpenPanel('queue');$('videoInfo').onclick=()=>vpOpenPanel('info');$('videoOptions').onclick=()=>vpOpenPanel('settings');
$('videoLock').onclick=()=>vpLock(true);$('videoUnlock').onclick=()=>vpLock(false);
$('videoSeek').addEventListener('input',()=>{const s=videoViewerState;if(!(s == null ? void 0 : s.ready))return;s.seeking=true;clearTimeout(videoHideTimer);$('videoElapsed').textContent=vpTime(Number($('videoSeek').value))});
$('videoSeek').addEventListener('change',()=>{if((videoViewerState == null ? void 0 : videoViewerState.ready)){videoViewerState.finished=false;try{vpMedia.currentTime=Number($('videoSeek').value)}catch(_){}videoViewerState.seeking=false;vpUpdate();vpShow(true)}});
$('videoOpenExternal').onclick=()=>{const f=vpCurrent();if(f&&!f.local&&typeof window.PandoraOpenVideoExternal==='function'){vpSave(true);videoViewerState.wantPlay=false;vpMedia.pause();window.PandoraOpenVideoExternal(f.name,f.path)}};
vpMedia.addEventListener('loadedmetadata',()=>{
 const s=videoViewerState,f=vpCurrent();if(!s||!f||!vpMedia.getAttribute('src')||s.resumeApplied)return;
 s.ready=true;s.resumeApplied=true;clearTimeout(videoLoadingTimer);
 const saved=((()=>{var _vpRead; return (_vpRead = vpRead('pandora.video.positions.v1', {})) == null ? void 0 : _vpRead[vpKey(f)]})());
 const resume=((()=>{var _s$retryAt; return (_s$retryAt = s.retryAt) != null ? _s$retryAt : vpPrefs.resume && saved && Math.abs(saved.duration - vpMedia.duration) < 1 ? saved.time : 0})());delete s.retryAt;
 if(Number.isFinite(resume)&&resume>0&&resume<vpMedia.duration-.3){try{vpMedia.currentTime=resume}catch(_){}}
 if(!vpSetRate(vpPrefs.speed)){vpPrefs.speed=1;vpSetRate(1);vpWrite('pandora.video.settings.v1',vpPrefs)}
 vpApplyPrefs();vpZoomApply();vpUpdate();vpNotice('');if(s.wantPlay&&vpMedia.paused)vpPlay();
});
vpMedia.addEventListener('loadeddata',()=>{if(videoViewerState&&vpMedia.readyState>=2)vpRoot.classList.add('vp-frame-ready')});
vpMedia.addEventListener('playing',()=>{if(videoViewerState){vpRoot.classList.add('vp-frame-ready');vpNotice('');vpUpdate();vpShow(true);vpWatchStall()}});
vpMedia.addEventListener('pause',()=>{const s=videoViewerState;if((s == null ? void 0 : s.ready)){vpSave(true);vpUpdate();if(!vpMedia.ended){vpShow(true);if(s.wantPlay)vpWatchStall()}}});
vpMedia.addEventListener('timeupdate',()=>{vpUpdate();vpSave();const s=videoViewerState;if((s == null ? void 0 : s.wantPlay)&&!s.finished&&!vpMedia.paused&&!vpMedia.seeking){if(s.lastProgress!==vpMedia.currentTime){s.lastProgress=vpMedia.currentTime;vpWatchStall()}}});
vpMedia.addEventListener('durationchange',vpUpdate);vpMedia.addEventListener('ratechange',vpUpdate);
vpMedia.addEventListener('waiting',vpWatchStall);vpMedia.addEventListener('stalled',vpWatchStall);vpMedia.addEventListener('seeked',()=>{vpUpdate();vpWatchStall()});
vpMedia.addEventListener('ended',()=>{
 const s=videoViewerState;if(!s||s.finished)return;s.finished=true;s.wantPlay=false;vpClearTimers();vpSave(true);vpUpdate();
 if(vpPrefs.repeat==='one'||(vpPrefs.autoplay&&(s.index+1<s.queue.length||vpPrefs.repeat==='all')))vpStep(1,true);else vpShow(true);
});
vpMedia.addEventListener('error',()=>{const s=videoViewerState;if(s&&vpMedia.getAttribute('src')&&vpMedia.error){s.wantPlay=false;vpClearTimers();vpUpdate();vpNotice('Não foi possível reproduzir este vídeo.',true);vpShow(true)}});
document.addEventListener('visibilitychange',()=>{if(document.hidden)vpSave(true)});
const vpStage=$('videoStage');
function vpPinchDistance(){const [a,b]=[...vpPointers.values()];return a&&b?Math.hypot(a.x-b.x,a.y-b.y):0}
vpStage.addEventListener('pointerdown',e=>{
 const s=videoViewerState;if(!s||s.locked||s.pip||e.button!==0||e.target.closest('button'))return;
 vpPointers.set(e.pointerId,{x:e.clientX,y:e.clientY});try{vpStage.setPointerCapture(e.pointerId)}catch(_){}
 if(vpPointers.size===1)videoPointer={id:e.pointerId,x:e.clientX,y:e.clientY,time:Date.now(),startX:s.x,startY:s.y};
 else{clearTimeout(videoTapTimer);videoTapTimer=null;videoPointer=null;vpPinch={distance:Math.max(1,vpPinchDistance()),zoom:s.zoom}}
});
vpStage.addEventListener('pointermove',e=>{
 const s=videoViewerState;if(!s||!vpPointers.has(e.pointerId))return;
 vpPointers.set(e.pointerId,{x:e.clientX,y:e.clientY});
 if(vpPinch&&vpPointers.size>=2){s.zoom=Math.max(1,Math.min(5,vpPinch.zoom*vpPinchDistance()/vpPinch.distance));vpZoomApply();return}
 if((videoPointer == null ? void 0 : videoPointer.id)===e.pointerId&&s.zoom>1){s.x=videoPointer.startX+e.clientX-videoPointer.x;s.y=videoPointer.startY+e.clientY-videoPointer.y;vpZoomApply()}
});
function vpPointerEnd(e,cancelled=false){
 if(!vpPointers.has(e.pointerId))return;vpPointers.delete(e.pointerId);const p=videoPointer,s=videoViewerState;
 if(vpPinch){if(!vpPointers.size)vpPinch=null;videoPointer=null;return}
 videoPointer=null;if(cancelled||!p||!s||s.locked||p.id!==e.pointerId)return;
 const dx=e.clientX-p.x,dy=e.clientY-p.y;
 if(s.panel){vpClosePanel();return}
 if(s.zoom===1&&Math.abs(dx)>60&&Math.abs(dx)>Math.abs(dy)*1.4){clearTimeout(videoTapTimer);videoTapTimer=null;vpSeek(dx<0?-10:10);return}
 if(Math.hypot(dx,dy)>20||Date.now()-p.time>600)return;
 if(videoTapTimer){clearTimeout(videoTapTimer);videoTapTimer=null;if(s.zoom>1){vpZoomReset();return}const rect=vpStage.getBoundingClientRect(),x=(e.clientX-rect.left)/rect.width;if(x<.35)vpSeek(-10);else if(x>.65)vpSeek(10);else vpToggle();return}
 videoTapTimer=setTimeout(()=>{videoTapTimer=null;if(videoViewerState===s)vpShow(!vpRoot.classList.contains('vp-controls-visible'))},260);
}
vpStage.addEventListener('pointerup',e=>vpPointerEnd(e));
vpStage.addEventListener('pointercancel',e=>vpPointerEnd(e,true));
window.addEventListener('resize',()=>{if(videoViewerState){vpPointers.clear();vpPinch=null;videoPointer=null;vpZoomReset()}});
function vpKeydown(e){
 if(e.key==='Escape'){e.preventDefault();vpBack();return}if((videoViewerState == null ? void 0 : videoViewerState.locked)||e.target.closest('button,input,select,textarea'))return;
 if(e.code==='Space'){e.preventDefault();vpToggle()}else if(e.key==='ArrowRight'){e.preventDefault();vpSeek(10)}else if(e.key==='ArrowLeft'){e.preventDefault();vpSeek(-10)}
}
const homeSections=new Set(['Mídia']);
function navigationMenu(){
 const groups=[
  ['Armazenamento',DEMO_STORAGE.map(r=>'<button data-nav-root="'+esc(r.name)+'">'+iconLabel(r.icon,esc(r.label))+'</button>').join('')],
  ['Mídia',['Galeria','Vídeos','Música','Biblioteca','Documentos']],
  ['Arquivos',['Downloads','Aplicativos','Compactados','Conversor','Favoritos','Lixeira']],
  ['Rede',['Nuvem']]
 ];
 const sections=groups.filter(([,items])=>!Array.isArray(items)||items.some(label=>!uiItemHidden(label))).map(([title,items])=>'<details '+(title==='Armazenamento'||title==='Mídia'?'open':'')+'><summary>'+title+'</summary>'+
   (Array.isArray(items)?items.filter(label=>!uiItemHidden(label)).map(label=>'<button data-nav-item="'+label+'">'+iconLabel(labelIcon(label),label)+'</button>').join(''):items)+'</details>').join('');
 openMenu('<nav class="drawer"><strong>PANDORA</strong>'+sections+
   (window.PandoraAndroid?'<button data-menu="classic:explorer">'+iconLabel('folder','Explorador clássico')+'</button><button data-menu="manager:windows">'+iconLabel('window','Janelas')+'</button>':'')+
   '<button data-menu="settings">'+iconLabel('settings','Configurações')+'</button></nav>','nav-menu');
}
$('menu').addEventListener('click',e=>{
 const item=e.target.closest('[data-nav-item],[data-nav-root]');
 if(!item)return;
 if(item.dataset.navRoot)makeTab(item.dataset.navRoot,[item.dataset.navRoot]);
 else shortcut(item.dataset.navItem);
});
$('pasteNew').onclick=()=>command('create:folder');
function homeHTML(){
 const storage=['Armazenamento interno','Cartão SD'].map((name,i)=>{
  const d=DEMO_STORAGE.find(v=>v.name===name);
  if(d&&d.total>0)return storageCard(d);
  return '<div class="storage-tile absent">'+iconLabel(i?'sd':'storage',name)+'<small>Indisponível</small></div>';
 }).join('');
 function section(title,items){
  const visible=items.filter(([name])=>!uiItemHidden(name));
  if(!visible.length)return '';
  return '<details class="home-section" '+(homeSections.has(title)?'open':'')+'><summary data-section="'+title+'">'+title+icon('chevron')+'</summary><div class="home-items">'+visible.map(([name,glyph])=>'<button data-shortcut="'+name+'">'+iconLabel(glyph||labelIcon(name),name)+'</button>').join('')+'</div></details>';
 }
 return '<div class="dashboard"><div class="home-storage">'+storage+'</div>'+(window.PandoraAndroid?'<button class="home-row" data-action="storage:analysis">'+iconLabel('storage','Analisador de espaço')+icon('chevron')+'</button>':'')+
 section('Mídia',[['Galeria'],['Imagens','image'],['Vídeos'],['Música'],['Biblioteca'],['Documentos','text']])+
 section('Arquivos',[['Downloads','folder'],['Aplicativos'],['Compactados'],['Conversor'],['Lixeira'],['Utilidades']])+
 '<button class="home-row" data-shortcut="Favoritos">'+iconLabel('star','Favoritos')+icon('chevron')+'</button>'+
 section('Rede',[['Nuvem'],['Abrir arquivo','open']])+'</div>';
}
$('pages').addEventListener('click',e=>{
 const summary=e.target.closest('[data-section]');
 if(summary){const name=summary.dataset.section;if(summary.parentElement.open)homeSections.delete(name);else homeSections.add(name)}
});
function sizeHomeShortcuts(){
 const grid=$('pages').querySelector('.home-shortcuts');
 if(!grid)return;
 const width=grid.getBoundingClientRect().width;
 const gap=parseFloat(getComputedStyle(grid).columnGap)||0;
 if(width>0)grid.style.setProperty('--home-tile-height',Math.max(0,(width-4*gap)/5)+'px');
}
window.addEventListener('resize',sizeHomeShortcuts);
function browserHTML(t){
 if(t.kind==='archive'&&typeof window.PandoraArchiveHTML==='function')return window.PandoraArchiveHTML(t);
 if(t.kind==='module')return typeof window.PandoraModuleHTML==='function'?window.PandoraModuleHTML(t):'<p class="empty-message">Este módulo usa os arquivos do dispositivo no aplicativo Android.</p>';
 const all=itemList(t),p=prefs(t),selecting=selectionMode&&t.id===active;
 if(t.kind==='favorites')return favoriteHTML();
 if(t.kind==='tool'&&t.title==='Configurações')return settingsHTML();
 if(t.kind==='tool'&&t.title==='Utilidades')return utilitiesHTML();
 if(t.kind==='tool'&&t.title==='Backup')return '<div class="tool-page utilities-page"><div class="utility-actions"><button data-app-backups>'+iconLabel('app','Escolher aplicativo instalado')+'</button><button data-backup-dir>'+iconLabel('folder','Backup de Aplicativos')+'</button></div><p class="note">Abra as informações do aplicativo para guardar os APKs. O backup não inclui dados de contas.</p></div>';
 if(t.kind==='tool'&&t.title==='Nuvem')return '<div class="tool-page utilities-page"><div class="utility-actions"><button data-action="localfile">'+iconLabel('cloud','Abrir pelo seletor do Android')+'</button></div><p class="note">Os serviços disponíveis dependem dos provedores de arquivos configurados no dispositivo.</p></div>';
 if(t.kind==='tool'&&t.title==='Compactar / Descompactar')return '<div class="tool-page utilities-page"><h2>'+iconLabel('archive','Compactar / Descompactar')+'</h2><p>Selecione arquivos ou pastas no Explorador e escolha Compactar. Para extrair, selecione um arquivo compactado compatível e escolha Extrair, ou toque no ZIP para ver o conteúdo.</p><div class="utility-actions"><button data-archive-browse>'+iconLabel('folder','Abrir armazenamento')+'</button></div></div>';
 if(t.kind==='tool')return '<div class="tool-page"><h2>'+iconLabel(labelIcon(t.title),esc(t.title))+'</h2><p>'+esc(toolDescriptions[t.title]||'')+'</p></div>';
 return explorerGridHTML(t,all,p,false)
}
function listDate(value){
 const n=Number(value);if(!Number.isFinite(n)||n<=0)return '';
 const d=new Date(n);return Number.isNaN(d.getTime())?'':d.toLocaleDateString('pt-BR',{day:'2-digit',month:'2-digit',year:'numeric'});
}
function listCountText(count){
 if(!count||count.error)return (count == null ? void 0 : count.error)?'Indisponível':'…';
 const folders=Number(count.folders),files=Number(count.files);if(!Number.isFinite(folders)||!Number.isFinite(files)||folders<0||files<0)return 'Indisponível';
 const prefix=count.partial?'≥ ':'';
 return prefix+folders.toLocaleString('pt-BR')+(folders===1?' pasta':' pastas')+' · '+prefix+files.toLocaleString('pt-BR')+(files===1?' arquivo':' arquivos');
}
function listDetailHTML(f,t,p){
 if(p.view!=='lista'||p.size==='small')return '';
 const date=p.size==='large'?listDate(t.path&&t.path[0]==='Lixeira'&&f.date?f.date:(f.modified||f.date)):'';
 let text='',attr='';
 if(f.type==='folder'){
  const count=f.folderCount||(typeof window.PandoraFolderCount==='function'?window.PandoraFolderCount(t,f):null);
  text=listCountText(count);
  if(!count&&typeof window.PandoraFolderCount==='function')attr=' data-folder-count="'+esc(f.name)+'"';
 }else text=f.sizeKnown===false||f.size==null||!Number.isFinite(Number(f.size))||Number(f.size)<0?'—':compactBytes(Number(f.size));
 return '<span class="file-list-details">'+(p.size==='large'?'<small class="file-list-date">'+esc(date||'—')+'</small>':'')+'<small class="file-list-value"'+attr+'>'+esc(text)+'</small></span>';
}
function explorerGridHTML(t,all,p,selecting=false,attribute='data-file',emptyMessage=''){
 return (all.length?'<div class="file-grid size-'+p.size+' '+(p.view==='lista'?'list-view':p.view==='compactar'?'compact-view':'')+' '+(selecting?'selecting':'')+'">'+all.map(f=>'<button class="file-item '+(f.name.startsWith('.')?'is-hidden ':'')+(t.selected.has(f.name)&&selecting?'selected':'')+'" '+attribute+'="'+esc(f.name)+'" data-type="'+esc(f.type)+'" aria-pressed="'+(selecting&&t.selected.has(f.name))+'">'+'<span class="file-preview-wrap">'+(typeof window.PandoraFilePreview==='function'?window.PandoraFilePreview(f,t):iconFor(f.type))+thumbnailFormatBadge(f.type,f.originalName||f.name)+(selecting?'<span class="selection-check">'+icon(t.selected.has(f.name)?'check':'unchecked')+'</span>':'')+'</span>'+'<span class="file-label"><span class="file-name-text">'+esc(f.name)+'</span>'+(t.path&&t.path[0]==='Lixeira'&&f.original?'<span class="file-original" title="'+esc(f.original)+'">'+esc(f.original)+'</span>':'')+(t.kind==='folder'&&t.path[0]!=='Lixeira'?fileTagBadge([...t.path,f.name]):'')+'</span>'+listDetailHTML(f,t,p)+'</button>').join('')+'</div>':'<p class="empty-message">'+(emptyMessage||(nameEmpty(t)?'Pasta vazia.':'Nenhum resultado encontrado.'))+'</p>')
}
function nameEmpty(t){return !folderItems(t).length}
function isTrash(t=current()){return t.path[0]==='Lixeira'}
let lastRenderedTab=null, galleryContinuationCleanup=null;
function watchGalleryContinuation(){
 if(galleryContinuationCleanup)galleryContinuationCleanup();
 const page=$('pages').querySelector('[data-page="'+active+'"]');
 const next=page&&page.querySelector('[data-gallery-more]');
 if(!next)return;
 const tab=current(), location=pathKey(tab.path), query=searchQuery(tab);
 let observer=null, queued=false, stopped=false;
 const cleanup=()=>{
  stopped=true;
  if(observer)observer.disconnect();
  page.removeEventListener('scroll',check);
  if(galleryContinuationCleanup===cleanup)galleryContinuationCleanup=null;
 };
 const advance=()=>{
  if(stopped||queued)return;
  queued=true;
  requestAnimationFrame(()=>{
   queued=false;
   if(stopped||current()!==tab||pathKey(tab.path)!==location||searchQuery(tab)!==query||!page.contains(next))return;
   if(deferGestureRefresh(tab))return;
   cleanup();
   tab.galleryPageLimit=(Number(tab.galleryPageLimit)||48)+48;
   render();
  });
 };
 function check(){
  if(next.getBoundingClientRect().top<=page.getBoundingClientRect().bottom+300)advance();
 }
 galleryContinuationCleanup=cleanup;
 page.addEventListener('scroll',check,{passive:true});
 if(typeof IntersectionObserver!=='undefined'){
  observer=new IntersectionObserver(entries=>{if(entries.some(e=>e.isIntersecting))advance();},{root:page,rootMargin:'300px'});
  observer.observe(next);
 }
 check();
}
// Append only when every previously rendered card and the layout are unchanged.
function galleryCanAppend(previous,next){return !!previous&&!!next&&previous.prefix===next.prefix&&next.cards.length>previous.cards.length&&previous.cards.every((card,index)=>card===next.cards[index])}
// Reconcile bounded gallery cards by their stable markup. Move existing DOM
// nodes rather than recreating decoded images, even when sort order changes.
function galleryCardIdentity(markup){return markup.replace(/(<small class="gallery-count">)[^<]*(<\/small>)/,'$1$2');}
function galleryReconcile(section,grid,previous,next){
 if(!previous||!next||previous.prefix!==next.prefix||grid.children.length!==previous.cards.length)return false;
 const old=new Map(),nodes=Array.from(grid.children);
 previous.cards.forEach((markup,i)=>old.set(galleryCardIdentity(markup),{node:nodes[i],markup}));
 const wanted=new Set();
 for(let i=0;i<next.cards.length;i++){
  const markup=next.cards[i],match=old.get(galleryCardIdentity(markup));let node=match&&match.node;
  if(node&&match.markup!==markup){
   const count=node.querySelector('.gallery-count'),value=markup.match(/<small class="gallery-count">([^<]*)<\/small>/);
   if(count&&value)count.textContent=value[1];
  }
  if(!node){const template=document.createElement('template');template.innerHTML=markup;node=template.content.firstElementChild;if(!node)return false;}
  wanted.add(node);
  if(grid.children[i]!==node)grid.insertBefore(node,grid.children[i]||null);
 }
 for(const node of Array.from(grid.children))if(!wanted.has(node))node.remove();
 // The banner and end-of-list marker can change without touching the grid.
 if((previous.banner||'')!==(next.banner||'')){
  if(previous.banner&&section.firstElementChild&&section.firstElementChild!==grid)section.firstElementChild.remove();
  if(next.banner)section.insertAdjacentHTML('afterbegin',next.banner);
 }
 while(grid.nextSibling)grid.nextSibling.remove();
 const end=next.suffix.slice('</div>'.length);if(end)grid.insertAdjacentHTML('afterend',end);
 return true;
}
function render(){
 syncViewOnlyLocation();
 if(lastRenderedTab!==null){const old=$('pages').querySelector('[data-page="'+lastRenderedTab+'"]');const tab=tabs.find(x=>x.id===lastRenderedTab);if(old&&tab&&!tab._resetScroll)tab._scrollTop=old.scrollTop;if(tab)tab._resetScroll=false}
 const index=tabs.findIndex(t=>t.id===active);const tabsHTML='<div class="tab-track">'+tabs.map(t=>'<button class="tab '+(t.id===active?'active':'')+'" data-tab="'+t.id+'"><span class="tab-title">'+icon(t.kind==='home'?'home':t.kind==='archive'?'archive':labelIcon(t.title))+'<span class="tab-name">'+esc(t.title)+'</span></span>'+(t.id!==tabs[0].id?'<span class="tab-x" data-close="'+t.id+'" title="Fechar janela">'+icon('close')+'</span>':'')+'</button>').join('')+'</div>'+storageIndicatorHTML();if($('tabs')._pandoraHTML!==tabsHTML){const oldTrack=$('tabs').querySelector('.tab-track');const left=(oldTrack == null ? void 0 : oldTrack.scrollLeft)||0;$('tabs').innerHTML=tabsHTML;$('tabs')._pandoraHTML=tabsHTML;const track=$('tabs').querySelector('.tab-track');if(track)track.scrollLeft=left}
 const pages=$('pages'),signature=tabs.map(t=>t.id).join(',');
 if(pages.dataset.tabSignature!==signature){
  pages.innerHTML=tabs.map(t=>'<section class="page" data-page="'+t.id+'"></section>').join('');
  pages.dataset.tabSignature=signature;
 }
 for(const tab of tabs){
  const section=pages.querySelector('[data-page="'+tab.id+'"]');
  if(tab.id!==active){if(section.childNodes.length)section.replaceChildren();section._pandoraHTML=null;section._galleryFrame=null;section._selectionNodes=null;section._selectionMode=false;tab._selectionModel=null;continue}
  if(tab.kind==='gallery')tab._galleryFrame=null;
  const html=tab.kind==='gallery'?galleryHTML(tab,selectionMode?(tab.gallerySelectionQuery||''):searchQuery(tab)):tab.kind==='module'?browserHTML(tab):searchQuery(tab)?searchResultsHTML(tab,searchQuery(tab)):tab.kind==='home'?homeHTML():browserHTML(tab);
  const keep=(tab.kind==='archive'||tab.kind==='gallery'||tab.kind==='module'||tab.kind==='folder'&&!searchQuery(tab))&&section._pandoraHTML===html;
  const frame=tab.kind==='gallery'?tab._galleryFrame:null,previous=section._galleryFrame;
  const grid=section.querySelector('.gallery-grid');
  if(!keep){
   if(grid&&galleryReconcile(section,grid,previous,frame)){
    // Retained tiles keep their decoded thumbnail and in-flight image request.
   }else if(grid&&previous&&grid.children.length===previous.cards.length&&galleryCanAppend(previous,frame)){
    grid.insertAdjacentHTML('beforeend',frame.cards.slice(previous.cards.length).join(''));
    ((()=>{var _section$querySelecto; return (_section$querySelecto = section.querySelector('[data-gallery-more]')) == null ? void 0 : _section$querySelecto.remove()})());
    const more=frame.suffix.slice('</div>'.length);if(more)grid.insertAdjacentHTML('afterend',more);
   }else section.innerHTML=html;
  }
  section._galleryFrame=frame;section._pandoraHTML=html;
 }
 sizeHomeShortcuts();
 lastRenderedTab=active;const activePage=$('pages').querySelector('[data-page="'+active+'"]');if(activePage)activePage.scrollTop=current()._scrollTop||0;
 $('pages').style.transform='translateX(-'+(index*100)+'%)';rebuildSelectionModel(current());syncSelectionCards(current(),null,true);renderPageChrome();
 const track=$('tabs').querySelector('.tab-track'),activeTab=(track == null ? void 0 : track.querySelector('.tab.active'));if(track&&activeTab){const a=activeTab.getBoundingClientRect(),b=track.getBoundingClientRect();if(a.left<b.left)track.scrollLeft-=b.left-a.left;else if(a.right>b.right)track.scrollLeft+=a.right-b.right}
 watchGalleryContinuation();
}
function renderPageChrome(){const t=current(),home=t.kind==='home',sel=selectionMode&&!home;
 const gallery=t.kind==='gallery',inAlbum=gallery&&t.path.length>0,gp=gallery?galleryPrefs(t):galleryDefaults;
 document.querySelector('.top').classList.toggle('gallery-top',gallery);
 $('galleryCamera').classList.toggle('hidden',!gallery||sel);$('galleryMode').classList.toggle('hidden',!gallery||sel);
 const cameraLabel=inAlbum?(gp.showNames===false?'Exibir nomes':'Ocultar nomes'):'Abrir câmera';
 const modeLabel=inAlbum?(gp.originalRatio?'Exibir quadrado 1:1':'Exibir formato original'):(t.galleryFlat?'Exibir pastas':'Exibir todos os conteúdos');
 $('galleryCamera').innerHTML=icon(inAlbum?(gp.showNames===false?'namesoff':'names'):'camera');
 $('galleryMode').innerHTML=icon(inAlbum?(gp.originalRatio?'originalratio':'squarecrop'):(t.galleryFlat?'folder':'grid'));
 $('galleryCamera').setAttribute('aria-label',cameraLabel);$('galleryCamera').title=cameraLabel;
 $('galleryMode').setAttribute('aria-label',modeLabel);$('galleryMode').title=modeLabel;
 document.querySelector('.top').classList.toggle('browsing',!home);document.querySelector('.top').classList.toggle('selecting',sel);
 const searching=searchOpen&&!sel&&canSearch(t);document.querySelector('.top').classList.toggle('searching',searching);$('searchBox').classList.toggle('hidden',!searching);$('searchClose').classList.remove('hidden');$('searchFieldIcon').innerHTML=searchIcon;
 $('searchInput').placeholder=t.kind==='module'?'Pesquisar em '+t.title+'…':'Pesquisar arquivos e pastas…';
 $('navLabel').classList.toggle('hidden',home);$('appVersion').classList.toggle('hidden',!home);$('navLabel').innerHTML=sel?esc(t.selected.size+' / '+selectionKeys(t).length):esc(t.title)+(t.path.length>1?'<small>'+esc(t.path.slice(0,-1).join(' / '))+'</small>':'');
 $('moreBtn').style.visibility='';$('backBtn').style.opacity=1;$('backBtn').innerHTML=home?'<svg class="p-icon" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2"><path d="M3 6h18M3 12h18M3 18h18"/></svg>':icon(sel?'close':'back');$('backBtn').setAttribute('aria-label',home?'Menu':sel?'Cancelar seleção':'Voltar');
 const all=sel?selectionKeys(t):[],checked=all.length>0&&t.selected.size===all.length&&all.every(x=>t.selected.has(x));
 $('searchBtn').style.visibility=sel||canSearch(t)?'':'hidden';$('searchBtn').innerHTML=sel?icon(checked?'check':'unchecked'):searchIcon;$('searchBtn').setAttribute('aria-label',sel?'Marcar todos / Desmarcar todos':'Pesquisar');
 $('normalBottom').classList.toggle('hidden',!home);$('selectionBottom').classList.toggle('hidden',!sel||gallery||t.kind==='favorites'||t.kind==='module'||isTrash(t));$('gallerySelectionBottom').classList.toggle('hidden',!sel||!gallery||galleryAlbumMode(t));if(gallery&&sel&&!galleryAlbumMode(t)){const picked=gallerySelected(t);$('gallerySelectionBottom').querySelectorAll('button').forEach(b=>{b.disabled=b.dataset.gallerySelectionAction!=='cancel'&&(!picked.length||(b.dataset.gallerySelectionAction==='locate'&&!picked.every(f=>pathKey(f.path)===pathKey(picked[0].path))))})}$('trashBottom').classList.toggle('hidden',!isTrash(t));$('trashBottom').classList.toggle('trash-selecting',sel);$('trashBottom').querySelectorAll('button').forEach(b=>{const selecting=['trashcancel','trashall','restore','delete'].includes(b.dataset.operation);b.hidden=selecting!==sel||b.dataset.operation==='trashempty'&&t.path.length!==1;b.disabled=['restore','delete','trashproperties'].includes(b.dataset.operation)&&!t.selected.size;});
 $('pasteBottom').classList.toggle('hidden',!clipboard||sel||t.kind!=='folder'||isTrash(t));
 $('selectionBottom').querySelectorAll('button').forEach(b=>{const blocked=sel&&t.kind==='folder'&&!isTrash(t)&&b.dataset.operation==='rename'&&selectionMixed(t);b.disabled=!t.selected.size||blocked;b.title=blocked?'Selecione apenas pastas ou apenas arquivos para renomear.':''});

 updatePathSelectionBar(t);if(typeof window.PandoraSelectionChrome==='function')window.PandoraSelectionChrome(t);
}
// Selection is an overlay; don't recreate already-loaded media to change marks.
const selectionSelector='[data-file],[data-zip-file],[data-gallery-media],[data-gallery-album],[data-module-key],[data-favorite-key]';
function selectionKey(node){return node.getAttribute('data-gallery-media')||node.getAttribute('data-gallery-album')||node.getAttribute('data-module-key')||node.getAttribute('data-favorite-key')||node.getAttribute('data-zip-file')||node.getAttribute('data-file');}
function selectionNodeAllowed(t,node){return t.kind!=='gallery'||(galleryAlbumMode(t)?node.hasAttribute('data-gallery-album'):node.hasAttribute('data-gallery-media'));}
function syncSelectionCards(t,changed=null,reindex=false){
 const page=$('pages').querySelector('[data-page="'+t.id+'"]');if(!page)return;
 if(reindex||!page._selectionNodes){page._selectionNodes=new Map();page.querySelectorAll(selectionSelector).forEach(node=>page._selectionNodes.set(selectionKey(node),node));}
 const sel=selectionMode&&t.id===active,was=page._selectionMode===true;
 if(was!==sel||reindex){page.querySelectorAll('.file-grid').forEach(g=>g.classList.toggle('selecting',sel));page.classList.toggle('selection-active',sel);}
 if(!sel&&!was){page._selectionMode=false;return;}
 const keys=changed&&was===sel&&!reindex?changed:page._selectionNodes.keys();
 for(const key of keys){const node=page._selectionNodes.get(key);if(!node||!node.isConnected)continue;
  const gallery=node.hasAttribute('data-gallery-media')||node.hasAttribute('data-gallery-album'),module=node.hasAttribute('data-module-key'),favorite=node.hasAttribute('data-favorite-key'),eligible=sel&&selectionNodeAllowed(t,node),marked=eligible&&t.selected.has(key);
  node.classList.toggle(gallery?'gallery-selected':'selected',marked);node.setAttribute('aria-pressed',String(marked));
  const holder=node.querySelector(gallery?'.gallery-cover':module?'.module-thumb,.book-cover':favorite?'.favorite-preview':'.file-preview-wrap')||node;
  const cls=gallery||module||favorite?'gallery-select-mark':'selection-check';let mark=holder.querySelector('.'+cls);
  if(!eligible){if(mark)mark.remove();continue;}
  if(!mark){mark=document.createElement('span');mark.className=cls;holder.appendChild(mark);}
  if(mark.dataset.marked!==String(marked)){mark.dataset.marked=String(marked);mark.innerHTML=icon(marked?'check':'unchecked');}
 }
 page._selectionMode=sel;
}
function refreshSelection(t,changed=null){if(current()!==t)return;syncSelectionCards(t,changed);renderPageChrome();}
function beginSelection(t,galleryKind=null){if(selectionMode)return;const q=searchQuery(t);if(t.kind==='gallery'){t.gallerySelectionQuery=q;t.gallerySelectionKind=galleryKind||((!(t._galleryVisibleMedia||[]).length&&(t._galleryVisibleAlbums||[]).length)?'album':'media');}if(t.kind==='module')t.moduleSelectionQuery=q;t.selected.clear();clearSearch();selectionMode=true;if(t.kind==='gallery')rebuildSelectionModel(t);}
function selectionTap(t,key){if(!selectRangeTap(t,key)){if(t.selected.has(key))t.selected.delete(key);else t.selected.add(key);refreshSelection(t,[key]);}else refreshSelection(t);}
function selectAllVisible(t){const q=searchQuery(t);beginSelection(t);rangeSelection=null;if(q&&['folder','archive'].includes(t.kind))render();const keys=selectionKeys(t);if(keys.length&&keys.every(k=>t.selected.has(k)))t.selected.clear();else keys.forEach(k=>t.selected.add(k));refreshSelection(t);}
function selectAllOnly(t){selectionKeys(t).forEach(k=>t.selected.add(k));rangeSelection=null;refreshSelection(t);}
function invertVisibleSelection(t){for(const k of selectionKeys(t)){if(t.selected.has(k))t.selected.delete(k);else t.selected.add(k)}rangeSelection=null;refreshSelection(t);}
function clearVisibleSelection(t){t.selected.clear();rangeSelection=null;refreshSelection(t);}
function selectionControls(t){return selectionKeys(t).length?[['Selecionar tudo','selectall'],['Inverter seleção','selectinvert'],['Desmarcar tudo','selectclear']]:[]}
function toast(msg){clearTimeout(toastTimer);$('toast').textContent=msg;$('toast').classList.remove('hidden');toastTimer=setTimeout(()=>$('toast').classList.add('hidden'),2700)}
function hideMenu(){$('menu').classList.add('hidden');$('overlay').classList.add('hidden');$('moreBtn').setAttribute('aria-expanded','false')}
function positionMenu(){
 const m=$('menu'),r=$('moreBtn').getBoundingClientRect(),a=$('app').getBoundingClientRect();
 const top=Math.max(4,Math.round(r.bottom-a.top+2));
 m.style.top=top+'px';m.style.right=Math.max(5,Math.round(a.right-r.right))+'px';
 m.style.maxHeight=Math.max(70,Math.floor(a.height-top-8))+'px';
}
function menuHeading(title,key='more',back=false){
 return '<div class="menu-heading">'+(back?'<button data-menu="main" aria-label="Voltar">'+icon('back')+'</button>':'')+iconLabel(key,esc(title))+'</div>';
}
function openMenu(html,variant='',preserveScroll=false){
 const m=$('menu'),scroll=preserveScroll&&!m.classList.contains('hidden')?m.scrollTop:0;
 m.classList.remove('nav-menu','visual-menu','new-menu','selection-menu','module-hide-menu');
 if(variant)m.classList.add(variant);
 m.innerHTML=html;
 positionMenu();m.classList.remove('hidden');$('overlay').classList.remove('hidden');
 $('moreBtn').setAttribute('aria-expanded','true');m.scrollTop=scroll;
}
function menuChoiceGroup(title,key,field,choices,selected,attributes){
 return '<div class="visual-heading">'+iconLabel(key,esc(title))+'</div><div class="choice-group" data-group="'+esc(field)+'">'+choices.map(([value,label,ico])=>{const chosen=String(selected)===String(value);return '<button class="'+(chosen?'chosen':'')+'" aria-pressed="'+chosen+'" '+attributes(value)+'>'+iconLabel(ico,esc(label))+'</button>'}).join('')+'</div>';
}
function showMenu(options,head='Opções',back=false){
 // Preserve relative ordering of all other actions.
 const isRefresh=([label])=>label.trim()==='Atualizar';
 options=[...options.filter(isRefresh),...options.filter(o=>!isRefresh(o))];
 const nested=back||head==='Novo'||head==='Abrir como'||head==='Selecionar',selection=selectionMode&&!nested;
 const title=selection&&head==='Opções'?'Opções de seleção':head;
 const body=options.filter(([,action])=>!(nested&&action==='main')).map(([label,action])=>{
  const expand=label.endsWith('›'),active=action==='viewOnly'&&!!viewOnlyRules[pathKey(current().path)];
  return '<button class="submenu-row'+(active?' menu-active':'')+'" data-menu="'+esc(action)+'"'+(active?' aria-current="true"':'')+'>'+iconLabel(actionIcons[action]||(isRefresh([label])?'refresh':'info'),esc(label.replace(/\s*›$/,'')))+(expand?icon('chevron'):'')+'</button>';
 }).join('');
 openMenu(menuHeading(title,head==='Novo'?'plus':head==='Abrir como'?'open':head==='Escondidos'?'eye':selection?'check':'more',nested)+body,selection?'selection-menu':nested?'new-menu':'');
}
function mainMenu(){
 const t=current();
 if(selectionMode&&pathSelectionMode(t)){const picked=pathSelectedRows(t);showMenu([[rangeLabel(t),'selectrange'],...(picked.length?[['Detalhes','pathselected:info'],['Etiquetas','pathselected:tags'],...(sameParentPaths(picked)?[['Localizar na pasta','pathselected:locate']]:[]),[pathFavoriteLabel(t,picked),'pathselected:favorite']]:[])],'Opções de seleção');return}
 if(current().kind==='gallery'){if(selectionMode){const picked=gallerySelected(current());const options=[[rangeLabel(current()),'selectrange'],['Propriedades','galleryselected:info'],['Localizar na pasta','galleryselected:locate']];if(picked.length&&picked.every(f=>f.type==='video'))options.unshift(['Reproduzir em sequência','galleryselected:play']);if(picked.length)options.push(['Reproduzir slider','galleryselected:slide']);if(picked.length&&picked.every(f=>f.type==='image'&&/\.(jpg|jpeg|jpe|png|bmp|webp)$/i.test(f.name))&&typeof window.PandoraBatchResize==='function')options.push(['Redimensionar imagens','galleryselected:resize']);if(picked.length&&picked.every(f=>pathKey(f.path)===pathKey(picked[0].path))&&typeof window.PandoraViewerReturn==='function')options.push(['Copiar','galleryselected:copy'],['Cortar','galleryselected:cut'],['Renomear','galleryselected:rename'],['Compartilhar','galleryselected:share']);if(picked.length)options.push(['Etiquetas','galleryselected:tags'],galleryAllFavorites(picked)?['Remover dos favoritos','galleryselected:unfavorite']:['Adicionar aos favoritos','galleryselected:favorite'],['Apagar','galleryselected:delete']);options.push(...selectionControls(current()));showMenu(options);return}const options=[['Visualização　›','visual'],['Filtrar mídia','galleryfilter'],['Pastas da galeria','galleryfolders']];const albums=(t._galleryVisibleAlbums||[]).length,media=(t._galleryVisibleMedia||[]).length;if(albums||media)options.push(['Selecionar','select'],['Selecionar por intervalo','selectrange']);if(albums&&media)options.push(['Selecionar pastas','selectalbums'],['Selecionar pastas por intervalo','selectalbumsrange']);if(current().path.length)options.push(['Organizar pasta','gallery:album'],['Reproduzir slider','galleryslide']);showMenu(options);return}
 if(isTrash(current())&&!selectionMode){showMenu([['Visualização　›','visual'],['Selecionar por intervalo','selectrange'],['Selecionar por extensão','selectextension'],...(window.PandoraAndroid?[['Atualizar','trash:refresh']]:[])]);return}
 if(isTrash(current())&&selectionMode){showMenu([...(window.PandoraAndroid?[['Atualizar','trash:refresh']]:[]),['Visualização　›','visual'],[rangeLabel(current()),'selectrange'],...(current().selected.size?[['Propriedades','trashproperties']]:[])],'Opções de seleção');return}
 if(selectionMode){const actions=selectionActions();if(current().kind==='folder')actions.unshift([rangeActive(current())?'Desativar seleção por intervalo':'Selecionar por intervalo','selectrange']);actions.push(...selectionControls(current()));if(actions.length){showMenu(actions,'Opções de seleção');return}showMenu([],'Opções de seleção');$('menu').insertAdjacentHTML('beforeend','<div class="menu-head">'+(current().selected.size?'Nenhuma opção disponível.':'Selecione pastas ou arquivos.')+'</div>');return}
 if(current().kind==='home'){showMenu([['Nova janela','new'],['Configurações','settings']]);return}
 if(current().kind==='favorites'){showMenu([['Nova janela','new'],...(favorites.length?[['Selecionar','select'],['Selecionar por intervalo','selectrange']]:[])]);return}
 if(current().kind==='tool'){showMenu([['Nova janela','new'],['Visual','visual']]);return}
 showMenu([['Novo　›','newmenu'],['Visualização　›','visual'],[viewOnlyRules[pathKey(current().path)]?'Visualizar Apenas (ativo)　›':'Visualizar Apenas　›','viewOnly'],...(t.kind==='folder'&&!isTrash(t)?[['Etiquetas da pasta','foldertags']]:[]),['Selecionar　›','selectoptions'],...(window.PandoraAndroid&&current().path[0]!=='Lixeira'?[['Atualizar','explorer:refresh']]:[])]);
}
function newMenu(){showMenu([['‹ Voltar','main'],['Pasta','create:folder'],['Arquivo de texto','create:text'],['Arquivo','create:file']],'Novo')}
function galleryGridOptions(p){
 const col=(label,key)=>'<div class="visual-heading">'+iconLabel('grid',label)+'</div><div class="choice-group" data-group="columns">'+Array.from({length:8},(_,i)=>'<button data-pref="'+key+'" data-value="'+(i+1)+'" class="'+(galleryColumns(p,key)===i+1?'chosen':'')+'">'+(i+1)+'</button>').join('')+'</div>';
 return col('Colunas','columns');
}
$('menu').addEventListener('change',e=>{
 const k=({animateThumbs:'animateGifs',galleryShowNames:'showNames',galleryOriginalRatio:'originalRatio'})[e.target.id];
 if(k&&current().kind==='gallery')setPref(k,e.target.checked)
});
function visualMenu(){
 const t=current(),p=prefs(t),m=$('menu');
 const group=(name,options,k)=>menuChoiceGroup(name,{view:'eye',size:'size',sort:'sort',ascending:'sort'}[k],k,options.map(([label,val])=>[val,label,prefIcons[val]]),p[k],val=>'data-pref="'+k+'" data-value="'+esc(val)+'"');
 const body=menuHeading('Visualização','eye',true)+group('Visualizar',[['Grade','grade'],['Compacto','compactar'],['Lista','lista']],'view')+(t.kind==='gallery'&&p.view==='grade'?galleryGridOptions(p):'')+(t.kind==='gallery'?'<label class="delete-check"><input type="checkbox" id="animateThumbs" '+(p.animateGifs===true?'checked':'')+'>GIFs animados</label>':'')+(t.kind==='gallery'&&t.path.length?'<label class="delete-check"><input type="checkbox" id="galleryShowNames" '+(p.showNames!==false?'checked':'')+'>Mostrar nomes</label><label class="delete-check"><input type="checkbox" id="galleryOriginalRatio" '+(p.originalRatio===true?'checked':'')+'>Proporção original</label>':'')+(t.kind==='gallery'?'<div class="visual-heading">'+iconLabel('folder','Agrupamento')+'</div><div class="gallery-grouping">'+[['folders','Pastas'],['subfolders','Subpastas']].map(([v,label])=>'<button data-pref="grouping" data-value="'+v+'" role="radio" aria-checked="'+(galleryGrouping===v)+'">'+iconLabel(galleryGrouping===v?'check':'unchecked',label)+'</button>').join('')+'</div>':'')+group('Tamanho',[['Grande','large'],['Médio','medium'],['Pequeno','small']],'size')+group('Ordenar',[['Nome','Nome'],['Tipo','Tipo'],['Tamanho','Tamanho'],['Data de criação','Data'],['Data de modificação','Modificação']],'sort')+group('Direção',[['Crescente','true'],['Decrescente','false']],'ascending')+'<label class="check-row"><input id="applyAll" type="checkbox" '+((t.kind==='gallery'?galleryApplyAll:applyAll)?'checked':'')+'>'+iconLabel('folder','Aplicar a todas as pastas')+'</label>'+(isTrash(t)?'':'<label class="check-row"><input id="showHidden" type="checkbox" '+(p.hidden?'checked':'')+'>'+iconLabel('eye','Mostrar Arquivos Ocultos')+'</label>');
 openMenu(body,'visual-menu',true);
}
function sortMenu(){visualMenu()}

function modal(title,html){stopAlbumCoverContinuation();releaseLocalPreview();hideMenu();$('modalTitle').textContent=title;$('modalBody').innerHTML=html;decorateModal(title);$('modalClose').classList.toggle('hidden',['Falha na operação','Compactar','Renomear','Renomear em lote','Apagar','Limpar tudo','Restaurar','Extrair','Instalar','Conflito de nome','Selecionar por extensão','Filtrar mídia','Reproduzir slider'].includes(title));$('modal').classList.remove('hidden')}
function closeModal(){stopAlbumCoverContinuation();releaseLocalPreview();$('modal').classList.add('hidden');if((pasteContext == null ? void 0 : pasteContext.waiting)){pasteContext=null;clipboard=null;render();toast('Transferência interrompida')}}
function aggregate(items,includeRoots=false,basePath=current().path){
 let folders=0,files=0,bytes=0;
 function visit(name,type,ancestors,include,path){if(type!=='folder'){files++;bytes+=meta(name,type).size;return}if(include)folders++;if(ancestors.has(name))return;const next=new Set(ancestors);next.add(name);for(const [n,t] of itemsAt(path))visit(n,t,next,true,[...path,n])}
 for(const [name,type] of items)visit(name,type,new Set(),includeRoots,[...basePath,name]);
 return {folders,files,bytes}
}
function formatBytes(bytes){return (bytes/1e6).toLocaleString('pt-BR',{minimumFractionDigits:2,maximumFractionDigits:2})+' MB ('+bytes.toLocaleString('pt-BR')+' bytes)'}
function dateLabel(ms){const d=new Date(ms),pad=n=>String(n).padStart(2,'0');return pad(d.getUTCDate())+'/'+pad(d.getUTCMonth()+1)+'/'+d.getUTCFullYear()+' • '+pad(d.getUTCHours())+':'+pad(d.getUTCMinutes())+':'+pad(d.getUTCSeconds())+' H'}
function detail(){
 const t=current(),items=chosenItems(t);if(!items.length)return;
 const single=items.length===1,[name,type]=items[0],a=aggregate(items,!single),metadata=meta(name,type,t.path);
 const row=(label,value)=>'<div class="property-row"><span>'+label+':</span><span>'+esc(value)+'</span></div>';
 let body='<div class="property-name">'+icon(single?({folder:'folder',doc:'text',image:'image',video:'video',audio:'music',archive:'archive',app:'app'}[type]||'file'):'files')+'<strong>'+esc(single?name:'Múltiplos ficheiros')+'</strong></div>';
 if(single){const format=PandoraFormats.identify(name,type);body+=row('Tipo',type==='folder'?'Pasta':format.description);if(type!=='folder'){body+=row('Extensão',format.ext?'.'+format.ext:'Sem extensão');if(format.categories.length)body+=row('Categoria',format.categories.join(' / '));}}
 body+=row('Caminho',displayPath(single?[...t.path,name]:t.path))+row('Etiquetas',tagSummary(items.map(([n])=>[...t.path,n])))+'<div class="property-contains">Contém:</div>'+row('– Pastas',a.folders.toLocaleString('pt-BR'))+row('– Arquivos',a.files.toLocaleString('pt-BR'))+row('Tamanho',formatBytes(a.bytes));
 if(single)body+=row('Data de criação',metadata.created===null?'Indisponível':dateLabel(metadata.created))+row('Modificado em',dateLabel(metadata.modified))+row('Legível','Sim')+row('Gravável','Sim')+row('Escondido',name.startsWith('.')?'Sim':'Não');

 modal('Propriedades',body)
}
function archiveDialog(){
 if(nativeOperationUnavailable('A compactação está disponível no aplicativo Android.'))return;
 const items=chosenItems();if(!items.length)return;
 const name=items.length===1?items[0][0]:current().title;
 modal('Compactar','<div class="archive-form"><label for="archiveName">'+iconLabel('edit','Nome')+'</label><input id="archiveName" value="'+esc(name)+'" autocomplete="off"><label>'+iconLabel('archive','Tipo')+'</label><div class="archive-types">'+['ZIP','7Z','TAR','TAR.GZ'].map((x,i)=>'<label><input type="radio" name="archiveType" value="'+x+'" '+(!i?'checked':'')+'><span>'+x+'</span></label>').join('')+'</div><label for="archiveLevelToggle">'+iconLabel('sort','Nível de compressão')+'</label><div class="archive-level-field"><input type="hidden" id="archiveLevel" value="Standard"><button type="button" id="archiveLevelToggle" class="archive-level-toggle" aria-expanded="false" aria-controls="archiveLevelOptions"><span>Standard</span><span class="level-chevron">'+icon('chevron')+'</span></button><div id="archiveLevelOptions" class="archive-level-options hidden" role="group" aria-label="Nível de compressão">'+['Guardar','Rápido','Standard','Melhor'].map(x=>'<button type="button" data-archive-level="'+x+'" aria-pressed="'+(x==='Standard')+'"><span>'+x+'</span>'+icon(x==='Standard'?'check':'unchecked')+'</button>').join('')+'</div></div><label for="archivePassword">'+iconLabel('lock','Senha (opcional)')+'</label><input id="archivePassword" type="password" placeholder="Senha" autocomplete="new-password"><label class="archive-check"><input type="checkbox" id="showArchivePassword">Mostrar senha</label><p id="archiveFormatNote" class="note hidden"></p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-confirm-archive>OK</button></div></div>');
}
function shareDialog(){
 if(nativeOperationUnavailable('O compartilhamento direto está disponível no aplicativo Android.'))return;
 modal('Compartilhar','<p class="empty-message">Use “Abrir com” para enviar o arquivo a outro aplicativo instalado no dispositivo.</p><button class="action" data-modal-action="close">Fechar</button>');
}
const fileIconName=type=>({folder:'folder',doc:'text',image:'image',video:'video',audio:'music',archive:'archive',app:'app'}[type]||'file');
let specialContext=null;
function specialSelectionAction(action){
 const t=current(),items=itemList(t).filter(x=>t.selected.has(x.name)).map(x=>({name:x.name,type:x.type}));
 specialContext={id:t.id,path:[...t.path],items,action,index:0};
 const first=items[0];if(!first)return;
 if(['extract','openarchive','install'].includes(action)&&nativeOperationUnavailable('Esta operação de compactado ou aplicativo está disponível no aplicativo Android.'))return;
 if(action==='playsequence'){const queue=items.filter(x=>x.type==='video').map(x=>({name:x.name,path:[...t.path]}));hideMenu();exitSelection();openVideoQueue(queue);return}
 const list=items.map(x=>'<div class="special-file">'+iconLabel(fileIconName(x.type),esc(x.name))+'</div>').join('');
 const actions=(label,attr)=>'<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" '+attr+'>'+label+'</button></div>';
 if(action==='extract'){
  modal('Extrair','<div class="special-list">'+list+'</div><label class="extract-label">Destino</label><div class="extract-path">'+iconLabel('folder',esc(displayPath(t.path)))+'</div><label class="extract-choice"><input type="checkbox" id="extractFolders" checked>Criar uma pasta para cada arquivo</label><label class="extract-label" for="extractPassword">Senha (se necessária)</label><input type="password" id="extractPassword" autocomplete="off">'+actions('Extrair','data-confirm-extract'));return
 }
 if(action==='openarchive'){archiveContents(first);return}
 if(action==='install'){
  modal('Instalar','<div class="special-list">'+list+'</div><p class="special-note">'+(items.length>1?'Os aplicativos serão processados um de cada vez, na ordem abaixo.':'Instalar este aplicativo?')+'</p>'+actions('Instalar','data-confirm-install'));return
 }
 queueDialog()
}
function archiveContents(file){
 modal('Abrir','<div class="special-file">'+iconLabel('archive',esc(file.name))+'</div><p class="empty-message">A leitura interna de compactados está disponível no aplicativo Android.</p>');
}
function queueDialog(){
 if(!specialContext)return;
 const c=specialContext,entry=c.items[c.index],title={playsequence:'Reproduzir em sequência',playlist:'Reproduzir playlist',slideshow:'Reproduzir slide'}[c.action];
 modal(title,'<div class="media-queue-display">'+icon(fileIconName(entry.type))+'<strong>'+esc(entry.name)+'</strong><span>'+(c.index+1)+' / '+c.items.length+'</span></div><div class="queue-controls"><button data-queue-step="-1" aria-label="Anterior" '+(c.index===0?'disabled':'')+'>'+icon('previous')+'</button><button data-queue-step="1" aria-label="Próximo" '+(c.index===c.items.length-1?'disabled':'')+'>'+icon('next')+'</button></div><div class="special-list">'+c.items.map((x,i)=>'<button class="queue-item '+(i===c.index?'current':'')+'" data-queue-index="'+i+'">'+iconLabel(fileIconName(x.type),esc(x.name))+'</button>').join('')+'</div>');
}
function applyExtract(){
 toast('A extração de compactados está disponível no aplicativo Android.');
}
const OPEN_AS_CATEGORIES=[['Texto','text','text/plain'],['Áudio','audio','audio/*'],['Vídeo','video','video/*'],['Imagem','image','image/*'],['Outro','other','*/*']];
const OPEN_AS_TARGETS={text:[['text','Leitor de texto'],['edit','Editor de texto']],audio:[['music','Reprodutor de músicas']],video:[['video','Reprodutor de vídeos']],image:[['image','Visualizador de imagens'],['edit','Editor de imagens']],other:[['file','Visualizador de arquivos'],['app','Outros aplicativos']]};
function singleFileSelected(){const items=chosenItems();return items.length===1&&items[0][1]!=='folder'}
function openAsMenu(){if(!singleFileSelected())return;if(nativeOperationUnavailable('Abrir como está disponível no aplicativo Android.'))return;showMenu(OPEN_AS_CATEGORIES.map(([label,key])=>[label,'openas:'+key]),'Abrir como')}
function openAsTargets(key){
 if(!singleFileSelected())return;
 if(nativeOperationUnavailable('Abrir como está disponível no aplicativo Android.'))return;
 const category=OPEN_AS_CATEGORIES.find(x=>x[1]===key);if(!category)return;
 const t=current(),[name,type]=chosenItems()[0],first={name,type};
 specialContext={id:t.id,path:[...t.path],items:[first],action:'openas',category:key,mime:category[2],index:0};
 modal('Abrir como','<div class="special-file">'+iconLabel(fileIconName(type),esc(name))+'</div><div class="extract-label">'+esc(category[0])+'</div><div class="compatible-apps">'+OPEN_AS_TARGETS[key].filter(([,n])=>!uiItemHidden(n)).map(([i,n])=>'<button class="compatible-target" data-open-target="'+esc(n)+'" data-target-icon="'+i+'">'+iconLabel(i,n)+'</button>').join('')+'</div>');
}
let extensionContext=null;
function fileExtension(name){return PandoraFormats.extension(name)}
function groupExtensions(items){
 const groups=new Map();
 for(const item of items){if(item.type==='folder')continue;const ext=fileExtension(item.name);if(!groups.has(ext))groups.set(ext,[]);groups.get(ext).push(item.name)}
 return [...groups].sort(([a],[b])=>a===''?1:b===''?-1:a.localeCompare(b,'pt-BR')).map(([ext,names])=>({ext,names}))
}
function selectExtensionDialog(){const t=current();if(t.kind==='folder')extensionPicker(t,false)}
function chosenExtensions(){
 if(!extensionContext)return [];
 return [...$('modalBody').querySelectorAll('[data-extension-index]:checked')].map(x=>((()=>{var _extensionContext$gro; return (_extensionContext$gro = extensionContext.groups[Number(x.dataset.extensionIndex)]) == null ? void 0 : _extensionContext$gro.ext})())).filter(x=>x!==undefined)
}
function updateExtensionCount(){
 const choices=new Set(chosenExtensions()),count=extensionContext.groups.filter(g=>choices.has(g.ext)).reduce((n,g)=>n+g.names.length,0);
 $('extensionSummary').textContent=count+' '+(extensionContext.viewOnly?(count===1?'arquivo visível':'arquivos visíveis'):(count===1?'arquivo selecionado':'arquivos selecionados'));
 const all=$('extensionAll');if(all){all.checked=choices.size===extensionContext.groups.length;all.indeterminate=choices.size>0&&!all.checked;}
 $('modalBody').querySelector('[data-confirm-extension]').disabled=!count
}
function applyExtensionSelection(){
 if((extensionContext == null ? void 0 : extensionContext.viewOnly)){applyViewOnly();return}
 const t=current();if(!extensionContext||t.id!==extensionContext.id||pathKey(t.path)!==pathKey(extensionContext.path))return;
 const choices=new Set(chosenExtensions());if(!choices.size)return;
 const names=itemList(t).filter(f=>f.type!=='folder'&&choices.has(fileExtension(f.name))).map(f=>f.name);
 if(!names.length)return;
 clearSearch();rangeSelection=null;t.selected.clear();names.forEach(n=>t.selected.add(n));selectionMode=true;extensionContext=null;closeModal();render()
}
function command(action){const t=current();
 if(action.startsWith('pathselected:')&&selectionMode&&pathSelectionMode(t)){hideMenu();pathSelectionAction(t,action.split(':')[1]);return}
 if(t.kind==='gallery'&&['selectalbums','selectalbumsrange'].includes(action)){hideMenu();if(selectionMode||!(t._galleryVisibleAlbums||[]).length)return;beginSelection(t,'album');rangeSelection=action==='selectalbumsrange'?{location:selectionLocation(t),anchor:null}:null;refreshSelection(t);if(rangeSelection)toast('Selecione o primeiro item do intervalo.');return}
 if(action==='trashproperties'&&isTrash(t)){hideMenu();if(t.selected.size)operation('trashproperties');return}
 if(t.kind==='gallery'&&action.startsWith('galleryselected:')){hideMenu();gallerySelectionAction(action.split(':')[1]);return}
 if(t.kind==='gallery'&&action==='select'){hideMenu();beginSelection(t);rangeSelection=null;refreshSelection(t);return}
 if(action==='viewOnly'){viewOnlyDialog();return}
 if(action==='selectextension'){selectExtensionDialog();return}
 if(action==='gallery:album'){galleryAlbumSettings(t);return}
 if(action==='galleryfilter'){galleryFilterDialog();return}
 if(action==='galleryfolders'){galleryFoldersDialog();return}
 if(action==='galleryslide'){gallerySlideDialog();return}

 if(action==='localfile'){$('localFileInput').click();return}
 if(action==='formatcatalog'){formatCatalog();return}
 if(action==='openas'){openAsMenu();return}
 if(action.startsWith('openas:')){openAsTargets(action.slice(7));return}
 if(['extract','openarchive','install','playsequence','playlist','slideshow'].includes(action)){if(selectionActions().some(x=>x[1]===action))specialSelectionAction(action);return}
 if(action==='emptytrash'){if(isTrash(t))emptyTrashDialog();return}
 if(action==='share'){if(sharedSelectionOptions())shareDialog();return}
 if(action==='tags'){if(t.kind==='folder'&&!isTrash(t)&&sharedSelectionOptions())tagsDialog(chosenItems().map(([name])=>[...t.path,name]));return}
 if(action==='foldertags'){if(t.kind==='folder'&&!isTrash(t))tagsDialog([t.path]);return}
 if(action==='favoriteRemove'){removeChosenFavorites();return}
 if(action==='favorite'){if(chosenItems().length)addFavorites();return}
 if(action==='archiveSelection'){if(sharedSelectionOptions())archiveDialog();return}
 if(action==='properties'){if(sharedSelectionOptions())detail();return}
 if(action==='new'){hideMenu();clearSearch();current().selected.clear();selectionMode=false;rangeSelection=null;const tab={id:next++,title:'Início',path:[],kind:'home',selected:new Set()};tabs.push(tab);active=tab.id;render();return}
 if(action==='main'){mainMenu();return}
 if(action==='newmenu'){newMenu();return}
 if(action==='visual'||action==='sort'){visualMenu();return}
 if(action==='selectoptions'){if(t.kind==='folder'&&!isTrash(t))showMenu([['Selecionar manualmente','select'],['Selecionar por intervalo','selectrange'],['Selecionar por extensão','selectextension']],'Selecionar',true);return}
 if(action==='selectrange'){
  hideMenu();if(!['folder','archive','gallery','module','favorites'].includes(t.kind))return;
  if(t.kind==='archive'&&t.archive.fetching){toast('Aguarde a listagem completa.');return;}
  if(rangeActive(t)){rangeSelection=null;refreshSelection(t);toast('Seleção por intervalo desativada.');return;}
  const q=searchQuery(t);beginSelection(t);rangeSelection={location:selectionLocation(t),anchor:null};if(q&&['folder','archive'].includes(t.kind))render();else refreshSelection(t);toast('Selecione o primeiro item do intervalo.');return;
 }
 if(action==='select'){hideMenu();if(!['folder','archive','module','favorites'].includes(t.kind))return;const q=searchQuery(t);rangeSelection=null;beginSelection(t);if(q&&['folder','archive'].includes(t.kind))render();else refreshSelection(t);return;}
 if(action==='selectall'){hideMenu();selectAllOnly(t);return;}
 if(action==='selecttoggle'){hideMenu();selectAllVisible(t);return;}
 if(action==='selectinvert'){hideMenu();invertVisibleSelection(t);return;}
 if(action==='selectclear'){hideMenu();clearVisibleSelection(t);return;}
 if(action==='clear'){exitSelection(false);return}
 if(action.startsWith('create:')){if(nativeOperationUnavailable('A criação de arquivos está disponível no aplicativo Android.'))return;const type=action.split(':')[1];modal(type==='folder'?'Nova pasta':type==='text'?'Novo arquivo de texto':'Novo arquivo','<input id="newName" placeholder="Nome" autocomplete="off">'+(type==='text'?'<textarea id="newContent" placeholder="Conteúdo" class="new-content"></textarea>':'')+'<button class="action" data-confirm-create="'+type+'">Criar</button>');return}
 if(action==='settings'){makeTab('Configurações',['Configurações'],'tool');return}
 if(action==='compress'){makeTab('Compactar / Descompactar',['Compactar / Descompactar'],'tool');return}
}
const toolDescriptions={'Configurações':'Preferências e permissões','Backup':'Backup e restauração','Utilidades':'Conversor, compactação, análise de armazenamento e acesso a USB.','Nuvens':'Armazenamento em nuvem','Nuvem':'Módulo reservado para uma próxima atualização.','Conversor':'Conversão de arquivos','Compactar / Descompactar':'Arquivos compactados'};
function mutableFolder(t){const k=pathKey(t.path);if(!folderOverrides.has(k))folderOverrides.set(k,itemsAt(t.path).map(x=>[...x]));return folderOverrides.get(k)}
let renameContext=null;
function validItemName(n){return typeof n==='string'&&n.trim().length>0&&n.length<=255&&n!=='.'&&n!=='..'&&!/[\/\\\u0000]/.test(n)}
function makeBatchNames(names,mode,base,start,prefix,onlyNumbers=false){
 if(mode==='prefix'){if(!prefix.trim())throw Error('Informe o prefixo.');return names.map(n=>prefix+n)}
 if(!onlyNumbers&&!base.trim())throw Error('Informe o novo nome ou marque Somente números.');
 if(!/^\d+$/.test(start)||start.length>255)throw Error('Informe um número inicial válido, como 1, 01 ou 001.');
 // Decimal increment avoids requiring BigInt on older WebViews and preserves padding.
 let digits=start.split('').map(Number);
 const head=onlyNumbers?'':base.trim()+' ';
 return names.map(()=>{
  const result=head+digits.join('');let carry=1;
  for(let i=digits.length-1;i>=0&&carry;i--){const value=digits[i]+carry;digits[i]=value%10;carry=value===10?1:0}
  if(carry)digits.unshift(1);return result;
 });
}
function splitFileName(name){
 const dot=name.lastIndexOf('.');
 return dot>0&&dot<name.length-1?{stem:name.slice(0,dot),extension:name.slice(dot+1)}:{stem:name,extension:''}
}
function makeFileBatchNames(names,mode,base,start,prefix,extension,onlyNumbers=false){
 const ext=extension.trim().replace(/^\./,'');
 if(extension.trim()&&(!ext||/[.\/\\\s\u0000]/.test(ext)))throw Error('Informe uma extensão válida, como JPEG ou png.');
 const hasName=mode==='number'?(onlyNumbers||Boolean(base.trim())):Boolean(prefix.trim());
 if(!hasName&&!ext)throw Error(mode==='number'?'Informe o novo nome ou uma extensão.':'Informe o prefixo ou uma extensão.');
 const parts=names.map(splitFileName);
 const stems=hasName?makeBatchNames(parts.map(p=>p.stem),mode,base,start,prefix,onlyNumbers):parts.map(p=>p.stem);
 return stems.map((stem,i)=>{const e=ext||parts[i].extension;return stem+(e?'.'+e:'')})
}
function advancedBatchNames(names,files,mode,value,replacement,extension){
 if(!value.trim())throw Error(mode==='suffix'?'Informe o sufixo.':'Informe o trecho a localizar.');
 const ext=extension.trim().replace(/^\./,'');
 if(extension.trim()&&(!ext||!validItemName(ext)||/[.\s]/.test(ext)))throw Error('Informe uma extensão válida.');
 return names.map(name=>{
  const p=files?splitFileName(name):{stem:name,extension:''};
  const stem=mode==='suffix'?p.stem+value:p.stem.split(value).join(replacement);
  if(!stem.trim())throw Error('O nome não pode ficar vazio.');
  const e=ext||p.extension;
  return stem+(files&&e?'.'+e:'');
 });
}
function renameDialog(){
 const t=current();if(selectionMixed(t)){toast('Selecione apenas pastas ou apenas arquivos para renomear.');return}
 const selected=selectionModel(t).rows.filter(x=>t.selected.has(x.name)),names=selected.map(x=>x.name);
 if(!names.length)return;
 const allFolders=selected.every(x=>x.type==='folder'),allFiles=selected.every(x=>x.type!=='folder');
 renameContext={id:t.id,names,allFiles};
 const actions='<div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-confirm-rename>OK</button></div>';
 if(names.length===1){modal('Renomear','<div class="rename-form"><input id="renameSingle" maxlength="255" value="'+esc(names[0])+'" aria-label="Nome" autocomplete="off"><div class="rename-count" id="renameCount">'+names[0].length+' / 255</div><div class="rename-error hidden" id="renameError" role="alert"></div>'+actions+'</div>');return}
 if(!allFolders&&!allFiles){modal('Renomear','<div class="rename-form">'+names.map((n,i)=>'<label>'+esc(n)+'</label><input data-rename-index="'+i+'" maxlength="255" value="'+esc(n)+'">').join('')+'<div class="rename-error hidden" id="renameError" role="alert"></div>'+actions+'</div>');return}
 const extensionField=allFiles?'<div class="rename-extension"><label for="renameExtension">'+iconLabel('file','Renomear a extensão')+'</label><input id="renameExtension" maxlength="255" placeholder="Ex.: JPEG" autocomplete="off" spellcheck="false"><div class="rename-hint">Em branco, mantém as extensões originais. Alterar a extensão não converte o arquivo.</div></div>':'';
 modal('Renomear em lote','<div class="rename-form"><label class="rename-option"><input type="radio" name="renameMode" value="number" checked><span>Novo nome + número</span></label><div id="renameNumberFields" class="rename-fields"><label for="renameBase">Nome:</label><input id="renameBase" maxlength="255" placeholder="Novo nome" autocomplete="off"><label class="delete-check"><input type="checkbox" id="renameOnlyNumbers">Somente números</label><label for="renameStart">Número inicial:</label><input id="renameStart" inputmode="numeric" maxlength="255" value="1" placeholder="1, 01, 00, 001..." autocomplete="off"></div><label class="rename-option"><input type="radio" name="renameMode" value="prefix"><span>Prefixo + nome original</span></label><div id="renamePrefixFields" class="rename-fields"><label for="renamePrefix">Prefixo de entrada:</label><input id="renamePrefix" maxlength="255" placeholder="Prefixo" disabled autocomplete="off"></div><label class="rename-option"><input type="radio" name="renameMode" value="suffix"><span>Nome original + sufixo</span></label><div id="renameSuffixFields" class="rename-fields"><label for="renameSuffix">Sufixo:</label><input id="renameSuffix" maxlength="255" disabled autocomplete="off"></div><label class="rename-option"><input type="radio" name="renameMode" value="replace"><span>Localizar e substituir</span></label><div id="renameReplaceFields" class="rename-fields"><label for="renameFind">Localizar (texto exato):</label><input id="renameFind" maxlength="255" disabled autocomplete="off"><label for="renameReplace">Substituir por (vazio remove):</label><input id="renameReplace" maxlength="255" disabled autocomplete="off"></div>'+extensionField+'<div id="renamePreview" class="rename-preview hidden"></div><div class="rename-error hidden" id="renameError" role="alert"></div>'+actions+'</div>');
 updateRenamePreview();
}
function readRenameNames(){
 const names=renameContext.names;
 if($('renameSingle'))return [$('renameSingle').value.trim()];
 if($('renameBase')){
 const mode=$('modalBody').querySelector('input[name="renameMode"]:checked').value,base=$('renameBase').value,start=$('renameStart').value,prefix=$('renamePrefix').value,onlyNumbers=mode==='number'&&$('renameOnlyNumbers').checked;
 if(mode==='suffix'||mode==='replace')return advancedBatchNames(names,renameContext.allFiles,mode,mode==='suffix'?$('renameSuffix').value:$('renameFind').value,$('renameReplace').value,((()=>{var _$; return (_$ = $('renameExtension')) == null ? void 0 : _$.value})())||'');
 return renameContext.allFiles?makeFileBatchNames(names,mode,base,start,prefix,$('renameExtension').value,onlyNumbers):makeBatchNames(names,mode,base,start,prefix,onlyNumbers);
 }
 return [...$('modalBody').querySelectorAll('[data-rename-index]')].map(x=>x.value.trim())
}
function updateRenamePreview(){
 const error=$('renameError');if(error){error.classList.add('hidden');error.textContent=''}
 if($('renameSingle')){$('renameCount').textContent=$('renameSingle').value.length+' / 255';return}
 if(!$('renameBase'))return;
 const mode=$('modalBody').querySelector('input[name="renameMode"]:checked').value;
 for(const [key,field,ids] of [['number','renameNumberFields',['renameBase','renameStart','renameOnlyNumbers']],['prefix','renamePrefixFields',['renamePrefix']],['suffix','renameSuffixFields',['renameSuffix']],['replace','renameReplaceFields',['renameFind','renameReplace']]]){
  $(field).classList.toggle('inactive',mode!==key);for(const id of ids)$(id).disabled=mode!==key;
 }
 $('renameBase').disabled=mode!=='number'||$('renameOnlyNumbers').checked;
 const preview=$('renamePreview');
 try{
  const values=readRenameNames(),names=renameContext.names;
  const invalid=values.some(n=>!validItemName(n))||new Set(values).size!==values.length;
  const unchanged=values.filter((n,i)=>n===names[i]).length;
  preview.textContent=(invalid?'Atenção: nomes inválidos ou repetidos. ':'')+(values.length-unchanged)+' alteração(ões) · '+unchanged+' sem alteração\n'+values.slice(0,8).map((n,i)=>names[i]+' → '+n).join('\n')+(values.length>8?'\n…':'');
  preview.classList.remove('hidden');
 }catch(e){preview.textContent=e.message;preview.classList.remove('hidden')}
}
function renameError(message){const e=$('renameError');if(e){e.textContent=message;e.classList.remove('hidden')}else toast(message)}
function applyRename(){
 if(!renameContext||current().id!==renameContext.id||mixedSelection())return;
 const t=current(),names=renameContext.names;let newNames;
 try{newNames=readRenameNames()}catch(e){renameError(e.message);return}
 if(newNames.length!==names.length||newNames.some(n=>!validItemName(n))){renameError('Use nomes válidos, com até 255 caracteres e sem / ou \\.');return}
 if(new Set(newNames).size!==newNames.length||folderItems(t).some(x=>!names.includes(x[0])&&newNames.includes(x[0]))){renameError('Já existe um item com esse nome.');return}
 const f=mutableFolder(t),changes=names.map((old,i)=>({old,name:newNames[i],type:((()=>{var _f$find; return (_f$find = f.find(x => x[0] === old)) == null ? void 0 : _f$find[1]})())})).filter(x=>x.old!==x.name);
 const folderChanges=changes.filter(x=>x.type==='folder');
 const remap=path=>{const change=folderChanges.find(c=>path.length>t.path.length&&t.path.every((part,i)=>part===path[i])&&path[t.path.length]===c.old);return change?[...t.path,change.name,...path.slice(t.path.length+1)]:path};
 const moved=new Map();
 for(const c of folderChanges){const oldPath=[...t.path,c.old],newPath=[...t.path,c.name];moved.set(pathKey(newPath),itemsAt(oldPath));}
 for(const [k,v] of folderOverrides){const p=JSON.parse(k),next=remap(p);if(next!==p){folderOverrides.delete(k);moved.set(pathKey(next),v)}}
 for(const [k,v] of moved)folderOverrides.set(k,v);
 f.forEach(x=>{const change=changes.find(c=>c.old===x[0]);if(change){x[0]=change.name;x[1]=classifiedType(x[0],x[1])}});
 favorites=favorites.map(remap);saveFavorites();
 for(const tab of tabs){const next=remap(tab.path);if(next!==tab.path){tab.path=next;tab.title=next.slice(-1)[0]}}
 closeModal();exitSelection();toast(changes.length?changes.length+' item(ns) renomeado(s)':'Nenhuma alteração')
}
let deleteContext=null;
const trashOrigins=new Map();
let restoreContext=null;
function compactBytes(bytes){const units=['bytes','KB','MB','GB','TB'];let i=0,n=bytes;while(n>=1000&&i<units.length-1){n/=1000;i++}return n.toLocaleString('pt-BR',{maximumFractionDigits:i?2:0})+' '+units[i]}
function deleteDialog(paths=null){
 const t=current(),direct=Array.isArray(paths);
 const items=direct?paths.map(path=>[path.slice(-1)[0],'file']):itemList(t).filter(x=>t.selected.has(x.name)).map(x=>[x.name,x.type]);
 if(!items.length)return;
 const insideTrash=!direct&&t.path[0]==='Lixeira';
 const folders=items.filter(([,type])=>type==='folder').length;
 const a={folders,files:items.length-folders,unknown:true};
 deleteContext={tabId:t.id,path:[...t.path],names:items.map(x=>x[0]),targets:direct?paths:null};
 const row=(label,value)=>'<div class="delete-stat"><span>'+label+':</span><strong>'+esc(value)+'</strong></div>';
 modal('Apagar','<div class="delete-form"><div class="delete-stats">'+row('Arquivos',a.files.toLocaleString('pt-BR'))+row('Pastas',a.folders.toLocaleString('pt-BR'))+row('Tamanho',a.unknown?'Indisponível':(a.partial?'≥ ':'')+compactBytes(a.bytes))+'</div>'+(insideTrash?'':'<label class="delete-check"><input id="moveToTrash" type="checkbox" checked>Mover para a Lixeira</label>')+'<p class="delete-note" id="deleteModeNote">'+(insideTrash?'Os itens serão removidos definitivamente da Lixeira.':'Os itens serão movidos para a Lixeira.')+'</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-confirm-delete>'+(insideTrash?'Excluir definitivamente':'Mover para a lixeira')+'</button></div></div>');
 const stats=$('modalBody').querySelector('.delete-stats');
 if(window.PandoraDeleteStats)window.PandoraDeleteStats(deleteContext,result=>{
   if(!result.ok||!stats.isConnected)return;
   const prefix=result.inaccessible||result.truncated?'≥ ':'';
   const selectedFolders=Number.isInteger(result.selectedFolders)?result.selectedFolders:folders;
   stats.innerHTML=row('Arquivos',prefix+result.files)+row('Pastas',prefix+(result.folders+selectedFolders))+row('Tamanho',prefix+compactBytes(result.bytes));
 });

}
function isUnder(path,root){return path.length>=root.length&&root.every((part,i)=>part===path[i])}
function copyFolderTree(from,to,ancestors=new Set()){
 const name=from.slice(-1)[0];const items=itemsAt(from).map(x=>[...x]);folderOverrides.set(pathKey(to),items);
 if(ancestors.has(name)){folderOverrides.set(pathKey(to),[]);return}
 const next=new Set(ancestors);next.add(name);
 for(const [n,type] of items)if(type==='folder')copyFolderTree([...from,n],[...to,n],next)
}
function uniqueTrashName(name,type,items){
 if(!items.some(x=>x[0]===name))return name;
 const dot=type==='folder'?-1:name.lastIndexOf('.'),base=dot>0?name.slice(0,dot):name,ext=dot>0?name.slice(dot):'';
 let i=2;while(items.some(x=>x[0]===base+' ('+i+')'+ext))i++;return base+' ('+i+')'+ext
}
function applyDelete(){
 if(!deleteContext||current().id!==deleteContext.tabId)return;
 const t=current(),path=deleteContext.path,move=Boolean(((()=>{var _$; return (_$ = $('moveToTrash')) == null ? void 0 : _$.checked})()))&&path[0]!=='Lixeira',f=mutableFolder({path}),items=f.filter(x=>deleteContext.names.includes(x[0]));
 if(!items.length){closeModal();exitSelection();return}
 const deletedPaths=items.map(x=>[...path,x[0]]);
 if(path.length===1&&path[0]==='Lixeira')for(const [name] of items)trashOrigins.delete(name);
 if(move){const trash=mutableFolder({path:['Lixeira']});for(const [name,type] of items){const target=uniqueTrashName(name,type,trash);if(type==='folder')copyFolderTree([...path,name],['Lixeira',target]);trash.push([target,type]);trashOrigins.set(target,{path:[...path],name,type})}}
 for(let i=f.length-1;i>=0;i--)if(deleteContext.names.includes(f[i][0]))f.splice(i,1);
 for(const k of folderOverrides.keys()){const p=JSON.parse(k);if(deletedPaths.some(root=>isUnder(p,root)))folderOverrides.delete(k)}
 favorites=favorites.filter(p=>!deletedPaths.some(root=>isUnder(p,root)));saveFavorites();
 tabs=tabs.filter(tab=>tab.id===t.id||!deletedPaths.some(root=>isUnder(tab.path,root)));
 if(deletedPaths.some(root=>isUnder(t.path,root))){t.path=[...path];t.title=path.slice(-1)[0]}
 if(clipboard&&clipboard.source===f)clipboard=null;
 closeModal();exitSelection();toast(items.length+' item(ns) '+(move?'movido(s) para a Lixeira':'apagado(s)'));
}
function emptyTrashDialog(){
 const items=itemsAt(['Lixeira']);if(!items.length){hideMenu();toast('A Lixeira está vazia');return}
 const a=aggregate(items,true,['Lixeira']);deleteContext={tabId:current().id,path:['Lixeira'],names:items.map(x=>x[0])};
 modal('Limpar tudo','<div class="delete-form"><p class="delete-question">Tem a certeza de que deseja apagar todos os itens da Lixeira?</p><div class="delete-stats"><div class="delete-stat"><span>Arquivos:</span><strong>'+a.files+'</strong></div><div class="delete-stat"><span>Pastas:</span><strong>'+a.folders+'</strong></div><div class="delete-stat"><span>Tamanho:</span><strong>'+(a.unknown?'Indisponível':(a.partial?'≥ ':'')+compactBytes(a.bytes))+'</strong></div></div><p class="delete-note">Todos os itens serão apagados definitivamente. Esta ação não pode ser desfeita.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-confirm-delete>Excluir definitivamente</button></div></div>');
}
function restoreDestination(path,name){
 const root=trashOrigins.get(path.length===1?name:path[1]);if(!root)return null;
 return path.length===1?{path:root.path,name:root.name}:{path:[...root.path,root.name,...path.slice(2)],name};
}
function existingFolder(path){
 if(!path.length)return false;
 if(path.length===1)return Object.prototype.hasOwnProperty.call(DEMO,path[0])||folderOverrides.has(pathKey(path));
 return existingFolder(path.slice(0,-1))&&itemsAt(path.slice(0,-1)).some(([n,t])=>n===path.slice(-1)[0]&&t==='folder')
}
function restoreDialog(){
 const t=current(),items=chosenItems(t);if(!items.length)return;
 restoreContext={id:t.id,path:[...t.path],names:items.map(x=>x[0])};
 modal('Restaurar','<div class="delete-form"><p class="delete-question">Restaurar <strong>'+esc(items.map(x=>x[0]).join(', '))+'</strong> ('+items.length+' '+(items.length===1?'item':'itens')+')?</p><p class="delete-note">Os itens voltarão ao local original. Se já existir um item com o mesmo nome, você poderá manter ambos ou ignorar o conflito.</p><div class="dialog-actions"><button class="action secondary" data-modal-action="close">Cancelar</button><button class="action" data-confirm-restore>Restaurar</button></div></div>');
}
function applyRestore(){
 if(!restoreContext||current().id!==restoreContext.id||!isTrash())return;
 const t=current(),path=restoreContext.path,f=mutableFolder({path});let count=0,skipped=0;
 for(const [name,type] of [...f]){
  if(!restoreContext.names.includes(name))continue;
  const target=restoreDestination(path,name);
  if(!target||!existingFolder(target.path)){skipped++;continue}
  const dst=mutableFolder({path:target.path}),newName=uniqueTrashName(target.name,type,dst),oldPath=[...path,name],newPath=[...target.path,newName];
  if(type==='folder')copyFolderTree(oldPath,newPath);
  dst.push([newName,type]);const idx=f.findIndex(x=>x[0]===name);if(idx>=0)f.splice(idx,1);
  for(const k of folderOverrides.keys())if(isUnder(JSON.parse(k),oldPath))folderOverrides.delete(k);
  if(path.length===1)trashOrigins.delete(name);
  tabs=tabs.filter(tab=>tab.id===t.id||!isUnder(tab.path,oldPath));count++;
 }
 closeModal();exitSelection();toast(count+' item(ns) restaurado(s)'+(skipped?' · '+skipped+' sem destino disponível':''));
}
let pasteContext=null;
function nextConflictName(name,type,items){
 const compound=type!=='folder'&&/\.tar\.(gz|bz2|xz)$/i.exec(name);
 const dot=type==='folder'?-1:compound?compound.index:name.lastIndexOf('.');
 const stem=dot>0?name.slice(0,dot):name,extension=dot>0?name.slice(dot):'';
 const suffix=/^(.*?) \((\d+)\)$/.exec(stem),base=suffix?suffix[1]:stem;
 let number=suffix?BigInt(suffix[2])+BigInt(1):BigInt(1);
 const width=Math.max(2,suffix?suffix[2].length:0),used=new Set(items.map(x=>x[0]));
 let candidate;
 do{candidate=base+' ('+String(number).padStart(width,'0')+')'+extension;number++}while(used.has(candidate));
 return candidate
}
function pasteSource(c,entry){return itemsAt(c.sourcePath).find(x=>x===entry||x[0]===entry[0]&&x[1]===entry[1])}
function canReplacePaste(c,entry){const source=[...c.sourcePath,entry[0]],target=[...c.destination,entry[0]];return !isUnder(source,target)}
function snapshotPasteTree(path,ancestors=new Set()){
 const name=path.slice(-1)[0],explicit=folderOverrides.has(pathKey(path));
 if(!explicit&&ancestors.has(name))return [];
 const next=new Set(ancestors);next.add(name);
 return itemsAt(path).map(([n,type])=>({name:n,type,children:type==='folder'?snapshotPasteTree([...path,n],next):null}))
}
function writePasteTree(path,tree){
 folderOverrides.set(pathKey(path),tree.map(x=>[x.name,x.type]));
 for(const x of tree)if(x.type==='folder')writePasteTree([...path,x.name],x.children)
}
function removePasteTree(path){for(const k of [...folderOverrides.keys()])if(isUnder(JSON.parse(k),path))folderOverrides.delete(k)}
function transferPasteItem(c,entry,targetName,replace=false){
 const source=mutableFolder({path:c.sourcePath}),actual=pasteSource(c,entry);if(!actual)return false;
 const [name,type]=actual,oldPath=[...c.sourcePath,name],newPath=[...c.destination,targetName],dst=mutableFolder({path:c.destination});
 if(type==='folder'&&isUnder(c.destination,oldPath))return false;
 const existing=dst.find(x=>x[0]===targetName);
 if(existing&&(!replace||!canReplacePaste(c,actual)))return false;
 const tree=type==='folder'?snapshotPasteTree(oldPath):null;
 if(existing){
  const idx=dst.indexOf(existing);dst.splice(idx,1);removePasteTree(newPath);
  favorites=favorites.filter(p=>!isUnder(p,newPath));
  tabs=tabs.filter(tab=>tab.id===c.tabId||!isUnder(tab.path,newPath))
 }
 dst.push([targetName,type]);
 if(type==='folder')writePasteTree(newPath,tree);
 if(c.cut){
  const idx=source.indexOf(actual);if(idx>=0)source.splice(idx,1);
  if(type==='folder'){
   removePasteTree(oldPath);
   const remap=p=>isUnder(p,oldPath)?[...newPath,...p.slice(oldPath.length)]:p;
   favorites=favorites.map(remap);
   for(const tab of tabs){const p=remap(tab.path);if(p!==tab.path){tab.path=p;tab.title=p.slice(-1)[0]}}
   for(const origin of trashOrigins.values())origin.path=remap(origin.path)
  }
 }
 saveFavorites();return true
}
function conflictDialog(c,entry){
 const [name,type]=entry,dst=itemsAt(c.destination),existing=dst.find(x=>x[0]===name),next=nextConflictName(name,type,dst),allowed=canReplacePaste(c,entry);
 c.waiting=true;
 const preview=(label,item,path)=>'<div class="conflict-preview"><span class="conflict-preview-label">'+label+'</span><div class="conflict-preview-icon">'+iconFor(item[1])+'</div><strong>'+esc(item[0])+'</strong><small>'+esc(displayPath(path))+'</small></div>';
 const option=(value,key,title,description,disabled=false)=>'<label class="conflict-choice '+(disabled?'disabled':'')+'"><input type="radio" name="conflictChoice" value="'+value+'" '+(disabled?'disabled':'')+'>'+icon(key)+'<span><strong>'+title+'</strong><small>'+esc(description)+'</small></span></label>';
 modal('Conflito de nome','<div class="conflict-form"><p class="delete-question">Já existe um item com este nome no destino.</p><div class="conflict-comparison">'+preview('Origem',entry,c.sourcePath)+'<span class="conflict-direction" aria-label="Origem para destino">'+icon('arrowright')+'</span>'+preview('Destino',existing,c.destination)+'</div><p class="conflict-count">Item '+(c.index+1)+' de '+c.items.length+'</p><div class="conflict-options">'+option('replace','restore','Substituir',allowed?'O item da origem substituirá o item do destino.':'Não é possível substituir o próprio item.',!allowed)+option('skip','close','Ignorar','Manter este item na pasta original.')+option('keep','files','Manter ambos',next)+'</div><label class="conflict-apply"><input type="checkbox" id="applyAllConflicts">Aplicar a todos</label><div class="dialog-actions"><button class="action secondary" data-cancel-conflict>Cancelar</button><button class="action" data-confirm-conflict disabled>OK</button></div></div>');
}
function finishPaste(){
 const c=pasteContext;if(!c)return;pasteContext=null;clipboard=null;closeModal();render();
 const details=[c.done+' item(ns) '+(c.cut?'movido(s)':'copiado(s)')];if(c.skipped)details.push(c.skipped+' ignorado(s)');if(c.failed)details.push(c.failed+' não transferido(s)');toast(details.join(' · '))
}
function resolvePasteConflict(c,entry,choice){
 if(choice==='skip'){c.skipped++;return}
 if(entry&&transferPasteItem(c,entry,choice==='keep'?nextConflictName(entry[0],entry[1],itemsAt(c.destination)):entry[0],choice==='replace'))c.done++;
 else c.failed++
}
function advancePaste(choice,applyAll=false){
 const c=pasteContext;if(!c)return;
 if(c.waiting){
  if(!['replace','skip','keep'].includes(choice))return;
  const actual=pasteSource(c,c.items[c.index]);
  if(choice==='replace'&&actual&&!canReplacePaste(c,actual))return;
  c.allChoice=applyAll?choice:null;
  resolvePasteConflict(c,actual,choice);
  c.index++;c.waiting=false
 }
 while(c.index<c.items.length){
  const entry=pasteSource(c,c.items[c.index]);
  if(!entry||entry[1]==='folder'&&isUnder(c.destination,[...c.sourcePath,entry[0]])){c.failed++;c.index++;continue}
  if(itemsAt(c.destination).some(x=>x[0]===entry[0])){
   if(c.allChoice&&(c.allChoice!=='replace'||canReplacePaste(c,entry))){resolvePasteConflict(c,entry,c.allChoice);c.index++;continue}
   conflictDialog(c,entry);return
  }
  if(transferPasteItem(c,entry,entry[0]))c.done++;else c.failed++;
  c.index++
 }
 finishPaste()
}
function startPaste(t){
 if(!clipboard||pasteContext||t.kind!=='folder'||isTrash(t))return;
 const c=clipboard;if(c.cut&&pathKey(c.sourcePath)===pathKey(t.path)){clipboard=null;render();return}
 pasteContext={sourcePath:[...c.sourcePath],destination:[...t.path],items:[...c.items],cut:c.cut,tabId:t.id,index:0,done:0,skipped:0,failed:0,waiting:false,allChoice:null};
 advancePaste()
}
function operation(action){
 if(action==='restore'){if(isTrash())restoreDialog();return}
 if(action==='trashproperties'){if(isTrash())detail();return}
 const t=current(),names=[...t.selected],items=mutableFolder(t).filter(x=>names.includes(x[0]));
 if(action==='cancelpaste'){clipboard=null;render();return}
 if(action==='paste'){startPaste(t);return}
 if(!names.length)return;
 if(action==='copy'||action==='cut'){clipboard={items,source:mutableFolder(t),sourcePath:[...t.path],cut:action==='cut'};exitSelection();toast(action==='copy'?'Itens copiados — escolha o destino':'Itens recortados — escolha o destino');return}
 if(action==='delete'){deleteDialog();return}
 if(action==='rename'){if(!mixedSelection(t))renameDialog();return}
}

function showSettings(){command('settings')}
function shortcut(s){const a=s.toLocaleLowerCase('pt-BR');
 if(a==='downloads')return makeTab('Download',['Armazenamento interno','Download']);
 if(a==='utilidades')return makeTab(s,[s],'tool');
 if(a==='abrir arquivo')return command('localfile');
 if(a==='imagens'){makeTab('Imagens',[],'gallery');const t=current();t.galleryFilter=allGalleryFilters().filter(k=>!k.startsWith('video'));t.galleryFlat=true;render();return}
 if(a==='documentos'){makeTab('Biblioteca',['Documentos'],'module');const t=current();t.moduleMode='Documentos';t.moduleGroup=null;render();return}
 if(['música','vídeo','vídeos','biblioteca','conversor','aplicativos','aplicativo','compactados'].includes(a)){const title=({'vídeos':'Vídeo','vídeo':'Vídeo','aplicativo':'Aplicativos','aplicativos':'Aplicativos','música':'Música','biblioteca':'Biblioteca','conversor':'Conversor','compactados':'Compactados'})[a];makeTab(title,[title],'module');return}if(a==='nuvem'){makeTab('Nuvem',['Nuvem'],'tool');return}if(a==='galeria'){makeTab('Galeria',[],'gallery');return}if(a==='favoritos'){makeTab('Favoritos',['Favoritos'],'favorites');return}if(a==='lixeira'){makeTab('Lixeira',['Lixeira']);return}
 if(a==='nuvens'){makeTab('Nuvens',['Nuvens'],'tool');return}
 if(a.includes('compactar')){command('compress');return}
 if(a==='conversor'){makeTab('Conversor',['Conversor'],'tool');return}
 if(a==='aplicativo'){makeTab('Aplicativos',['Aplicativos']);return}
 if(a==='biblioteca'){makeTab('Biblioteca',['Biblioteca']);return}
 const map={música:'Music',vídeos:'Movies',galeria:'Pictures'};makeTab(s,[ 'Armazenamento interno',map[a]||s])}
$('tabs').addEventListener('click',e=>{const c=e.target.closest('[data-close]');if(c){e.stopPropagation();closeTab(Number(c.dataset.close));return}const b=e.target.closest('[data-tab]');if(b){activate(Number(b.dataset.tab));return}if(e.target.closest('[data-new]'))command('new')});
$('pages').addEventListener('click',e=>{
 if(e.target.closest('[data-app-backups]')){shortcut('Aplicativos');current().moduleMode='Instalados';render();return}
 if(e.target.closest('[data-backup-dir]')){makeTab('Backup de Aplicativos',['Armazenamento interno','Documents','Pandora','Backup de Aplicativos']);return}
 const scaleToggle=e.target.closest('[data-ui-text-scale]');if(scaleToggle){setTextScale(scaleToggle.dataset.uiTextScale);render();return}
 const formatToggle=e.target.closest('[data-format-badge-toggle]');if(formatToggle){setFormatBadge(!showFormatBadge);render();return}
 const themeButton=e.target.closest('[data-app-theme]');if(themeButton){setPandoraTheme(themeButton.dataset.appTheme);render();return}
  const album=e.target.closest('[data-gallery-album]'),media=e.target.closest('[data-gallery-media]');if(album){if(!selectionMode)galleryNavigate(JSON.parse(album.dataset.galleryAlbum));else if(galleryAlbumMode(current()))selectionTap(current(),album.dataset.galleryAlbum);return}if(media){if(selectionMode){const t=current(),k=media.dataset.galleryMedia;if(!galleryAlbumMode(t))selectionTap(t,k);return}galleryOpenMedia(JSON.parse(media.dataset.galleryMedia));return}if(e.target.closest('[data-gallery-root]')){if(!selectionMode)galleryNavigate([]);return}
 const resultLocation=e.target.closest('[data-search-location]'),resultOpen=e.target.closest('[data-search-open]');if(resultLocation||resultOpen){handleSearchResult(resultLocation||resultOpen,Boolean(resultLocation));return}
 const fav=e.target.closest('[data-favorite-open]'),remove=e.target.closest('[data-favorite-remove]');
 if(fav){if(selectionMode){selectionTap(current(),fav.dataset.favoriteKey);return}const path=favorites[Number(fav.dataset.favoriteOpen)];if(path){const type=favoriteType(path);if(type==='folder')makeTab(path.slice(-1)[0],path);else if(type)openInternalFile(path.slice(-1)[0],type,path.slice(0,-1));else toast('Item favorito indisponível.')}return}
 if(remove){if(selectionMode)return;favorites.splice(Number(remove.dataset.favoriteRemove),1);saveFavorites();render();return}
 const tile=e.target.closest('[data-open]');if(tile){makeTab(tile.dataset.open,[tile.dataset.open]);return}
 const browse=e.target.closest('[data-archive-browse]');if(browse){
  const root=DEMO_STORAGE[0];if(root)makeTab(root.name,[root.name]);else toast('Armazenamento indisponível.');return
 }
 const sh=e.target.closest('[data-shortcut]');if(sh){shortcut(sh.dataset.shortcut);return}
 const btn=e.target.closest('[data-action]');if(btn){command(btn.dataset.action);return}
 const file=e.target.closest('[data-file]');if(file){const t=current(),n=file.dataset.file;if(selectionMode){selectionTap(t,n);return}if(file.dataset.type==='folder'){t.path.push(n);t.title=n;t.selected.clear();render()}else openInternalFile(n,file.dataset.type,t.path)}}
);
// Android touch events remain usable when native scrolling cancels pointer events.
let longTimer=null,longStart=null,blockedClickUntil=0,edgeFrame=0,longTouchPointerId=null;
function selectionTarget(node){return node&&node.closest?node.closest(selectionSelector):null;}
function applyDragKeys(selected,visited,keys,mark){const changed=[];for(const key of keys){if(key==null||visited.has(key))continue;visited.add(key);if(mark&&!selected.has(key)){selected.add(key);changed.push(key);}else if(!mark&&selected.has(key)){selected.delete(key);changed.push(key);}}return changed;}
function deferGestureRefresh(t){
 if(!longStart||longStart.tab!==t||longStart.location!==selectionLocation(t))return false;
 longStart.refreshPending=true;return true;
}
function cancelLongPress(){
 const p=longStart;clearTimeout(longTimer);longTimer=null;longStart=null;if(edgeFrame)cancelAnimationFrame(edgeFrame);edgeFrame=0;
 if(p&&p.refreshPending)setTimeout(()=>{if(current()!==p.tab||p.location!==selectionLocation(p.tab))return;if(!deferGestureRefresh(p.tab))render();},p.held?0:350);
}
function dragHit(p,x,y){const node=selectionTarget(document.elementFromPoint(x,y));return node&&p.page.contains(node)&&selectionNodeAllowed(p.tab,node)?selectionKey(node):null;}
function dragPaint(p,x,y){
 const distance=Math.hypot(x-p.x,y-p.y),steps=Math.max(1,Math.min(80,Math.ceil(distance/14))),keys=[];
 for(let i=1;i<=steps;i++)keys.push(dragHit(p,p.x+(x-p.x)*i/steps,p.y+(y-p.y)*i/steps));
 p.x=x;p.y=y;const changed=applyDragKeys(p.tab.selected,p.visited,keys,p.mark);if(changed.length)refreshSelection(p.tab,changed);
}
function dragEdge(p){
 edgeFrame=0;if(longStart!==p||!p.held||current()!==p.tab)return;
 const rect=p.page.getBoundingClientRect(),margin=44;
 const delta=p.y<rect.top+margin?-Math.min(20,(rect.top+margin-p.y)/3):p.y>rect.bottom-margin?Math.min(20,(p.y-rect.bottom+margin)/3):0;
 if(delta){const old=p.page.scrollTop;p.page.scrollTop+=delta;if(p.page.scrollTop!==old)dragPaint(p,p.x,p.y);edgeFrame=requestAnimationFrame(()=>dragEdge(p));}
}
function startLongPress(node,x,y,id,source){
 cancelLongPress();blockedClickUntil=0;
 const target=selectionTarget(node),t=current();if(!target||!['folder','archive','gallery','module','favorites'].includes(t.kind)||(selectionMode&&!selectionNodeAllowed(t,target)))return;
 const page=target.closest('[data-page]');if(!page||page.dataset.page!==String(active))return;
 const key=selectionKey(target);if(key==null)return;
 const p={x,y,id,source,pointerId:source==='touch'?longTouchPointerId:null,tab:t,location:selectionLocation(t),page,key,held:false,visited:new Set()};longStart=p;
 longTimer=setTimeout(()=>{
  if(longStart!==p||current()!==t||p.location!==selectionLocation(t))return;
  p.held=true;swStart=null;const q=searchQuery(t);beginSelection(t,t.kind==='gallery'?(target.hasAttribute('data-gallery-album')?'album':'media'):null);p.location=selectionLocation(t);
  if(rangeActive(t)){selectRangeTap(t,key);refreshSelection(t);p.mark=true;p.visited.add(key);}
  else{p.mark=!t.selected.has(key);applyDragKeys(t.selected,p.visited,[key],p.mark);if(q&&t.kind==='archive')render();else refreshSelection(t,[key]);}
  if(p.source==='touch')edgeFrame=requestAnimationFrame(()=>dragEdge(p));
 },420);
}
function moveLongPress(x,y,id,e){
 const p=longStart;if(!p||p.id!==id)return;
 if(current()!==p.tab||p.location!==selectionLocation(p.tab)){cancelLongPress();return;}
 if(!p.held){if(Math.hypot(x-p.x,y-p.y)>13)cancelLongPress();return;}
 if(e.cancelable)e.preventDefault();swStart=null;dragPaint(p,x,y);if(p.source==='touch'&&!edgeFrame)edgeFrame=requestAnimationFrame(()=>dragEdge(p));
}
function finishLongPress(id,e){const p=longStart;if(!p||p.id!==id)return;if(p.held){blockedClickUntil=Date.now()+550;swStart=null;if(e.cancelable)e.preventDefault();}cancelLongPress();}
// A WebView can retarget pointer events if the original touch node is removed.
// Touch stays authoritative for scrolling; a matching pointer release also
// samples the final position and prevents a stranded hold from selecting later.
function touchPointerGesture(e,release=false){
 const p=longStart;if(!p||p.source!=='touch'||p.pointerId!==e.pointerId)return;
 if(p.held)moveLongPress(e.clientX,e.clientY,p.id,e);
 if(release)finishLongPress(p.id,e);
}
for(const type of ['contextmenu','selectstart','dragstart'])$('pages').addEventListener(type,e=>{if(selectionTarget(e.target)||e.target.closest('.gallery-tile'))e.preventDefault();},true);
$('pages').addEventListener('touchstart',e=>{if(e.touches.length!==1){if(longStart&&longStart.held)blockedClickUntil=Date.now()+550;cancelLongPress();return;}const t=e.changedTouches[0];startLongPress(e.target,t.clientX,t.clientY,t.identifier,'touch');},{capture:true,passive:true});
document.addEventListener('touchmove',e=>{if(e.touches.length!==1){if(longStart&&longStart.held)blockedClickUntil=Date.now()+550;cancelLongPress();return;}const t=e.touches[0];moveLongPress(t.clientX,t.clientY,t.identifier,e);},{capture:true,passive:false});
for(const type of ['touchend','touchcancel'])document.addEventListener(type,e=>{for(let i=0;i<e.changedTouches.length;i++){const t=e.changedTouches[i];if(type==='touchend'&&longStart&&longStart.held)moveLongPress(t.clientX,t.clientY,t.identifier,e);finishLongPress(t.identifier,e);}},{capture:true,passive:false});
document.addEventListener('pointerdown',e=>{if(e.pointerType==='mouse'&&e.button===0)startLongPress(e.target,e.clientX,e.clientY,e.pointerId,'mouse');else if(e.pointerType==='touch'&&e.isPrimary!==false)longTouchPointerId=e.pointerId;},true);
document.addEventListener('pointermove',e=>{if(e.pointerType==='mouse')moveLongPress(e.clientX,e.clientY,e.pointerId,e);else if(e.pointerType==='touch')touchPointerGesture(e);},true);
for(const type of ['pointerup','pointercancel'])document.addEventListener(type,e=>{if(e.pointerType==='mouse')finishLongPress(e.pointerId,e);else if(e.pointerType==='touch'&&type==='pointerup'){touchPointerGesture(e,true);if(longTouchPointerId===e.pointerId)longTouchPointerId=null;}},true);
document.addEventListener('click',e=>{if(blockedClickUntil>Date.now()&&$('pages').contains(e.target)){blockedClickUntil=0;e.preventDefault();e.stopImmediatePropagation();}},true);
function gallerySelected(t=current()){if(galleryAlbumMode(t))return [];const model=selectionModel(t);return [...t.selected].filter(k=>model.byKey.has(k)).sort((a,b)=>model.order.get(a)-model.order.get(b)).map(k=>model.byKey.get(k))}
function pathSelectedRows(t){const model=selectionModel(t);return [...t.selected].filter(k=>model.byKey.has(k)).sort((a,b)=>model.order.get(a)-model.order.get(b)).map(k=>model.byKey.get(k));}
function sameParentPaths(rows){return rows.length>0&&rows.every(r=>r.path.length>1&&pathKey(r.path.slice(0,-1))===pathKey(rows[0].path.slice(0,-1)));}
function pathFavoriteLabel(t,rows){return t.kind==='favorites'||allFavoritePaths(rows.map(r=>r.path))?'Remover dos favoritos':'Adicionar aos favoritos';}
function pathSelectionAction(t,action){
 if(action==='cancel'){exitSelection(false);return}
 const rows=pathSelectedRows(t);if(!rows.length)return;
 if(action==='favorite'){
  const remove=toggleFavoritePaths(rows.map(r=>r.path),t.kind==='favorites'||allFavoritePaths(rows.map(r=>r.path)));
  exitSelection();toast(remove?'Removido dos favoritos. Nenhum arquivo foi apagado.':'Adicionado aos favoritos.');return
 }
 if(action==='tags'){tagsDialog(rows.map(row=>row.path));return}
 if(action==='info'){modal('Detalhes','<p>'+esc(rows.length+' '+(t.kind==='favorites'?'favorito(s)':'pasta(s)'))+'</p>'+(rows.length===1?'<p>'+esc(displayPath(rows[0].path))+'</p>':'')+'<div class="property-row"><span>Etiquetas:</span><span>'+esc(tagSummary(rows.map(row=>row.path)))+'</span></div><button class="action" data-modal-action="close">OK</button>');return}
 if(action==='locate'&&sameParentPaths(rows)){
  const parent=rows[0].path.slice(0,-1);exitSelection(false);makeTab(parent.slice(-1)[0],parent);const target=current();rows.forEach(r=>target.selected.add(r.path.slice(-1)[0]));selectionMode=true;render();
 }
}
const pathSelectionBar=document.createElement('div');pathSelectionBar.id='pathSelectionBottom';pathSelectionBar.className='selection-bottom hidden';
pathSelectionBar.innerHTML=[['cancel','close','Cancelar'],['info','info','Detalhes'],['locate','folder','Localizar'],['favorite','star','Favoritar']].map(([action,glyph,label])=>'<button data-path-selection="'+action+'">'+iconLabel(glyph,label)+'</button>').join('');
$('selectionBottom').after(pathSelectionBar);
pathSelectionBar.addEventListener('click',e=>{const b=e.target.closest('[data-path-selection]'),t=current();if(b&&!b.disabled&&selectionMode&&pathSelectionMode(t))pathSelectionAction(t,b.dataset.pathSelection);});
function updatePathSelectionBar(t){
 const enabled=selectionMode&&pathSelectionMode(t);pathSelectionBar.classList.toggle('hidden',!enabled);if(!enabled)return;
 const rows=pathSelectedRows(t);pathSelectionBar.querySelectorAll('button').forEach(b=>{const a=b.dataset.pathSelection;b.disabled=a!=='cancel'&&(!rows.length||a==='locate'&&!sameParentPaths(rows));if(a==='favorite'){const label=pathFavoriteLabel(t,rows);if(b.getAttribute('aria-label')!==label){b.innerHTML=iconLabel('star',label.startsWith('Remover')?'Desfavoritar':'Favoritar');b.setAttribute('aria-label',label);}}});
}
function galleryAllFavorites(picked){
 return allFavoritePaths(picked.map(f=>[...f.path,f.name]));
}
function gallerySelectionAction(action){
 if(action==='cancel'){exitSelection(false);return}
 const t=current(),picked=gallerySelected(t);if(!picked.length)return;
 if(action==='play'){if(!picked.every(f=>f.type==='video')){toast('Selecione apenas vídeos.');return}exitSelection();openVideoQueue(picked);return}
 if(action==='slide'){gallerySlideDialog();return}
 if(action==='locate'){
  if(!picked.every(f=>pathKey(f.path)===pathKey(picked[0].path))){toast('Selecione arquivos da mesma pasta para localizar.');return}
  const path=[...picked[0].path],names=picked.map(f=>f.name);exitSelection();makeTab(path.slice(-1)[0],path);const target=current();names.forEach(n=>target.selected.add(n));selectionMode=true;render();return;
 }
 if(action==='tags'){tagsDialog(picked.map(f=>[...f.path,f.name]));return}
 if(action==='favorite'||action==='unfavorite'){
  const remove=toggleFavoritePaths(picked.map(f=>[...f.path,f.name]),action==='unfavorite');
  exitSelection();toast(remove?'Removido dos favoritos':'Adicionado aos favoritos');return
 }
 if(action==='info'){
  const row=(label,value)=>'<div class="property-row"><span>'+esc(label)+':</span><span>'+esc(value)+'</span></div>';
  const single=picked.length===1?row('Nome',picked[0].name)+row('Caminho',displayPath(picked[0].path)):'';
  modal('Propriedades',single+row('Etiquetas',tagSummary(picked.map(f=>[...f.path,f.name])))+row('Arquivos',String(picked.length))+row('Imagens',String(picked.filter(f=>f.type==='image').length))+row('Vídeos',String(picked.filter(f=>f.type==='video').length))+row('Tamanho total',formatBytes(picked.reduce((sum,f)=>sum+(Number(f.size)||0),0))));return
 }
}
$('gallerySelectionBottom').querySelectorAll('button').forEach(b=>{const glyph={cancel:'close',info:'info',locate:'folder',slide:'slides'}[b.dataset.gallerySelectionAction];b.innerHTML=iconLabel(glyph,esc(b.textContent))});
$('gallerySelectionBottom').addEventListener('click',e=>{const b=e.target.closest('[data-gallery-selection-action]');if(b&&!b.disabled)gallerySelectionAction(b.dataset.gallerySelectionAction)});
$('galleryMode').addEventListener('click',galleryToggle);$('galleryCamera').addEventListener('click',galleryCameraAction);$('galleryCameraInput').addEventListener('change',e=>{const f=((()=>{var _e$target$files; return (_e$target$files = e.target.files) == null ? void 0 : _e$target$files[0]})());e.target.value='';if(f)galleryCapture(f)});
$('moreBtn').addEventListener('click',()=>mainMenu());$('backBtn').addEventListener('click',()=>current().kind==='home'?navigationMenu():selectionMode?exitSelection(false):parent());
$('searchBtn').addEventListener('click',()=>{if(selectionMode){command('selecttoggle');return}openSearch()});$('searchClose').addEventListener('click',closeSearch);
$('searchInput').addEventListener('input',()=>{render()});$('searchInput').addEventListener('keydown',e=>{if(e.key==='Enter')$('searchInput').blur()});
$('overlay').addEventListener('click',hideMenu);$('menu').addEventListener('click',e=>{const b=e.target.closest('[data-menu]');if(b){command(b.dataset.menu);return}const p=e.target.closest('[data-pref]');if(p)setPref(p.dataset.pref,p.dataset.pref==='ascending'?p.dataset.value==='true':p.dataset.pref==='columns'?Number(p.dataset.value):p.dataset.value)});
$('menu').addEventListener('change',e=>{if(e.target.id==='applyAll'){if(current().kind==='gallery'){if(e.target.checked){galleryGlobalPrefs={...galleryPrefs(current())};galleryFolderPrefs.clear()}galleryApplyAll=e.target.checked;saveGalleryPrefs();render();visualMenu();return}if(e.target.checked){globalPrefs={...prefs(current())};folderPrefs={};applyAll=true}else applyAll=false;saveExplorerPrefs();render();visualMenu()}if(e.target.id==='showHidden')setPref('hidden',e.target.checked)});
document.querySelectorAll('[data-operation]').forEach(b=>b.addEventListener('click',()=>operation(b.dataset.operation)));
$('modalBody').addEventListener('change',e=>{if(e.target.id==='extensionAll'){for(const b of $('modalBody').querySelectorAll('[data-extension-index]'))b.checked=e.target.checked;updateExtensionCount()}else if(e.target.hasAttribute('data-extension-index'))updateExtensionCount();if(e.target.name==='conflictChoice'){const ok=$('modalBody').querySelector('[data-confirm-conflict]');if(ok)ok.disabled=false}});
$('modalClose').addEventListener('click',closeModal);$('modal').addEventListener('click',e=>{
 if(e.target.closest('[data-start-gallery-slide]')){startGallerySlide();return}
 if(e.target.closest('[data-gallery-filter-confirm]')){const t=current();if(t.kind==='gallery'){t.galleryFilter=[...$('modalBody').querySelectorAll('[data-gallery-group]')].flatMap(g=>{const boxes=[...g.querySelectorAll('input[name="galleryFilter"]')],checked=boxes.filter(b=>b.checked);return checked.length===boxes.length?[g.dataset.galleryGroup]:checked.map(b=>b.value)});t.galleryPageLimit=48;t._scrollTop=0;t._resetScroll=true;closeModal();render()}return}

 if(e.target.closest('[data-gallery-include-current]')){
  const t=current();
  if(t.kind==='gallery'&&t.path.length){
   const path=[...t.path];
   if(!galleryIncludedFolders.some(inc=>inc.length===path.length&&inc.every((part,index)=>part===path[index])))galleryIncludedFolders.push(path);
   saveGalleryIncludedFolders();closeModal();render();
  }
  return;
 }
 if(e.target.closest('[data-gallery-uninclude-folder]')){
  const key=e.target.closest('[data-gallery-uninclude-folder]').dataset.galleryUnincludeFolder;
  galleryIncludedFolders=galleryIncludedFolders.filter(inc=>pathKey(inc)!==key);
  saveGalleryIncludedFolders();galleryFoldersDialog();render();
  return;
 }
 if(e.target.closest('[data-gallery-exclude-current]')){
  const t=current();
  if(t.kind==='gallery'&&t.path.length){
   const path=[...t.path];
   if(!galleryExcludedFolders.some(ex=>ex.length===path.length&&ex.every((part,index)=>part===path[index])))galleryExcludedFolders.push(path);
   saveGalleryExcludedFolders();closeModal();parent();
  }
  return;
 }
 if(e.target.closest('[data-gallery-include-folder]')){
  const key=e.target.closest('[data-gallery-include-folder]').dataset.galleryIncludeFolder;
  galleryExcludedFolders=galleryExcludedFolders.filter(ex=>pathKey(ex)!==key);
  saveGalleryExcludedFolders();galleryFoldersDialog();render();
  return;
 }
 const mode=e.target.closest('[data-local-mode]');if(mode&&localFileSession){renderLocalFile(localFileSession.file,mode.dataset.localMode);return}
 if(e.target.closest('[data-view-only-apply]')){applyViewOnly();return}
 if(e.target.closest('[data-view-only-reset]')){applyViewOnly(true);return}
 if(e.target.closest('[data-confirm-extension]')){applyExtensionSelection();return}
 if(e.target.closest('[data-cancel-conflict]')){closeModal();return}
 if(e.target.closest('[data-confirm-conflict]')){const choice=$('modalBody').querySelector('input[name="conflictChoice"]:checked');if(choice&&!choice.disabled)advancePaste(choice.value,$('applyAllConflicts').checked);return}
 if(e.target===$('modal')||e.target.closest('[data-modal-action]')){if((pasteContext == null ? void 0 : pasteContext.waiting))return;closeModal();return}
 const levelToggle=e.target.closest('#archiveLevelToggle'),levelChoice=e.target.closest('[data-archive-level]');
 if(levelToggle){const options=$('archiveLevelOptions'),open=options.classList.contains('hidden');options.classList.toggle('hidden',!open);levelToggle.setAttribute('aria-expanded',String(open));return}
 if(levelChoice){const value=levelChoice.dataset.archiveLevel;$('archiveLevel').value=value;$('archiveLevelToggle').querySelector('span').textContent=value;$('archiveLevelOptions').querySelectorAll('[data-archive-level]').forEach(b=>{const selected=b.dataset.archiveLevel===value;b.setAttribute('aria-pressed',String(selected));b.innerHTML='<span>'+esc(b.dataset.archiveLevel)+'</span>'+icon(selected?'check':'unchecked')});$('archiveLevelOptions').classList.add('hidden');$('archiveLevelToggle').setAttribute('aria-expanded','false');$('archiveLevelToggle').focus();return}
 if($('archiveLevelOptions')&&!e.target.closest('.archive-level-field')){$('archiveLevelOptions').classList.add('hidden');$('archiveLevelToggle').setAttribute('aria-expanded','false')}
 const create=e.target.closest('[data-confirm-create]');
 const target=e.target.closest('[data-open-target]'),step=e.target.closest('[data-queue-step]'),queueItem=e.target.closest('[data-queue-index]');
 if(target&&(specialContext == null ? void 0 : specialContext.action)==='openas'){toast('Use “Abrir com” no aplicativo Android para escolher um aplicativo instalado.');return}
 if((step||queueItem)&&specialContext){const c=specialContext;c.index=queueItem?Number(queueItem.dataset.queueIndex):Math.max(0,Math.min(c.items.length-1,c.index+Number(step.dataset.queueStep)));queueDialog();return}
 if(e.target.closest('[data-confirm-extract]')){applyExtract();return}
 if(e.target.closest('[data-confirm-install]')){toast('A instalação de aplicativos está disponível no aplicativo Android.');return}
 if(e.target.closest('[data-confirm-archive]')){toast('A compactação está disponível no aplicativo Android.');return}
 if(create){toast('A criação de arquivos está disponível no aplicativo Android.');return}
 if(e.target.closest('[data-confirm-delete]')){applyDelete();return}
 if(e.target.closest('[data-confirm-restore]')){applyRestore();return}
 if(e.target.closest('[data-confirm-rename]')){applyRename();return}
 if(e.target.closest('[data-confirm-tags]')){applyFileTags();return}
});
document.querySelectorAll('[data-footer]').forEach(b=>b.addEventListener('click',()=>{const a=b.dataset.footer;if(a==='Lixeira')makeTab('Lixeira',['Lixeira']);else {const title=a==='Config.'?'Configurações':a;makeTab(title,[title],'tool')}}));
$('workspace').addEventListener('touchstart',e=>{swStart=null;if(!selectionMode&&e.touches.length===1&&!e.target.closest('.module-filters,.gallery-breadcrumb,.tabs,input,textarea,select,[contenteditable="true"]'))swStart={x:e.touches[0].clientX,y:e.touches[0].clientY}},{passive:true});
$('workspace').addEventListener('touchcancel',()=>{swStart=null},{passive:true});
$('workspace').addEventListener('touchend',e=>{if(selectionMode||!swStart){swStart=null;return;}let dx=e.changedTouches[0].clientX-swStart.x,dy=e.changedTouches[0].clientY-swStart.y;swStart=null;if(Math.abs(dx)>75&&Math.abs(dx)>Math.abs(dy)*1.4){const i=tabs.findIndex(t=>t.id===active),target=tabs[i+(dx<0?1:-1)];if(target)activate(target.id)}},{passive:true});
document.addEventListener('keydown',e=>{if(videoViewerState){vpKeydown(e);return}if(typeof imageViewerState!=='undefined'&&imageViewerState){imageViewerKey(e);return}if(gallerySlideState){if(e.key==='Escape')stopGallerySlide();else if(e.key==='ArrowRight')stepGallerySlide(1);else if(e.key==='ArrowLeft')stepGallerySlide(-1);else if(e.code==='Space'&&!['BUTTON','VIDEO'].includes(e.target.tagName)){e.preventDefault();toggleGallerySlide()}return}if(e.key==='Escape'){if(!$('modal').classList.contains('hidden'))closeModal();else if(!$('menu').classList.contains('hidden'))hideMenu();else if(selectionMode)exitSelection(false);else if(searchOpen)closeSearch()}else if(e.key==='ArrowRight'&&e.altKey){let i=tabs.findIndex(t=>t.id===active);if(tabs[i+1])activate(tabs[i+1].id)}else if(e.key==='ArrowLeft'&&e.altKey){let i=tabs.findIndex(t=>t.id===active);if(tabs[i-1])activate(tabs[i-1].id)}});
$('modal').addEventListener('input',e=>{if(e.target.closest('.rename-form'))updateRenamePreview()});
$('modal').addEventListener('change',e=>{
 if(e.target.name==='renameMode'||e.target.id==='renameOnlyNumbers')updateRenamePreview();
 if(e.target.id==='moveToTrash'){
  $('deleteModeNote').textContent=e.target.checked?'Os itens poderão ser restaurados.':'Exclusão permanente. Não será possível recuperar os itens.';
  $('modalBody').querySelector('[data-confirm-delete]').textContent=e.target.checked?'Mover para a lixeira':'Excluir definitivamente';
 }
 if(e.target.id==='showArchivePassword')$('archivePassword').type=e.target.checked?'text':'password';
 if(e.target.name==='archiveType'){const tar=e.target.value==='TAR.GZ';$('archivePassword').disabled=tar;$('showArchivePassword').disabled=tar;if(tar){$('archivePassword').value='';$('showArchivePassword').checked=false;$('archivePassword').type='password'}$('archiveFormatNote').textContent=tar?'TAR.GZ não oferece proteção por senha.':'';$('archiveFormatNote').classList.toggle('hidden',!tar)}
});

/* Visualização local: nenhum upload, código ou macro é executado. */
let localFileSession=null,localPreviewURL=null,localPreviewEpoch=0;
function releaseLocalPreview(){localPreviewEpoch++;if(localPreviewURL){URL.revokeObjectURL(localPreviewURL);localPreviewURL=null}localFileSession=null}
function formatCatalog(){
 const groups=PandoraFormats.categories;
 modal('Formatos de arquivos','<div class="format-summary">'+groups.length+' categorias · '+PandoraFormats.count+' extensões</div><div class="format-catalog">'+groups.map(g=>'<details><summary>'+esc(g.label)+' <small>'+g.formats.length+'</small></summary><div>'+g.formats.map(f=>'<div class="format-row"><strong>.'+esc(f.ext)+'</strong><span>'+esc(f.description)+'</span></div>').join('')+'</div></details>').join('')+'</div>')
}
function openInternalFile(name,type,path){
 const f=PandoraFormats.identify(name,type);if(f.type==='image'){openImageViewer(name,path);return}if(f.type==='video'){openVideoViewer(name,path);return}const local=galleryLocalFiles.get(pathKey([...path,name]));if(local){renderLocalFile(local,'auto');return}
 if(f.viewer==='archive'){archiveContents({name,type});return}
 const row=(label,value)=>'<div class="property-row"><span>'+label+':</span><span>'+esc(value)+'</span></div>';
 modal(name,'<div class="property-name">'+iconFor(f.type)+'<strong>'+esc(name)+'</strong></div>'+row('Tipo',f.description)+row('Categoria',f.categories.join(' / ')||'Outros arquivos')+row('Caminho',displayPath(path))+row('Tamanho',formatBytes(meta(name,type).size)))
}
function localHex(bytes){
 const lines=[];for(let i=0;i<bytes.length;i+=16){const part=Array.from(bytes.slice(i,i+16));lines.push(i.toString(16).padStart(8,'0').toUpperCase()+'  '+part.map(n=>n.toString(16).padStart(2,'0').toUpperCase()).join(' ').padEnd(47,' ')+'  '+part.map(n=>n>=32&&n<127?String.fromCharCode(n):'.').join(''))}
 return lines.join('\n')
}
function localSignature(bytes){
 const hex=Array.from(bytes.slice(0,16),n=>n.toString(16).padStart(2,'0')).join(''),s=String.fromCharCode(...bytes.slice(0,16));
 if(hex.startsWith('89504e470d0a1a0a'))return 'PNG';
 if(hex.startsWith('ffd8ff'))return 'JPEG';
 if(s.startsWith('GIF87a')||s.startsWith('GIF89a'))return 'GIF';
 if(s.startsWith('%PDF-'))return 'PDF';
 if(/^504b(0304|0506|0708)/.test(hex))return 'ZIP / contêiner ZIP';
 if(s.startsWith('RIFF')&&s.slice(8,12)==='WEBP')return 'WebP';
 if(s.startsWith('RIFF')&&s.slice(8,12)==='WAVE')return 'WAVE';
 if(s.startsWith('SQLite format 3'))return 'SQLite';
 if(hex.startsWith('7f454c46'))return 'ELF';
 if(s.startsWith('MZ'))return 'Executável Windows';
 if(hex.startsWith('377abcaf271c'))return '7-Zip';
 if(hex.startsWith('526172211a07'))return 'RAR';
 if(hex.startsWith('1f8b'))return 'Gzip';
 return ''
}
const localMime={
 jpg:'image/jpeg',jpeg:'image/jpeg',jpe:'image/jpeg',png:'image/png',apng:'image/apng',gif:'image/gif',webp:'image/webp',avif:'image/avif',bmp:'image/bmp',ico:'image/x-icon',svg:'image/svg+xml',
 mp3:'audio/mpeg',m4a:'audio/mp4',aac:'audio/aac',wav:'audio/wav',wave:'audio/wav',flac:'audio/flac',ogg:'audio/ogg',oga:'audio/ogg',opus:'audio/ogg',
 mp4:'video/mp4',m4v:'video/mp4',webm:'video/webm',ogv:'video/ogg',mov:'video/quicktime',mkv:'video/x-matroska',avi:'video/x-msvideo', '3gp':'video/3gpp'
};
function localTextType(f){return f.viewer==='text'||['csv','tsv','fb2','svg','gltf','obj','cue'].includes(f.ext)}
async function renderLocalFile(file,mode='auto'){
 const f=PandoraFormats.identify(file.name,file.type.startsWith('video/')?'video':file.type.startsWith('text/')?'doc':'');
 const mime=Object.prototype.hasOwnProperty.call(localMime,f.ext)?localMime[f.ext]:'';
 if(mode==='auto')mode=localTextType(f)&&f.ext!=='svg'?'text':mime?'preview':'hex';
 const buttons=[...(mime?[['preview','Visualizar']]:[]),['text','Texto'],['hex','Hexadecimal']];
 modal(file.name,'<div class="property-name">'+iconFor(f.type)+'<strong>'+esc(file.name)+'</strong></div><div class="property-row"><span>Tipo:</span><span>'+esc(f.description)+'</span></div><div class="property-row"><span>Tamanho:</span><span>'+esc(compactBytes(file.size))+'</span></div><div class="property-row" id="localSignatureRow" hidden><span>Assinatura:</span><span id="localSignature"></span></div><div class="local-view-tabs">'+buttons.map(([key,label])=>'<button class="'+(mode===key?'current':'')+'" data-local-mode="'+key+'">'+esc(label)+'</button>').join('')+'</div><div id="localFileContent" class="local-file-content"></div>');
 localFileSession={file,mode};const epoch=localPreviewEpoch;
 const target=$('localFileContent');
 try{
  const header=new Uint8Array(await file.slice(0,16).arrayBuffer());if(epoch!==localPreviewEpoch)return;
  const signature=localSignature(header);if(signature){$('localSignature').textContent=signature;$('localSignatureRow').hidden=false}
  if(mode==='preview'&&mime){
   const tag=mime.startsWith('image/')?'img':mime.startsWith('audio/')?'audio':'video';
   const media=document.createElement(tag);if(tag!=='img'){media.controls=true;media.preload='metadata'}else media.alt=file.name;
   const blob=file.type===mime?file:new Blob([file],{type:mime});localPreviewURL=URL.createObjectURL(blob);
   media.addEventListener('error',()=>{if(epoch===localPreviewEpoch)renderLocalFile(file,'hex')},{once:true});media.src=localPreviewURL;target.appendChild(media);return
  }
  const limit=mode==='text'?256*1024:4096;
  const data=new Uint8Array(await file.slice(0,limit).arrayBuffer());if(epoch!==localPreviewEpoch)return;
  const pre=document.createElement('pre');pre.textContent=mode==='text'?new TextDecoder().decode(data):localHex(data);target.appendChild(pre);
  if(file.size>limit){const note=document.createElement('small');note.textContent='Primeiros '+compactBytes(limit)+' de '+compactBytes(file.size);target.appendChild(note)}
 }catch(e){if(epoch===localPreviewEpoch)target.textContent='Não foi possível ler este arquivo.'}
}

function decorateModal(title){
 const archiveTitles={'Falha na operação':'info','Mostrar escondidos':'eye','Propriedades do compactado':'info','Pesquisar no compactado':'search','Senha do ZIP':'lock','Definir caracteres':'names','Integridade do ZIP':'check','Itens já existentes':'files','Movimentação parcial':'info','Movimentação':'paste','ZIP atualizado':'check','Conferir recuperação':'restore','Apagar do ZIP':'trash','Extrair seleção':'extract'};
 const titleKey=archiveTitles[title]|| (title==='Visualizar Apenas'?'filter':title==='Esconder do módulo'?'eye':title==='Abrir com'?'open':title==='Converter arquivo'?'convert':title==='Descompactar'?'extract':title==='Compactado'?'archive':title==='Ordenar'?'sort':title==='Opções'?'more':title.startsWith('Nova pasta')?'folder':title.startsWith('Novo arquivo de texto')?'text':title.startsWith('Novo arquivo')?'file':(title.startsWith('Apagar')||title==='Limpar tudo')?'trash':title==='Restaurar'?'restore':title.startsWith('Renomear')?'edit':title==='Propriedades'?'info':title==='Compartilhar'?'share':title==='Selecionar por extensão'?'check':title==='Conflito de nome'?'files':title==='Compactar'?'archive':title==='Abrir como'||title==='Abrir'?'open':title==='Extrair'?'extract':title==='Instalar'?'install':title==='Reproduzir em sequência'?'play':title==='Reproduzir playlist'?'playlist':title==='Reproduzir slide'?'slides':/\.[a-z0-9]+$/i.test(title)?'file':labelIcon(title));
 $('modalTitle').innerHTML=iconLabel(titleKey,esc(title));
 $('modalBody').querySelectorAll('button').forEach(b=>{const archiveIcon=b.hasAttribute('data-zip-encoding')?'names':b.hasAttribute('data-unlock-confirm')?'lock':b.hasAttribute('data-deep-search')?'search':b.hasAttribute('data-zip-edit-confirm')?'check':b.hasAttribute('data-zip-extract-confirm')?'extract':b.dataset.zipConflict==='keep'?'copy':b.dataset.zipConflict==='skip'?'close':null;if(archiveIcon&&!b.querySelector('.p-icon')){b.innerHTML=iconLabel(archiveIcon,esc(b.textContent));return}if(b.hasAttribute('data-local-mode')||b.id==='archiveLevelToggle'||b.hasAttribute('data-archive-level')||b.hasAttribute('data-open-target')||b.hasAttribute('data-queue-step')||b.hasAttribute('data-queue-index'))return;if(b.querySelector('.p-icon'))return;const txt=b.textContent;const k=b.dataset.moduleSortValue?({name:'name',size:'size',date:'date',duration:'info'}[b.dataset.moduleSortValue]||'sort'):b.hasAttribute('data-module-confirm-convert')?'convert':b.hasAttribute('data-module-confirm-extract')?'extract':b.hasAttribute('data-module-external')?'open':b.hasAttribute('data-confirm-create')?({folder:'folder',text:'text',file:'file'}[b.dataset.confirmCreate]):b.hasAttribute('data-confirm-delete')?'trash':b.hasAttribute('data-confirm-restore')?'restore':b.hasAttribute('data-confirm-rename')?'check':b.hasAttribute('data-confirm-archive')?'check':b.hasAttribute('data-confirm-install')?'install':b.hasAttribute('data-confirm-extract')?'extract':b.hasAttribute('data-cancel-conflict')?'close':b.hasAttribute('data-confirm-conflict')||b.hasAttribute('data-confirm-extension')||b.hasAttribute('data-gallery-filter-confirm')||b.hasAttribute('data-start-gallery-slide')||b.hasAttribute('data-gallery-create')?'check':b.hasAttribute('data-modal-action')?'close':'info';b.innerHTML=iconLabel(k,esc(txt))});
}
$('localFileInput').addEventListener('change',e=>{const file=((()=>{var _e$target$files; return (_e$target$files = e.target.files) == null ? void 0 : _e$target$files[0]})());e.target.value='';if(file){if(PandoraFormats.identify(file.name).type==='image')openStandaloneImage(file);else if(PandoraFormats.identify(file.name,file.type.startsWith('video/')?'video':'').type==='video')openStandaloneVideo(file);else renderLocalFile(file,'auto')}});
$('gallerySlideClose').innerHTML=icon('close');$('gallerySlidePrevious').innerHTML=icon('previous');$('gallerySlideNext').innerHTML=icon('next');$('gallerySlidePause').innerHTML=icon('pause');$('gallerySlideClose').addEventListener('click',stopGallerySlide);$('gallerySlidePrevious').addEventListener('click',()=>stepGallerySlide(-1));$('gallerySlideNext').addEventListener('click',()=>stepGallerySlide(1));$('gallerySlidePause').addEventListener('click',toggleGallerySlide);$('gallerySlideStage').addEventListener('click',e=>{if(!e.target.closest('video')&&!e.target.closest('button'))$('gallerySlideshow').classList.toggle('show-controls')});let slideSwipeStart=null;$('gallerySlideStage').addEventListener('touchstart',e=>{if(e.touches.length===1)slideSwipeStart={x:e.touches[0].clientX,y:e.touches[0].clientY}},{passive:true});$('gallerySlideStage').addEventListener('touchend',e=>{if(!slideSwipeStart||!gallerySlideState)return;const dx=e.changedTouches[0].clientX-slideSwipeStart.x,dy=e.changedTouches[0].clientY-slideSwipeStart.y;slideSwipeStart=null;if(Math.abs(dx)>75&&Math.abs(dx)>Math.abs(dy)*1.4)stepGallerySlide(dx<0?1:-1)},{passive:true});$('galleryCamera').innerHTML=icon('camera');$('moreBtn').innerHTML=icon('more');$('searchClose').innerHTML=icon('close');$('modalClose').innerHTML=icon('close');
document.querySelectorAll('[data-footer]').forEach(b=>{b.innerHTML=iconLabel(labelIcon(b.dataset.footer),esc(b.dataset.footer))});
document.querySelectorAll('[data-operation]').forEach(b=>{const label={more:'Mais',copy:'Copiar',cut:'Cortar',delete:'Apagar',rename:'Renomear',paste:'Colar aqui',cancelpaste:'Cancelar',restore:'Resgatar',trashproperties:'Propriedades',trashselect:'Selecionar',trashall:'Marcar todas',trashcancel:'Cancelar',trashempty:'Esvaziar lixeira'}[b.dataset.operation];b.innerHTML=iconLabel(({more:'more',trashselect:'check',trashall:'check',trashcancel:'close',trashempty:'trash'})[b.dataset.operation]||actionIcons[b.dataset.operation],label)});
render();