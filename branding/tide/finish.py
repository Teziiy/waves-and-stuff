"""Grades, loops, frames and labels the footage. python branding/tide/finish.py [--sheet] name ...
Clips are listed in clips.py; frames come from run-test/film/<script>/film/<shot>/."""
import sys,os,glob,math
import numpy as np, cv2
from PIL import Image
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','..')); sys.path.insert(0,'branding/tide')
from letters import word
from concurrent.futures import ThreadPoolExecutor

def grade(a,look):
    """a: float rgb 0-1. Contrast, colour, bloom and a soft vignette"""
    L=dict(black=.0,white=1.,gamma=1.,contrast=.25,sat=1.2,warm=.03,bloom=.35,at=.78,vignette=.28,clear=0.); L.update(look)
    if L['clear']: # take some of the noon haze off: local contrast
        g=a.mean(2); b=cv2.GaussianBlur(g,(0,0),a.shape[1]/24); a=a+(g-b)[...,None]*L['clear']
    a=np.clip((a-L['black'])/(L['white']-L['black']),0,1)**L['gamma']
    a=a*(1-L['contrast'])+(a*a*(3-2*a))*L['contrast']
    y=(a@np.array([.3,.59,.11],np.float32))[...,None]
    a=y+(a-y)*(L['sat']+.15*(1-np.abs(2*y-1)))
    a=a+L['warm']*np.array([1,.25,-.9],np.float32)*(y-.35)
    h=np.clip(a-L['at'],0,1); s=a.shape[1]/90; g=cv2.GaussianBlur(h,(0,0),s)+.7*cv2.GaussianBlur(h,(0,0),s*3.2)
    a=1-(1-np.clip(a,0,1))*(1-np.clip(g*L['bloom']*2,0,1))
    h,w=a.shape[:2]; yy,xx=np.mgrid[0:h,0:w].astype(np.float32); r=((xx/w-.5)**2+(yy/h-.5)**2)*2
    return np.clip(a*(1-L['vignette']*r[...,None]**1.1*1.6),0,1)

def crop(im,size,zoom=1.,cx=.5,cy=.5):
    w,h=size; W,H=im.size; k=min(W/w,H/h)/zoom; cw,ch=w*k,h*k; x=(W-cw)*cx; y=(H-ch)*cy
    return im.resize(size,Image.LANCZOS,box=(x,y,x+cw,y+ch))

