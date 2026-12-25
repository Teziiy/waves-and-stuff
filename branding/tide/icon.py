"""The icon: one flat, chunky sheet of sand, and a wave from the mod's own engine running over it.
python branding/tide/icon.py [--save]"""
import sys,os,math
import numpy as np, cv2
from PIL import Image
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','..')); sys.path.insert(0,'branding/tide')
import paint as P
from paint import rgb,ramp,noise
PX=64; S=192; SIDE=4; ROUND=84 # frames in one whole wave
def sand():
    """The game's own sand texture, four blocks by four, read from the Minecraft jar the project builds against"""
    import re,zipfile
    for p in re.split(r'[;\n"]',open('build/test-command.txt').read()):
        if p.endswith('.jar') and 'minecraft' in p.lower():
            z=zipfile.ZipFile(p); n='assets/minecraft/textures/block/sand.png'
            if n in z.namelist(): return np.tile(np.asarray(Image.open(z.open(n)).convert('RGB'),float),(PX//16,PX//16,1))
    raise SystemExit('Run ./gradlew testCommand first')
def clip(up=9,foam=1.6,name='icon'): # where the foam thins out most evenly
    w=4+SIDE*2; rows=[''.join('~' if r>=up+7.2-(x-SIDE)*.55 else '.' for x in range(w)) for r in range(up+14)]
    sea=np.array([[c=='~' for c in q] for q in rows]).repeat(16,0).repeat(16,1)
    cells,_=P.simulate(name,rows,ROUND+6,9.0/ROUND,6.0,['spillDistance=8','waveHeight=1.35',f'foam={foam}'])
    # How far each spot is from dry sand, judged on the whole beach. From the icon's own square alone, the colour of all
    # the water snaps the moment the last sand leaves the picture.
    cut=(slice(up*16+16,up*16+16+PX),slice(SIDE*16,SIDE*16+PX)); far=[]
    for c in cells:
        wet=(((c&15)>0)|sea).astype(np.uint8); far.append(cv2.distanceTransform(wet,cv2.DIST_L2,5)[cut])
    return cells[(slice(None),)+cut],np.stack(far)
base=sand()
def draw(c,d,before,t):
    v=c&15; wet=v>0; foam=v>2; damp=(c>>4)/15.0; y,x=np.mgrid[0:PX,0:PX]
    img=base*(1-damp[...,None]*np.array([.09,.11,.15]))
    # The wave stands on the sand: a shadow ahead of it
    for k,s in((3,.80),(1,.74)): m=np.roll(np.roll(wet,-k,0),-k//2,1)&~wet; m[-k:]=False; img[m]=(base*(1-damp[...,None]*np.array([.09,.11,.15])))[m]*np.array([s,s*.94,s*.86])
    k=np.sin(x/5+t+1.6*np.sin(y/4+t))+np.sin(y/3.6-t+1.7*np.sin(x/6-t)); light=np.abs(k)<.2
    col=ramp(np.clip(d/46,0,.999),'7FEBDD','55DDD6','31CBD0','1DB6C6','129FB8','0E8AAA'); col[light]=np.clip(col[light]*1.0+[34,30,24],0,255)
    img[wet]=col[wet]
    grow=wet.mean()>before; lip=wet&(d<(4.2+1.2*np.sin(x/4.0+t) if grow else 1.6)); f=foam|lip
    under=np.roll(f,(1,0),(0,1))&wet&~f; img[under]=img[under]*.80
    img[f]=[255,255,255]; edge=f&~np.roll(f,-1,0)&wet; img[edge]=rgb('D3F3F5')
    return np.clip(img,0,255).astype(np.uint8)
def frames(*where):
    """Every frame shown for the same time and none skipped where foam moves, or it stutters"""
    c,far=clip(*where); wet=[(x&15>0).mean() for x in c]; white=[((x&15)>2).mean() for x in c]
    keep=[i for i in range(ROUND) if not((wet[i]>.995 and white[i]<.012 or wet[i]<.004) and i%2)]
    first=min(keep,key=lambda i:abs(wet[i]-.62)+(9 if i and wet[i]<wet[i-1] else 0)); n=keep.index(first); keep=keep[n:]+keep[:n]
    out=[]
    for k,i in enumerate(keep):
        # The light goes round once: any faster and its thin lines flash
        t=k*2*math.pi/len(keep); a=draw(c[i],far[i],wet[i-1] if i else 0,t)
        if i<6: q=(i+1)/7; a=(a*q+draw(c[ROUND+i],far[ROUND+i],wet[ROUND+i-1],t)*(1-q)).astype(np.uint8)
        out.append(a)
    return out,[wet[i] for i in keep]
if __name__=='__main__':
    a,w=frames(); big=[Image.fromarray(x).resize((S,S),Image.NEAREST) for x in a]; print(len(big),'frames',[int(x*100) for x in w])
    if '--save' in sys.argv:
        o=Image.new('RGB',(S,S*len(big))); [o.paste(x,(0,i*S)) for i,x in enumerate(big)]; pal=o.quantize(40,method=Image.MEDIANCUT,dither=Image.Dither.NONE)
        q=[x.quantize(palette=pal,dither=Image.Dither.NONE) for x in big]
        q[0].save('branding/icon.gif',save_all=True,append_images=q[1:],duration=70,loop=0,optimize=True,disposal=1); big[0].save('branding/icon.png'); print(os.path.getsize('branding/icon.gif')/1024,'KB')
    s=Image.new('RGB',(9*172,2*172+100),(30,30,34))
    for i,k in enumerate(np.linspace(0,len(big)-1,18).astype(int)): s.paste(big[k].resize((170,170),Image.NEAREST),(i%9*172,i//9*172))
    for i in range(6):
        x=0
        for q in (96,64,48,32): s.paste(big[[0,3,6,18,26,30][i]%len(big)].resize((q,q),Image.LANCZOS),(i*258+x,346)); x+=q+4
    s.save('run-test/film/icon.png')
