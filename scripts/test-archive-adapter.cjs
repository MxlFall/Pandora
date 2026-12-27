// Exercises the actual archive portion of android-adapter.js with a mocked native bridge.
// Does not require the Android SDK or create an APK.
const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const source = fs.readFileSync('app/src/main/assets/pandora/android-adapter.js', 'utf8');
const start = source.indexOf('  // Same extraction flow');
const end = source.indexOf("    if (action==='openas' || action==='install')", start);
assert.ok(start >= 0 && end > start);
const requests = [];
const calls = [];
const elements = {};
const listeners = {};
const button = {disabled:false, addEventListener(type, callback){this.click=callback}};
const root = {classList:{contains:()=>false},addEventListener(type, callback){listeners[type]=callback}};
const body = {firstElementChild:{}, contains(marker){return this.firstElementChild===marker}, querySelector(selector){
 if(selector.includes('archiveType')) return {value:elements.format||'ZIP'};
 return button;
}};
const tab = {id:1,path:['Armazenamento interno','Download'],selected:new Set(['game.RAR'])};
const ctx = {
  working:false,current:()=>tab, selectedNames:()=>[...tab.selected], isNativeFolder:path=>path[0]===tab.path[0],
  $:id=>id==='modal'?root:id==='modalBody'?body:elements[id],
  toast:message=>calls.push(message), hideMenu(){}, exitSelection(){}, render(){},
  iconLabel:(icon,text)=>text, esc:text=>String(text), displayPath:path=>path.join('/'), compactBytes:n=>String(n),
  modal(title,html){body.firstElementChild={};calls.push(title+' '+html);elements.extractFolders={checked:true};elements.nativeArchiveStatus={};},
  closeModal(){}, filePath:(path,name)=>[...path,name],
  perform(command,payload,callback){requests.push({command,payload,callback});},
  archiveDialog(){}, command(){}, applyExtract(){}, validItemName:name=>!!name,
};
vm.createContext(ctx);
vm.runInContext(source.slice(start,end)+'\n };\n globalThis.supportedArchiveName=supportedArchiveName; globalThis.nativeArchiveList=nativeArchiveList;',ctx);
for(const name of ['game.RAR','game.rar','data.7Z','data.TAR.GZ','data.zip','data.tgz','data.xz'])
  assert.equal(ctx.supportedArchiveName(name),true,name);
for(const name of ['data.arj','data.part2.rar','data.txt'])
  assert.equal(ctx.supportedArchiveName(name),false,name);
ctx.command('extract');
ctx.applyExtract();
assert.equal(requests[0].command,'archiveExtract');
assert.equal(requests[0].payload.names[0],'game.RAR');
assert.equal(requests[0].payload.separate,true);
requests[0].callback({ok:true,message:'Extraído'});
ctx.nativeArchiveList(tab.path,'game.RAR');
assert.equal(requests[1].command,'archiveList');
requests[1].callback({ok:true,count:1,entries:[{name:'data.txt',size:10}]});
assert.ok(calls.at(-1).includes('data-native-archive-extract'));
button.click();
ctx.applyExtract();
assert.equal(requests[2].command,'archiveExtract');
assert.equal(requests[2].payload.names[0],'game.RAR');
requests[2].callback({ok:false,message:'Arquivo incompleto'});
assert.ok(elements.nativeArchiveStatus.textContent.includes('incompleto'));
assert.equal(button.disabled,false);
ctx.nativeArchiveList(tab.path,'broken.rar');
requests[3].callback({ok:false,message:'Arquivo corrompido'});
assert.ok(calls.at(-1).includes('Arquivo corrompido'));
assert.ok(calls.at(-1).includes('data-native-archive-extract'));
tab.selected=new Set(['data.zip']);
ctx.command('extract');
elements.extractPassword={value:'teste'};
elements.extractFolders.checked=false;
ctx.applyExtract();
assert.equal(requests[4].payload.password,'teste');
assert.equal(requests[4].payload.separate,false);
ctx.nativeArchiveList(tab.path,'data.part2.rar');
assert.ok(calls.at(-1).includes('volumes'));
assert.equal(requests.length,5);
console.log('Archive adapter: 6 regression scenarios passed.');
