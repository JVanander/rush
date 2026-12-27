#!/usr/bin/env bash
# Cuánto tarda un tick en un mundo recién creado, con los animales que nacen con él y todos los mods que tengas en mod/build.
#   bash medir.sh             primero con los animales en Java, y después los mismos mods con los animales en Horizon. Unos dos minutos y medio
#   bash medir.sh java        solo lo primero, y en qué se va cada turno
# La diferencia entre las dos es lo que cuesta que los mods puedan cambiar a los animales. Varía de una vez a otra: conviene repetirla.
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; mkdir -p build; JUEGO=""; T=""; Z=""
limpia() { [ -z "$JUEGO" ] || kill "$JUEGO" 2>/dev/null; [ -z "$T" ] || rm -rf "$T" "$Z"; }; trap limpia EXIT
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
ctl() { timeout 60 "$CTL" --socket "$Z/s.sock" "$@" 2>&1; }
o() { ctl command "$1" > /dev/null; }

mide() { # mide NOMBRE VARIABLE=VALOR…
  local n=$1; shift
  # El mundo va al disco: en muchos equipos /tmp vive en la memoria. Allá queda solo el canal para hablar con el juego.
  T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); Z=$(mktemp -d); mkdir -p "$T/partida/juego"; printf "tutorialStep:none\n" > "$T/partida/juego/options.txt"
  env "$@" PARTIDA="$T/partida" HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 150 "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 854 --height 480 --control-socket "$Z/s.sock" > "build/$n.txt" 2>&1 & JUEGO=$!
  for _ in $(seq 200); do [ -S "$Z/s.sock" ] && break; sleep 0.2; done
  ctl open medir 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
  o "gamerule spawn_mobs false"; o "time set noon"; o "gamerule advance_time false"; o "weather clear"
  for _ in $(seq 300); do grep -aqE 'Java (está listo|no arrancó)' "build/$n.txt" && break; sleep 0.3; done
  sleep 30 # que Java aprenda qué código se repite
  for _ in 1 2 3; do sleep 5; echo "animales en $n: $(ctl command "tick query" | grep -oiE 'average[^"\\(]*' | head -1)"; done
  ctl quit > /dev/null; wait $JUEGO; JUEGO=""; rm -rf "$T" "$Z"; T=""
  grep -a 'turnos en Java;\|cada turno' "build/$n.txt" | tail -2
}
if [ "${1:-}" = java ]; then mide Java RUSH_MEDIR_BLOQUES=1; exit; fi
mide Java; mide Horizon RUSH_CRIATURAS=minecraft:axolotl
