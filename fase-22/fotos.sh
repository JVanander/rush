#!/usr/bin/env bash
# Saca dos fotos de esta página: una vaca enferma junto a una sana, y una araña trepando un muro. Las de pantallas salen de pantallas/probar.sh.
#   bash fotos.sh [carpeta]      (por defecto, build/fotos; antes hay que correr mod/build.sh con los mods)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; F=$(realpath -m "${1:-build/fotos}"); mkdir -p "$F"
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$CANAL"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
JAVA_TOOL_OPTIONS=-Xmx1400m PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 400 nice "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 1280 --height 720 --control-socket "$CANAL/s.sock" > "$T/juego.txt" 2>&1 & JUEGO=$!
ctl() { timeout 60 "$CTL" --socket "$CANAL/s.sock" "$@" 2>&1; }
o() { ctl command "$1" | grep -iE 'error|unknown|incorrect|<--' | cut -c1-200; }
foto() { sleep "${2:-1}"; ctl screenshot "$F/$1.png" > /dev/null; echo "$F/$1.png"; }
desde() { ctl camera pose "$1" "$2" "$3" "$4" "$5" --fov "$6" | grep error; }
for _ in $(seq 600); do [ -S "$CANAL/s.sock" ] && break; kill -0 $JUEGO 2>/dev/null || break; sleep 0.2; done
[ -S "$CANAL/s.sock" ] || { echo "Horizon no abrió:"; tail -5 "$T/juego.txt"; exit 1; }
ctl open fotos 8 creative > /dev/null; ctl wait-ready 120 > /dev/null || { echo "El mundo no abrió"; exit 1; }
o "gamerule spawn_mobs false"; o "time set noon"; o "gamerule advance_time false"; o "weather clear"; o "gamerule show_advancement_messages false"
o "fill -12 199 -12 12 199 12 grass_block"; o "tp @s 0.5 200 0.5 0 0"; ctl wait-ready 60 > /dev/null
o "fill -12 199 -12 12 199 12 grass_block"; o "fillbiome -12 196 -12 12 208 12 plains"
o "fill -4 199 6 4 199 8 dirt_path"; for x in -4 4; do o "setblock $x 200 8 oak_fence"; o "setblock $x 201 8 lantern"; done; sleep 1

sleep 1

o "tp @s 0.5 200 -9 0 0"
for x in -0.9 1.9; do o "summon cow $x 200 4 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[205f,0f]}"; sleep 0.5; done
o "animalweights set 0 @e[type=cow,sort=nearest,x=1.9,y=200,z=4,limit=1]"; desde 0.5 201.6 0.3 0 12 60; foto vacas 2; ctl camera off > /dev/null

# La araña trepa para llegar a quien está arriba del muro. Los otros lados son de vidrio, para que no se vaya.
o "kill @e[type=cow]"; o "gamemode survival"; o "effect give @s resistance 120 4 true"; o "effect give @s night_vision 120 0 true"
o "fill -3 200 1 3 208 7 glass"; o "fill -2 200 2 2 208 5 air"; o "fill -3 200 6 3 206 7 stone_bricks"; o "fill -3 207 6 3 208 7 air"; o "fill -3 200 1 3 208 1 barrier"
o "difficulty normal"; o "time set midnight"; o "tp @s 0.5 207 6.5 180 60"; sleep 1
o "summon spider 0.5 200 3.5 {PersistenceRequired:1b,Silent:1b}"; desde 0.5 203.5 -2.5 0 5 60
for i in 1 2 3 4 5 6; do foto arana-$i 0.7; done
