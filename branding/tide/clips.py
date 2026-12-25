"""Every clip on the page. src: script/shot[/from-to]; step: frames skipped; blur: pictures merged into one; ms: time a frame stays up."""
WIDE=(1072,460); PAIR=(640,400)
NOON=dict(black=.05,white=.95,contrast=.35,sat=1.35,warm=.05,clear=.35)
GOLD=dict(black=.05,contrast=.35,sat=1.4,warm=.08,clear=.3)
DAWN=dict(black=.02,contrast=.3,sat=1.25,warm=.05,bloom=.3,vignette=.32)
CLIPS={
 'logo':dict(src=['logo/logo'],size=(1072,520),fade=15,look=NOON,crop=dict(zoom=1.12,cy=.42),q=36),
 'hero':dict(src=['hero/hero'],size=WIDE,fade=15,look=DAWN,crop=dict(cy=.55)),
 'spill':dict(src=['shore/spill'],size=PAIR,fade=10,look=GOLD,badge='SLOW MO',left=True,q=40),
 'net':dict(src=['shore/net'],size=PAIR,fade=15,look=NOON,q=40),
 'feet':dict(src=['feet/feet/64-544'],blur=4,size=WIDE,fade=14,look=NOON,badge='SLOW MO',scale=5,crop=dict(cy=.6),q=45),
 'stand':dict(src=['stand/stand'],size=PAIR,fade=15,look=GOLD,crop=dict(cy=.6),q=40),
 'rock':dict(src=['rock/rock'],size=WIDE,fade=10,look=NOON,badge='SLOW MO',crop=dict(cy=.85),scale=5,q=30),
 'pond':dict(src=['pond/pond'],size=WIDE,fade=15,look=NOON,q=36),
 'build':dict(src=['build/build'],size=WIDE,fade=16,look=NOON,badge='TIME LAPSE',scale=5,q=30),
 'castle':dict(src=['castle/castle'],size=WIDE,fade=15,look=NOON,crop=dict(cy=.3),q=28),
 'lapse':dict(src=['sunset/lapse'],size=WIDE,ms=60,fade=30,look=dict(contrast=.2,sat=1.2),badge='TIME LAPSE',scale=5),
 'runner':dict(src=['runner/runner/16-448'],blur=4,size=PAIR,fade=12,look=GOLD,crop=dict(zoom=1.25,cy=.6)),
 'shaders':dict(src=['shaders-on/shaders'],second=['shaders-off/shaders'],fade=15,size=WIDE,look=NOON,sides=[('SHADERS',0),('NO SHADERS',1)],q=30),
 'calm':dict(src=['calm/calm'],size=PAIR,fade=15,look=NOON,title='CALM',q=38),
 'wild':dict(src=['wild/wild'],size=PAIR,fade=15,look=NOON,title='WILD',q=38),
 'cold':dict(src=['cold/cold'],size=WIDE,fade=15,look=dict(black=.03,contrast=.3,sat=1.3,warm=-.01,clear=.3),q=22),
 'moon':dict(src=['moon/moon'],size=PAIR,fade=15,look=dict(gamma=.85,contrast=.2,sat=1.25,warm=.0,bloom=.45,at=.6),q=42),
 'jetty':dict(src=['jetty/jetty'],size=PAIR,fade=15,look=GOLD,q=38),
 'race':dict(src=['race-on/race'],stack=['race-off/race'],size=WIDE,fade=6,look=NOON,sides=[('MOD ON',0),('MOD OFF',1)],q=38),
}
