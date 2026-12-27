#!/usr/bin/env bash
# Cuánto cuesta que Java se ocupe de los bloques que un mod cambió: un campo de trigo quieto, el mismo creciendo, y un jugador entre arbustos.
#   bash medir.sh        (antes, mod/build.sh con los mods; tarda algo más de un minuto)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl
# El mundo va al disco: en muchos equipos /tmp vive en la memoria. Allá queda solo el canal para hablar con el juego.
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); Z=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$Z"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
: > build/medir.txt; RUSH_MEDIR_BLOQUES=1 PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 240 "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 854 --height 480 --control-socket "$Z/s.sock" >> build/medir.txt 2>&1 & JUEGO=$!
ctl() { timeout 60 "$CTL" --socket "$Z/s.sock" "$@" 2>&1; }
o() { ctl command "$1" > /dev/null; }
tick() { sleep "${2:-6}"; echo "$1: $(ctl command "tick query" | grep -oiE '(average|percentiles|avg)[^"]*' | tr '\n' ' ')"; }
for _ in $(seq 200); do [ -S "$Z/s.sock" ] && break; sleep 0.2; done
ctl open medir 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
o "gamerule spawn_mobs false"; o "gamerule random_tick_speed 0"; o "time set noon"; o "gamerule advance_time false"; o "weather clear"
for _ in $(seq 300); do grep -aqE 'Java (está listo|no arrancó)' build/medir.txt && break; sleep 0.3; done
grep -a 'Java está listo\|emparejados' build/medir.txt
o "weather rain"; o "kill @e[type=!player]"; ctl tp 0.5 200 0.5 > /dev/null; o "fill -1 199 -1 1 199 1 stone"
o "fill 4 199 -24 52 199 24 farmland[moisture=7]"; o "fill 4 200 -24 52 200 24 wheat"; sleep 15 # que Java aprenda y se vaya lo de arrancar
marca() { sleep 1; echo "== $1" >> build/medir.txt; sleep "${2:-21}"; }
marca "campo de 2401 trigos, sin crecer"
o "gamerule random_tick_speed 300"; sleep 6; o "gamerule random_tick_speed 3"; o "fill 4 200 -24 52 200 24 wheat"; marca "creciendo a la velocidad normal"
o "gamerule random_tick_speed 0"; o "fill -2 199 -2 2 199 2 grass_block"; o "fill -2 200 -2 2 200 2 sweet_berry_bush[age=3]"; o "item replace entity @s armor.legs with leather_leggings"; marca "un jugador entre arbustos"
ctl quit > /dev/null; wait $JUEGO; sed -n '/^== /,$p' build/medir.txt | grep -a '^== \|por tick\|\[rush\].*error'
