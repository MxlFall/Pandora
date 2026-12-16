// Run with Node, Playwright and Chromium. No Android storage or network access.
const { chromium } = require('playwright');
const path = require('node:path');
const assert = require('node:assert/strict');
async function run() {
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM || '/usr/bin/chromium'});
  try {
    const page = await browser.newPage({viewport:{width:360,height:760}});
    const errors = [];
    page.on('pageerror',error=>errors.push(error.message));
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
        submit:(id,command,payload)=>requests.push({id,command,payload:JSON.parse(payload)})
      },{get:(t,k)=>t[k]||(()=>'{}')});
    });
    await page.goto('https://local/pandora/index.html');
    assert.equal(await page.locator('.storage-tile').count(),2);
    assert.equal(await page.locator('.home-section[open] button').count(),6);
    await page.evaluate(()=>shortcut('Imagens'));
    await page.evaluate(()=>visualMenu());
    const columns=page.locator('[data-group="columns"] button');
    assert.equal(await columns.count(),8);
    assert.equal(await columns.evaluateAll(nodes=>new Set(nodes.map(n=>n.offsetTop)).size),1);
    await page.evaluate(()=>{setPref('columns',7);hideMenu();parent();shortcut('Documentos')});
    assert.equal(await page.evaluate(()=>current().moduleMode),'Documentos');
    const ask=()=>page.evaluate(()=>deleteDialog([['Armazenamento interno','privateA.pdf'],['Armazenamento interno','privateB.pdf']]));
    await ask();
    assert.equal(await page.locator('#moveToTrash').isChecked(),true);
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
    assert.match(await page.locator('[data-confirm-delete]').innerText(),/definitivamente/);
    await page.locator('[data-confirm-delete]').click();
    const jobs=await page.evaluate(()=>requests.filter(r=>r.command==='trash'));
    assert.equal(jobs.length,2);
    assert.equal(jobs[0].payload.confirmPermanent,undefined);
    assert.equal(jobs[1].payload.confirmPermanent,true);
    await page.evaluate(id=>PandoraNativeResult(id,JSON.stringify({ok:true})),jobs[1].id);
    assert.equal(await page.locator(".op-badge").isVisible(),true);
    assert.deepEqual(errors,[]);
    console.log('Interface Android OK');
  } finally { await browser.close(); }
}
run().catch(error=>{console.error(error);process.exitCode=1});
