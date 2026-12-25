# Checks the wave code without the game. Run branding/tide/build.sh first.
cd "$(dirname "$0")/../..";  export MSYS2_ARG_CONV_EXCL="*"; J=${JAVA_HOME:-$(ls -d ~/.jdks/jdk-25*)}/bin; O=build/tide; CP="$O;$(cat $O/cp.txt)"
"$J/javac" -nowarn -d $O -cp "$CP" src/offlinetest/*.java || exit 1
for t in refresh feet open0.8 open0.35; do "$J/java" -cp "$CP" dev.wavesandstuff.SeaTest $t & p="$p $!"; done
for i in $p; do wait $i || bad=1; done; exit ${bad:-0}
