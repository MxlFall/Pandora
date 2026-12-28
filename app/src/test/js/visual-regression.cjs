const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const source=fs.readFileSync(path.join(__dirname,'../../main/assets/pandora/app.js'),'utf8');
const extract=(a,b)=>{const i=source.indexOf(a),j=source.indexOf(b,i+1);assert.ok(i>=0&&j>i,a);return source.slice(i,j)};
const code=extract('function mediaGlyph(','function iconFor(')+extract('function listDate(','function explorerGridHTML(')+extract('function menuChoiceGroup(','function showMenu(')+extract('function syncViewOnlyLocation(','let viewOnlyContext=null;');
new Function('assert',code+"\nlet showFormatBadge=false;const fileExtension=n=>n.includes('.')?n.split('.').pop().toLowerCase():'';\nconst esc=s=>String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/\"/g,'&quot;');\nconst icon=n=>'<i>'+n+'</i>';const iconLabel=(n,l)=>icon(n)+l;const compactBytes=n=>n+' B';const window={};\nassert.equal(thumbnailFormatBadge('image','photo.jpg'),'');\nshowFormatBadge=true;assert.match(thumbnailFormatBadge('image','art.PSD'),/PSD/);assert.match(thumbnailFormatBadge('image','art.PSD'),/layers/);\nassert.equal(thumbnailFormatBadge('folder','folder.psd'),'');assert.match(thumbnailFormatBadge('file','README'),/SEM EXT/);\nassert.equal(listCountText({folders:1,files:1}),'1 pasta · 1 arquivo');assert.match(listCountText({folders:10000,files:1,partial:true}),/≥/);assert.equal(listCountText({folders:-1,files:2}),'Indisponível');\nconst f={name:'a.jpg',type:'image',size:15,modified:1700000000000};\nassert.equal(listDetailHTML(f,{}, {view:'lista',size:'small'}),'');\nassert.match(listDetailHTML(f,{}, {view:'lista',size:'medium'}),/15 B/);\nassert.doesNotMatch(listDetailHTML(f,{}, {view:'lista',size:'medium'}),/file-list-date/);\nassert.match(listDetailHTML(f,{}, {view:'lista',size:'large'}),/file-list-date/);\nassert.match(listDetailHTML({...f,size:null},{},{view:'lista',size:'medium'}),/—/);\nassert.match(menuChoiceGroup('Direção','sort','ascending',[['true','Crescente','asc'],['false','Decrescente','desc']],true,v=>'data-value=\"'+v+'\"'),/class=\"chosen\" aria-pressed=\"true\" data-value=\"true\"/);\nlet tab={id:1,kind:'folder',path:['a']};const current=()=>tab,isTrash=t=>t.path[0]==='Lixeira',pathKey=JSON.stringify;\nlet viewOnlyRules={},viewOnlyLocation=null,viewOnlyContext=null;\nsyncViewOnlyLocation();viewOnlyRules['x']={};syncViewOnlyLocation();assert.ok(viewOnlyRules.x);tab={...tab,path:['b']};syncViewOnlyLocation();assert.ok(viewOnlyRules.x);tab={...tab,path:['a']};syncViewOnlyLocation();assert.ok(viewOnlyRules.x);\n")(assert);
const galleryAppend= new Function(extract('function galleryCanAppend(','function render(){')+';return galleryCanAppend')();
assert.equal(galleryAppend({prefix:'a',cards:['one']},{prefix:'a',cards:['one','two']}),true);
assert.equal(galleryAppend({prefix:'a',cards:['one']},{prefix:'a',cards:['changed','two']}),false);
assert.equal(galleryAppend({prefix:'a',cards:['one']},{prefix:'b',cards:['one','two']}),false);
assert.equal(galleryAppend(null,{prefix:'a',cards:['one']}),false);
console.log('Pandora visual regression smoke checks OK');

const uiVisibility=new Function(extract('const deferredUiLabels','function iconLabel')+';return uiItemHidden')();
assert.equal(uiVisibility('Nuvem'),true);
assert.equal(uiVisibility('Editor de vídeo'),true);
assert.equal(uiVisibility('Editor de texto'),true);
assert.equal(uiVisibility('Editor de imagens'),false);
assert.equal(uiVisibility('Galeria'),false);
console.log('Pandora deferred UI visibility checks OK');

