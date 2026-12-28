#!/usr/bin/env python3
"""Original, tiny fixtures only: no game assets, recordings or external downloads."""
import pathlib, sys, struct, pickle, zlib, subprocess, tempfile, shutil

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
with tempfile.TemporaryDirectory() as tmp:
    ps=pathlib.Path(tmp)/'fixture.ps'
    subprocess.run(['ffmpeg','-nostdin','-hide_banner','-loglevel','error','-y','-f','lavfi','-i','testsrc2=size=144x96:rate=25','-t','0.5','-an','-c:v','libx264','-threads','1','-f','mpeg',str(ps)],check=True)
    raw=ps.read_bytes()
    put('ICON1.PMF',b'PSMF0015'+struct.pack('>II',2048,len(raw))+bytes(2048-16)+raw)
    # Validate real ATRAC3 decoder and synthetic PSMF on the host before Android runs.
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
