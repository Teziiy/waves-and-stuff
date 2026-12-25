# Plays the same key presses with the mod, without it, and with it again, and compares where the player ends up on every tick.
cd "$(dirname "$0")/../.."; ROOT=$PWD; export JAVA_HOME=${JAVA_HOME:-$(ls -d ~/.jdks/jdk-25*)}
./gradlew -q --console=plain testCommand || exit 1; sed -i '/^"@/d' build/test-command.txt
S=$(cygpath -m "$ROOT/src/devtest/walk.txt" 2>/dev/null || echo "$ROOT/src/devtest/walk.txt")
for m in on off again; do
  D=run-test/walk/$m; mkdir -p $D/config; rm -f $D/track_*.txt; cp run-test/options.txt $D/; sed "s/enableShaders=.*/enableShaders=false/" run-test/config/iris.properties > $D/config/iris.properties
  X=; [ $m = off ] && X=-Dfabric.debug.disableModIds=waves-and-stuff
  ( cd $D; timeout 280 "$JAVA_HOME/bin/java" $X "-Dwaves.film=$S" -Dwaves.film.view=6 @"$ROOT/build/test-command.txt" --width 640 --height 360 > log.txt 2>&1; echo "$m exit $?"; grep -E "FILM_TRACK|^Caused|- waves-and-stuff " log.txt ) &
done; wait
for t in run-test/walk/on/track_*.txt; do n=$(basename $t); for m in off again; do cmp -s $t run-test/walk/$m/$n && echo "same  $n on/$m, $(wc -l < $t) ticks" || { echo "DIFFERENT $n on/$m"; bad=1; }; done; done; exit ${bad:-0}