INK=np.array([9,42,61],np.float32)/255
def label(text,scale,fill,ink=INK):
    """Block lettering with its own thickness and outline; returns rgba"""
    g=np.array([[c=='#' for c in r] for r in word(text)]); m=g.repeat(scale,0).repeat(scale,1); d=max(1,scale//2+1); o=max(2,scale//2+1)
    H,W=m.shape[0]+d+2*o,m.shape[1]+2*o; out=np.zeros((H,W,4),np.float32); body=np.zeros((H,W),bool); body[o:o+m.shape[0],o:o+m.shape[1]]=m
    side=body.copy()
    for i in range(1,d+1): side|=np.roll(body,i,0)
    line=cv2.dilate(side.astype(np.uint8),np.ones((2*o-1,2*o-1),np.uint8))>0
    f=np.array(fill,np.float32)/255; out[line]=[*ink,1]; out[side]=[*(f*.62),1]; ramp=np.linspace(1.06,.94,H)[:,None,None]
    out[body]=[*f,1]; out[...,:3]=np.clip(np.where(body[...,None],out[...,:3]*ramp,out[...,:3]),0,1)
    return out
def put(a,l,x,y):
    h,w=l.shape[:2]; v=a[y:y+h,x:x+w]; v[...,:3]=v[...,:3]*(1-l[...,3:])+l[...,:3]*l[...,3:]; v[...,3]=np.maximum(v[...,3],l[...,3])

TEAL=np.array([[21,144,168],[54,196,198],[95,224,218]],np.float32)/255
def frame(w,h,t,px=3):
    """A strip of sea round the picture, its foam edge lapping inwards. t: 0-1 round the loop. rgba, and the clip's own shape"""
    W,H=w//px+1,h//px+1; y,x=np.mgrid[0:H,0:W].astype(np.float32); R=26/px
    qx=np.abs(x-(W-2)/2)-(w/px/2-R); qy=np.abs(y-(H-2)/2)-(h/px/2-R)
    d=-(np.hypot(np.maximum(qx,0),np.maximum(qy,0))+np.minimum(np.maximum(qx,qy),0)-R) # inside, in pixels
    a=np.arctan2(y-H/2,(x-W/2)*H/W); s=(x+y*1.7)
    p=2*math.pi
    edge=2.6+.9*np.sin(s/9+p*t)+.7*np.sin(s/5.3-2*p*t+1)+.8*np.sin(p*t*2+a*2)
    out=np.zeros((H,W,4),np.float32); inside=d>.4
    sea=inside&(d<edge); k=np.clip(((np.sin(s/4+p*t*2)+1)*1.2+d*.25).astype(int),0,2)
    out[sea]=np.concatenate([TEAL[k],np.ones((H,W,1),np.float32)],2)[sea]
    foam=inside&(d>=edge)&(d<edge+1.05+.5*np.sin(s/3.1+p*t)); out[foam]=[.98,1,1,1]
    shadow=inside&(d>=edge)&~foam&(d<edge+2.4); out[shadow]=[*INK,.22]
    big=lambda m:np.repeat(np.repeat(m,px,0),px,1)[:h,:w]
    return big(out),big(inside)

def sequence(c):
    f=[]
    for s in c['src']:
        script,shot=s.split('/')[:2]; q=sorted(glob.glob(f'run-test/film/{script}/film/{shot}/*.png')); r=s.split('/')[2:]
        if r: i,j=map(int,r[0].split('-')); q=q[i:j]
        f+=q
    return f
def build(name,c,only=None):
    # Real time is 1.3333 ticks a frame at 67 ms. Slow motion: 0.6667, half speed
    size=c['size']; w,h=size; f=sequence(c); step=c.get('step',1); f=f[::step]; blur=c.get('blur',1); f=[f[i:i+blur] for i in range(0,len(f),blur)]; fade=c.get('fade',0); n=len(f)-fade
    look=c.get('look',{}); cr=c.get('crop',{}); B=c.get('second') and sequence(dict(src=c['second']))[::step]; S=c.get('stack') and [[q] for q in sequence(dict(src=c['stack']))[::step]]; part=(w,h//2) if S else size
    def read(p,l=look): # the shutter stays open for three quarters of the time
        p=[p] if isinstance(p,str) else p[:max(1,len(p)*3//4)]
        return grade(sum((np.asarray(crop(Image.open(q).convert('RGB'),part,**cr),np.float32)/255)**2.2 for q in p).__truediv__(len(p))**(1/2.2),l)
    labels=[]
    if c.get('title'): l=label(c['title'],c.get('scale',4),(255,253,244)); labels.append((l,22,h-22-l.shape[0]))
    if c.get('badge'): l=label(c['badge'],max(2,c.get('scale',4)-1),(255,144,64)); labels.append((l,22 if c.get('left') else w-22-l.shape[1],22))
    def one(i):
        a=read(f[i])
        if fade and i<fade: # the tail melts into the head, so the loop has no seam
            k=(i+1)/(fade+1); a=a*k+read(f[n+i])*(1-k)
        if S: # two takes, one above the other
            b=read(S[i])
            if fade and i<fade: k=(i+1)/(fade+1); b=b*k+read(S[n+i])*(1-k)
            a=np.concatenate([a,b],0); a[h//2-2:h//2+2]=1
        if B: # wipe between two takes of the very same wave
            b=read(B[i],c.get('look2',look)); t=i/n
            if i<fade: k=(i+1)/(fade+1); b=b*k+read(B[n+i],c.get('look2',look))*(1-k)
            m=.5-.5*math.cos(2*math.pi*t); x=int(w*(.06+.88*m)); a[:,x:]=b[:,x:]; a[:,max(0,x-2):x+2]=1
        a=np.dstack([a,np.ones((h,w),np.float32)]).astype(np.float32)
        if c.get('soft'): # small lettering needs a darker foot to stand on
            a[...,:3]*=1-.35*np.clip((np.linspace(0,1,h)[:,None,None]-.7)/.3,0,1)
        fr,shape=frame(w,h,i/n); a[...,:3]=a[...,:3]*(1-fr[...,3:])+fr[...,:3]*fr[...,3:]; a[...,3]=shape
        for l,x,y in labels: put(a,l,x,y)
        if B:
            for t,x in c['sides']: l=label(t,3,(255,253,244)); put(a,l,22 if x==0 else w-22-l.shape[1],h-22-l.shape[0])
        if S:
            for t,k in c['sides']: l=label(t,4,(255,253,244)); put(a,l,22,(h//2-14-l.shape[0]) if k==0 else h-22-l.shape[0])
        a[~shape]=0
        return Image.fromarray((np.clip(a,0,1)*255+.5).astype(np.uint8),'RGBA')
    with ThreadPoolExecutor(6) as e: return list(e.map(one,range(n) if only is None else [i%n for i in only])),n
if __name__=='__main__':
    from clips import CLIPS
    a=sys.argv[1:]; sheet='--sheet' in a; names=[x for x in a if x[0]!='-'] or list(CLIPS)
    for name in names:
        c=CLIPS[name]
        if sheet:
            n=len(sequence(c)[::c.get('step',1)])//c.get('blur',1)-c.get('fade',0); im,_=build(name,c,[int(n*k/6) for k in range(6)])
            w,h=c['size']; k=640/w; s=Image.new('RGB',(1920,int(h*k)*2),(24,26,30))
            for i,m in enumerate(im): m=m.resize((640,int(h*k))); s.paste(m,(i%3*640,i//3*int(h*k)),m)
            s.save(f'run-test/film/clip_{name}.png'); continue
        im,n=build(name,c); o=f'branding/page/{name}.webp'; os.makedirs('branding/page',exist_ok=True)
        # Every frame in full (kmax=1). Left to itself the encoder skips small changes and catches up every fifth frame: a pulse
        ms=c.get('ms',67); im[0].save(o,save_all=True,append_images=im[1:],duration=ms,loop=0,quality=c.get('q',50),method=6,minimize_size=False,allow_mixed=False,kmin=0,kmax=1,alpha_quality=60)
        print(name,n,'frames',os.path.getsize(o)//1024,'KB',flush=True)
