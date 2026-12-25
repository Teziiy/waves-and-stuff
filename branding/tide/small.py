"""Copies of clips under 2 MB, for the CurseForge gallery. python branding/tide/small.py in.webp out.webp"""
import sys,io
from PIL import Image,ImageSequence
def small(a,b,limit=1_950_000):
    raw=open(a,'rb').read()
    if len(raw)<limit: open(b,'wb').write(raw); return 'as it is'
    im=Image.open(a); ms=im.info.get('duration',67); fr=[f.convert('RGBA') for f in ImageSequence.Iterator(im)]
    w=min(im.width,804); h=round(im.height*w/im.width)
    fr=[f.resize((w,h),Image.LANCZOS) if w!=im.width else f for f in fr]
    for q in (50,38,30,24,18): # below 30 a smaller picture looks better than a rougher one
        if q<30 and w>640: h=round(h*640/w); w=640; fr=[f.resize((w,h),Image.LANCZOS) for f in fr]; q=38
        o=io.BytesIO(); fr[0].save(o,'WEBP',save_all=True,append_images=fr[1:],duration=ms,loop=0,quality=q,method=4,kmin=0,kmax=1,alpha_quality=50)
        if o.tell()<limit: open(b,'wb').write(o.getvalue()); return f'{w}x{h} q{q} {len(fr)} frames {ms} ms {o.tell()//1000} KB'
    raise SystemExit(f'{a} will not fit')
if __name__=='__main__': print(sys.argv[2],small(sys.argv[1],sys.argv[2]),flush=True)
