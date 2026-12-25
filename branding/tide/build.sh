# Compiles the mod's own wave code for the artwork, into build/tide. Run ./gradlew testCommand once first.
cd "$(dirname "$0")/../.."; J=${JAVA_HOME:-$(ls -d ~/.jdks/jdk-25*)}/bin; S=src/main/java/dev/wavesandstuff; O=build/tide
FU=$(tr -d '"' < build/test-command.txt | tr ';' '\n' | grep -E '/fastutil-' | head -1)
rm -rf $O; mkdir -p $O; python branding/tide/scan.py src/main/java $O/ShoreScanner.java
"$J/javac" -nowarn -d $O -cp "$FU" $S/{Sea,SurfMask,Surf,Water,Wake,ShoreMap,Noise}.java $O/ShoreScanner.java branding/tide/{Config,Tide}.java && echo "$FU" > $O/cp.txt
