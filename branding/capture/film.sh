# film.sh <script> [seconds]: shoots branding/capture/scripts/<script>.txt with shaders on, into run-test/film/<script>/film/.
# Run ./gradlew testCommand first. Put the shader pack's zip in run-test/shaderpacks.
ROOT=$(cd "$(dirname "$0")/../.." && pwd); cd "$ROOT"; export JAVA_HOME=${JAVA_HOME:-$(ls -d ~/.jdks/jdk-25*)}
D=run-test/film/$1; mkdir -p $D/config $D/shaderpacks
cp run-test/options.txt $D/; cp run-test/config/sodium-options.json $D/config/ 2>/dev/null; cp -n run-test/shaderpacks/*.zip $D/shaderpacks/
sed "s/enableShaders=.*/enableShaders=${SHADERS:-true}/" run-test/config/iris.properties > $D/config/iris.properties
[ -f branding/capture/shaderpack.txt ] && for z in $D/shaderpacks/*.zip; do cp branding/capture/shaderpack.txt "$z.txt"; done
S=$(cygpath -m "$ROOT/branding/capture/scripts/$1.txt" 2>/dev/null || echo "$ROOT/branding/capture/scripts/$1.txt")
rm -rf $D/film; cd $D; timeout ${2:-300} "$JAVA_HOME/bin/java" "-Dwaves.film=$S" "-Dwaves.film.tag=$1" -Dwaves.film.view=${VIEW:-12} @"$ROOT/build/test-command.txt" --width ${W:-1920} --height ${H:-1080} > log.txt 2>&1
echo "$1 exit $?"; grep -E "FILM_|^Caused|Exception:" log.txt | head -20
