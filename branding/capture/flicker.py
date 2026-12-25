"""Looks for flicker in finished animations. python branding/capture/flicker.py [--fail] file ...
A blink is a part of the picture that changes for one frame and then goes back. For each frame: the share of the picture
that does so, in percent, next to what is usual for that clip (water always glitters a little), and the change in brightness."""
import sys,numpy as np
from PIL import Image
from concurrent.futures import ProcessPoolExecutor
def go(p):
    a=Image.open(p); n=a.n_frames; F=[]
    for i in range(n):
        a.seek(i); m=a.convert('RGBA'); m=Image.alpha_composite(Image.new('RGBA',m.size,(22,24,28,255)),m).convert('RGB'); # on the page's own dark ground
        F.append(np.asarray(m.resize((m.width//3,m.height//3),Image.BOX),np.float32).mean(2))
    F=np.stack(F); P,N=np.roll(F,1,0),np.roll(F,-1,0)
    away=np.minimum(np.abs(F-P),np.abs(F-N)); back=np.abs(N-P); s=((away>18)&(back<away*.35)).mean((1,2))*100
    L=F.mean((1,2)); b=np.abs(L-(np.roll(L,1)+np.roll(L,-1))/2); step=np.abs(L-np.roll(L,1)); usual=float(np.median(s))
    bad=[i for i in range(n) if s[i]>usual+1.5 or b[i]>1.5 or step[i]>6]
    return p,n,usual,float(s.max()),int(s.argmax()),float(b.max()),float(step.max()),bad
if __name__=='__main__':
    files=[f for f in sys.argv[1:] if f[0]!='-']; worst=0
    with ProcessPoolExecutor(4) as e:
        for p,n,u,m,at,b,st,bad in e.map(go,files):
            worst|=bool(bad); print(f"{'BLINKS' if bad else 'ok':7}{p.split('/')[-1]:21}{n:4} frames  usual {u:.2f}%  most {m:.2f}% at {at:<4} brightness blip {b:.2f}  step {st:.2f}  {bad or ''}",flush=True)
    sys.exit(worst if '--fail' in sys.argv else 0)
