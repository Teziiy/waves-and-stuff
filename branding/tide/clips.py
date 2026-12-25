"""Every clip on the page. src: script/shot[/from-to]; step: frames skipped; ms: time a frame stays up."""
WIDE=(1072,460); PAIR=(640,400)
NOON=dict(black=.05,white=.95,contrast=.35,sat=1.35,warm=.05,clear=.35)
GOLD=dict(black=.05,contrast=.35,sat=1.4,warm=.08,clear=.3)
DAWN=dict(black=.02,contrast=.3,sat=1.25,warm=.05,bloom=.3,vignette=.32)
CLIPS={
 'logo':dict(src=['logo/logo'],size=(1072,520),fade=15,look=NOON,crop=dict(zoom=1.12,cy=.42)),
 'hero':dict(src=['hero/hero'],size=WIDE,fade=15,look=DAWN,crop=dict(cy=.55)),
 'spill':dict(src=['shore/spill'],size=PAIR,fade=10,look=GOLD,badge='SLOW MO'),
 'net':dict(src=['shore/net'],size=PAIR,fade=15,look=NOON),
 'rock':dict(src=['rock/rock'],size=PAIR,fade=10,look=NOON,badge='SLOW MO'),
 'pond':dict(src=['pond/pond'],size=PAIR,fade=15,look=NOON),
 'build':dict(src=['build/build'],size=WIDE,look=NOON,badge='TIME LAPSE'),
 'castle':dict(src=['castle/castle'],size=WIDE,fade=15,look=NOON,crop=dict(cy=.35)),
 'lapse':dict(src=['sunset/lapse'],size=WIDE,ms=60,look=dict(contrast=.2,sat=1.2),badge='TIME LAPSE'),
 'runner':dict(src=['runner/runner'],size=WIDE,fade=6,look=GOLD),
 'shaders':dict(src=['shaders-on/shaders'],second=['shaders-off/shaders'],fade=0,size=WIDE,look=NOON,sides=[('SHADERS',0),('NO SHADERS',1)]),
 'calm':dict(src=['calm/calm'],size=PAIR,fade=15,look=NOON,title='CALM'),
 'wild':dict(src=['wild/wild'],size=PAIR,fade=15,look=NOON,title='WILD'),
}
