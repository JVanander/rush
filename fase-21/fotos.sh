#!/usr/bin/env bash
# Saca las fotos de esta página: aldeanos con nombre, y la caña de azúcar antes y después del polvo de hueso.
#   bash fotos.sh [carpeta]      (por defecto, build/fotos; antes hay que correr mod/build.sh con los mods)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; F=$(realpath -m "${1:-build/fotos}"); mkdir -p "$F"
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$CANAL"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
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
o "fill -12 199 -12 12 199 12 grass_block"; o "fillbiome -12 196 -12 12 208 12 plains"
o "fill -4 199 6 4 199 8 dirt_path"; for x in -4 4; do o "setblock $x 200 8 oak_fence"; o "setblock $x 201 8 lantern"; done; sleep 1

for x in -2.2 0.3 2.6; do o "summon villager $x 200 5.2 {NoAI:1b,Silent:1b,Rotation:[180f,0f],VillagerData:{type:\"minecraft:plains\",profession:\"minecraft:farmer\",level:1}}"; sleep 0.4; done
o "execute as @e[type=villager] run data merge entity @s {CustomNameVisible:1b}"; o "clear @s"; o "tp @s 0.5 200 -9 0 0"; desde 0.3 201.9 0.6 0 8 60; foto aldeanos 1.5; ctl camera off > /dev/null; o "tp @s 0.5 200 0.5 0 0"

o "kill @e[type=villager]"; sleep 1; o "kill @e[type=item]"; o "clear @s"; o "fill -4 198 0 4 198 5 stone"; o "fill -2 199 2 2 199 2 sand"; o "fill -2 199 3 2 199 3 water"; o "fill -2 200 2 2 200 2 sugar_cane"; o "give @s bone_meal 64"; sleep 1
lejos() { ctl select 9 > /dev/null; o "tp @s 0.5 200 -9 0 0"; desde 0.5 202 -3 0 1 60; }
lejos; foto cana-antes 6; ctl camera off > /dev/null; o "tp @s 0.5 200 0.5 0 0"; ctl select bone_meal > /dev/null; sleep 0.5
for x in -2 -1 0 1 2; do for _ in 1 2 3; do ctl interact $x 200 2 > /dev/null; sleep 0.25; done; done; sleep 1
lejos; foto cana-despues 2.5
