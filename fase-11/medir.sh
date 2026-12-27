#!/usr/bin/env bash
# Cuánto cuestan los bloques del mod. Compara el tick completo sin ellos y con ellos, alternando dentro de una misma partida.
#   bash medir.sh        (antes, mod/build.sh con el mod; tarda algo más de un minuto)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl
# El mundo va al disco: en muchos equipos /tmp vive en la memoria. Allá queda solo el canal para hablar con el juego.
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); Z=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$Z"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
RUSH_MEDIR_BLOQUES=1 PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 240 "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 854 --height 480 --control-socket "$Z/s.sock" > build/medir.txt 2>&1 & JUEGO=$!
ctl() { timeout 60 "$CTL" --socket "$Z/s.sock" "$@" 2>&1; }
o() { ctl command "$1" > /dev/null; }
tick() { sleep "${2:-6}"; echo "$1: $(ctl command "tick query" | grep -oiE '(average|percentiles|avg)[^"]*' | tr '\n' ' ')"; }
for _ in $(seq 200); do [ -S "$Z/s.sock" ] && break; sleep 0.2; done
ctl open medir 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
o "gamerule spawn_mobs false"; o "gamerule random_tick_speed 0"; o "time set noon"; o "gamerule advance_time false"; o "weather clear"
for _ in $(seq 300); do grep -aqE 'Java (está listo|no arrancó)' build/medir.txt && break; sleep 0.3; done
grep -a 'Java está listo\|emparejados' build/medir.txt
o "fill -10 199 -10 10 199 10 stone"; ctl tp 0.5 200 0.5 > /dev/null; sleep 3
for vuelta in 1 2; do
  o "fill -5 200 -5 4 201 4 air"; tick "sin nada"
  o "fill -5 200 -5 4 200 4 farmersdelight:stove[lit=true]"; o "fill -5 201 -5 4 201 4 farmersdelight:cooking_pot"
  # La segunda vuelta, cocinando: ingredientes de sobra en cada una.
  [ $vuelta = 1 ] || for x in -5 -4 -3 -2 -1 0 1 2 3 4; do for z in -5 -4 -3 -2 -1 0 1 2 3 4; do o "data merge block $x 201 $z {Inventory:{Items:[{Slot:0b,count:64,id:\"minecraft:beef\"},{Slot:1b,count:64,id:\"minecraft:carrot\"},{Slot:2b,count:64,id:\"minecraft:potato\"}]}}"; done; done
  tick "100 ollas en 100 estufas, $([ $vuelta = 1 ] && echo vacías || echo cocinando)" 11
done
ctl quit > /dev/null; wait $JUEGO; grep -a 'bloques de mods, por tick\|error' build/medir.txt
