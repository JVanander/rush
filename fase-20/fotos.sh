#!/usr/bin/env bash
# Saca las fotos de esta página: arrastrarse por un hueco de un bloque, y la barra de comida de quien está bien nutrido.
#   bash fotos.sh [carpeta]      (por defecto, build/fotos; antes hay que correr mod/build.sh con los mods)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; F=$(realpath -m "${1:-build/fotos}"); mkdir -p "$F"
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$CANAL"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
echo "key.rush.key.crawl:key.keyboard.c" > "$T/partida/juego/horizon-mods.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
JAVA_TOOL_OPTIONS=-Xmx1400m PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 200 nice "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 1280 --height 720 --control-socket "$CANAL/s.sock" > "$T/juego.txt" 2>&1 & JUEGO=$!
ctl() { timeout 60 "$CTL" --socket "$CANAL/s.sock" "$@" 2>&1; }
o() { ctl command "$1" | grep -iE 'error|unknown|incorrect|<--' | cut -c1-200; }
foto() { sleep "${2:-1}"; ctl screenshot "$F/$1.png" > /dev/null; echo "$F/$1.png"; }
desde() { ctl camera pose "$1" "$2" "$3" "$4" "$5" --fov "$6" | grep error; }
for _ in $(seq 200); do [ -S "$CANAL/s.sock" ] && break; sleep 0.2; done
ctl open fotos 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
o "gamerule spawn_mobs false"; o "time set 2500"; o "gamerule advance_time false"; o "weather clear"; o "gamerule show_advancement_messages false"
o "fill -12 199 -12 12 199 12 grass_block"; o "tp @s 0.5 200 0.5 0 0"; ctl wait-ready 60 > /dev/null
o "fill -12 199 -12 12 199 12 grass_block"; o "fill -5 200 3 5 203 6 stone_bricks"; o "fill 0 200 3 0 200 6 air"; o "setblock 2 200 1 lantern"; o "fillbiome -12 196 -12 12 208 12 plains"; sleep 1; o "gamemode survival"; o "clear @s"

ctl key c down > /dev/null; sleep 0.6; ctl move forward 1.2 > /dev/null
ctl key f5 tap > /dev/null; desde 3.4 201.6 -1.6 38 20 55; foto arrastrarse 1.5; ctl camera off > /dev/null; ctl key f5 tap > /dev/null; ctl key f5 tap > /dev/null; ctl key c up > /dev/null

o "tp @s 0.5 200 -3.5 180 10"; o "effect give @s hunger 6 60 true"; sleep 6; o "effect clear @s"; foto comida-sin
o "effect give @s farmersdelight:nourishment 60 0 true"; foto comida-nutrido
