const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const source=fs.readFileSync(path.join(__dirname,'../../main/assets/pandora/app.js'),'utf8');
const extract=(a,b)=>{const i=source.indexOf(a),j=source.indexOf(b,i+1);assert.ok(i>=0&&j>i,a);return source.slice(i,j)};
const code=extract('function mediaGlyph(','function iconFor(')+extract('function listDate(','function explorerGridHTML(')+extract('function menuChoiceGroup(','function showMenu(')+extract('function syncViewOnlyLocation(','let viewOnlyContext=null;');
new Function('assert',code+"\nlet showFormatBadge=false;const fileExtension=n=>n.includes('.')?n.split('.').pop().toLowerCase():'';\nconst esc=s=>String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/\"/g,'&quot;');\nconst icon=n=>'<i>'+n+'</i>';const iconLabel=(n,l)=>icon(n)+l;const compactBytes=n=>n+' B';const window={};\nassert.equal(thumbnailFormatBadge('image','photo.jpg'),'');\nshowFormatBadge=true;assert.match(thumbnailFormatBadge('image','art.PSD'),/PSD/);assert.match(thumbnailFormatBadge('image','art.PSD'),/layers/);\nassert.equal(thumbnailFormatBadge('folder','folder.psd'),'');assert.match(thumbnailFormatBadge('file','README'),/SEM EXT/);\nassert.equal(listCountText({folders:1,files:1}),'1 pasta · 1 arquivo');assert.match(listCountText({folders:10000,files:1,partial:true}),/≥/);assert.equal(listCountText({folders:-1,files:2}),'Indisponível');\nconst f={name:'a.jpg',type:'image',size:15,modified:1700000000000};\nassert.equal(listDetailHTML(f,{}, {view:'lista',size:'small'}),'');\nassert.match(listDetailHTML(f,{}, {view:'lista',size:'medium'}),/15 B/);\nassert.doesNotMatch(listDetailHTML(f,{}, {view:'lista',size:'medium'}),/file-list-date/);\nassert.match(listDetailHTML(f,{}, {view:'lista',size:'large'}),/file-list-date/);\nassert.match(listDetailHTML({...f,size:null},{},{view:'lista',size:'medium'}),/—/);\nassert.match(menuChoiceGroup('Direção','sort','ascending',[['true','Crescente','asc'],['false','Decrescente','desc']],true,v=>'data-value=\"'+v+'\"'),/class=\"chosen\" aria-pressed=\"true\" data-value=\"true\"/);\nlet tab={id:1,kind:'folder',path:['a']};const current=()=>tab,isTrash=t=>t.path[0]==='Lixeira',pathKey=JSON.stringify;\nlet viewOnlyRules={},viewOnlyLocation=null,viewOnlyContext=null;\nsyncViewOnlyLocation();viewOnlyRules['x']={};syncViewOnlyLocation();assert.ok(viewOnlyRules.x);tab={...tab,path:['b']};syncViewOnlyLocation();assert.deepEqual(viewOnlyRules,{});\n")(assert);
const galleryAppend= new Function(extract('function galleryCanAppend(','function render(){')+';return galleryCanAppend')();
assert.equal(galleryAppend({prefix:'a',cards:['one']},{prefix:'a',cards:['one','two']}),true);
assert.equal(galleryAppend({prefix:'a',cards:['one']},{prefix:'a',cards:['changed','two']}),false);
assert.equal(galleryAppend({prefix:'a',cards:['one']},{prefix:'b',cards:['one','two']}),false);
assert.equal(galleryAppend(null,{prefix:'a',cards:['one']}),false);
console.log('Pandora visual regression smoke checks OK');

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
