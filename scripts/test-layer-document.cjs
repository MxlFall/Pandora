const assert=require('node:assert/strict'),fs=require('node:fs'),C=require('../web-preview/hatchable/layer-document.js'),F=require('./layer-fixtures.cjs');
(async()=>{
 const doc=C.open(F.psd());assert.equal(doc.format,'psd');assert.equal(doc.layers.length,2);assert.equal(doc.layers[0].name,'Superior');
 const pixels=await C.decodeLayer(doc,doc.layers[0]);assert.deepEqual([...pixels.rgba.slice(0,4)],[0,0,255,255]);
 const bottom=await C.decodeLayer(doc,doc.layers[1]);assert.deepEqual([...bottom.rgba.slice(0,4)],[255,0,0,255]);
 assert.deepEqual([...C.unpack(Uint8Array.of(253,42),4)],[42,42,42,42]);assert.throws(()=>C.unpack(Uint8Array.of(2,1),3));
 const ip=C.open(F.ipv());assert.equal(ip.format,'ipv');assert.equal(ip.layers.length,2);assert.equal(ip.layers[0].id,1);
 const rgb=C.decodeIpvAtlas(ip.layers[0],Uint8ClampedArray.of(0,0,255,255));assert.deepEqual([...rgb.rgba],[0,0,255,255,0,0,0,0,0,0,0,0,0,0,0,0]);
 for(const fixture of [F.psd(),F.ipv()])assert.throws(()=>C.open(fixture.subarray(0,35)));
 const broken=F.ipv();broken[broken.length-1]^=1;assert.throws(()=>C.open(broken),/registro/i);
 for(const filepath of process.argv.slice(2)){
  const real=C.open(fs.readFileSync(filepath));console.log('Private sample:',real.format,real.width+'×'+real.height,real.layers.length+' layer(s)');
  if(real.format==='psd')for(const l of real.layers.filter(x=>x.raster))await C.decodeLayer(real,l);
 }
 console.log('Layer documents: PSD raster, PackBits, IPV RPNG atlas, transparency, footer and truncation passed.');
})().catch(e=>{console.error(e);process.exitCode=1});
