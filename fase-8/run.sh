#!/usr/bin/env bash
# Abre un mundo nuevo en el Horizon de verdad, sin pantalla, pone una vaca y deja
# que su turno lo haga Java. Después el árbitro la compara con Minecraft puro.
#   --mod     con el mod de prueba (la vaca huye de los zombis) y un zombi al lado
#   --zombi   con el zombi, pero sin el mod
#   --medir   50 vacas, y solo mira cuánto tarda cada turno en Java
#   --rust    lo mismo, pero con las vacas del propio Horizon
#   --ticks N cuánto dura (3000)
set -euo pipefail
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
export MINECRAFT_DIR MC_VERSION
source ../fase-2/rutas.sh
MOD=""; ZOMBI=""; MEDIR=""; RUST=""; TICKS=3000; SEMILLA=8
while [ $# -gt 0 ]; do
  case "$1" in
    --mod) MOD=1; ZOMBI=1 ;; --zombi) ZOMBI=1 ;; --medir) MEDIR=1 ;; --rust) RUST=1; MEDIR=1 ;; --ticks) TICKS=$2; shift ;; --semilla) SEMILLA=$2; shift ;;
    *) echo "opción desconocida: $1"; exit 1 ;;
  esac; shift
done
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
H=$PWD/../local/horizon
BIN=$H/target/fast
RECURSOS=$H/.local/horizon-client/$MC_VERSION
T=$(mktemp -d)      # todo lo que escriba el juego queda aquí y se borra al salir
mkdir -p build
CASO=${ZOMBI:+-zombi}${MOD:+-mod}${MEDIR:+-medir}${RUST:+-rust}
SALIDA=$PWD/build/salida$CASO.txt; GUION=$T/guion.txt
ctl() { "$BIN/horizon-ctl" --socket "$T/s.sock" "$@"; }
cerrar() { ctl quit >/dev/null 2>&1 || true; [ -z "${JUEGO:-}" ] || wait "$JUEGO" 2>/dev/null || true; rm -rf "$T"; }
trap cerrar EXIT

mkdir -p "$T"/{casa,datos,config,juego,mundo,mundo2}
export HORIZON_HOME=$T/casa HORIZON_LAUNCHER_HOME=$T/casa XDG_DATA_HOME=$T/datos XDG_CONFIG_HOME=$T/config HORIZON_NO_AUDIO=1 HORIZON_LAUNCHER_NO_SELF_UPDATE=1
export CARPETA_MUNDO=$T/mundo # la exige el servidor vacío de Minecraft
export RUSH_BUILD=$PWD/../fase-7/build
[ -z "$RUST" ] || export RUSH_SOLO_MEDIR=1
if [ -z "$RUST" ]; then
  export RUSH_MINECRAFT=$MC_JAR RUSH_ESPERA=$T/ya
  [ -n "$MEDIR" ] || export RUSH_GUION=$GUION
  [ -z "$MOD" ] || export RUSH_MOD="$RUSH_BUILD/mod-granja.jar;granja.mixins.json"
fi
LD_LIBRARY_PATH="$JAVA_HOME/lib/server" "$BIN/rush-horizon" --headless --control-socket "$T/s.sock" --resources "$RECURSOS" --game-dir "$T/juego" > "$SALIDA" 2>&1 &
JUEGO=$!
for _ in $(seq 100); do [ -S "$T/s.sock" ] && break; kill -0 $JUEGO || { tail -20 "$SALIDA"; exit 1; }; sleep 0.2; done
ctl open prueba "$SEMILLA" creative >/dev/null
ctl wait-ready 120 >/dev/null
ctl command "gamerule spawn_mobs false" >/dev/null
ctl command "kill @e[type=!player]" >/dev/null
ctl command "time set midnight" >/dev/null
[ -z "$ZOMBI" ] || ctl summon zombie >/dev/null
touch "$T/ya"; ctl summon cow >/dev/null
# Con el reloj acelerado. El guion se escribe entero en cada turno, así que basta con contar.
hechos() { grep -c '^tick' "$GUION" 2>/dev/null || true; }
if [ -n "$MEDIR" ]; then
  # Arrancar Java detiene el juego unos segundos.
  [ -n "$RUST" ] || for _ in $(seq 100); do grep -aq 'Java está listo' "$SALIDA" && break; sleep 0.3; done
  sleep 1
  for _ in $(seq 49); do ctl summon cow >/dev/null; done
  sleep 25 # a velocidad normal, como en una partida
  grep -a '\[rush\]' "$SALIDA" | tail -5; exit 0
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
python3 -I resumen.py build/guion$CASO.txt
B=../fase-7/build; JARS="$MC_JAR;$B/prueba.jar"; MIXINS=azar.mixins.json
[ -z "$MOD" ] || { JARS="$JARS;$B/mod-granja.jar"; MIXINS="$MIXINS;granja.mixins.json"; }
CARPETA_MUNDO=$T/mundo2 "$JAVA_HOME/bin/java" -XX:+UseSerialGC -cp "$(cat $B/classpath.txt):$B/prueba.jar" horizon.prueba.Arbitro "$JARS" "$MIXINS" build/guion$CASO.txt 2>&1 | grep -vE '^WARNING|/INFO\]: (Loaded|Villager)'
