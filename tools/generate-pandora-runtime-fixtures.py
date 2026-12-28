#!/usr/bin/env python3
"""Original, tiny fixtures only: no game assets, recordings or external downloads."""
import pathlib, sys, struct, pickle, zlib, subprocess, tempfile, shutil, base64, hashlib, zipfile, lzma, tarfile, io

dest=pathlib.Path(sys.argv[1]); dest.mkdir(parents=True, exist_ok=True)
def put(name,data): (dest/name).write_bytes(data)
def chunk(name,data): return name+struct.pack('<I',len(data))+data+(b'\0' if len(data)%2 else b'')
# Two independent silent ATRAC3 channel units, with zero coded spectral coefficients.
# RIFF tag 0x0270, stereo, 44100 Hz; 12 frames decode to silent PCM.
align=384
fmt=struct.pack('<HHIIHHH',0x270,2,44100,44100*align//1024,align,0,14)+struct.pack('<HIHHHH',1,1024,0,0,1,0)
data=(bytes([0xa0])+bytes(191))*2*12
body=b'WAVE'+chunk(b'fmt ',fmt)+chunk(b'data',data)
put('SND0.AT3',b'RIFF'+struct.pack('<I',len(body))+body)
# Original 144x96 testsrc2 pattern generated offline with FFmpeg/libx264;
# checked in as base64 so CI does not need a host FFmpeg installation.
raw=base64.b64decode((pathlib.Path(__file__).resolve().parent/'fixtures/synthetic-psmf.b64').read_bytes())
assert raw.startswith(b'PSMF0015') and hashlib.sha256(raw).hexdigest()=='c147e6971f41f2ac400cc16a773007452210053bcb5e5676c772c0b156c6ea8a'
put('ICON1.PMF',raw)
if shutil.which('ffmpeg'):
    for name in ('SND0.AT3','ICON1.PMF'):
        subprocess.run(['ffmpeg','-nostdin','-v','error','-xerror','-i',str(dest/name),'-f','null','-'],check=True)
title=b'Pandora fixture\0'; keys=b'TITLE\0\0\0'
psf=struct.pack('<4sIIII',b'\0PSF',0x101,36,36+len(keys),1)+struct.pack('<HHIII',0,0x0204,len(title),len(title),0)+keys+title
put('PARAM.SFO',psf)
put('MODULE.PRX',b'~PSP'+bytes(64))
put('DATA.BIN',b'Pandora format fixture\n')
for version in (2,3):
    key=0x12345678 if version==3 else 0
    def header(off):
        return (f'RPA-{version}.0 {off:016x}'+(f' {key:08x}' if version==3 else '')+'\n').encode()
    start=len(header(0)); payload=b'ello Pandora!'
    index={'script/test.txt':[(start^key,len(payload)^key,b'H')] if version==3 else [(start,len(payload))]}
    put(f'fixture{version}.rpa',header(start+len(payload))+payload+zlib.compress(pickle.dumps(index,protocol=4)))
# Use a conventional ISO9660 formatter on CI; the resulting images are generated from the bytes above.
with tempfile.TemporaryDirectory() as tmp:
    root=pathlib.Path(tmp)/'root'; game=root/'PSP_GAME'; game.mkdir(parents=True)
    for n in ('SND0.AT3','ICON1.PMF','PARAM.SFO','MODULE.PRX','DATA.BIN'):
        shutil.copyfile(dest/n,game/n)
    exe=shutil.which('genisoimage') or shutil.which('mkisofs')
    if not exe:
        if '--host-only' in sys.argv: sys.exit(0)
        raise RuntimeError('genisoimage is needed for ISO fixtures')
    for name,opts in [('psp.iso',[]),('joliet.iso',['-J']),('rock-ridge.iso',['-R'])]:
        if name=='joliet.iso': (game/'Nome com acento é.txt').write_text('Joliet test',encoding='utf-8')
        elif name=='rock-ridge.iso': (game/'Nome com acento é.txt').write_text('Rock Ridge test',encoding='utf-8')
        subprocess.run([exe,'-quiet','-input-charset','utf-8',*opts,'-o',str(dest/name),str(root)],check=True)

# CISO v1 generated from a conventional PSP-style ISO, with raw and DEFLATE blocks.
data=(dest/'psp.iso').read_bytes(); blocksize=2048; shift=2
blocks=[data[i:i+blocksize] for i in range(0,len(data),blocksize)]
header=struct.pack('<4sIQIBB2x',b'CISO',24,len(data),blocksize,1,shift)
image=bytearray(header+bytes((len(blocks)+1)*4)); indexes=[]
for i,block in enumerate(blocks):
    image.extend(bytes((-len(image))%(1<<shift)))
    raw=i%3==0; indexes.append((len(image)>>shift)|(0x80000000 if raw else 0))
    encoder=zlib.compressobj(9,zlib.DEFLATED,-15)
    image.extend(block if raw else encoder.compress(block)+encoder.flush())
image.extend(bytes((-len(image))%(1<<shift)));indexes.append(len(image)>>shift)
struct.pack_into('<'+'I'*len(indexes),image,24,*indexes)
put('psp.cso',image)
bad=bytearray(image);struct.pack_into('<I',bad,24+16*4,0);put('bad.cso',bad)
# PBP: original SFO and opaque raw sections, no executables or copyrighted assets.
sections=[(dest/'PARAM.SFO').read_bytes(),b'',b'',b'',b'',b'',b'',b'original synthetic PSAR']
offsets=[];pos=40
for payload in sections:offsets.append(pos);pos+=len(payload)
put('EBOOT.PBP',struct.pack('<4sI8I',b'\0PBP',0x10000,*offsets)+b''.join(sections))
# Java archive packages are ordinary ZIPs, never executed by Pandora.
for ext in ('jar','war'):
    with zipfile.ZipFile(dest/('sample.'+ext),'w',compression=zipfile.ZIP_DEFLATED) as archive:
        archive.writestr('META-INF/fixture.txt',b'Pandora ZIP package')
put('note.txt.lzma',lzma.compress(b'Pandora LZMA fixture',format=lzma.FORMAT_ALONE))
tar=io.BytesIO()
with tarfile.open(fileobj=tar,mode='w') as archive:
    payload=b'Pandora TAR LZMA fixture';info=tarfile.TarInfo('dir/note.txt');info.size=len(payload)
    archive.addfile(info,io.BytesIO(payload))
put('sample.v1.tar.lzma',lzma.compress(tar.getvalue(),format=lzma.FORMAT_ALONE))
# RPA 3.0 with contiguous and split fragments, including an empty optional prefix.
key=0x43215678
def header(off):return f'RPA-3.0 {off:016x} {key:08x}\n'.encode()
start=len(header(0)); payload=b'ellworld'
index={'split/test.txt':[(start^key,3^key,b'H'),((start+3)^key,5^key,None)]}
put('split.rpa',header(start+len(payload))+payload+zlib.compress(pickle.dumps(index,protocol=4)))