const themes=new Function(extract('const pandoraThemes=','let pandoraTheme=')+';return pandoraThemes')();
const vibeTheme=themes.find(theme=>theme.id==='vibe');
assert.deepEqual(vibeTheme.colors,['#121212','#24221D','#E8E0D0','#C6A45E']);
assert.ok(themes.some(theme=>theme.id==='dark'));
const css=fs.readFileSync(path.join(__dirname,'../../main/assets/pandora/style.css'),'utf8');
assert.match(css,/:root\[data-theme="vibe"\]/);
for(const color of vibeTheme.colors)assert.ok(css.toLowerCase().includes(color.toLowerCase()),color);
const palettes=fs.readFileSync(path.join(__dirname,'../../main/java/com/mxlfall/pandora/PandoraPalettes.kt'),'utf8');
assert.match(palettes,/"vibe" to palette\("121212","24221D","1A1916","E8E0D0","B7AD9A","494233","C6A45E"/);
const viewerTheme=fs.readFileSync(path.join(__dirname,'../../main/res/values/pandora_viewer_theme.xml'),'utf8');
assert.match(viewerTheme,/PandoraViewerVibeTheme/);
assert.match(viewerTheme,/android:windowBackground">#121212/);
console.log('Pandora Vibe theme consistency checks OK');

assert.match(source,/modal\('Renomear em lote',/);

const adapter=fs.readFileSync(path.join(__dirname,'../../main/assets/pandora/android-adapter.js'),'utf8');
const retryStart=adapter.indexOf('  function transferRetryClipboard(');
const retryEnd=adapter.indexOf('  let nativePasteSequence=',retryStart);
assert.ok(retryStart>=0&&retryEnd>retryStart);
const retry=new Function(adapter.slice(retryStart,retryEnd)+';return transferRetryClipboard')();
const clip={sourcePath:['root','origin'],items:[['a.txt','file'],['b.txt','file']],cut:true};
assert.equal(retry(clip,{ok:true}),null);
assert.equal(retry(clip,{ok:false,safRequired:['root']}),clip);
assert.deepEqual(retry(clip,{ok:false,completed:1,retryNames:['b.txt']}).items,[['b.txt','file']]);
assert.deepEqual(retry(clip,{ok:false,completed:0,retryNames:['a.txt','b.txt']}).items,clip.items);
assert.equal(retry(clip,{ok:false,retryNames:[]}),null);
assert.equal(retry(clip,{ok:false}),null);
console.log('Pandora transfer retry smoke checks OK');

const namesCode=extract('function makeBatchNames(','function advancedBatchNames(');
const renameTools=new Function(namesCode+';return {makeBatchNames,makeFileBatchNames}')();
const names=['a.jpg','b.png','c.jpg'];
assert.deepEqual(renameTools.makeFileBatchNames(names,'number','','009','','',true),['009.jpg','010.png','011.jpg']);
assert.deepEqual(renameTools.makeFileBatchNames(names,'number','','99','','png',true),['99.png','100.png','101.png']);
assert.deepEqual(renameTools.makeFileBatchNames(names,'number','','1','','png'),['a.png','b.png','c.png']);
assert.deepEqual(renameTools.makeBatchNames(names,'number','Foto','01',''),['Foto 01','Foto 02','Foto 03']);
assert.deepEqual(renameTools.makeBatchNames(names,'number','','999999999999999999999','',true),['999999999999999999999','1000000000000000000000','1000000000000000000001']);
assert.deepEqual(renameTools.makeBatchNames(names,'prefix','','','x'),['xa.jpg','xb.png','xc.jpg']);
assert.throws(()=>renameTools.makeBatchNames(names,'number','','-1','',true));
const range=new Function(extract('function rangeNames(','function rangeActive(')+';return rangeNames')();
assert.deepEqual(range(['a','b','c','d'],'b','d'),['b','c','d']);
assert.deepEqual(range(['a','b','c','d'],'d','b'),['b','c','d']);
assert.deepEqual(range(['a','b','c','d'],'c','c'),['c']);
assert.deepEqual(range(['a','b','c','d'],'x','c'),[]);
console.log('Pandora numbering and range selection checks OK');

const propsStart=adapter.indexOf('  function nativePropertyStats('),propsEnd=adapter.indexOf('  detail=function(){',propsStart);
assert.ok(propsStart>=0&&propsEnd>propsStart);
const propertyStats=new Function('formatBytes',adapter.slice(propsStart,propsEnd)+';return nativePropertyStats')(n=>n+' B');
assert.deepEqual(propertyStats({ok:true,files:2,folders:3,selectedFolders:1,bytes:700},true),{files:'2',folders:'4',bytes:'700 B'});
assert.deepEqual(propertyStats({ok:true,files:2,folders:3,selectedFolders:1,bytes:700,truncated:true},false),{files:'≥ 2',folders:'≥ 3',bytes:'≥ 700 B'});
assert.deepEqual(propertyStats({ok:false},true),{files:'Indisponível',folders:'Indisponível',bytes:'Indisponível'});
assert.match(source,/Renomear em lote','Apagar/);

let favoriteSaves=0;
const favoriteTools=new Function('pathKey','saveFavorites','let favorites=[["root","A"],["root","B"],["else","A"]];'+extract('function allFavoritePaths(','function favoriteType(')+';return {allFavoritePaths,toggleFavoritePaths,get favorites(){return favorites}}')(JSON.stringify,()=>favoriteSaves++);
const favoriteCode=extract('function galleryAllFavorites(','function gallerySelectionAction(');
const allFav=new Function('allFavoritePaths',favoriteCode+';return galleryAllFavorites')(favoriteTools.allFavoritePaths);
assert.equal(allFav([{path:['root'],name:'A'}]),true);
assert.equal(allFav([{path:['root'],name:'missing'}]),false);
assert.equal(allFav([]),false);
assert.equal(allFav([{path:['root'],name:'A'},{path:['root'],name:'B'}]),true);
assert.equal(favoriteTools.toggleFavoritePaths([['root','A'],['root','B']]),true);
assert.deepEqual(favoriteTools.favorites,[['else','A']]);
assert.equal(favoriteSaves,1);
assert.equal(favoriteTools.toggleFavoritePaths([['root','A'],['root','B']]),false);
assert.deepEqual(favoriteTools.favorites,[['else','A'],['root','A'],['root','B']]);
assert.equal(favoriteSaves,2);
assert.equal(favoriteTools.toggleFavoritePaths([['root','A'],['new','C']]),false);
assert.deepEqual(favoriteTools.favorites,[['else','A'],['root','A'],['root','B'],['new','C']]);
assert.equal(favoriteTools.toggleFavoritePaths([['root','A']],true),true);
assert.deepEqual(favoriteTools.favorites,[['else','A'],['root','B'],['new','C']]);
assert.equal(favoriteTools.toggleFavoritePaths([]),false);
assert.equal(favoriteSaves,4);
const moduleFavoriteLabel=new Function('allFavoritePaths',adapter.slice(adapter.indexOf('  function moduleFavoriteLabel('),adapter.indexOf('  function moduleOptionsDialog('))+';return moduleFavoriteLabel')(favoriteTools.allFavoritePaths);
assert.equal(moduleFavoriteLabel([{path:['root','B']}]),'Remover dos favoritos');
assert.equal(moduleFavoriteLabel([{path:['root','A']}]),'Adicionar aos favoritos');
assert.equal(moduleFavoriteLabel([{path:['root','B']},{path:['root','A']}]),'Adicionar aos favoritos');
assert.match(adapter,/toggleFavoritePaths\(\[r\.path\]\)/);

const albumStart=adapter.indexOf('  function buildGalleryAlbums('),albumEnd=adapter.indexOf('  galleryMedia=function(tab)',albumStart);
assert.ok(albumStart>=0&&albumEnd>albumStart);
const buildAlbums=new Function('pathKey',adapter.slice(albumStart,albumEnd)+';return buildGalleryAlbums')(JSON.stringify);
const galleryRows=[{path:['SD','Fotos'],name:'a.jpg',size:10,modified:1},{path:['SD','Fotos'],name:'b.jpg',size:20,modified:3},{path:['SD','Fotos','Viagem'],name:'c.jpg',size:30,modified:2}];
const albums=buildAlbums(galleryRows);
assert.equal(albums.albums.length,2);
assert.equal(albums.byFolder.get(JSON.stringify(['SD','Fotos'])).length,2);
const parent=albums.hierarchy.find(x=>x.path.join('/')==='SD/Fotos');
assert.equal(parent.count,3);assert.equal(parent.size,60);assert.equal(parent.cover.name,'b.jpg');
assert.equal(albums.hierarchy.find(x=>x.path.join('/')==='SD').count,3);
assert.deepEqual(buildAlbums([]).albums,[]);
assert.doesNotMatch(source,/galleryMediaGroupKey|galleryGroupLabel/);

const musicNamesStart=adapter.indexOf('  function musicNameTags('),musicNamesEnd=adapter.indexOf('  function editTags(',musicNamesStart);
assert.ok(musicNamesStart>=0&&musicNamesEnd>musicNamesStart);
const musicNames=new Function(adapter.slice(musicNamesStart,musicNamesEnd)+';return {musicNameTags,musicTagFilename}')();
assert.deepEqual(musicNames.musicNameTags('Artista - Música - Ao vivo.mp3','artist'),{artist:'Artista',title:'Música - Ao vivo'});
assert.deepEqual(musicNames.musicNameTags('07 - Música.mp3','track'),{track:'07',title:'Música'});
assert.deepEqual(musicNames.musicNameTags('Música.FLAC','title'),{title:'Música'});
assert.equal(musicNames.musicNameTags('Sem separador.mp3','artist'),null);
assert.equal(musicNames.musicTagFilename({artist:'A/B',title:'Música?'},'a.MP3','artist'),'A_B - Música_.MP3');
assert.equal(musicNames.musicTagFilename({track:'3/12',title:'Música'},'a.mp3','track'),'03 - Música.mp3');
assert.equal(musicNames.musicTagFilename({title:'Música'},'a.mp3','artist'),'');
assert.ok(Buffer.byteLength(musicNames.musicTagFilename({title:'😀'.repeat(100)},'a.mp3','title'),'utf8')<=255);

const collectionStart=adapter.indexOf('  function collectionUpdatePaths('),collectionEnd=adapter.indexOf('  function manageCollectionBooks(',collectionStart);
assert.ok(collectionStart>=0&&collectionEnd>collectionStart);
const updateCollection=new Function(adapter.slice(collectionStart,collectionEnd)+';return collectionUpdatePaths')();
assert.deepEqual(updateCollection(['a','outside'],['a','b'],['b']),['outside','b']);
assert.deepEqual(updateCollection(['a','outside'],['a','b'],['a','b']),['a','outside','b']);
assert.deepEqual(updateCollection(['a','outside'],['a','b'],[]),['outside']);
assert.deepEqual(updateCollection(['a','a'],['a'],['a']),['a']);

const galleryPrefStart=source.indexOf('function normalizeGalleryPrefs('),galleryPrefEnd=source.indexOf('let galleryGlobalPrefs=',galleryPrefStart);
assert.ok(galleryPrefStart>=0&&galleryPrefEnd>galleryPrefStart);
const normalizeGallery=new Function('galleryDefaults',source.slice(galleryPrefStart,galleryPrefEnd)+';return normalizeGalleryPrefs')({columns:3,showNames:true,originalRatio:false,animateGifs:false});
assert.deepEqual(normalizeGallery({portraitColumns:5,landscapeColumns:8,animateGifs:'false'}),{columns:5,showNames:true,originalRatio:false,animateGifs:false});
assert.equal(normalizeGallery({columns:20}).columns,8);
assert.equal(normalizeGallery({columns:2.6}).columns,3);
assert.equal(normalizeGallery({showNames:false,originalRatio:true}).showNames,false);

const galleryCoverStart=source.indexOf('function galleryCover('),galleryCoverEnd=source.indexOf('function galleryHTML(',galleryCoverStart);
assert.ok(galleryCoverStart>=0&&galleryCoverEnd>galleryCoverStart);
const cover=new Function('window','galleryPreview','galleryFileKey','esc','icon','thumbnailTypeBadge','thumbnailFormatBadge',source.slice(galleryCoverStart,galleryCoverEnd)+';return galleryCover')({PandoraDeferredGalleryPreview:()=>true,PandoraAnimatedGifSource:()=>''},()=>{throw Error('premature thumbnail request')},f=>JSON.stringify([...f.path,f.name]),s=>String(s),n=>'<i>'+n+'</i>',()=>'',()=> '');
const deferredCover=cover({name:'a.gif',path:['root'],type:'image',size:100},false,true,true,true);
assert.match(deferredCover,/data-gallery-thumb=/);
assert.match(deferredCover,/data-gallery-gif=/);
assert.doesNotMatch(deferredCover,/ src=/);

const packageStart=adapter.indexOf('  function isPackageContainer('),packageEnd=adapter.indexOf('  function packageExtractDialog(',packageStart);
assert.ok(packageStart>=0&&packageEnd>packageStart);
const actions={},calls=[];
const pkgDialog=new Function('modal','$','esc','icon','iconLabel','closeModal','openZipTab','packageInstallDialog','packageExtractDialog','packageDetailsDialog',adapter.slice(packageStart,packageEnd)+';return {isPackageContainer,packageOpenDialog,packageActionDialog}')(
  (...args)=>calls.push(['modal',args[0]]),()=>({querySelector:s=>actions[s]||(actions[s]={})}),String,x=>x,(_,s)=>s,()=>calls.push(['close']),(...a)=>calls.push(['explore',...a]),(...a)=>calls.push(['bundleInstall',...a]),(...a)=>calls.push(['extract',...a]),(...a)=>calls.push(['inspect',...a])
);
for(const name of ['app.APK','bundle.xapk','split.apks'])assert.equal(pkgDialog.isPackageContainer(name),true);
for(const name of ['app.apk.zip','folder','file.apk.txt'])assert.equal(pkgDialog.isPackageContainer(name),false);
pkgDialog.packageOpenDialog('bundle.xapk',['Interno','bundle.xapk']);
assert.deepEqual(calls,[['modal','Abrir pacote']]);
actions['[data-package-explore]'].onclick();
assert.deepEqual(calls.slice(1),[['close'],['explore',['Interno','bundle.xapk'],'bundle.xapk']]);
calls.length=0;
pkgDialog.packageOpenDialog('app.apk',['Interno','app.apk']);
actions['[data-package-choose-install]'].onclick();
assert.deepEqual(calls.slice(1),[['close'],['bundleInstall','app.apk',{path:['Interno','app.apk']}]]);
calls.length=0;
pkgDialog.packageOpenDialog('bundle.xapk',['Interno','bundle.xapk']);
actions['[data-package-choose-install]'].onclick();
assert.deepEqual(calls.slice(1),[['close'],['bundleInstall','bundle.xapk',{path:['Interno','bundle.xapk']}]]);
calls.length=0;
pkgDialog.packageOpenDialog('bundle.apks',['Interno','bundle.apks']);
actions['[data-package-extract]'].onclick();
assert.deepEqual(calls.slice(1),[['close'],['extract','bundle.apks',{path:['Interno','bundle.apks']}]]);
calls.length=0;
pkgDialog.packageOpenDialog('bundle.apks',['Interno','bundle.apks']);
actions['[data-package-inspect]'].onclick();
assert.deepEqual(calls.slice(1),[['close'],['inspect','bundle.apks',{path:['Interno','bundle.apks']}]]);
assert.ok(adapter.includes("perform('packageDetails',request"));
assert.ok(adapter.includes("apkOnly:Boolean(ack&&ack.checked)"));
assert.ok(adapter.includes("zip:package-install"));
assert.ok(!adapter.includes("installArchiveApk("));
assert.match(adapter,/function zipWritable\(t\)\{return archiveTab\(t\)&&\/\\\.zip\$\/i\.test/);

const grantedArchiveStart=adapter.indexOf('  let externalArchiveRootKey=null;'),grantedArchiveEnd=adapter.indexOf('  function openZipTab(',grantedArchiveStart);
assert.ok(grantedArchiveStart>=0&&grantedArchiveEnd>grantedArchiveStart);
const grantedWindow={},grantedCalls=[];
const grantedRoot=new Function('window','pathKey','openZipTab','archiveTab',adapter.slice(grantedArchiveStart,grantedArchiveEnd)+';return externalArchiveRoot')(
  grantedWindow,JSON.stringify,(...args)=>grantedCalls.push(args),t=>t.kind==='archive'&&t.archive
);
assert.equal(grantedWindow.PandoraOpenGrantedArchive(['Interno','file.zip'],'file.zip'),false);
assert.equal(grantedWindow.PandoraOpenGrantedArchive(['@nested','lease'],'file.zip'),true);
assert.deepEqual(grantedCalls,[[['@nested','lease'],'file.zip']]);
assert.ok(grantedRoot({kind:'archive',archive:{path:['@nested','lease']}}));
assert.equal(grantedRoot({kind:'archive',archive:{path:['@nested','other']}}),false);
assert.match(adapter,/externalArchiveRoot\(t\)\)\{android\.closeExternalArchive\(\);return\}/);

/* Touch selection: test the actual state controller with deterministic events.
 * Native WebView input delivery is validated separately on devices. */
const gesture=extract('function applyDragKeys(','function cancelLongPress(');
const applyDrag=new Function(gesture+';return applyDragKeys')();
const marked=new Set(['existing']),seen=new Set();
assert.deepEqual(applyDrag(marked,seen,['a','b','a','existing',null],true),['a','b']);
assert.deepEqual([...marked],['existing','a','b']);
assert.deepEqual(applyDrag(marked,seen,['b','c'],true),['c']);
assert.deepEqual(applyDrag(marked,new Set(),['b','a','b'],false),['b','a']);
assert.deepEqual([...marked],['existing','c']);
const overlay=extract('function syncSelectionCards(','function refreshSelection(');
new Function('assert',overlay+`
const active=1,selectionSelector='items';let selectionMode=true,created=0,preview={};const t={id:1,selected:new Set(['a'])};
function node(key){const holder={mark:null,querySelector(){return this.mark},appendChild(mark){this.mark=mark;mark.remove=()=>this.mark=null}};
 return {key,holder,isConnected:true,attrs:{},classes:new Set(),classList:{toggle(n,v){if(v)this.owner.classes.add(n);else this.owner.classes.delete(n)}},hasAttribute(){return false},querySelector(){return holder},setAttribute(k,v){this.attrs[k]=v},preview};}
const a=node('a'),b=node('b');a.classList.owner=a;b.classList.owner=b;
const page={querySelectorAll(s){return s==='items'?[a,b]:[]},classList:{toggle(){}},_selectionMode:false};
const $=()=>({querySelector:()=>page}),selectionKey=n=>n.key,selectionNodeAllowed=()=>true,icon=n=>n,document={createElement(){created++;return {dataset:{}}}};
syncSelectionCards(t,null,true);assert.equal(a.attrs['aria-pressed'],'true');assert.equal(a.holder.mark.innerHTML,'check');assert.equal(b.holder.mark.innerHTML,'unchecked');assert.equal(created,2);
t.selected.add('b');syncSelectionCards(t,['b']);assert.equal(b.attrs['aria-pressed'],'true');assert.equal(created,2);assert.equal(a.preview,preview);
selectionMode=false;syncSelectionCards(t);assert.equal(a.holder.mark,null);assert.equal(b.holder.mark,null);
`)(assert);
assert.match(source,/addEventListener\('touchmove',[\s\S]{0,450}passive:false/);
assert.match(source,/selectRangeTap\(t,key\)/);
assert.match(adapter,/data-explorer-thumb/);
assert.match(adapter,/if\(\+\+n>=4\)break/);
console.log('Pandora selection overlay, drag state and viewport thumbnail checks OK');

const rangeController=extract('function selectRangeTap(','function exitSelection(');
new Function('assert','rangeNames',rangeController+`
const rangeSelection={anchor:null}, t={selected:new Set(['preserved'])};const rangeActive=()=>true,selectionKeys=()=>['a','b','c','d'],toast=()=>{};
assert.equal(selectRangeTap(t,'d'),true);assert.equal(rangeSelection.anchor,'d');
assert.equal(selectRangeTap(t,'b'),true);assert.deepEqual([...t.selected],['preserved','d','b','c']);assert.equal(rangeSelection.anchor,null);
`)(assert,range);
const gestureController=source.slice(source.indexOf('let longTimer=null,longStart=null'),source.indexOf("for(const type of ['contextmenu'"));
new Function('assert',gestureController+`
let fired=null,selectionMode=false,swStart={x:0,y:0},refreshes=0,prevented=0;
const active=1,t={id:1,kind:'folder',selected:new Set()},current=()=>t,selectionLocation=()=> 'one';
const p={dataset:{page:'1'},contains:()=>true},a={closest:()=>p},b={closest:()=>p};
const selectionSelector='items',selectionKey=n=>n===a?'a':'b',selectionNodeAllowed=()=>true,document={elementFromPoint:()=>b};
const setTimeout=fn=>(fired=fn,1),clearTimeout=()=>{fired=null},requestAnimationFrame=()=>1,cancelAnimationFrame=()=>{};
const beginSelection=()=>{selectionMode=true},searchQuery=()=>'',rangeActive=()=>false;
const refreshSelection=()=>refreshes++,render=()=>{throw Error('selection rebuilt content')};
const node={closest:()=>a},e={cancelable:true,preventDefault(){prevented++}};
startLongPress(node,0,0,7,'touch');assert.equal(selectionMode,false);fired();
assert.equal(selectionMode,true);assert.equal(t.selected.has('a'),true);assert.equal(swStart,null);
moveLongPress(50,50,7,e);assert.equal(t.selected.has('b'),true);assert.equal(refreshes,2);assert.equal(prevented,1);
finishLongPress(7,e);assert.equal(longStart,null);assert.equal(prevented,2);
selectionMode=false;t.selected.clear();startLongPress(node,0,0,8,'touch');moveLongPress(0,40,8,e);
assert.equal(fired,null);assert.equal(selectionMode,false);
// Native pointer release can arrive on a different node when WebView retargets it.
t.selected.clear();longTouchPointerId=42;startLongPress(node,0,0,9,'touch');fired();
assert.equal(deferGestureRefresh(t),true);assert.equal(longStart.refreshPending,true);
touchPointerGesture({pointerId:43,clientX:90,clientY:10,cancelable:false},true);
assert.equal(longStart.id,9);assert.equal(t.selected.has('b'),false);
touchPointerGesture({pointerId:42,clientX:90,clientY:10,cancelable:false},true);
assert.equal(longStart,null);assert.equal(t.selected.has('b'),true);assert.equal(typeof fired,'function');
`)(assert);
console.log('Pandora hold/move/release and inclusive range controller checks OK');

// Physical album folder selection and saved shortcuts are path-keyed and never delete files.
const pathActions=extract('function pathSelectedRows(','const pathSelectionBar=');
new Function('assert',pathActions+extract('function allFavoritePaths(','function favoriteType(')+`
let favorites=[['root','A'],['root','B'],['else','A']];const pathKey=JSON.stringify,selected=new Set([pathKey(['root','A']),pathKey(['root','B'])]),t={kind:'favorites',selected};
const rows=favorites.map(path=>({path})),model={byKey:new Map(rows.map(r=>[pathKey(r.path),r])),order:new Map(rows.map((r,i)=>[pathKey(r.path),i]))};
const selectionModel=()=>model;let saved=0,exited=0;const saveFavorites=()=>saved++,exitSelection=()=>exited++,toast=()=>{};
assert.equal(sameParentPaths(pathSelectedRows(t)),true);
assert.equal(sameParentPaths([{path:['root']}]),false);
assert.equal(sameParentPaths([rows[0],rows[2]]),false);
assert.equal(pathFavoriteLabel(t,pathSelectedRows(t)),'Remover dos favoritos');
pathSelectionAction(t,'favorite');assert.deepEqual(favorites,[['else','A']]);assert.equal(saved,1);assert.equal(exited,1);
t.kind='gallery';assert.equal(pathFavoriteLabel(t,pathSelectedRows(t)),'Adicionar aos favoritos');
pathSelectionAction(t,'favorite');assert.deepEqual(favorites,[['else','A'],['root','A'],['root','B']]);assert.equal(saved,2);
pathSelectionAction(t,'favorite');assert.deepEqual(favorites,[['else','A']]);assert.equal(saved,3);
`)(assert);
const eligible=new Function('galleryAlbumMode',extract('function selectionNodeAllowed(','function syncSelectionCards(')+';return selectionNodeAllowed')(t=>t.album===true);
const albumNode={hasAttribute:k=>k==='data-gallery-album'},mediaNode={hasAttribute:k=>k==='data-gallery-media'};
assert.equal(eligible({kind:'gallery',album:true},albumNode),true);
assert.equal(eligible({kind:'gallery',album:true},mediaNode),false);
assert.equal(eligible({kind:'gallery',album:false},mediaNode),true);
assert.equal(eligible({kind:'gallery',album:false},albumNode),false);
console.log('Pandora path selection, saved favorites and separate album/media selection OK');

let favoriteReads=0;
const classifyFavorite=new Function('itemsAt','pathKey',extract('function favoriteType(','function favoriteHTML(')+';return favoriteType')(()=>{favoriteReads++;return [['a','folder'],['b','image']]},JSON.stringify);
const favoriteParents=new Map();
assert.equal(classifyFavorite(['root','a'],favoriteParents),'folder');
assert.equal(classifyFavorite(['root','b'],favoriteParents),'image');
assert.equal(classifyFavorite(['root','absent'],favoriteParents),null);
assert.equal(favoriteReads,1);
console.log('Pandora favorites parent metadata reuse OK');


 // Progressive listings: no manual buttons, no 400/1000 item ceiling.
const continuationCode=extract('function progressiveWatch(','let albumCoverCleanup=');
new Function('assert',continuationCode+`
let frames=[],seq=0,top=10000,advances=0;
const listeners=new Map();
const requestAnimationFrame=f=>{frames.push({id:++seq,f});return seq};
const cancelAnimationFrame=id=>{frames=frames.filter(x=>x.id!==id)};
const IntersectionObserver=undefined;
const root={isConnected:true,contains:()=>true,getBoundingClientRect:()=>({bottom:500}),addEventListener:(k,f)=>listeners.set(k,f),removeEventListener:(k,f)=>{if(listeners.get(k)===f)listeners.delete(k)}};
const marker={getBoundingClientRect:()=>({top})};
function tick(){const batch=frames;frames=[];for(const x of batch)x.f()}
const stop=progressiveWatch(root,marker,()=>advances++);
tick();assert.equal(advances,0);
top=790;listeners.get('scroll')();listeners.get('scroll')();tick();
assert.equal(advances,1);assert.equal(listeners.size,0);stop();
const cancel=progressiveWatch(root,marker,()=>advances++);cancel();tick();assert.equal(advances,1);
let count=0;
function append(){count=Math.min(count+80,5041);if(count<5041)progressiveWatch(root,marker,append)}
append();for(let i=0;frames.length&&i<100;i++)tick();
assert.equal(count,5041);assert.equal(listeners.size,0);
const html=progressiveMarker('data-test-more');assert.match(html,/aria-hidden="true"/);assert.doesNotMatch(html,/<button/);
`)(assert);
assert.doesNotMatch(adapter,/Carregar mais|Mostrar mais|Exibir mais/);
assert.doesNotMatch(source,/data-album-more>Mostrar mais|Math.min\(shown\+80,1000\)/);
console.log('Pandora progressive continuation and 5,041 item regression checks OK');

const navigationCode=extract('function galleryNavigate(','function galleryToggle(');
new Function('assert',navigationCode+`
const pathKey=JSON.stringify;
let selectionMode=false,rangeSelection=null,rendered=0;
const t={id:7,kind:'gallery',path:[],galleryPageLimit:144,galleryFlat:false,selected:new Set()};
const current=()=>t,searchQuery=()=>'',clearSearch=()=>{},render=()=>rendered++;
const page={scrollTop:381};
const $=()=>({querySelector:()=>page});
galleryNavigate(['SD','Fotos']);assert.deepEqual(t.path,['SD','Fotos']);assert.equal(t._scrollTop,0);assert.equal(t.galleryPageLimit,48);
page.scrollTop=27;galleryNavigate([]);assert.deepEqual(t.path,[]);assert.equal(t._scrollTop,381);assert.equal(t.galleryPageLimit,144);assert.equal(t._resetScroll,true);assert.equal(rendered,2);
`)(assert);
console.log('Pandora gallery album navigation and scroll restoration checks OK');


 
// Native directory pages must be contiguous, complete and consistent.
const directoryPageStart=adapter.indexOf('  function acceptDirectoryPage('),directoryPageEnd=adapter.indexOf('  function requestDirectory(',directoryPageStart);
assert.ok(directoryPageStart>=0&&directoryPageEnd>directoryPageStart);
const acceptDirectoryPage=new Function(adapter.slice(directoryPageStart,directoryPageEnd)+';return acceptDirectoryPage')();
const directoryToken={offset:0,count:null,rows:[]};
const directoryTotal=30001;
for(let offset=0;offset<directoryTotal;){
 const size=Math.min(512,directoryTotal-offset);
 const rows=Array.from({length:size},(_,i)=>['file'+(offset+i),'image']);
 assert.equal(acceptDirectoryPage(directoryToken,{ok:true,count:directoryTotal,next:offset+size,items:rows}),offset+size===directoryTotal);
 offset+=size;
}
assert.equal(directoryToken.rows.length,directoryTotal);
assert.deepEqual(directoryToken.rows[directoryTotal-1],['file30000','image']);
for(const response of [
 {ok:true,count:2,next:1,items:[]},
 {ok:true,count:2,next:0,items:[]},
 {ok:true,count:3,next:1,items:[['a','file']]},
 {ok:false,message:'A pasta mudou'}
]) assert.throws(()=>acceptDirectoryPage({offset:0,count:2,rows:[]},response));
assert.equal(acceptDirectoryPage({offset:0,count:null,rows:[]},{ok:true,count:0,next:0,items:[]}),true);
console.log('Pandora native directory page assembly: 30,001 entries, malformed response and empty directory OK');

// Opening a media tile must never fall back to another item when the selected
// item is filtered or its storage root becomes unavailable.
const nativeMediaStart=adapter.indexOf('  function openNativeMedia('),nativeMediaEnd=adapter.indexOf('  function nativeFolderMedia(',nativeMediaStart);
assert.ok(nativeMediaStart>=0&&nativeMediaEnd>nativeMediaStart);
let mediaRequest=null,mediaAlerts=[];
const openNativeMediaTest=new Function('isNativeFolder','galleryFileKey','toast','perform',adapter.slice(nativeMediaStart,nativeMediaEnd)+';return openNativeMedia')(
 p=>p[0]==='root',f=>JSON.stringify([...f.path,f.name]),m=>mediaAlerts.push(m),(command,payload)=>{assert.equal(command,'mediaViewer');mediaRequest=payload});
const mixedMedia=[{path:['other'],name:'unavailable.jpg'},{path:['root','Pictures'],name:'selected.jpg'}];
openNativeMediaTest(mixedMedia,1);
assert.deepEqual(mediaRequest.items[mediaRequest.index],['root','Pictures','selected.jpg']);
mediaRequest=null;openNativeMediaTest(mixedMedia,0);
assert.equal(mediaRequest,null);assert.equal(mediaAlerts.length,1);
const largeMedia=Array.from({length:25001},(_,i)=>({path:['root','Pictures'],name:'photo'+i+'.jpg'}));
openNativeMediaTest(largeMedia,25000);
assert.deepEqual(mediaRequest.items[mediaRequest.index],['root','Pictures','photo25000.jpg']);
console.log('Pandora native media target and bounded viewer queue checks OK');


 
// Gallery publishes its first batch and then the final snapshot, not each folder.
const publishIndexStart=adapter.indexOf('  function shouldPublishIndex('),publishIndexEnd=adapter.indexOf('  function publishGalleryRows(',publishIndexStart);
assert.ok(publishIndexStart>=0&&publishIndexEnd>publishIndexStart);
const shouldPublishIndex=new Function(adapter.slice(publishIndexStart,publishIndexEnd)+';return shouldPublishIndex')();
const publishScan={rows:[],publishedCount:0,lastPublish:0};
assert.equal(shouldPublishIndex(publishScan,0),false);
publishScan.rows.push(1);assert.equal(shouldPublishIndex(publishScan,100),true);
publishScan.publishedCount=1;publishScan.lastPublish=100;
publishScan.rows.push(2);assert.equal(shouldPublishIndex(publishScan,1299),false);
assert.equal(shouldPublishIndex(publishScan,1300),false);
publishScan.rows.push(3);assert.equal(shouldPublishIndex(publishScan,3000),false);
assert.match(adapter,/if\(scan.nativeDone\)releaseIndexSnapshot\(scan.id\)/);
console.log('Pandora index publication throttling and release regression checks OK');


// Native catalogue protocol must reject invalid offsets, malformed completion and terminal pending.
const protocolStart=adapter.indexOf('  function validateIndexPage('),protocolEnd=adapter.indexOf('  function publishGalleryRows(',protocolStart);
const indexProtocol=new Function(adapter.slice(protocolStart,protocolEnd)+';return {validateIndexPage,validateIndexResult}')();
const protoScan={offset:2,nativeDone:false,result:null};
assert.equal(indexProtocol.validateIndexPage(protoScan,{ok:false,pending:true}),null);
assert.deepEqual(indexProtocol.validateIndexPage(protoScan,{ok:true,items:[1,2],next:4,available:5}),[1,2]);
for(const page of [{ok:true,items:[1],next:4,available:5},{ok:true,items:[],next:2,available:5},{ok:true,items:[1],next:3,available:2},null,{ok:false}])assert.throws(()=>indexProtocol.validateIndexPage(protoScan,page));
assert.equal(indexProtocol.validateIndexResult({ok:true,count:1},2).ok,false);
assert.equal(indexProtocol.validateIndexResult({ok:true,count:'2'},2).ok,false);
assert.equal(indexProtocol.validateIndexResult({ok:true,count:2},2).ok,true);
protoScan.nativeDone=true;protoScan.result={ok:true,count:5};
assert.throws(()=>indexProtocol.validateIndexPage(protoScan,{ok:false,pending:true}));
assert.throws(()=>indexProtocol.validateIndexPage(protoScan,{ok:true,items:[1,2],next:4,available:4}));
assert.deepEqual(indexProtocol.validateIndexPage(protoScan,{ok:true,items:[1,2,3],next:5,available:5}),[1,2,3]);
console.log('Pandora native catalogue protocol regression checks OK');


// Preserve the active directory even when it alone exceeds the soft cache budget.
const evictionStart=adapter.indexOf('  function directoryEvictionKey('),evictionEnd=adapter.indexOf('  function rememberDirectory(',evictionStart);
const chooseEviction=new Function(adapter.slice(evictionStart,evictionEnd)+';return directoryEvictionKey')();
const oversizedDir=new Map([['active',{entries:Array(30001)}],['aux',{entries:['a']}]]);
assert.equal(chooseEviction(oversizedDir,'active'),'aux');
oversizedDir.delete('aux');assert.equal(chooseEviction(oversizedDir,'active'),null);
const smallDirs=new Map([['old',{entries:[1]}],['active',{entries:[2]}],['new',{entries:[3]}]]);
assert.equal(chooseEviction(smallDirs,'active',2,25000),'old');
assert.equal(chooseEviction(smallDirs,'active',3,25000),null);
assert.throws(()=>acceptDirectoryPage({offset:0,count:null,rows:[]},{ok:true,count:'0',next:0,items:[]}));
assert.throws(()=>acceptDirectoryPage({offset:0,count:null,rows:[]},{ok:true,count:513,next:513,items:Array.from({length:513},(_,i)=>['f'+i,'file'])}));
console.log('Pandora active directory cache and strict page contract regression checks OK');

// JavaScript injected directly by Kotlin bypasses the asset transpilation pipeline.
const webActivitySource=fs.readFileSync(path.join(__dirname,'../../main/java/com/mxlfall/pandora/PandoraWebActivity.kt'),'utf8');
assert.doesNotMatch(webActivitySource,/PandoraResumeReading\?\./);
assert.match(webActivitySource,/typeof window\.PandoraResumeReading === 'function' && window\.PandoraResumeReading\(\)/);
let readingResumes=0;
const resumeScript=webActivitySource.match(/evaluateJavascript\("(typeof window\.PandoraResumeReading[^"]+)",null\)/)[1];
new Function('window',resumeScript)({});
new Function('window',resumeScript)({PandoraResumeReading:()=>readingResumes++});
assert.equal(readingResumes,1);
console.log('Pandora WebView resume callback compatibility checks OK');

const archiveHelperStart=source.indexOf('function supportedArchive('),archiveHelperEnd=source.indexOf('function selectionActions(',archiveHelperStart);
const archiveHelpers=new Function(source.slice(archiveHelperStart,archiveHelperEnd)+';return {supportedArchive,archiveOutputName}')();
for(const name of ['game.ISO','game.cso','EBOOT.PBP','archive.rpa','code.jar','site.war','data.lzma','backup.v1.tar.lzma'])assert.ok(archiveHelpers.supportedArchive(name),name);
for(const name of ['bad.zst','bad.cab','bad.img','bad.chd','bad.zso','fake.iso.exe'])assert.ok(!archiveHelpers.supportedArchive(name),name);
assert.equal(archiveHelpers.archiveOutputName('backup.v1.tar.lzma'),'backup.v1');
assert.equal(archiveHelpers.archiveOutputName('game.v1.cso'),'game.v1');
const moduleExtractStart=adapter.indexOf('  function moduleExtractDialog('),moduleExtractEnd=adapter.indexOf('  function moduleOpen(',moduleExtractStart);
assert.ok(moduleExtractStart>=0&&moduleExtractEnd>moduleExtractStart);
let extractDialogBody='';
const moduleExtractDialog=new Function('modal','esc','archiveOutputName',adapter.slice(moduleExtractStart,moduleExtractEnd)+';return moduleExtractDialog')((title,body)=>{extractDialogBody=body},String,archiveHelpers.archiveOutputName);
moduleExtractDialog({id:42,name:'Arquivo.zip'});
assert.match(extractDialogBody,/data-module-confirm-extract="42"/);
assert.match(extractDialogBody,/moduleTrashOriginal/);
const moduleOptionsStart=adapter.indexOf('  function moduleOptionsDialog('),moduleOptionsEnd=adapter.indexOf('  function conversionBatch(',moduleOptionsStart);
assert.ok(moduleOptionsStart>=0&&moduleOptionsEnd>moduleOptionsStart);
let moduleOptionsBody='';
const moduleOptionsDialog=new Function('modal','esc','iconLabel','icon','moduleFavoriteLabel','moduleMode','current','supportedArchive',adapter.slice(moduleOptionsStart,moduleOptionsEnd)+';return moduleOptionsDialog')(
 (title,body)=>{moduleOptionsBody=body},String,(name,label)=>name+label,()=>'',()=> 'Adicionar',()=> 'Todos',()=>({}),archiveHelpers.supportedArchive
);
moduleOptionsDialog({id:42,name:'Arquivo.zip',kind:'archive',ext:'zip',path:['root','Arquivo.zip']});
assert.match(moduleOptionsBody,/data-module-confirm-extract="42" data-module-extract-dialog/);
for(const ext of ['iso','cso','pbp','rpa','jar','war','lzma']){
 moduleOptionsDialog({id:42,name:'Arquivo.'+ext,kind:'archive',ext,path:['root','Arquivo.'+ext]});
 assert.match(moduleOptionsBody,/data-module-confirm-extract="42" data-module-extract-dialog/);
}
moduleOptionsDialog({id:42,name:'Arquivo.cab',kind:'archive',ext:'cab',path:['root','Arquivo.cab']});
assert.doesNotMatch(moduleOptionsBody,/data-module-confirm-extract/);

assert.match(adapter,/d\.moduleExtractDialog!==undefined\)\{moduleExtractDialog\(r\);return\}/);
console.log('Pandora archive module extraction action checks OK');

const moduleOpenStart=adapter.indexOf('  function moduleOpen('),moduleOpenEnd=adapter.indexOf('  function moduleFavoriteLabel(',moduleOpenStart);
assert.ok(moduleOpenStart>=0&&moduleOpenEnd>moduleOpenStart);
const archiveOpens=[];
const moduleOpen=new Function('moduleDialogRow','openZipTab','modal','supportedArchive',adapter.slice(moduleOpenStart,moduleOpenEnd)+';return moduleOpen')(
 null,(path,name)=>archiveOpens.push([path,name]),()=>{throw Error('formato suportado foi recusado')},archiveHelpers.supportedArchive
);
for(const ext of ['cbz','cbr','cb7','cbt']){
 const name='historia.'+ext,path=['root',name];
 moduleOpen({id:1,name,ext,path},{title:'Compactados'});
}
assert.deepEqual(archiveOpens,[
 [['root','historia.cbz'],'historia.cbz'],
 [['root','historia.cbr'],'historia.cbr'],
 [['root','historia.cb7'],'historia.cb7'],
 [['root','historia.cbt'],'historia.cbt']
]);
const internalOpenStart=adapter.indexOf('  openInternalFile = function'),internalOpenEnd=adapter.indexOf('  /* The original action handlers',internalOpenStart);
assert.ok(internalOpenStart>=0&&internalOpenEnd>internalOpenStart);
const internalArchiveOpens=[];
const internalOpen=new Function('isPackageContainer','isNativeFolder','nativeArchiveList','PandoraFormats','openDocument','perform','toast','filePath','trashNativePath','itemList','supportedArchive',adapter.slice(internalOpenStart,internalOpenEnd)+';return openInternalFile')(
 ()=>false,()=>true,(path,name)=>internalArchiveOpens.push([path,name]),{},()=>false,()=>{},()=>{},()=>{},()=>{},()=>[],archiveHelpers.supportedArchive
);
for(const ext of ['cbz','cbr','cb7','cbt'])internalOpen('historia.'+ext,'archive',['root']);
assert.deepEqual(internalArchiveOpens,[
 [['root'],'historia.cbz'],
 [['root'],'historia.cbr'],
 [['root'],'historia.cb7'],
 [['root'],'historia.cbt']
]);
console.log('Pandora comic archive routing checks OK');

// View-only rules are persisted per folder and survive navigation/reloads.
const viewOnlyStart=source.indexOf('const viewOnlyStorageKey='),viewOnlyEnd=source.indexOf('function extensionPicker(',viewOnlyStart);
assert.ok(viewOnlyStart>=0&&viewOnlyEnd>viewOnlyStart);
const viewOnlyCode=source.slice(viewOnlyStart,viewOnlyEnd),viewOnlyKey='pandora.view-only.v1';
const viewOnlyA=JSON.stringify(['root','A']),viewOnlyB=JSON.stringify(['root','B']);
const savedViewOnly={};savedViewOnly[viewOnlyA]={extensions:['jpg','jpg',7],folders:true};savedViewOnly['invalid-path']={extensions:['txt']};savedViewOnly[viewOnlyB]={extensions:'txt'};
const viewOnlyStorage=new Map([[viewOnlyKey,JSON.stringify(savedViewOnly)]]);
const localStorageMock={getItem:key=>viewOnlyStorage.has(key)?viewOnlyStorage.get(key):null,setItem:(key,value)=>viewOnlyStorage.set(key,value),removeItem:key=>viewOnlyStorage.delete(key)};
let viewOnlyTab={id:1,kind:'folder',path:['root','A']};
const makeViewOnly=()=>new Function('localStorage','current','isTrash','pathKey',viewOnlyCode+';return {saveViewOnly,syncViewOnlyLocation,get rules(){return viewOnlyRules},get context(){return viewOnlyContext},set context(value){viewOnlyContext=value}}')(localStorageMock,()=>viewOnlyTab,t=>t.path[0]==='Lixeira',JSON.stringify);
const viewOnly=makeViewOnly();
assert.deepEqual(viewOnly.rules[viewOnlyA],{extensions:['jpg'],folders:true});
assert.equal(Object.keys(viewOnly.rules).length,1);
viewOnly.rules[viewOnlyB]={extensions:['png'],folders:false};viewOnly.saveViewOnly();
assert.deepEqual(JSON.parse(viewOnlyStorage.get(viewOnlyKey))[viewOnlyB],{extensions:['png'],folders:false});
viewOnly.context={tab:1,path:viewOnlyA};viewOnlyTab={...viewOnlyTab,path:['root','B']};viewOnly.syncViewOnlyLocation();
assert.equal(viewOnly.context,null);assert.ok(viewOnly.rules[viewOnlyA]);assert.ok(viewOnly.rules[viewOnlyB]);
const reloadedViewOnly=makeViewOnly();assert.deepEqual(reloadedViewOnly.rules,viewOnly.rules);
console.log('Pandora view-only persistence and navigation checks OK');

// Emptying the trash must always offer permanent deletion, without an undefined state variable.
const emptyTrashCode=extract('function emptyTrashDialog(','function restoreDestination(');
let emptyTrashModal=null;
const emptyTrashDialog=new Function('itemsAt','aggregate','compactBytes','modal','hideMenu','toast','current','deleteContext',emptyTrashCode+';return emptyTrashDialog')(
 ()=>[['a.txt','file']],()=>({files:1,folders:0,bytes:10,unknown:false}),String,(title,body)=>{emptyTrashModal={title,body}},()=>{},()=>{},()=>({id:7}),null
);
emptyTrashDialog();assert.equal(emptyTrashModal.title,'Limpar tudo');assert.match(emptyTrashModal.body,/Excluir definitivamente/);assert.doesNotMatch(emptyTrashModal.body,/Mover para a lixeira/);
console.log('Pandora empty-trash confirmation checks OK');

// Browser fallbacks must report unavailable native operations, never simulate success.
const capabilityCode=extract('function nativeOperationsAvailable(','function iconLabel');
let capabilityMessages=[];
const unavailable=new Function('window','toast',capabilityCode+';return nativeOperationUnavailable')({},message=>capabilityMessages.push(message));
assert.equal(unavailable('indisponível'),true);assert.deepEqual(capabilityMessages,['indisponível']);
const available=new Function('window','toast',capabilityCode+';return nativeOperationUnavailable')({PandoraNativeResult(){}},message=>capabilityMessages.push(message));
assert.equal(available('indisponível'),false);assert.equal(capabilityMessages.length,1);
let extractFallbackMessage='';const extractFallback=new Function('toast',extract('function applyExtract(','const OPEN_AS_CATEGORIES=')+';return applyExtract')(message=>{extractFallbackMessage=message});
extractFallback();assert.match(extractFallbackMessage,/extração de compactados/);assert.doesNotMatch(source,/archiveExamples/);
console.log('Pandora native capability and non-simulated fallback checks OK');

const conversionCatalogStart=adapter.indexOf('  const conversions=['),conversionCatalogEnd=adapter.indexOf('  let videoHistory=',conversionCatalogStart);
assert.ok(conversionCatalogStart>=0&&conversionCatalogEnd>conversionCatalogStart);
const {conversions:conversionCatalog,conversionOptions}=new Function(adapter.slice(conversionCatalogStart,conversionCatalogEnd)+';return {conversions,conversionOptions}')();
const conversionIds=conversionCatalog.map(item=>item.id);
for(const id of ['images-pdf','images-cbz','pdf-cbz','comic-pdf'])assert.ok(conversionIds.includes(id),id);
assert.equal(conversionCatalog.find(item=>item.id==='images-pdf').to,'PDF');
assert.equal(conversionCatalog.find(item=>item.id==='images-cbz').to,'CBZ');
assert.equal(conversionCatalog.find(item=>item.id==='pdf-cbz').to,'CBZ');
assert.equal(conversionCatalog.find(item=>item.id==='comic-pdf').to,'PDF');
assert.ok(!conversionIds.some(id=>id.endsWith('-cbr')||id==='images-cbr'||id==='pdf-cbr'));
console.log('Pandora document conversion catalogue checks OK');

const tagStorage=new Map();
const tagLocalStorage={getItem:key=>tagStorage.has(key)?tagStorage.get(key):null,setItem:(key,value)=>tagStorage.set(key,value)};
let tagToast='';
const makeTagTools=()=>new Function('pathKey','localStorage','toast',extract('const fileTagsStorageKey','function fileTagBadge')+';return {parseFileTags,setTagsForPaths,tagsFor,commonTagsFor,tagSummary,remapFileTags,get fileTags(){return fileTags}}')(JSON.stringify,tagLocalStorage,message=>{tagToast=message});
const tagTools=makeTagTools();
assert.deepEqual(tagTools.parseFileTags(' Viagem,  importante ,viagem ').tags,['Viagem','importante']);
assert.match(tagTools.parseFileTags('x'.repeat(41)).error,/40/);
assert.match(tagTools.parseFileTags(Array.from({length:21},(_,i)=>'tag'+i).join(',')).error,/20/);
assert.equal(tagTools.setTagsForPaths([['root','a'],['root','b']],['Viagem','importante']),true);
assert.deepEqual(tagTools.tagsFor(['root','a']),['Viagem','importante']);
assert.deepEqual(tagTools.commonTagsFor([['root','a'],['root','b']]),['Viagem','importante']);
assert.equal(tagTools.tagSummary([['root','a'],['root','b']]),'Viagem, importante');
tagTools.remapFileTags(path=>path[0]==='root'&&path[1]==='a'?['root','renamed']:path);
assert.deepEqual(tagTools.tagsFor(['root','renamed']),['Viagem','importante']);
assert.deepEqual(tagTools.tagsFor(['root','a']),[]);
assert.equal(tagTools.setTagsForPaths([['root','renamed']],['persistente']),true);
assert.deepEqual(makeTagTools().tagsFor(['root','renamed']),['persistente']);
assert.equal(tagTools.setTagsForPaths([['root','renamed']],[]),true);
assert.deepEqual(tagTools.tagsFor(['root','renamed']),[]);
assert.equal(tagTools.setTagsForPaths([['Lixeira','x']],['x']),false);
assert.match(tagToast,/fora da Lixeira/);
tagTools.setTagsForPaths([['root','a']],['um']);
tagTools.setTagsForPaths([['root','b']],['dois']);
tagTools.remapFileTags(()=>['root','mesmo']);
assert.deepEqual(tagTools.tagsFor(['root','mesmo']).sort(),['dois','um']);
assert.match(source,/options\.push\(\['Etiquetas','tags'\]/);
assert.match(adapter,/remapFileTags\(remap\)/);
assert.match(adapter,/data-module-tags/);
const failingTagTools=new Function('pathKey','localStorage','toast',extract('const fileTagsStorageKey','function fileTagBadge')+';return {setTagsForPaths,tagsFor}')(
 JSON.stringify,
 {getItem:()=>JSON.stringify({[JSON.stringify(['root','a'])]:['antiga']}),setItem:()=>{throw Error('quota')}},
 ()=>{}
);
assert.equal(failingTagTools.setTagsForPaths([['root','a']],['nova']),false);
assert.deepEqual(failingTagTools.tagsFor(['root','a']),['antiga']);
console.log('Pandora local file tags persistence and remapping checks OK');

const selectionTab={kind:'folder',path:['root'],selected:new Set(['a'])};
const selectionActions=new Function('current','chosenItems','uniformSelection','PandoraFormats','allChosenFavorites','isTrash','supportedArchive',extract('function selectionActions(','function displayPath(')+';return selectionActions')(
 ()=>selectionTab,
 t=>t.selected.has('a')?[['a','image']]:[],
 ()=>false,
 {identify:()=>({installable:false})},
 ()=>false,
 t=>t.path[0]==='Lixeira',archiveHelpers.supportedArchive
);
assert.ok(selectionActions().some(item=>item[1]==='tags'));
selectionTab.kind='gallery';assert.ok(!selectionActions().some(item=>item[1]==='tags'));
selectionTab.kind='folder';selectionTab.path=['Lixeira'];assert.ok(!selectionActions().some(item=>item[1]==='tags'));
console.log('Pandora selection actions context checks OK');

const renderNavigation=android=>{
 let html='';
 const navigation=new Function('DEMO_STORAGE','uiItemHidden','iconLabel','labelIcon','openMenu','window',extract('function navigationMenu()',"$('menu').addEventListener('click'")+';return navigationMenu')([],()=>false,(glyph,label)=>label,label=>label,value=>{html=value},android?{PandoraAndroid:{}}:{});
 navigation();return html;
};
assert.doesNotMatch(renderNavigation(false),/manager:windows|classic:explorer/);
assert.match(renderNavigation(true),/manager:windows/);
assert.match(renderNavigation(true),/classic:explorer/);
const renderHome=android=>{
 const home=new Function('DEMO_STORAGE','storageCard','uiItemHidden','iconLabel','labelIcon','icon','homeSections','window',extract('function homeHTML()',"$('pages').addEventListener('click'")+';return homeHTML')([],()=>'',()=>false,(glyph,label)=>label,label=>label,()=>'',new Set(),android?{PandoraAndroid:{}}:{});
 return home();
};
assert.doesNotMatch(renderHome(false),/storage:analysis/);
assert.match(renderHome(true),/storage:analysis/);
console.log('Pandora native-only action visibility checks OK');

const imageMenuStart=adapter.indexOf('  const browserImageMenu=ivMenu;'),imageMenuEnd=adapter.indexOf('  const originalImageAction=ivHandleAction;',imageMenuStart);
assert.ok(imageMenuStart>=0&&imageMenuEnd>imageMenuStart);
const imageMenuButtons={},imageMenu={querySelector:selector=>imageMenuButtons[selector.includes('print')?'print':selector.includes('define')?'define':null]};
let imageMenuFile={path:['root']};
const wrappedImageMenu=new Function('ivMenu','ivCurrent','isNativeFolder','$',adapter.slice(imageMenuStart,imageMenuEnd)+';return ivMenu')(
 ()=>{},()=>imageMenuFile,path=>path.length>0,()=>imageMenu
);
for(const action of ['print','define','rename'])imageMenuButtons[action]={removed:false,remove(){this.removed=true}};
wrappedImageMenu('more');
assert.equal(imageMenuButtons.print.removed,true);assert.equal(imageMenuButtons.define.removed,true);assert.equal(imageMenuButtons.rename.removed,false);
for(const button of Object.values(imageMenuButtons))button.removed=false;
imageMenuFile={path:[]};wrappedImageMenu('more');
assert.equal(imageMenuButtons.print.removed,false);assert.equal(imageMenuButtons.define.removed,false);
imageMenuFile={path:['root']};wrappedImageMenu('rotate');
assert.equal(imageMenuButtons.print.removed,false);assert.equal(imageMenuButtons.define.removed,false);
console.log('Pandora native image menu capability checks OK');

const editorDialog=fs.readFileSync(path.join(__dirname,'../../main/java/com/mxlfall/pandora/PandoraImageEditorDialog.kt'),'utf8');
assert.match(editorDialog,/private fun buildRequest\(spec:PandoraImageEditSpec\):JSONObject\{/);
assert.match(editorDialog,/val requestSpec=editor\.spec;?\s*save\(buildRequest\(requestSpec\)\)\{file->[\s\S]*?savedSpec=if\(file!=null\)requestSpec else savedSpec/);
console.log('Pandora image editor save snapshot source contract checks OK');

// Count-only changes must preserve the same live album thumbnail element.
const cardIdentityStart=source.indexOf('function galleryCardIdentity('),cardIdentityEnd=source.indexOf('function galleryReconcile(',cardIdentityStart);
const cardIdentity=new Function(source.slice(cardIdentityStart,cardIdentityEnd)+';return galleryCardIdentity')();
const albumCard='<button data-gallery-album="A"><span class="gallery-cover"><img src="a.jpg"></span><small class="gallery-count">2</small></button>';
assert.equal(cardIdentity(albumCard),cardIdentity(albumCard.replace('>2<','>35<')));
assert.notEqual(cardIdentity(albumCard),cardIdentity(albumCard.replace('a.jpg','b.jpg')));
console.log('Pandora gallery count-only thumbnail retention checks OK');

// Library reader routing is deliberately different from the archive browser.
const libraryKindStart=adapter.indexOf('  function documentKind('),libraryKindEnd=adapter.indexOf('  function openDocument(',libraryKindStart);
const libraryOpenStart=adapter.indexOf('  function libraryReaderKind('),libraryOpenEnd=adapter.indexOf('  function moduleFavoriteLabel(',libraryOpenStart);
const libraryCalls=[],libraryRows=[{kind:'book',name:'10.cbz',path:['root','10.cbz']},{kind:'book',name:'2.cbr',path:['SD','2.cbr']},{kind:'book',name:'book.epub',path:['root','book.epub']}];
const libraryFunctions=new Function('pathKey','moduleVisible','perform','toast','documentTextExtensions','documentAudioExtensions',
 adapter.slice(libraryKindStart,libraryKindEnd)+adapter.slice(libraryOpenStart,libraryOpenEnd)+';return {moduleOpen,libraryQueue,libraryReaderKind}'
)(JSON.stringify,()=>libraryRows,(action,args,cb)=>{libraryCalls.push({action,args});cb({ok:true})},()=>{},new Set(['txt']),new Set([]));
libraryFunctions.moduleOpen(libraryRows[0],{title:'Biblioteca'});
assert.equal(libraryCalls[0].action,'documentViewer');
assert.equal(libraryCalls[0].args.mode,'cbz');
assert.deepEqual(libraryCalls[0].args.queue,libraryRows.slice(0,2).map(r=>r.path));
assert.equal(libraryFunctions.libraryReaderKind('Livro.FB2.ZIP'),'fb2');
assert.equal(libraryFunctions.libraryReaderKind('livro.mobi'),null);
libraryFunctions.moduleOpen({kind:'book',name:'livro.mobi',path:['root','livro.mobi']},{title:'Biblioteca'});
assert.equal(libraryCalls[1].action,'open');
const manyBooks=Array.from({length:700},(_,i)=>({name:i+'.cbz',path:['root',i+'.cbz']}));
const queue=libraryFunctions.libraryQueue(manyBooks,manyBooks[620]);
assert.equal(queue.length,500);assert.ok(queue.some(p=>p[1]==='620.cbz'));

// The same update must win over an older, still-in-flight catalogue row.
const readingStart=adapter.indexOf('  function libraryCompleted('),readingEnd=adapter.indexOf('  window.PandoraResumeReading=',readingStart);
const reading=new Function(adapter.slice(readingStart,readingEnd)+';return {libraryCompleted,libraryReadingFilter,mergeLibraryReading,progressBar}')();
const unfinished={kind:'book',readingKey:'a',page:2,pages:3,through:2,readAt:10};
assert.ok(reading.libraryReadingFilter(unfinished,'Continuar'));
assert.ok(reading.libraryReadingFilter(unfinished,'Histórico'));
assert.ok(!reading.libraryReadingFilter(unfinished,'Concluídos'));
assert.ok(reading.mergeLibraryReading(unfinished,{readingKey:'a',page:2,pages:3,through:3,completed:true,readAt:12}));
assert.ok(reading.libraryCompleted(unfinished));assert.match(reading.progressBar(unfinished),/value="3" max="3"/);
assert.ok(!reading.libraryReadingFilter(unfinished,'Continuar'));
assert.ok(!reading.mergeLibraryReading(unfinished,{readingKey:'a',page:1,readAt:9}));
assert.equal(unfinished.page,2);
assert.ok(reading.libraryReadingFilter({page:0,pages:0},'Não lidos'));

// Collection search and pagination never restrict membership to the first 150.
const batchStart=adapter.indexOf('  function collectionBatch('),batchEnd=adapter.indexOf('  function manageCollectionBooks(',batchStart);
const collectionBatch=new Function('searchKey',adapter.slice(batchStart,batchEnd)+';return collectionBatch')(s=>String(s).normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase());
assert.equal(collectionBatch(manyBooks,'',6).rows.length,100);
assert.equal(collectionBatch(manyBooks,'',99).page,6);
assert.deepEqual(collectionBatch(manyBooks,'620.cbz',99).rows,[manyBooks[620]]);
assert.equal(collectionBatch(manyBooks,'ausente',4).rows.length,0);
console.log('Pandora library routing, resume, history, and collection pagination OK');

// A listening count is independent of name/date; playlist order preserves unavailable paths.
const musicStart=adapter.indexOf('  function listeningFor('),musicEnd=adapter.indexOf('  function playlistsFor(',musicStart);
const musicFns=new Function('musicHistory',adapter.slice(musicStart,musicEnd)+';return {musicHistorySort,moveMusicPlaylistPath}')({a:{count:1,time:40},b:{count:7,time:10}});
const musicRows=[{musicKey:'a',added:100,modified:50},{musicKey:'b',added:20,modified:100},{musicKey:'c',added:0,modified:30}];
assert.deepEqual(musicFns.musicHistorySort(musicRows.slice(),'Recentes').map(r=>r.musicKey),['a','b']);
assert.deepEqual(musicFns.musicHistorySort(musicRows.slice(),'Mais ouvidas').map(r=>r.musicKey),['b','a']);
assert.deepEqual(musicFns.musicHistorySort(musicRows.slice(),'Adicionadas').map(r=>r.musicKey),['a','b']);
assert.deepEqual(musicFns.musicHistorySort(musicRows.slice(),'Modificadas').map(r=>r.musicKey),['b','a','c']);
assert.deepEqual(musicFns.moveMusicPlaylistPath(['a','offline','b'],'b',-1),['a','b','offline']);
assert.deepEqual(musicFns.moveMusicPlaylistPath(['a','b'],'a',-1),['a','b']);
console.log('Pandora music real-history ordering and playlist position checks OK');
const backupStart=adapter.indexOf('  function validateMusicPlaylistBackup('),backupEnd=adapter.indexOf('  function importMusicPlaylists(',backupStart);
const backup=new Function('pathKey','searchKey',adapter.slice(backupStart,backupEnd)+';return {validateMusicPlaylistBackup,mergeMusicPlaylistBackup}')(JSON.stringify,s=>s.toLowerCase());
const fixture={format:'pandora.music.playlists',version:1,playlists:[{name:'Favoritas',paths:['["SD","a.mp3"]','["SD","a.mp3"]']}]};
assert.deepEqual(backup.validateMusicPlaylistBackup(fixture)[0].paths,['["SD","a.mp3"]']);
assert.equal(backup.mergeMusicPlaylistBackup([{name:'Favoritas',paths:[]}],backup.validateMusicPlaylistBackup(fixture))[1].name,'Favoritas (2)');
assert.throws(()=>backup.validateMusicPlaylistBackup({...fixture,playlists:[{name:'Inválida',paths:['["SD","..","a.mp3"]']}]}));
console.log('Pandora music playlist backup validation and non-destructive merge OK');

// Converter is file-first; options are computed from actual selected paths.
const conversionFor=(...exts)=>conversionOptions(exts.map(ext=>({ext}))).map(c=>c.id);
assert.deepEqual(conversionFor('png'),['image-jpg','image-webp','images-pdf','images-cbz']);
assert.deepEqual(conversionFor('png','jpg'),['image-webp','images-pdf','images-cbz']);
assert.deepEqual(conversionFor('pdf'),['pdf-png','pdf-jpg','pdf-cbz']);
assert.deepEqual(conversionFor('pdf','pdf'),['pdf-png','pdf-jpg']);
assert.deepEqual(conversionFor('mp4','mp3'),['media-wav','media-flac','media-m4a']);
assert.deepEqual(conversionFor('pdf','mp3'),[]);
assert.deepEqual(conversionFor(...Array(101).fill('png')),[]);
assert.ok(conversionFor('svgz').includes('image-png'));
assert.ok(conversionFor('ipv').includes('image-webp'));
const workspaceBody=adapter.slice(adapter.indexOf('  function conversionWorkspace('),adapter.indexOf('  function conversionRoutes('));
assert.ok(workspaceBody.includes('conversionRow(r,t)'));
assert.ok(workspaceBody.includes('data-convert-category'));
const iconBody=adapter.slice(adapter.indexOf('  function moduleIcon('),adapter.indexOf('  function moduleRow('));
assert.ok(iconBody.includes("'convert'")&&iconBody.includes('data-explorer-thumb'));
const convertDialogBody=adapter.slice(adapter.indexOf('  function conversionDialog('),adapter.indexOf('  window.PandoraModuleHTML='));
assert.ok(convertDialogBody.includes('paths:rows.map(r=>r.path)'));
assert.ok(convertDialogBody.includes('data-conversion-quality'));
assert.ok(adapter.includes("if(t.title==='Conversor')return conversionWorkspace(t)"));
console.log('Pandora file-first offline converter checks OK');

// Large stable snapshots must not churn the native cache because of enumeration order.
{
  const start=adapter.indexOf('  function sameGalleryRows('),end=adapter.indexOf('  function publishGalleryRows(',start);
  const same=new Function('galleryFileKey',adapter.slice(start,end)+';return sameGalleryRows')(r=>JSON.stringify([...r.path,r.name]));
  const rows=Array.from({length:4000},(_,i)=>({path:['SD','Photos'],name:i+'.jpg',size:1024,modified:10,type:'image',thumbUrl:'thumb/'+i}));
  assert.equal(same(rows,[...rows].reverse()),true);
  assert.equal(same(rows,rows.map((r,i)=>i===123?{...r,modified:11}:r)),false);
  assert.equal(same(rows,rows.slice(1)),false);
  const ds=adapter.indexOf('  function sameDirectorySnapshot('),de=adapter.indexOf('  function rememberDirectory(',ds);
  const sameDir=new Function('pathKey',adapter.slice(ds,de)+';return sameDirectorySnapshot')(JSON.stringify);
  const path=['SD','Photos'],raw=rows.map(r=>[r.name,r.type,r.size,r.modified,r.thumbUrl]);
  const cached={entries:raw.map(r=>r.slice(0,2))},metadata=new Map(rows.map(r=>[JSON.stringify([...path,r.name]),{size:r.size,modified:r.modified,thumbUrl:r.thumbUrl}]));
  assert.equal(sameDir(cached,raw,metadata,path),true);
  raw[300][2]++;
  assert.equal(sameDir(cached,raw,metadata,path),false);
  console.log('Pandora 4000-item unchanged gallery and directory snapshot checks OK');
}
