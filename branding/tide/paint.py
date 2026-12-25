"""Headers: the mod's wave engine washing round block letters. python branding/tide/paint.py [name ...]"""
import sys,os,subprocess,struct,glob,math
import numpy as np
from PIL import Image
from concurrent.futures import ThreadPoolExecutor
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','..')); sys.path.insert(0,'branding/tide')
from letters import word,spans
J=(os.environ.get('JAVA_HOME') or sorted(glob.glob(os.path.expanduser('~/.jdks/jdk-25*')))[0])+'/bin/java'

def noise(h,w,cell,seed):
    r=np.random.default_rng(seed).random((h//cell+2,w//cell+2)); y,x=np.mgrid[0:h,0:w]/cell; i,j=y.astype(int),x.astype(int); f,g=y-i,x-j; f=f*f*(3-2*f); g=g*g*(3-2*g)
    return (r[i,j]*(1-g)+r[i,j+1]*g)*(1-f)+(r[i+1,j]*(1-g)+r[i+1,j+1]*g)*f
def rgb(h): return np.array([int(h[i:i+2],16) for i in(0,2,4)],float)
def ramp(v,*c):
    c=[rgb(k) for k in c]; i=np.clip((v*len(c)).astype(int),0,len(c)-1); return np.array(c)[i]

def material(kind,seed=1):
    """A 16 by 16 block face, drawn here (no game textures)"""
    r=np.random.default_rng(seed); n=r.random((16,16)); y,x=np.mgrid[0:16,0:16]
    if kind=='coral': t=ramp(n*.8+.1,'F0692A','F57C33','FF9040','FFA552')
    elif kind=='teal': t=ramp(n*.8+.1,'0E7F8C','14939C','1CA8AC','2CBDBB')
    elif kind=='gold': t=ramp(n*.8+.1,'E8A92E','F4BC40','FFCE58','FFDF80')
    elif kind=='foam': t=ramp(n*.8+.1,'DDEBEE','EAF5F6','F6FCFC','FFFFFF')
    elif kind=='navy': t=ramp(n*.8+.1,'16305E','1C3C73','234987','2B579B')
    elif kind=='pond': t=ramp((np.sin(x/2.5+y/5)+1)/2*.7+n*.3,'3E6FD0','4B7FE0','5B90EC','74A5F5')
    elif kind=='brick':
        t=ramp(n,'7B7F88','858A94','9096A0'); m=(y%8==7)|((x+(y//8)*8)%16==15); t[m]=rgb('565A63'); t[(y%8==0)&~m]+=14
    elif kind=='castle':
        t=ramp(n,'DDB667','E6C277','EFCF88'); m=(y%8==7)|((x+(y//8)*8)%16==15); t[m]=rgb('B68B45'); t[(y%8==0)&~m]+=12
    elif kind=='moss':
        t=ramp(n,'767C79','868C88','959B96'); t[n>.62]=rgb('5D8A45'); t[n>.86]=rgb('74A354')
    else: raise ValueError(kind)
    return t

def simulate(name,rows,frames,step,start,opts,at='build/tide'):
    os.makedirs('build/tide-maps',exist_ok=True); p=f'build/tide-maps/{name}'; open(p+'.map','w').write('\n'.join(rows))
    subprocess.run([J,'-cp',at+';'+open(at+'/cp.txt').read().strip() if os.name=='nt' else at+':'+open(at+'/cp.txt').read().strip(),'dev.wavesandstuff.Tide',p+'.map',p+'.bin',str(frames),str(step),str(start)]+opts,check=True)
    b=open(p+'.bin','rb').read(); w,h,f=struct.unpack('>iii',b[:12]); a=np.frombuffer(b,np.uint8,offset=12).reshape(f,-1)
    return a[:,:w*h].reshape(f,h,w),a[:,w*h:].reshape(f,h//8,w//8)

LIFT=11; FLAT=False
def paint(cells,swell,rows,mats,t,cache={}):
    """One frame, a pixel a sixteenth of a block. mats: (row, column) to a material"""
    h,w=cells.shape; key=(h,w,id(rows))
    if key not in cache:
        cache.clear()
        grain=np.random.default_rng(3).random((h,w))*.55+noise(h,w,5,4)*.3+noise(h,w,40,5)*.15
        sand=ramp(grain,'DDBB78','E5C686','ECD095','F2DAA6')
        if FLAT: # a flat sheet of sand, its grains two pixels wide
            r=np.random.default_rng(11); q=r.random((h//2+1,w//2+1)); q=(q*.8+noise(h//2+1,w//2+1,4,5)*.2).repeat(2,0).repeat(2,1)[:h,:w]
            sand=ramp((q-.08)/.86,'D9BC83','E2C790','E6CD98','EAD3A0','EED9AA','F5E5BD')
        sea=np.array([[c=='~' for c in r.ljust(w//16,'.')] for r in rows]).repeat(16,0).repeat(16,1)
        block=np.array([[c not in '~.' for c in r.ljust(w//16,'.')] for r in rows]).repeat(16,0).repeat(16,1)
        # Distance out to sea, for the colour of the water
        d=np.zeros((h,w)); run=np.zeros(w)
        for y in range(h): run=np.where(sea[y],run+1,0); d[y]=run
        top=np.zeros((h,w,3)); 
        for r,row in enumerate(rows):
            for c,ch in enumerate(row):
                if ch not in '~.': top[r*16:r*16+16,c*16:c*16+16]=mats(r,c)
        # Bevelled where the letter ends
        for dy,dx,k in((1,0,34),(0,1,22),(-1,0,-26),(0,-1,-16)):
            for q in(1,2):
                n=np.roll(block,(dy*q,dx*q),(0,1)); top[block&~n]+=k*(1.0 if q==1 else .45)
        shade=np.zeros((h,w))
        for i in range(1,17): shade=np.maximum(shade,np.roll(np.roll(block,i,0),int(i*.7),1)*(1.0))
        side=np.zeros_like(top)
        for r in range(len(rows)):
            for c in range(w//16): side[r*16:r*16+16,c*16:c*16+16]=top[r*16:r*16+16,c*16:c*16+16].mean((0,1))*.75+top[r*16+8,c*16:c*16+16].repeat(1,0)[None]*.25
        cache[key]=(sand,sea,block,d,np.clip(top,0,255),np.clip(side,0,255),shade&~block if shade.dtype==bool else shade*(~block))
    sand,sea,block,d,top,side,shade=cache[key]
    v=cells&15; damp=(cells>>4)/15.0
    y,x=np.mgrid[0:h,0:w]
    img=sand*(1-damp[...,None]*np.array([.22,.27,.34]))
    # Caustics drifting over the bottom
    k=np.sin(x/7+t+1.8*np.sin(y/6+t))+np.sin(y/5-t+1.8*np.sin(x/9-t)); k=np.clip(1-np.abs(k)*3.2,0,1)[...,None]
    up=np.asarray(Image.fromarray(swell).resize((w,h),Image.BILINEAR),float)/200
    slope=np.clip((np.roll(up,-2,0)-np.roll(up,2,0))*4.2,-1,1)[...,None]
    deep=np.clip(d/70,0,1)[...,None]
    water=(1-deep)*rgb('4FD8CB')+deep*rgb('1590A8'); water=water+k*30-slope*62+up[...,None]*40
    img=np.where(sea[...,None],water,img)
    sheet=(v>0)&~sea&~block; img=np.where(sheet[...,None],img*np.array([.38,.58,.63])+rgb('43D3F0')*.46+k*24,img)
    # A thin bright lip along the water's edge, and its shadow on the sand
    wet=(v>0)|sea; lip=sheet&~(np.roll(wet,1,0)&np.roll(wet,-1,0)&np.roll(wet,1,1)&np.roll(wet,-1,1)|block); img[lip]=img[lip]*.35+255*.65
    img=img*(1-shade[...,None]*np.array([.42,.36,.28]))
    a=np.clip((v.astype(int)-1)/4,0,1)[...,None]*.97; f=v>1; under=np.roll(f,(2,1),(0,1))&~f&~block; img[under]*=.86
    img=img*(1-a*(~block[...,None]))+(np.array([253,255,255])*(1-.16*shade[...,None]))*a*(~block[...,None])
    # The letters stand up out of the beach: sides, then tops shifted towards the back
    face=top.copy(); out=img
    for i in range(LIFT): 
        s=np.roll(block,-i,0); col=np.roll(side,-i,0); out=np.where(s[...,None],col*(.52+.18*i/LIFT),out)
    s=np.roll(block,-LIFT,0); out=np.where(s[...,None],np.roll(top,-LIFT,0),out)
    return np.clip(out,0,255).astype(np.uint8)

def beach(text,wide=54,lines=11,at=2,sea=8,wave=0.7,seed=1):
    g=word(text); x0=(wide-len(g[0]))//2; assert x0>=1,(text,len(g[0]))
    rows=[]
    for r in range(lines):
        line=''
        for x in range(wide):
            c='~' if r>=sea+wave*math.sin(x/5.3+seed)+.5*math.sin(x/2.9+seed*2) else '.'
            if at<=r<at+5 and x0<=x<x0+len(g[0]) and g[r-at][x-x0]=='#': c='#'
            line+=c
        rows.append(line)
    return rows,x0

HEADERS={ # name: (text, a material for each letter in turn)
 'roll':('LOW TIDE',['teal','teal','teal','teal','gold','gold','gold','gold']),
 'feet':('AT YOUR FEET',['gold']*8+['foam']*4),
 'hit':('HIT & FOAM',['brick','brick','brick','brick','gold','foam','foam','foam','foam','foam']),
 'build':('BUILD ON IT',['castle','castle','castle','castle','castle','castle','coral']),
 'ocean':('OCEAN ONLY',['teal']*5+['foam']+['pond']*4),
 'shaders':('SHADERS',['navy','navy','navy','coral','gold','gold','gold']),
 'settings':('CALM OR WILD',['pond','pond','pond','pond','foam','foam','foam','foam','coral','coral','coral','coral']),
 'coast':('ANY COAST',['pond','pond','pond','foam','foam','coral','gold','teal','teal']),
 'speed':('SAME SPEED',['coral']*4+['foam']+['gold']*5),
 'get':('JUMP IN',['coral','coral','coral','coral','foam','teal','teal']),
}
SIZE=(804,165)
def shape(w,h,R=20):
    """Rounded in steps, like the clips"""
    y,x=np.mgrid[0:h//4+1,0:w//4+1]; r=R/4; qx=np.maximum(np.abs(x-(w/4-1)/2)-(w/8-r),0); qy=np.maximum(np.abs(y-(h/4-1)/2)-(h/8-r),0)
    return ((np.hypot(qx,qy)<r).repeat(4,0).repeat(4,1)[:h,:w]*255).astype(np.uint8)
def make(name,frames=None,n=90):
    text,m=HEADERS[name]; seed=sum(map(ord,name))%17
    wide=max(54,len(word(text)[0])+4); rows,x0=beach(text,wide,lines=max(11,round(wide*220/1072)),seed=seed); sp=spans(text)
    def mats(r,c):
        for i,(ch,x,w) in enumerate(sp):
            if x<=c-x0<x+w: return material(m[i%len(m)],7+(r*31+c*17)%5)
        return material(m[0])
    # The loop is joined while the sea is quiet, just before a wave: blending two waves' foam would flicker
    cells,swell=simulate(name,rows,n+8,9.0/n,5.2,['spillDistance=9','waveHeight=0.9'])
    mask=Image.fromarray(shape(*SIZE)); out=[]
    for i in (range(n) if frames is None else frames):
        a=paint(cells[i],swell[i],rows,mats,i*2*math.pi/n*2)
        if i<8: k=(i+1)/9; a=(a*k+paint(cells[n+i],swell[n+i],rows,mats,i*2*math.pi/n*2)*(1-k)).astype(np.uint8)
        h=round(a.shape[1]*SIZE[1]/SIZE[0]); top=max(0,min(5,a.shape[0]-LIFT-h))
        im=Image.fromarray(a[top:top+h]); im=im.resize((im.width*2,im.height*2),Image.NEAREST).resize(SIZE,Image.LANCZOS).convert('RGBA'); im.putalpha(mask); out.append(im)
    return out
if __name__=='__main__':
    save='--save' in sys.argv; names=[a for a in sys.argv[1:] if a[0]!='-'] or list(HEADERS)
    for name in names:
        if save:
            n=120; fr=make(name,n=n); os.makedirs('branding/page',exist_ok=True); o=f'branding/page/head-{name}.webp'
            fr[0].save(o,save_all=True,append_images=fr[1:],duration=9000//n,loop=0,quality=28,kmin=0,kmax=1,method=6,alpha_quality=50); print(name,os.path.getsize(o)//1024,'KB',flush=True)
        else:
            fr=make(name,[30,70,82,2]); s=Image.new('RGB',(1072,224),(13,17,23))
            for i,im in enumerate(fr): im=im.resize((534,110),Image.LANCZOS); s.paste(im,((i%2)*538,i//2*113),im)
            s.save(f'run-test/film/header_{name}.png')
