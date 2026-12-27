/* Pandora PSD/PSB raster layer decoder. Read-only and bounded; no external SDK. */
(function(root,factory){
 const lib=factory();
 if(typeof module==='object'&&module.exports)module.exports=lib;else root.PandoraLayerDocument=lib;
})(typeof globalThis==='object'?globalThis:this,()=>{
 'use strict';
 const MAX_FILE=64*1024*1024,MAX_PIXELS=16000000,MAX_LAYERS=200,MAX_DECODE_PIXELS=48000000;
 const assert=(condition,message)=>{if(!condition)throw Error(message)};
 class Reader{
  constructor(input){this.data=input instanceof Uint8Array?input:new Uint8Array(input);this.view=new DataView(this.data.buffer,this.data.byteOffset,this.data.byteLength);this.p=0}
  take(n){assert(Number.isSafeInteger(n)&&n>=0&&n<=this.data.length-this.p,'Documento truncado ou tamanho inválido.');const at=this.p;this.p+=n;return at}
  u8(){return this.view.getUint8(this.take(1))} u16(){return this.view.getUint16(this.take(2))} i16(){return this.view.getInt16(this.take(2))}
  u32(){return this.view.getUint32(this.take(4))} i32(){return this.view.getInt32(this.take(4))}
  u64(){const hi=this.u32(),lo=this.u32(),n=hi*4294967296+lo;assert(Number.isSafeInteger(n),'Seção grande demais.');return n}
  ascii(n){return String.fromCharCode(...this.bytes(n))}
  bytes(n){const at=this.take(n);return this.data.subarray(at,at+n)}
  skip(n){this.take(n)} seek(p){assert(p>=0&&p<=this.data.length,'Seção inválida.');this.p=p}
  section(n,limit=this.data.length){assert(n>=0&&Number.isSafeInteger(n)&&n<=limit-this.p,'Seção truncada.');return this.p+n}
 }
 function parse(input){
  const r=new Reader(input);assert(r.data.length<=MAX_FILE,'Documento acima de 64 MiB.');
  assert(r.ascii(4)==='8BPS','Formato de camadas não reconhecido.');const version=r.u16();assert(version===1||version===2,'Versão Photoshop não suportada.');
  r.skip(6);const channels=r.u16(),height=r.u32(),width=r.u32(),depth=r.u16(),mode=r.u16();
  assert(width>0&&height>0&&width<=30000&&height<=30000&&width*height<=MAX_PIXELS,'Documento acima do limite de 16 MP.');
  assert(channels>=1&&channels<=56&&depth===8&&(mode===1||mode===3),'Camadas disponíveis para RGB ou cinza de 8 bits.');
  r.skip(r.u32());r.skip(r.u32());
  const length=()=>version===2?r.u64():r.u32(),outerEnd=r.section(length());
  const doc={width,height,version,mode,channels,layers:[],warnings:[],data:r.data,mergedOffset:outerEnd};
  if(r.p===outerEnd)return doc;
  const layerEnd=r.section(length(),outerEnd);if(r.p===layerEnd)return doc;
  const signedCount=r.i16(),count=Math.abs(signedCount);
  assert(count<=MAX_LAYERS,'Documento tem mais de 200 camadas.');
  const entries=[];
  for(let i=0;i<count;i++){
   const top=r.i32(),left=r.i32(),bottom=r.i32(),right=r.i32(),w=right-left,h=bottom-top;
   assert(w>=0&&h>=0,'Limites de camada inválidos.');
   const nc=r.u16();assert(nc<=64,'Número de canais inválido.');
   const planes=[];for(let j=0;j<nc;j++)planes.push({id:r.i16(),length:length()});
   assert(r.ascii(4)==='8BIM','Registro de camada inválido.');const blend=r.ascii(4),opacity=r.u8(),clipping=r.u8(),flags=r.u8();r.skip(1);
   const extraEnd=r.section(r.u32(),layerEnd);r.skip(r.u32());r.skip(r.u32());assert(r.p<extraEnd,'Nome de camada ausente.');
   const n=r.u8(),nameBytes=r.bytes(n);let name=new TextDecoder('windows-1252').decode(nameBytes);r.skip((4-(n+1)%4)%4);
   let kind=0,masked=planes.some(c=>c.id<-1),effects=false;
   while(r.p+12<=extraEnd){
    const sig=r.ascii(4),key=r.ascii(4);if(sig!=='8BIM'&&sig!=='8B64')break;
    const longKeys=['LMsk','Lr16','Lr32','Layr','Mt16','Mt32','Mtrn','Alph','FMsk','lnk2','FEid','FXid','PxSD'];
    const len=sig==='8B64'||(version===2&&longKeys.includes(key))?r.u64():r.u32(),end=r.section(len,extraEnd);
    if(key==='luni'&&len>=4){const letters=r.u32();if(letters<=1024&&letters*2<=end-r.p){name='';for(let k=0;k<letters;k++)name+=String.fromCharCode(r.u16());name=name.replace(/\0+$/,'')}}
    else if((key==='lsct'||key==='lsdk')&&len>=4)kind=r.u32();
    else if(['lrFX','lfx2','lmfx','vmsk','vsms','SoLd','SoLE'].includes(key))effects=true;
    r.seek(end);if(len%2&&r.p<extraEnd)r.skip(1);
   }
   r.seek(extraEnd);entries.push({id:i,name:name||'Camada '+(count-i),top,left,width:w,height:h,opacity,visible:!(flags&2),blend,clipping,kind,planes,masked,effects});
  }
  for(const e of entries)for(const c of e.planes){assert(c.length<=layerEnd-r.p,'Canal de camada truncado.');c.offset=r.p;r.skip(c.length)}
  let stack=[];
  for(const e of entries){
   if(e.kind===3){stack.pop();continue}
   e.parent=stack.at(-1)?.id??null;e.depth=stack.length;e.group=e.kind===1||e.kind===2;e.raster=!e.group&&e.width>0&&e.height>0&&e.planes.some(c=>c.id===0);
   doc.layers.push(e);if(e.group)stack.push(e);
   if(e.masked||e.effects||e.clipping)doc.warnings.push(e.name);
  }
  return doc;
 }
 function unpack(data,width){
  let i=0,j=0;const out=new Uint8Array(width);
  while(i<data.length&&j<width){const n=(data[i++]<<24)>>24;
   if(n>=0){const k=n+1;assert(i+k<=data.length&&j+k<=width,'RLE inválido.');out.set(data.subarray(i,i+k),j);i+=k;j+=k}
   else if(n!==-128){const k=1-n;assert(i<data.length&&j+k<=width,'RLE inválido.');out.fill(data[i++],j,j+k);j+=k}
  }
  assert(j===width,'Linha RLE incompleta.');return out;
 }
 async function inflate(data,expected){
  assert(typeof DecompressionStream==='function','Este WebView não oferece descompressão ZIP de canais.');
  const stream=new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate')).getReader();
  const out=new Uint8Array(expected);let n=0;
  try{while(true){const {value,done}=await stream.read();if(done)break;assert(n+value.length<=expected,'Canal ZIP excede a dimensão.');out.set(value,n);n+=value.length}}
  finally{await stream.cancel().catch(()=>{});stream.releaseLock()}
  assert(n===expected,'Canal ZIP incompleto.');return out;
 }
 async function plane(doc,channel,w,h){
  const r=new Reader(doc.data.subarray(channel.offset,channel.offset+channel.length)),compression=r.u16(),size=w*h;
  if(compression===0)return r.bytes(size);
  if(compression===1){
   const counts=new Uint32Array(h);for(let y=0;y<h;y++)counts[y]=doc.version===2?r.u32():r.u16();
   const out=new Uint8Array(size);
   for(let y=0;y<h;y++){assert(counts[y]<=w*2+1024,'Linha RLE grande demais.');out.set(unpack(r.bytes(counts[y]),w),y*w)}
   return out;
  }
  if(compression===2||compression===3){const out=await inflate(r.bytes(r.data.length-r.p),size);
   if(compression===3)for(let y=0;y<h;y++)for(let x=1;x<w;x++)out[y*w+x]=(out[y*w+x]+out[y*w+x-1])&255;
   return out;
  }
  throw Error('Compressão de canal não suportada.');
 }
 async function decodeLayer(doc,e){
  assert(e.raster&&e.width*e.height<=MAX_PIXELS,'Camada raster acima do limite.');
  const w=e.width,h=e.height,size=w*h,rgba=new Uint8ClampedArray(size*4);
  for(let i=3;i<rgba.length;i+=4)rgba[i]=255;
  for(const c of e.planes){
   if(c.id!==-1&&(c.id<0||c.id>=(doc.mode===1?1:3)))continue;
   const p=await plane(doc,c,w,h);
   if(c.id===-1){for(let i=0;i<size;i++)rgba[i*4+3]=p[i]}
   else if(doc.mode===1){for(let i=0;i<size;i++){const k=i*4;rgba[k]=rgba[k+1]=rgba[k+2]=p[i]}}
   else for(let i=0;i<size;i++)rgba[i*4+c.id]=p[i];
  }
  return {width:w,height:h,rgba};
 }
 // IPV snapshot records observed in user-provided document; validate each record
 // and reconstruct RPNG alternating transparent/opaque runs from a bottom-up atlas.
 function pngInfo(bytes){
  const r=new Reader(bytes);assert(r.u32()===0x89504e47&&r.u32()===0x0d0a1a0a,'PNG de camada inválido.');
  assert(r.u32()===13&&r.ascii(4)==='IHDR','Cabeçalho PNG inválido.');
  const width=r.u32(),height=r.u32();assert(width>0&&height>0&&width*height<=MAX_PIXELS,'PNG de camada grande demais.');
  return {width,height};
 }
 function parseIpv(input){
  const r=new Reader(input);assert(r.data.length<=MAX_FILE,'IPV acima de 64 MiB.');
  let width=0,height=0,merged=null,footer=false,records=0;const layers=new Map(),warnings=[];
  while(r.p<r.data.length){
   assert(++records<=500000,'IPV tem registros demais.');
   const type=r.u32(),length=r.u32(),start=r.p,end=r.section(length);
   assert(end+4<=r.data.length,'Registro IPV truncado.');
   if(records===1){assert(type===0x01000100&&length>=16,'Cabeçalho IPV não reconhecido.');r.skip(8);width=r.u32();height=r.u32();assert(width>0&&height>0&&width*height<=MAX_PIXELS,'IPV acima do limite de 16 MP.')}
   else if(type===0x01000500&&length>=20){
    r.skip(8);const id=r.i32(),encoding=r.u32();
    if(encoding===0){
     r.skip(2);const n=r.u32();assert(n<=end-r.p,'PNG IPV truncado.');const png=r.bytes(n),dim=pngInfo(png);
     if(id===-1&&dim.width===width&&dim.height===height)merged=png;
     else if(id>=0&&dim.width===width&&dim.height===height)layers.set(id,{id,left:0,top:0,width,height,png,atlas:null});
    }else if(encoding===1&&length>=75){
     const method=r.u8();r.skip(1);const n=r.u32(),rbEnd=r.section(n,end);
     if(method===4&&r.ascii(4)==='RPNG'&&r.u32()===45){
      r.skip(1);const variant=r.i32(),dw=r.u32(),dh=r.u32(),w=r.u32(),h=r.u32(),left=r.i32(),bottom=r.i32(),aw=r.u32(),ah=r.u32(),padding=r.u32();r.skip(4);
      assert(dw===width&&dh===height&&w*h<=MAX_PIXELS&&w<=width&&h<=height&&left>=0&&bottom>=0&&left+w<=width&&bottom+h<=height,'Região RPNG inválida.');
      if(id>=0){
       if(!w||!h){layers.set(id,{id,left:0,top:0,width:0,height:0,empty:true})}
       else {
        assert(variant===0||variant===4,'Variante RPNG não reconhecida.');
        const runBytes=r.u32();assert(runBytes%2===0&&runBytes<=rbEnd-r.p,'Sequência RPNG inválida.');const runs=r.bytes(runBytes),pngLen=r.u32();assert(pngLen<=rbEnd-r.p,'Atlas RPNG truncado.');const png=r.bytes(pngLen),dim=pngInfo(png);
        assert(dim.width===aw&&dim.height===ah&&padding<=aw*ah,'Atlas RPNG incompatível.');
        let sum=0,filled=0;const rv=new DataView(runs.buffer,runs.byteOffset,runs.byteLength);
        for(let i=0;i<runs.length;i+=2){const count=rv.getUint16(i);sum+=count;if(i%4===2)filled+=count}
        assert(sum===w*h&&filled===aw*ah-padding,'Contagem RPNG não corresponde à região.');
        layers.set(id,{id,left,top:height-bottom-h,width:w,height:h,png,atlas:{width:aw,height:ah,runs,padding,variant}});
       }
      }
     }else if(id>=0)warnings.push('Codificação de camada IPV não reconhecida.');
    }else if(id>=0)warnings.push('Codificação de camada IPV não reconhecida.');
   }else if(type===0x01000600){footer=true}
   r.seek(end);assert(r.i32()===-(length+8),'Tamanho de registro IPV não confere.');
  }
  assert(footer&&merged,'IPV sem prévia final compatível.');
  assert(layers.size<=MAX_LAYERS,'IPV tem mais de 200 camadas.');
  const list=[...layers.values()].reverse().map((l,i,a)=>({...l,name:'Camada '+(a.length-i),visible:true,opacity:255,blend:'norm',kind:0,depth:0,parent:null,group:false,raster:!l.empty}));
  return {format:'ipv',width,height,layers:list,merged,warnings,version:1,mode:3};
 }
 function decodeIpvAtlas(layer,atlasRgba){
  const {width:w,height:h,atlas}=layer;
  assert(atlas&&atlasRgba.length===atlas.width*atlas.height*4,'Atlas RPNG inválido.');
  const out=new Uint8ClampedArray(w*h*4),rv=new DataView(atlas.runs.buffer,atlas.runs.byteOffset,atlas.runs.byteLength);
  let dest=0,source=0;
  for(let i=0;i<atlas.runs.length;i+=2){
   const count=rv.getUint16(i);assert(dest+count<=w*h,'Run RPNG inválido.');
   if(i%4===2)for(let j=0;j<count;j++){
    const sx=source%atlas.width,sy=atlas.height-1-Math.floor(source/atlas.width),dx=dest%w,dy=h-1-Math.floor(dest/w);
    const si=(sy*atlas.width+sx)*4,di=(dy*w+dx)*4;
    out[di]=atlasRgba[si];out[di+1]=atlasRgba[si+1];out[di+2]=atlasRgba[si+2];out[di+3]=atlasRgba[si+3];source++;dest++;
   }else dest+=count;
  }
  assert(dest===w*h&&source===atlas.width*atlas.height-atlas.padding,'Decodificação RPNG incompleta.');
  return {width:w,height:h,rgba:out};
 }
 function open(input){const bytes=input instanceof Uint8Array?input:new Uint8Array(input);return bytes[0]===0x38&&bytes[1]===0x42?{...parse(bytes),format:'psd'}:parseIpv(bytes)}
 const modes={norm:'source-over',pass:'source-over',mul :'multiply',scrn:'screen',over:'overlay',dark:'darken',lite:'lighten',diff:'difference',smud:'exclusion',hLit:'hard-light',sLit:'soft-light',div :'color-dodge',idiv:'color-burn',hue :'hue',sat :'saturation',colr:'color',lum :'luminosity'};
 const blendMode=key=>modes[key.trim()]||'source-over';
 function visible(layer,byId){let l=layer,depth=0;while(l){if(!l.visible)return false;if(++depth>MAX_LAYERS)return false;l=byId.get(l.parent)}return true}
 return {MAX_FILE,MAX_PIXELS,MAX_DECODE_PIXELS,parse,parseIpv,open,decodeLayer,decodeIpvAtlas,pngInfo,unpack,blendMode,visible};
});
