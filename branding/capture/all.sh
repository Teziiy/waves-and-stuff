# all.sh [script ...]: shoots them, three games at a time
cd "$(dirname "$0")/../.."; export W=1600 H=900
[ $# = 0 ] && set -- feet stand logo hero shore castle runner rock pond calm wild shaders-on shaders-off build sunset cold moon jetty race-on race-off
shoot() { SHADERS=$([ $1 = shaders-off ] && echo false || echo true) bash branding/capture/film.sh $1 300 | grep -E "exit|FILM_T|State|Unknown|Argument"; }
export -f shoot
printf '%s\n' "$@" | xargs -P 3 -I{} bash -c 'shoot {}'
