/** Optional real Chromium integration test. Install Playwright locally or set PLAYWRIGHT_MODULE. */
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),http=require('node:http');
const fixtures=require('./layer-fixtures.cjs');
const {chromium}=require(process.env.PLAYWRIGHT_MODULE||'playwright');
const root=path.resolve(__dirname,'../web-preview/hatchable');
const mime={'.html':'text/html','.js':'text/javascript','.css':'text/css','.webmanifest':'application/manifest+json'};
const server=http.createServer((req,res)=>{
 const file=path.join(root,req.url==='/'?'index.html':req.url.split('?')[0]);
 if(!file.startsWith(root+path.sep)){res.writeHead(403).end();return}
 try{const data=fs.readFileSync(file);res.writeHead(200,{'Content-Type':mime[path.extname(file)]||'application/octet-stream'});res.end(data)}catch{res.writeHead(404).end()}
});
(async()=>{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const browser=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM_PATH||undefined,args:['--no-sandbox','--disable-dev-shm-usage']});
 try{
  const page=await browser.newPage({viewport:{width:390,height:844},deviceScaleFactor:1,isMobile:true,hasTouch:true});
  const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.goto('http://127.0.0.1:'+server.address().port+'/');
  await page.waitForFunction(()=>!!window.PandoraImageEditor);
  // Generate a deterministic image locally, including transparency and a central
  // colored patch. No sample preview, third-party picture, or internet request.
  await page.evaluate(async()=>{
   const c=document.createElement('canvas');c.width=400;c.height=300;
   const x=c.getContext('2d');x.fillStyle='#b14e23';x.fillRect(20,20,360,260);x.fillStyle='#2898cf';x.fillRect(100,70,180,160);
   const blob=await new Promise(r=>c.toBlob(r,'image/png'));const f=new File([blob],'teste.png',{type:'image/png'});
   openStandaloneImage(f);ivSetControls(true);
  });
  await page.locator('#ivEdit').click();
  await page.waitForFunction(()=>!document.querySelector('#peFrame').classList.contains('hidden'));
  assert.equal(await page.locator('#peSize').textContent(),'400 × 300');
  const pe=page.locator('#pandoraImageEditor');
  const tool=name=>page.locator('[data-tool="'+name+'"]').click();
  const act=(name,value)=>page.locator('[data-action="'+name+'"]'+(value===undefined?'':'[data-value="'+value+'"]')).click();
  const settle=()=>page.waitForTimeout(80);
  const px=()=>page.evaluate(()=>{const c=document.querySelector('#peCanvas');return [...c.getContext('2d').getImageData(Math.floor(c.width/2),Math.floor(c.height/2),1,1).data]});
  assert.equal(await page.locator('#pePanel').isVisible(),false);
  await tool('crop');await act('ratio','1.777777778');await act('ratio-swap');
  assert.equal(await page.locator('[data-action="ratio"][data-value="0.5625"]').getAttribute('aria-pressed'),'true');
  await page.locator('#peCancelTool').click();assert.equal(await page.locator('#peSize').textContent(),'400 × 300');
  await tool('crop');
  // Crop and rotate must change output geometry; undo must return the exact crop.
  await act('ratio','1');assert.equal(await page.locator('#peSize').textContent(),'300 × 300');
  await act('right');assert.equal(await page.locator('#peSize').textContent(),'300 × 300');
  await page.locator('#peUndo').click();await page.locator('#peUndo').click();
  assert.equal(await page.locator('#peSize').textContent(),'400 × 300');
  await page.locator('#peRedo').click();assert.equal(await page.locator('#peSize').textContent(),'300 × 300');
  await tool('filters');await settle();assert.equal(await page.locator('.pe-filter-grid img').count(),12);
  const before=await px();await act('filter','mono');await settle();const after=await px();assert.notDeepEqual(after,before);assert.equal(after[0],after[1]);assert.equal(after[1],after[2]);
  await tool('adjust');await page.locator('[data-setting="adjust.brightness"]').evaluate(n=>{n.value=30;n.dispatchEvent(new Event('input',{bubbles:true}));n.dispatchEvent(new Event('change',{bubbles:true}))});await settle();
  assert.ok((await px())[0]>after[0]);
  await page.locator('#peCompare').click();await settle();assert.notDeepEqual(await px(),after);await page.locator('#peCompare').click();
  await tool('focus');await act('focus','radial');await settle();
  await tool('overlay');await act('overlay','warm');await settle();
  await tool('frame');await page.locator('[data-setting="frame.width"]').evaluate(n=>{n.value=5;n.dispatchEvent(new Event('change',{bubbles:true}))});
  await tool('layers');await act('add-text');await page.locator('[data-setting="layer.text"]').fill('Pandora');
  await page.locator('[data-setting="layer.text"]').dispatchEvent('change');
  assert.ok(await page.locator('.pe-layers').getByText('Seu texto').count()||await page.locator('.pe-layers').getByText('Pandora').count());
  await act('sticker','★');assert.equal(await page.locator('.pe-layers button').count(),2);
  await tool('brush');const b=await page.locator('#peFrame').boundingBox();
  await page.mouse.move(b.x+b.width*.2,b.y+b.height*.2);await page.mouse.down();await page.mouse.move(b.x+b.width*.7,b.y+b.height*.7,{steps:8});await page.mouse.up();await settle();
  await tool('layers');assert.equal(await page.locator('.pe-layers button').count(),3);
  await tool('resize');await page.locator('#peWidth').fill('120');await act('resize-apply');assert.equal(await page.locator('#peSize').textContent(),'120 × 120');
  // Export real encoded bytes into a mocked Android storage endpoint, not a fake UI success.
  await page.evaluate(()=>{window.PandoraSaveEditedImage=async job=>{
    const bitmap=await createImageBitmap(job.blob);window.__exported={width:bitmap.width,height:bitmap.height,type:job.blob.type,size:job.blob.size,name:job.name};
    bitmap.close();return {ok:true,message:'Cópia salva: '+job.name}
  }});
  await page.locator('#peSave').click();await page.locator('[data-dialog="export"]').click();
  await page.waitForFunction(()=>window.__exported&&document.querySelector('#peDialog').classList.contains('hidden'));
  const result=await page.evaluate(()=>window.__exported);
  assert.equal(result.width,120);assert.equal(result.height,120);assert.equal(result.type,'image/png');assert.ok(result.size>100);assert.equal(result.name,'teste_editada.png');
  await page.locator('#peBack').click();assert.equal(await pe.isVisible(),false);
  assert.equal(await page.locator('#imageViewer').isVisible(),true);
  // Open original synthetic PSD and IPV files through the same viewer.
  async function layered(ext,bytes){
   await page.evaluate(({ext,bytes})=>{openStandaloneImage(new File([Uint8Array.from(bytes)],'layers.'+ext));ivSetControls(true)},{ext,bytes:[...bytes]});
   await page.waitForFunction(()=>document.querySelectorAll('#ivLayerList .iv-layer-row').length===2&&!document.querySelector('#ivLayerReset').disabled);
   assert.equal(await page.locator('#ivLayerPanel').isVisible(),true);
   assert.equal(await page.locator('.iv-layer-thumb img').count(),2);
   const pixel=()=>page.evaluate(()=>{const im=document.querySelector('#imageViewerImage');if(!im.complete||!im.naturalWidth)return null;const c=document.createElement('canvas');c.width=im.naturalWidth;c.height=im.naturalHeight;const t=c.getContext('2d');t.drawImage(im,0,0);return [...t.getImageData(0,0,1,1).data]});
   await page.waitForFunction(()=>{const i=document.querySelector('#imageViewerImage');return i.complete&&i.naturalWidth===2&&i.src.startsWith('blob:')});
   assert.deepEqual(await pixel(),[0,0,255,255]);
   await page.locator('.iv-layer-eye').first().click();
   await page.waitForFunction(()=>{const im=document.querySelector('#imageViewerImage');if(!im.complete||!im.naturalWidth)return false;const c=document.createElement('canvas');c.width=2;c.height=2;const t=c.getContext('2d');t.drawImage(im,0,0);return t.getImageData(0,0,1,1).data[0]===255});
   assert.deepEqual(await pixel(),[255,0,0,255]);
   await page.locator('#ivLayerReset').click();
   await page.waitForFunction(()=>{const im=document.querySelector('#imageViewerImage');if(!im.complete||!im.naturalWidth)return false;const c=document.createElement('canvas');c.width=2;c.height=2;const t=c.getContext('2d');t.drawImage(im,0,0);return t.getImageData(0,0,1,1).data[2]===255});
   assert.deepEqual(await pixel(),[0,0,255,255]);
   await page.locator('.iv-layer-pick').first().click();await page.locator('#ivLayerSolo').click();
   await page.locator('#ivLayerClose').click();assert.equal(await page.locator('#ivLayerPanel').isVisible(),false);
   await page.locator('#ivLayers').click();assert.equal(await page.locator('#ivLayerPanel').isVisible(),true);
  }
  await layered('psd',fixtures.psd());await layered('ipv',fixtures.ipv());
  assert.deepEqual(errors,[]);
  console.log('Image editor Chromium: viewer integration, crop, history, filters, adjustments, focus, overlay, frame, text, sticker, brush, resize, real PNG export, back, PSD/IPV real layer visibility and restore passed.');
 }finally{await browser.close();server.close()}
})().catch(err=>{console.error(err);server.close();process.exitCode=1});
