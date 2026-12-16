// Run with Node, Playwright and Chromium. No Android storage or network access.
const { chromium } = require('playwright');
const path = require('node:path');
const assert = require('node:assert/strict');
async function run(width,height) {
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM || '/usr/bin/chromium'});
  try {
    const page = await browser.newPage({viewport:{width,height}});
    page.setDefaultTimeout(4000);
    const errors = [];
    async function capture(name){
      await page.waitForTimeout(400);if(width===360&&process.env.CAPTURES)await page.screenshot({path:process.env.CAPTURES+'/'+name+'.png'});
    }
    page.on('pageerror',error=>{errors.push(error.message);console.error(error)});
    await page.route('**/*', route=>{
      const url=new URL(route.request().url());
      if(url.hostname!=='local')return route.abort();
      return route.fulfill({path:path.join(__dirname,'../../main/assets/pandora',path.basename(url.pathname))});
    });
    await page.addInitScript(()=>{
      window.requests=[];
      const flags={};
      window.PandoraAndroid=new Proxy({
        roots:()=>JSON.stringify({ok:true,roots:[{name:'Armazenamento interno',total:64,free:25,label:'Armazenamento interno',icon:'storage'}]}),
        appVersion:()=>'0.39',
        properties:()=>JSON.stringify({ok:true,bytes:700,folders:0,files:2}),
        moduleFlag:k=>flags[k]||false,
        changeModuleFlag:(k,v)=>flags[k]=v,
        moduleIndexPage:(id,offset)=>{
          const items=[
            ...['Aurora.mp3','Mar azul.mp3','Retorno.mp3','Sol.mp3'].map((name,i)=>({
              name,path:['Armazenamento interno','Music',name],kind:'audio',type:'audio',title:name.slice(0,-4),
              artist:'Orquestra',album:'Estações',ext:'mp3',duration:154000,modified:1,size:700
            })),
            ...['O jardim.pdf','Origens.cb7','Volume 2.cbz','Lendas.epub'].map((name,i)=>({
              name,path:['Armazenamento interno','Books',name],kind:'book',type:'doc',bookClass:['pdf','comic','comic','ebook'][i],
              readingKey:String(i),page:i===0?5:0,pages:20,ext:name.split('.').pop()
            }))
          ];
          return JSON.stringify({ok:true,items:items.slice(offset),next:items.length,available:items.length});
        },
        readingStatus:()=>JSON.stringify({readingKey:'0',page:12,pages:20,readAt:1000}),
        submit:(id,command,payload)=>{
          requests.push({id,command,payload:JSON.parse(payload)});
          const result=({moduleIndex:{ok:true,count:8},moduleMetadata:{ok:true,items:[{metadata:{title:'Aurora'}}]},
            selectionStats:{ok:true,bytes:700,files:2,folders:0},directoryList:{ok:true,items:[]}})[command];
          if(result)setTimeout(()=>PandoraNativeResult(id,JSON.stringify(result)),20);
        }
      },{get:(t,k)=>t[k]||(()=>'{}')});
    });
    await page.goto('https://local/pandora/index.html');
    assert.equal(await page.locator('.storage-tile').count(),2);
    assert.equal(await page.locator('.home-section[open] button').count(),6);
    await capture('home');
    await page.locator('#backBtn').click();
    await capture('drawer');
    await page.locator('[data-nav-item="Música"]').click();
    await page.locator('.module-more').first().waitFor();
    await capture('music');
    for(const [button,expected] of [['[data-module-play]',false],['[data-module-random]',true],['[data-module-open]',undefined]]){
      await page.locator(button).first().click();
      const request=await page.evaluate(()=>requests.at(-1));
      assert.equal(request.command,'documentViewer');
      assert.equal(request.payload.mode,'audio');
      assert.equal(request.payload.queue.length,4);
      assert.equal(request.payload.shuffle,expected);
      await page.evaluate(()=>PandoraNativeResult(requests.at(-1).id,JSON.stringify({ok:true})));
    }
    await page.locator('.module-more').first().click();
    await page.locator('[data-edit-mp3]').click();
    await page.locator('[data-tag="title"]').fill('Título alterado');
    await capture('tags');
    assert.ok(await page.locator('.tag-cover').evaluate(e=>e.clientHeight<140));
    await page.locator('[data-save-mp3]').click();
    assert.equal(await page.evaluate(()=>requests.at(-1).payload.fields.title),'Título alterado');
    await page.evaluate(()=>PandoraNativeResult(requests.at(-1).id,JSON.stringify({ok:true})));
    await page.evaluate(()=>parent());
    await page.locator('[data-shortcut="Biblioteca"]').click();
    await page.locator('.book-caption').first().waitFor();
    await capture('library');
    await page.locator('[data-module-open]').filter({hasText:'Origens'}).first().click();
    const libraryOpen=await page.evaluate(()=>requests.at(-1));
    assert.equal(libraryOpen.command,'documentViewer');
    assert.equal(libraryOpen.payload.mode,'cbz');
    await page.evaluate(()=>PandoraNativeResult(requests.at(-1).id,JSON.stringify({ok:true})));
    await page.evaluate(()=>openInternalFile('Origens.cb7','doc',['Armazenamento interno','Books']));
    assert.deepEqual(await page.evaluate(()=>requests.at(-1).payload),libraryOpen.payload);
    await page.evaluate(()=>PandoraNativeResult(requests.at(-1).id,JSON.stringify({ok:true})));
    await page.evaluate(()=>PandoraResumeReading());
    await page.getByText('Pág. 12 / 20').first().waitFor();
    await page.locator('.book-options').first().click();
    await page.locator('[data-book-collections]').click();
    await page.locator('#newCollection').fill('Livros');
    await page.locator('[data-collection-save]').click();
    await page.locator('[data-module-mode="Coleções"]').click();
    await page.locator('[data-module-group="Livros"]').click();
    assert.equal(await page.locator('.book-caption').count(),1);
    await page.evaluate(()=>{pandoraAndroidBack();pandoraAndroidBack();shortcut('Imagens')});
    await page.evaluate(()=>visualMenu());
    await capture('columns');
    const columns=page.locator('[data-group="columns"] button');
    assert.equal(await columns.count(),8);
    assert.equal(await columns.evaluateAll(nodes=>new Set(nodes.map(n=>n.offsetTop)).size),1);
    await page.evaluate(()=>{setPref('columns',7);hideMenu();parent();shortcut('Documentos')});
    assert.equal(await page.evaluate(()=>current().moduleMode),'Documentos');
    await page.locator('#moreBtn').click();
    await page.locator('#menu [data-options-for="Biblioteca"]').click();
    await page.locator('[data-option="rtl_cbz"]').check();
    await page.evaluate(()=>{pandoraAndroidBack();command('settings')});
    await page.locator('[data-settings-group="modules"] summary').click();
    await page.locator('#pages [data-options-for="Biblioteca"]').click();
    assert.equal(await page.locator('[data-option="rtl_cbz"]').isChecked(),true);
    await page.evaluate(()=>{pandoraAndroidBack();pandoraAndroidBack()});
    assert.equal(await page.evaluate(()=>current().moduleMode),'Documentos');
    const ask=()=>page.evaluate(()=>deleteDialog([['Armazenamento interno','privateA.pdf'],['Armazenamento interno','privateB.pdf']]));
    await ask();
    assert.equal(await page.locator('#moveToTrash').isChecked(),true);
    await page.getByText('700 B').first().waitFor();
    await capture('delete');
    assert.doesNotMatch(await page.locator('#modalBody').innerText(),/private/);
    await page.locator('#moveToTrash').uncheck();
    await page.evaluate(()=>pandoraAndroidBack());
    assert.equal(await page.evaluate(()=>requests.some(r=>r.command==='trash')),false);
    await ask();
    assert.equal(await page.locator('#moveToTrash').isChecked(),true);
    await page.locator('[data-confirm-delete]').click();
    await page.locator('[data-op="hide"]').click();
    await ask();
    await page.locator('#moveToTrash').uncheck();
    // The minimized operation must never sit above the confirmation in landscape.
    assert.ok(await page.locator('[data-confirm-delete]').evaluate(button=>{
      const r=button.getBoundingClientRect();
      return button.contains(document.elementFromPoint(r.left+r.width/2,r.top+r.height/2));
    }));
    assert.match(await page.locator('[data-confirm-delete]').innerText(),/definitivamente/);
    await page.locator('[data-confirm-delete]').click();
    const jobs=await page.evaluate(()=>requests.filter(r=>r.command==='trash'));
    assert.equal(jobs.length,2);
    assert.equal(jobs[0].payload.confirmPermanent,undefined);
    assert.equal(jobs[1].payload.confirmPermanent,true);
    await page.evaluate(id=>PandoraNativeResult(id,JSON.stringify({ok:true})),jobs[1].id);
    assert.equal(await page.locator(".op-badge").isVisible(),true);
    await page.evaluate(id=>PandoraNativeResult(id,JSON.stringify({ok:true})),jobs[0].id);
    const root='Armazenamento interno';
    const setHidden=async(folder,name,value)=>{
      await page.evaluate(([folder,name])=>{
        makeTab(folder.at(-1),folder);
        current().selected.add(name);
        command('modulehide');
      },[folder,name]);
      await page.locator('[data-module-hide-choice][value="book"]').setChecked(value);
      await page.evaluate(()=>command('modulehide:apply'));
      return page.evaluate(()=>JSON.parse(localStorage.getItem('pandora.module-hidden.v1')).book);
    };
    assert.deepEqual(await setHidden([root],'Books',true),[[root,'Books']]);
    assert.deepEqual(await setHidden([root,'Books'],'Origens.cb7',false),[[root,'Books']]);
    assert.deepEqual(await setHidden([root],'Books',false),[]);
    assert.deepEqual(errors,[]);
    console.log('Interface Android OK',width,height);
  } finally { await browser.close(); }
}
(async()=>{for (const [width,height] of [[360,760],[320,600],[760,360]])await run(width,height)})().catch(error=>{console.error(error);process.exitCode=1});
