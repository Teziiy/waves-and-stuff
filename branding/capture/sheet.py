"""sheet.py <script> [columns] [shot ...]: a contact sheet of a script's frames, run-test/film/<script>.png"""
import glob,sys
from PIL import Image,ImageDraw
n=sys.argv[1]; c=int(sys.argv[2]) if len(sys.argv)>2 else 4; only=sys.argv[3:]
f=[p.replace('\\','/') for p in sorted(glob.glob(f'run-test/film/{n}/film/*/*.png'))]; f=[p for p in f if not only or p.split('/')[-2] in only]
w=2000//c; h=w*9//16; s=Image.new('RGB',(2000,(h+2)*((len(f)+c-1)//c))); d=ImageDraw.Draw(s)
for k,p in enumerate(f): s.paste(Image.open(p).convert('RGB').resize((w-2,h)),((k%c)*w,(k//c)*(h+2))); d.text((k%c*w+5,k//c*(h+2)+5),p.split('/')[-2]+' '+p.split('/')[-1][:4],fill='red')
s.save(f'run-test/film/{n}.png'); print(len(f))
