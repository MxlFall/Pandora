/* Small synthetic, original PSD and IPV test documents. No user artwork. */
const zlib=require('node:zlib');
const b=(...parts)=>Buffer.concat(parts.map(p=>Buffer.isBuffer(p)?p:Buffer.from(p)));
const u8=n=>Buffer.from([n&255]);
const u16=n=>{const a=Buffer.alloc(2);a.writeUInt16BE(n&65535);return a};
const u32=n=>{const a=Buffer.alloc(4);a.writeUInt32BE(n>>>0);return a};
function crc32(data){let n=0xffffffff;for(const x of data){n^=x;for(let i=0;i<8;i++)n=(n>>>1)^((n&1)?0xedb88320:0)}return (n^0xffffffff)>>>0}
function png(w,h,rgba){
 const chunk=(name,data)=>{const t=b(name,data);return b(u32(data.length),t,u32(crc32(t)))};
 const rows=[];for(let y=0;y<h;y++)rows.push(b([0],rgba.subarray(y*w*4,(y+1)*w*4)));
 return b([137,80,78,71,13,10,26,10],chunk('IHDR',b(u32(w),u32(h),[8,6,0,0,0])),chunk('IDAT',zlib.deflateSync(b(...rows))),chunk('IEND',Buffer.alloc(0)))
}
function psd(){
 const layers=[{name:'Superior',rgba:[0,0,255,255]},{name:'Inferior',rgba:[255,0,0,255]}];
 const records=[],planes=[];
 for(const l of layers){
  const name=Buffer.from(l.name),padding=(4-(name.length+1)%4)%4,extra=b(u32(0),u32(0),u8(name.length),name,Buffer.alloc(padding));
  const channels=[0,1,2,-1].map((id,i)=>{planes.push(b(u16(0),Buffer.alloc(4,l.rgba[i])));return b(u16(id),u32(6))});
  records.push(b(u32(0),u32(0),u32(2),u32(2),u16(4),...channels,'8BIM','norm',[255,0,0,0],u32(extra.length),extra))
 }
 const entries=b(u16(2),...records,...planes),section=b(u32(entries.length),entries,u32(0));
 return b('8BPS',u16(1),Buffer.alloc(6),u16(4),u32(2),u32(2),u16(8),u16(3),u32(0),u32(0),u32(section.length),section,u16(0),Buffer.alloc(4),Buffer.alloc(4),Buffer.alloc(4,255),Buffer.alloc(4,255))
}
function ipv(){
 const record=(type,payload)=>b(u32(type),u32(payload.length),payload,u32(-(payload.length+8)));
 const color=(r,g,bl,a,n)=>b(...Array.from({length:n},()=>[r,g,bl,a]));
 const makeLayer=(id,left,bottom,w,h,runs,pix,pw,ph,padding)=>{
  const header=b([0],...([0,2,2,w,h,left,bottom,pw,ph,padding,0].map(u32)));
  const data=png(pw,ph,pix),runData=b(...runs.map(u16)),rp=b('RPNG',u32(header.length),header,u32(runData.length),runData,u32(data.length),data);
  return record(0x01000500,b(Buffer.alloc(8),u32(id),u32(1),[4,0],u32(rp.length),rp))
 };
 const back=makeLayer(0,0,0,2,2,[0,4],color(255,0,0,255,4),2,2,0);
 // 1 pixel in top-left of a 2x2 region; scanning bottom-up skips first two.
 const top=makeLayer(1,0,0,2,2,[2,1,1,0],color(0,0,255,255,1),1,1,0);
 const merged=png(2,2,b([0,0,255,255],color(255,0,0,255,3)));
 return b(record(0x01000100,b(Buffer.alloc(8),u32(2),u32(2))),back,top,record(0x01000500,b(Buffer.alloc(8),u32(-1),u32(0),[0,0],u32(merged.length),merged)),record(0x01000600,Buffer.alloc(0)))
}
module.exports={psd,ipv,png};
