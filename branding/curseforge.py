"""Makes CURSEFORGE.html (the CurseForge page) from MODRINTH.md, and the 400x400 icon CurseForge asks for. python branding/curseforge.py"""
import os,re
import markdown
from PIL import Image,ImageSequence
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..'))
s=open('MODRINTH.md',encoding='utf-8').read()
CF='https://www.curseforge.com/minecraft/'
for a,b in {'https://modrinth.com/mod/fabric-api':CF+'mc-mods/fabric-api','https://modrinth.com/mod/sodium':CF+'mc-mods/sodium',
            'https://modrinth.com/mod/iris':CF+'mc-mods/irisshaders','https://modrinth.com/shader/complementary-reimagined':CF+'shaders/complementary-reimagined'}.items():
    assert a in s,a; s=s.replace(a,b)
# 1.6.0 is not on Modrinth, so its settings menu is only mentioned here. Move this into MODRINTH.md when it is.
a='Open `config/waves-and-stuff.json` in any text editor and save. The sea changes within two seconds, no restart needed.'
assert a in s; s=s.replace(a,'With Mod Menu installed, use its settings button and scroll through every setting. The sea changes straight away, no restart needed.\n\nNo Mod Menu? The same settings, under these names, are in `config/waves-and-stuff.json`. Edit it in any text editor.')
s=s.replace('%">\n<img','%"> <img').replace('</sub>','').replace('<sub>','').replace('<br><br>','').replace('\n<br>\n','\n')
out=[]
for i,part in enumerate(re.split(r'</?center>',s)):
    h=markdown.markdown(part.strip(),extensions=['tables'])
    if i%2: # The editor there centres paragraphs, not blocks
        h=re.sub(r'(?m)^(<img [^\n]*>)$',r'<p>\1</p>',h); h=h.replace('<p>','<p style="text-align: center;">')
    out.append(h)
h='\n'.join(o for o in out if o)
h=re.sub(r'(?m)(<p style="text-align: center;">)?(<img [^>]*head-)',r'<p>&nbsp;</p>\n\1\2',h)
h=re.sub(r'<img src="([^"]*)" alt="([^"]*)" width="([^"]*)" ?/?>',r'<img src="\1" alt="\2" width="\3">',h)
h=h.replace('<hr />','<hr>').replace('<thead>\n<tr>\n<th>You need</th>\n<th></th>\n</tr>\n</thead>\n','')
h+='\n<p>The code, textures, page artwork and text were made with an AI assistant. The clips are real in-game footage.</p>'
assert 'modrinth' not in h.lower()
open('CURSEFORGE.html','w',encoding='utf-8',newline='\n').write(h+'\n')
i=Image.open('branding/icon.gif'); fr=[f.convert('RGB').resize((400,400),Image.NEAREST) for f in ImageSequence.Iterator(i)]
cols=Image.open('branding/icon.gif').convert('RGB'); sheet=Image.new('RGB',(192*len(fr),192))
for k,f in enumerate(ImageSequence.Iterator(i)): sheet.paste(f.convert('RGB'),(192*k,0))
pal=sheet.quantize(255,dither=Image.Dither.NONE); fr=[f.quantize(palette=pal,dither=Image.Dither.NONE) for f in fr]
fr[0].save('branding/icon-400.gif',save_all=True,append_images=fr[1:],duration=i.info['duration'],loop=0,optimize=False)
