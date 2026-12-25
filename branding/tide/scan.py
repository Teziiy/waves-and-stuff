# The real shore scan with Minecraft cut out of it. scan.py <src> <out>
import sys,re
s=open(sys.argv[1]+'/dev/wavesandstuff/ShoreScanner.java').read()
con=''.join(l+'\n' for l in s.split('\n') if re.match(r'\tprivate static final (int|float) ',l))
body=s[s.index('\tprivate static final class Scan'):].replace('private static final class Scan','static final class Scan')
open(sys.argv[2],'w').write('package dev.wavesandstuff;\nimport java.util.Arrays;\nfinal class ShoreScanner {\n'+con+body)
