#!/usr/bin/env bash
# Lo mismo que en la fase 8, pero en el Horizon oficial, sin cambiarle nada: la capa
# va como mod nativo. Al final el árbitro compara la vaca con Minecraft puro.
#   --mod     con el mod de prueba (la vaca huye de los zombis) y un zombi al lado
#   --zombi   con el zombi, pero sin el mod
#   --medir   50 vacas, y solo mira cuánto tarda el tick
#   --rust    lo mismo, pero el turno lo hace Horizon
#   --sin     lo mismo, con nuestro mod dormido: el costo normal de Horizon
#   --vacas N cuántas vacas al medir (50)
#   --ticks N cuánto dura la comparación (3000)
#   --semilla N qué mundo (8)
# Con RUSH_JUNTAS=1 delante, todas las vacas se mueven antes que las demás criaturas.
set -euo pipefail
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
export MINECRAFT_DIR MC_VERSION
source ../fase-2/rutas.sh
MOD=""; ZOMBI=""; MEDIR=""; RUST=""; SIN=""; TICKS=3000; SEMILLA=8; VACAS=50; ESPERA=25
while [ $# -gt 0 ]; do
  case "$1" in
    --mod) MOD=1; ZOMBI=1 ;; --zombi) ZOMBI=1 ;; --medir) MEDIR=1 ;; --rust) RUST=1; MEDIR=1 ;; --sin) SIN=1; RUST=1; MEDIR=1 ;; --ticks) TICKS=$2; shift ;; --vacas) VACAS=$2; shift ;; --semilla) SEMILLA=$2; shift ;;
    *) echo "opción desconocida: $1"; exit 1 ;;
  esac; shift
done
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
H=$PWD/../local/horizon
CTL=$H/target/fast/horizon-ctl
JUEGO_DIR=$(readlink -f build/juego) || { echo "Primero corre build.sh"; exit 1; }
RECURSOS=$H/.local/horizon-client/$MC_VERSION
T=$(mktemp -d)      # todo lo que escriba el juego queda aquí y se borra al salir
mkdir -p build
CASO=${ZOMBI:+-zombi}${MOD:+-mod}${MEDIR:+-medir}${RUST:+-rust}-$SEMILLA
SALIDA=$PWD/build/salida$CASO.txt; GUION=$T/guion.txt
ctl() { "$CTL" --socket "$T/s.sock" "$@"; }
cerrar() { ctl quit >/dev/null 2>&1 || true; [ -z "${JUEGO:-}" ] || wait "$JUEGO" 2>/dev/null || true; rm -rf "$T"; }
trap cerrar EXIT

mkdir -p "$T"/{casa,datos,config,juego,mundo,mundo2}
export HORIZON_HOME=$T/casa HORIZON_LAUNCHER_HOME=$T/casa XDG_DATA_HOME=$T/datos XDG_CONFIG_HOME=$T/config HORIZON_NO_AUDIO=1 HORIZON_LAUNCHER_NO_SELF_UPDATE=1
export CARPETA_MUNDO=$T/mundo # la exige el servidor vacío de Minecraft
export RUSH_BUILD=${RUSH_BUILD:-$PWD/../fase-7/build}
[ -z "$RUST" ] || export RUSH_SOLO_MEDIR=1
[ -z "$SIN" ] || unset RUSH_BUILD RUSH_SOLO_MEDIR
if [ -z "$RUST" ]; then
  export RUSH_MINECRAFT=$MC_JAR RUSH_ESPERA=$T/ya
  [ -n "$MEDIR" ] || export RUSH_GUION=$GUION
  [ -z "$MOD" ] || export RUSH_MOD="$RUSH_BUILD/mod-granja.jar;granja.mixins.json"
fi
LD_LIBRARY_PATH="$JAVA_HOME/lib/server" "$JUEGO_DIR/horizon-client" --headless --control-socket "$T/s.sock" --resources "$RECURSOS" --game-dir "$T/juego" > "$SALIDA" 2>&1 &
JUEGO=$!
for _ in $(seq 100); do [ -S "$T/s.sock" ] && break; kill -0 $JUEGO || { tail -20 "$SALIDA"; exit 1; }; sleep 0.2; done
ctl open prueba "$SEMILLA" creative >/dev/null
ctl wait-ready 120 >/dev/null
ctl command "gamerule spawn_mobs false" >/dev/null
ctl command "kill @e[type=!player]" >/dev/null
ctl command "time set midnight" >/dev/null
# Java arranca en segundo plano. Hasta que esté listo, las vacas las mueve Horizon.
[ -n "$RUST" ] || for _ in $(seq 200); do grep -aqE 'Java (está listo|no arrancó)' "$SALIDA" && break; sleep 0.3; done
[ -z "$ZOMBI" ] || ctl summon zombie >/dev/null
touch "$T/ya"; ctl summon cow >/dev/null
# Con el reloj acelerado. El guion se escribe entero en cada turno, así que basta con contar.
hechos() { grep -c '^tick' "$GUION" 2>/dev/null || true; }
if [ -n "$MEDIR" ]; then
  for _ in $(seq $((VACAS - 1))); do ctl summon cow >/dev/null; done
  sleep "$ESPERA" # a velocidad normal, como en una partida
  ctl command "tick query"
  grep -a '\[rush\]' "$SALIDA" | tail -2; exit 0
fi
until [ "$(hechos)" -gt 0 ] 2>/dev/null; do kill -0 $JUEGO; sleep 0.3; done
ctl command "tick sprint $TICKS" >/dev/null
for _ in $(seq 150); do
  if [ "$(hechos)" -ge "$TICKS" ] || grep -aqE 'el guion termina|error en el turno' "$SALIDA"; then break; fi
  sleep 0.4
done
cp "$GUION" build/guion$CASO.txt
ctl quit >/dev/null 2>&1 || true
grep -a '\[rush\]' "$SALIDA" || true
python3 -I ../fase-8/resumen.py build/guion$CASO.txt
B=../fase-7/build; JARS="$MC_JAR;$B/prueba.jar"; MIXINS=azar.mixins.json
[ -z "$MOD" ] || { JARS="$JARS;$B/mod-granja.jar"; MIXINS="$MIXINS;granja.mixins.json"; }
CARPETA_MUNDO=$T/mundo2 "$JAVA_HOME/bin/java" -XX:+UseSerialGC -cp "$(cat $B/classpath.txt):$B/prueba.jar" horizon.prueba.Arbitro "$JARS" "$MIXINS" build/guion$CASO.txt 2>&1 | grep -vE '^WARNING|/INFO\]: (Loaded|Villager)'
