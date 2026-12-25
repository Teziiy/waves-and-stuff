"""Driftwood signs, and the beach that closes the page. python branding/tide/signs.py [--sheet] [name ...]"""
import sys,os,math
import numpy as np
from PIL import Image
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','..')); sys.path.insert(0,'branding/tide')
from finish import label,put,frame
from paint import noise,rgb,ramp,simulate,paint,material,shape,LIFT
from letters import word,spans

SIGNS={ # name: (big, small, colour)
 'client':('CLIENT SIDE','WORKS ON ANY SERVER',(255,206,88)),
 'physics':('REAL PHYSICS','WAVES FLOW AROUND YOUR BUILDS',(255,144,64)),
 'feet':('SPLASHY FEET','RUN THROUGH AND KICK UP FOAM',(150,232,228)),
 'shader':('SHADER READY','SODIUM AND IRIS WELCOME',(246,252,252)),
}
W,H=640,176
def wood(seed):
    """Three weathered planks, drawn four pixels to a dot"""
    h,w=H//4,W//4; r=np.random.default_rng(seed); out=np.zeros((h,w,3)); edges=[0,15,30,h]
    for k in range(3):
        a,b=edges[k],edges[k+1]; g=np.zeros((b-a,w)); off=r.random()*9
        y,x=np.mgrid[0:b-a,0:w]; bend=noise(b-a,w,14,seed*7+k)*5
        g=.5+.26*np.sin((y+bend)*1.35+off)+.24*(noise(b-a,w,3,seed*5+k)-.5)+.3*(np.repeat(r.random((b-a,w//9+1)),9,1)[:,:w]-.5)
        t=ramp(np.clip(g,0,.999),'6E5138','7E6044','8F7052','A08263','AE9273')*(.93+.12*r.random())
        t[0]*=1.18; t[-1]*=.55; t[-2]*=.82
        for nx in (6,w-8):
            ny=(b-a)//2; t[ny:ny+2,nx:nx+2]=rgb('4A5158'); t[ny,nx]=rgb('A9B4BC')
        out[a:b]=t
    return np.clip(out,0,255).repeat(4,0).repeat(4,1).astype(np.float32)/255
def sign(name,frames=None,n=60):
    big,small,col=SIGNS[name]; base=wood(3+list(SIGNS).index(name)); L=label(big,8 if len(word(big)[0])*8<560 else 7,col); S=label(small,3,(255,250,236)); out=[]
    for i in (range(n) if frames is None else [f%n for f in frames]):
        a=np.dstack([base,np.ones((H,W),np.float32)]).astype(np.float32); top=(H-L.shape[0]-S.shape[0]-10)//2
        for l,y in((L,top),(S,top+L.shape[0]+10)):
            x=(W-l.shape[1])//2; sh=l.copy(); sh[...,:3]=0; sh[...,3]*=.3; put(a,sh,x+4,y+5); put(a,l,x,y)
        fr,sp=frame(W,H,i/n,4); a[...,:3]=a[...,:3]*(1-fr[...,3:])+fr[...,:3]*fr[...,3:]; a[...,3]=sp; a[~sp]=0
        out.append(Image.fromarray((np.clip(a,0,1)*255+.5).astype(np.uint8),'RGBA'))
    return out

def sprite(rows,pal): # '.' is see-through
    h,w=len(rows),max(map(len,rows)); a=np.zeros((h,w,4),np.uint8)
    for y,r in enumerate(rows):
        for x,c in enumerate(r):
            if c in pal: a[y,x]=[*rgb(pal[c]).astype(int),255]
    return a
CRAB=[["..o......o..",".oo......oo.",".o..w..w..o.","..o.r..r.o..","...rrrrrr...","..rRrrrrRr..","..rrrrrrrr..",".d.rRRRRr.d.","d.d.dddd.d.d"],
      ["o..........o","oo........oo",".o..w..w..o.","..o.r..r.o..","...rrrrrr...","..rRrrrrRr..","..rrrrrrrr..","..drRRRRrd..",".d.ddddd..d."]]
CRAB=[sprite(c,dict(o='F0692A',r='E8542A',R='FF8A4A',w='16202A',d='B93E1E')) for c in CRAB]
STAR=sprite(["....y....","....y....","...yYy...","yyyYoYyyy",".yYoYoYy.","..yYoYy..","..yYyYy..",".yy...yy.",".y.....y."],dict(y='F4963C',Y='FFB45C',o='FFD79A'))
SHELL=sprite(["..ppp..",".pPpPp.","pPpPpPp","pPpPpPp",".pPpPp.","..ppp..","...p..."],dict(p='F6D3CC',P='E39C98'))
def over(a,s,x,y,shadow=True):
    h,w=s.shape[:2]; m=s[...,3]>0
    if shadow: v=a[y+2:y+2+h,x+2:x+2+w]; v[m]=(v[m]*.72).astype(np.uint8)
    v=a[y:y+h,x:x+w]; v[m]=s[m][:,:3]
def umbrella(a,cx,cy,R):
    y,x=np.mgrid[0:a.shape[0],0:a.shape[1]]; d=np.hypot(x-cx,y-cy); g=np.arctan2(y-cy,x-cx); edge=R-1.6*np.abs(np.sin(g*4))
    s=np.hypot(x-cx-13,y-cy-17)<edge; a[s]=(a[s]*.68).astype(np.uint8); m=d<edge; k=((g/(math.pi/4)).astype(int)+(g<0))%2==0
    lit=1.04-.20*((x-cx)*.5+(y-cy)*.85)/R; c=np.where(k[...,None],rgb('F57C33'),rgb('FBF6E9'))*lit[...,None]; a[m]=np.clip(c[m],0,255); rim=m&(d>edge-1.6); a[rim]=(a[rim]*.8).astype(np.uint8); a[d<2]=rgb('FFE7A8')
def towel(a,x0,y0,w,h):
    y,x=np.mgrid[0:h,0:w]; c=np.where(((y//5)%2==0)[...,None],rgb('1CA8AC'),rgb('EAF5F6')); c=c*(.94+.06*((x+y)%2))[...,None]; a[y0+3:y0+h+3,x0+3:x0+w+3]=(a[y0+3:y0+h+3,x0+3:x0+w+3]*.72).astype(np.uint8); a[y0:y0+h,x0:x0+w]=c
SIZE=(804,338)
def closing(frames=None,n=120):
    """Nobody's beach but the crab's."""
    T=['SEE YOU AT','THE BEACH']; wide=70; rows=[]; g=[word(t) for t in T]; x0=[(wide-len(q[0]))//2 for q in g]
    for r in range(32):
        line=''
        for x in range(wide):
            c='~' if r>=23+.9*math.sin(x/6.1)+.5*math.sin(x/2.7) else '.'
            for q,o,a in zip(g,x0,(4,12)):
                if a<=r<a+5 and o<=x<o+len(q[0]) and q[r-a][x-o]=='#': c='#'
            line+=c
        rows.append(line)
    kinds=[['foam']*3+['foam']+['foam']*3+['foam']+['gold']*2,['coral']*3+['foam']+['teal']*5]
    def mats(r,c):
        k=0 if r<10 else 1
        for i,(ch,x,w) in enumerate(spans(T[k])):
            if x<=c-x0[k]<x+w: return material(kinds[k][i],7+(r*31+c*17)%5)
        return material('gold')
    cells,swell=simulate('closing',rows,n+8,9.0/n,5.2,['spillDistance=9','waveHeight=0.9']); mask=Image.fromarray(shape(*SIZE)); out=[]
    for i in (range(n) if frames is None else [f%n for f in frames]):
        t=i*2*math.pi/n*2; a=paint(cells[i],swell[i],rows,mats,t)
        if i<8: k=(i+1)/9; a=(a*k+paint(cells[n+i],swell[n+i],rows,mats,t)*(1-k)).astype(np.uint8)
        a=a.copy(); towel(a,1030,70,54,104); umbrella(a,1012,92,58); big=lambda q,k:q.repeat(k,0).repeat(k,1); over(a,big(STAR,3),1040,262); over(a,big(SHELL,3),118,300); over(a,big(STAR[::-1],2),36,96)
        # Out of one side and back, at a crab's pace: still, scuttle, still, home again
        p=i/n; go=lambda u:u*u*(3-2*u); at=0 if p<.12 else go((p-.12)/.3) if p<.42 else 1 if p<.6 else 1-go((p-.6)/.3) if p<.9 else 0
        c=big(CRAB[(i//3)%2 if .12<p<.42 or .6<p<.9 else 0],3); over(a,c,int(30+120*at),196+int(4*math.sin(at*6)))
        h=round(a.shape[1]*SIZE[1]/SIZE[0]); im=Image.fromarray(a[:h]); im=im.resize(SIZE,Image.LANCZOS).convert('RGBA'); im.putalpha(mask); out.append(im)
    return out
if __name__=='__main__':
    sheet='--sheet' in sys.argv; names=[a for a in sys.argv[1:] if a[0]!='-'] or [*SIGNS,'closing']
    if sheet:
        s=Image.new('RGB',(1300,390 if 'closing' not in names else 1100),(24,26,30))
        for i,k in enumerate([k for k in names if k in SIGNS]): m=sign(k,[10])[0]; s.paste(m,(i%2*650,i//2*186),m)
        if 'closing' in names:
            for i,m in enumerate(closing([20,55,75,110])): m=m.resize((645,271)); s.paste(m,(i%2*650,390+i//2*280),m)
        os.makedirs('run-test/film',exist_ok=True); s.save('run-test/film/signs.png')
    else:
        for k in names:
            n=60 if k in SIGNS else 120; fr=sign(k) if k in SIGNS else closing(); o=f'branding/page/{"sign-"+k if k in SIGNS else k}.webp'
            fr[0].save(o,save_all=True,append_images=fr[1:],duration=100 if k in SIGNS else 75,loop=0,quality=40 if k in SIGNS else 30,kmin=0,kmax=1,method=6,alpha_quality=60); print(k,os.path.getsize(o)//1024,'KB',flush=True)
