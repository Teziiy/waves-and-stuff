# Checks the wave code without the game. Run branding/tide/build.sh first.
cd "$(dirname "$0")/../..";  export MSYS2_ARG_CONV_EXCL="*"; J=${JAVA_HOME:-$(ls -d ~/.jdks/jdk-25*)}/bin; O=build/tide; CP="$O;$(cat $O/cp.txt)"
"$J/javac" -nowarn -d $O -cp "$CP" src/offlinetest/*.java && { "$J/java" -cp "$CP" dev.wavesandstuff.SeaTest refresh & a=$!; "$J/java" -cp "$CP" dev.wavesandstuff.SeaTest feet & b=$!; wait $a; x=$?; wait $b && exit $x; }
