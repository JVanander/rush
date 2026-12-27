#!/usr/bin/env bash
# Saca las imágenes de esta página: dos campos que crecen distinto, y un farol colgado. Sin abrir ninguna ventana.
#   bash fotos.sh [carpeta]      (por defecto, build/fotos; antes hay que correr mod/build.sh con los mods. Usa la librería Pillow de Python)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; F=$(realpath -m "${1:-build/fotos}"); mkdir -p "$F"
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$CANAL"' EXIT; mkdir -p "$T/partida/juego" "$T/lluvia"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
JAVA_TOOL_OPTIONS=-Xmx1400m PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 240 nice "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 1280 --height 720 --control-socket "$CANAL/s.sock" > "$T/juego.txt" 2>&1 & JUEGO=$!
ctl() { timeout 60 "$CTL" --socket "$CANAL/s.sock" "$@" 2>&1; }
o() { ctl command "$1" | grep -iE 'error|unknown|incorrect|<--' | cut -c1-200; }
desde() { ctl camera pose $(awk "BEGIN { print $X + $1, $Y + $2, $Z + $3 }") "$4" "$5" --fov "$6" | grep error; }
for _ in $(seq 200); do [ -S "$CANAL/s.sock" ] && break; sleep 0.2; done
ctl open fotos 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
for r in "spawn_mobs false" "random_tick_speed 0" "advance_time false" "advance_weather false" "show_advancement_messages false"; do o "gamerule $r"; done; o "weather clear"; o "time set 4000"
X=-320 Y=62 Z=-224 # una llanura de la semilla 8, junto al agua
f() { o "fill $((X+$1)) $((Y+$2)) $((Z+$3)) $((X+$4)) $((Y+$5)) $((Z+$6)) $7"; }
b() { o "setblock $((X+$1)) $((Y+$2)) $((Z+$3)) $4"; }
ctl tp $X 90 $Z > /dev/null; ctl wait-ready 60 > /dev/null; sleep 4
f -14 1 -12 14 14 14 air; f -14 0 -12 14 0 14 grass_block; f -14 -2 -12 14 -1 14 dirt; o "kill @e[type=!player]"

# Un farol contra una pared, puesto por el jugador
f -3 1 3 3 4 3 stone_bricks; ctl tp $(awk "BEGIN { print $X + 0.5, $Y + 1, $Z + 0.5 }") > /dev/null; o "item replace entity @s hotbar.0 with lantern 3"; ctl select 1 > /dev/null
for _ in $(seq 600); do grep -aqE 'Java (está listo|no arrancó)' "$T/juego.txt" && break; sleep 0.3; done; sleep 14 # que se vayan los carteles de la esquina
for a in 30 -30; do ctl look $a 0 > /dev/null; sleep 0.5; ctl use-item > /dev/null; sleep 0.5; done
o "gamemode spectator"; o "time set 13200"; desde 3.2 2.6 -1.2 38 10 50; sleep 2; ctl screenshot "$F/farol.png" > /dev/null; o "time set 4000"
f -3 1 3 3 4 3 air; f -4 1 0 4 4 2 air

# Dos campos iguales. El de la derecha tiene un techo de vidrio
for x in -8 1; do f $x 0 -4 $((x + 6)) 0 4 "farmland[moisture=7]"; f $x 0 0 $((x + 6)) 0 0 water; f $x 1 -4 $((x + 6)) 1 4 wheat; f $x 1 0 $((x + 6)) 1 0 air; done
f -9 5 -5 -1 5 5 glass; for x in -9 -1; do for z in -5 5; do f $x 1 $z $x 4 $z oak_fence; done; done
o "weather rain"; desde 0 9 -13 0 36 40; sleep 8; o "gamerule random_tick_speed 150"
for k in $(seq -w 32); do ctl screenshot "$T/lluvia/$k-$(date +%s%3N).png" > /dev/null; sleep 0.6; done
python3 -I ../fase-15/animar.py "$T/lluvia" "$F/lluvia.gif" 560
ctl quit > /dev/null; wait $JUEGO; grep -a '\[rush\].*error' "$T/juego.txt" || true
