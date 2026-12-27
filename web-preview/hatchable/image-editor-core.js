/* Pandora image editing model. Original implementation; no reference editor assets. */
(function(root,factory){
 const core=factory();
 if(typeof module==='object'&&module.exports)module.exports=core;
 else root.PandoraImageEditCore=core;
})(typeof globalThis!=='undefined'?globalThis:this,function(){
 'use strict';
 const MAX_PIXELS=16000000,MAX_SIDE=8192;
 const clamp=(x,min,max)=>Math.max(min,Math.min(max,x));
 const copy=o=>JSON.parse(JSON.stringify(o));
 const emptyCrop=()=>({x:0,y:0,w:1,h:1});
 const adjustKeys=['brightness','exposure','contrast','saturation','temperature','tint','gamma','shadows','highlights','whites','blacks','clarity','sharpness','vignette'];
 const defaultAdjust=()=>Object.fromEntries(adjustKeys.map(k=>[k,0]));
 const filters={
  none:{label:'Original',values:{}},mono:{label:'Monocromático',values:{saturation:-100,contrast:17}},
  sepia:{label:'Sépia',values:{saturation:-66,temperature:59,tint:12,contrast:-10}},
  sunset:{label:'Fim de tarde',values:{temperature:42,saturation:24,highlights:-14,shadows:9}},
  cool:{label:'Azul mineral',values:{temperature:-40,saturation:-9,contrast:15}},
  muted:{label:'Suave',values:{saturation:-25,contrast:-22,shadows:20,brightness:5}},
  vivid:{label:'Vibrante',values:{saturation:48,contrast:19,clarity:14}},
  cinema:{label:'Cinema',values:{temperature:-15,contrast:30,shadows:-20,highlights:11,vignette:22}},
  faded:{label:'Analógico',values:{saturation:-21,blacks:23,contrast:-14,gamma:9}},
  gold:{label:'Âmbar',values:{temperature:31,tint:-10,exposure:10,contrast:8}},
  night:{label:'Noite urbana',values:{exposure:-22,temperature:-17,blacks:-23,contrast:25}},
  soft:{label:'Retrato suave',values:{clarity:-23,highlights:-10,shadows:15,temperature:8}}
 };
 function state(){
  return {rotation:0,straighten:0,flipX:false,flipY:false,crop:emptyCrop(),resize:null,
   adjust:defaultAdjust(),filter:'none',filterStrength:100,
   focus:{mode:'none',strength:35,x:.5,y:.5,radius:45,angle:0},
   overlay:{mode:'none',strength:35,blend:'soft-light'},frame:{width:0,color:'#ffffff'},
   layers:[]};
 }
 function cropNormalized(c){
  const w=clamp(Number(c.w)||1,.01,1),h=clamp(Number(c.h)||1,.01,1);
  return {x:clamp(Number(c.x)||0,0,1-w),y:clamp(Number(c.y)||0,0,1-h),w,h};
 }
 function bounds(w,h,degrees){
  const a=degrees*Math.PI/180,cs=Math.abs(Math.cos(a)),sn=Math.abs(Math.sin(a));
  return {width:Math.max(1,Math.round(w*cs+h*sn)),height:Math.max(1,Math.round(w*sn+h*cs))};
 }
 function geometry(w,h,s,full=false){
  const box=bounds(w,h,s.rotation+s.straighten),crop=full?emptyCrop():cropNormalized(s.crop);
  const naturalWidth=Math.max(1,Math.round(box.width*crop.w)),naturalHeight=Math.max(1,Math.round(box.height*crop.h));
  const width=full?naturalWidth:s.resize?.width||naturalWidth,height=full?naturalHeight:s.resize?.height||naturalHeight;
  return {box,crop,width,height,naturalWidth,naturalHeight};
 }
 function safeSize(w,h){
  return Number.isInteger(w)&&Number.isInteger(h)&&w>0&&h>0&&w<=MAX_SIDE&&h<=MAX_SIDE&&w*h<=MAX_PIXELS;
 }
 function limitedSize(w,h){
  const k=Math.min(1,MAX_SIDE/w,MAX_SIDE/h,Math.sqrt(MAX_PIXELS/(w*h)));
  return {width:Math.max(1,Math.floor(w*k)),height:Math.max(1,Math.floor(h*k))};
 }
 function fit(w,h,maxSide=1200,maxPixels=1400000){
  const k=Math.min(1,maxSide/w,maxSide/h,Math.sqrt(maxPixels/(w*h)));
  return {width:Math.max(1,Math.round(w*k)),height:Math.max(1,Math.round(h*k))};
 }
 function ratioCrop(c,w,h,ratio){
  if(!ratio)return cropNormalized(c);
  // Largest crop of the selected aspect inside the transformed image.
  const normalized=ratio*h/w;
  let cw=1,ch=1;if(normalized>1)ch=1/normalized;else cw=normalized;
  const centerX=c.x+c.w/2,centerY=c.y+c.h/2;
  return cropNormalized({x:centerX-cw/2,y:centerY-ch/2,w:cw,h:ch});
 }
 function rotate(s,delta){
  let c=cropNormalized(s.crop);
  const count=((delta/90)%4+4)%4;
  if(Number.isInteger(count))for(let i=0;i<count;i++)c={x:1-c.y-c.h,y:c.x,w:c.h,h:c.w};
  const resize=s.resize&&Number.isInteger(count)&&count%2?{width:s.resize.height,height:s.resize.width}:s.resize;
  return {...s,rotation:((s.rotation+delta)%360+360)%360,crop:c,resize};
 }
 function flip(s,axis){
  // Flips refer to image axes after quarter rotation. Map through rotation to
  // source axes so the visible horizontal/vertical control stays intuitive.
  const rotated=s.rotation%180!==0,sourceAxis=rotated?(axis==='x'?'y':'x'):axis;
  const c=cropNormalized(s.crop);
  if(axis==='x')c.x=1-c.x-c.w;else c.y=1-c.y-c.h;
  return {...s,flipX:sourceAxis==='x'?!s.flipX:s.flipX,flipY:sourceAxis==='y'?!s.flipY:s.flipY,
   straighten:-s.straighten,crop:c};
 }
 function combined(s){
  const p=filters[s.filter]?.values||{},amount=clamp(s.filterStrength,0,100)/100;
  return Object.fromEntries(adjustKeys.map(k=>[k,clamp((s.adjust[k]||0)+(p[k]||0)*amount,-100,100)]));
 }
 function pixels(data,w,h,a){
  if(!adjustKeys.some(k=>a[k]))return data;
  const exposure=Math.pow(2,(a.exposure||0)/50),brightness=(a.brightness||0)*1.25;
  const contrast=Math.pow(2,(a.contrast||0)/100),saturation=1+(a.saturation||0)/100;
  const temp=(a.temperature||0)*.46,tint=(a.tint||0)*.32;
  const gamma=Math.pow(2,-(a.gamma||0)/100),v=(a.vignette||0)/100;
  const shadow=(a.shadows||0)*.8,high=(a.highlights||0)*.8,white=(a.whites||0)*.7,black=(a.blacks||0)*.7;
  const gammaLut=new Float32Array(256);for(let i=0;i<256;i++)gammaLut[i]=Math.pow(i/255,gamma)*255;
  for(let i=0,p=0;i<data.length;i+=4,p++){
   if(!data[i+3])continue;
   let r=data[i],g=data[i+1],b=data[i+2];
   const lum=(r*.2126+g*.7152+b*.0722)/255;
   const tone=shadow*(1-lum)*(1-lum)+high*lum*lum+black*Math.max(0,1-lum*4)+white*Math.max(0,(lum-.75)*4);
   r=((r*exposure+brightness+tone-127.5)*contrast+127.5)+temp+tint*.5;
   g=((g*exposure+brightness+tone-127.5)*contrast+127.5)-tint;
   b=((b*exposure+brightness+tone-127.5)*contrast+127.5)-temp+tint*.5;
   const y=r*.2126+g*.7152+b*.0722;
   r=y+(r-y)*saturation;g=y+(g-y)*saturation;b=y+(b-y)*saturation;
   let edge=1;
   if(v){const xx=((p%w+.5)/w-.5)*2,yy=((Math.floor(p/w)+.5)/h-.5)*2;edge=1-v*.65*clamp((xx*xx+yy*yy-.2)/1.8,0,1)}
   data[i]=gammaLut[clamp(Math.round(r),0,255)]*edge;
   data[i+1]=gammaLut[clamp(Math.round(g),0,255)]*edge;
   data[i+2]=gammaLut[clamp(Math.round(b),0,255)]*edge;
  }
  // Single-channel edge enhancement: a rolling three-row buffer avoids a full second RGBA copy.
  const sharp=(a.sharpness||0)/100,clear=(a.clarity||0)/100;
  if((sharp||clear)&&w>2&&h>2){
   const makeRow=y=>{const row=new Float32Array(w);for(let x=0;x<w;x++){const i=(y*w+x)*4;row[x]=data[i]*.2126+data[i+1]*.7152+data[i+2]*.0722}return row};
   let prev=makeRow(0),row=makeRow(1),next=makeRow(2);
   for(let y=1;y<h-1;y++){
    for(let x=1;x<w-1;x++){
     const i=(y*w+x)*4;if(!data[i+3])continue;
     const edge=row[x]-(row[x-1]+row[x+1]+prev[x]+next[x])/4;
     const change=edge*sharp*1.7+clamp(edge,-25,25)*clear*.62;
     data[i]+=change;data[i+1]+=change;data[i+2]+=change;
    }
    prev=row;row=next;if(y+2<h)next=makeRow(y+2);
   }
  }
  return data;
 }
 function newHistory(first,limit=36){
  let past=[],future=[],current=copy(first);
  return {
   read:()=>current,
   snapshot:()=>({past:copy(past),future:copy(future),current:copy(current)}),
   restore(saved){past=copy(saved.past);future=copy(saved.future);current=copy(saved.current)},
   commit(next){if(JSON.stringify(current)===JSON.stringify(next))return false;past.push(copy(current));if(past.length>limit)past.shift();current=copy(next);future=[];return true},
   undo(){if(!past.length)return false;future.push(copy(current));current=past.pop();return true},
   redo(){if(!future.length)return false;past.push(copy(current));current=future.pop();return true},
   canUndo:()=>!!past.length,canRedo:()=>!!future.length,
  };
 }
 return {MAX_PIXELS,MAX_SIDE,clamp,copy,emptyCrop,defaultAdjust,adjustKeys,filters,state,cropNormalized,bounds,geometry,
  safeSize,limitedSize,fit,ratioCrop,rotate,flip,combined,pixels,newHistory};
});
