#!/usr/bin/env bash
# Saca la animación de esta página: un gólem de hierro cae de un puñetazo, por el mod Creative One-Punch. Sin abrir ninguna ventana.
#   bash fotos.sh [carpeta]      (por defecto, build/fotos; antes hay que correr mod/build.sh con los mods. Usa la librería Pillow de Python)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; F=$(realpath -m "${1:-build/fotos}"); mkdir -p "$F"
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$CANAL"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
JAVA_TOOL_OPTIONS=-Xmx1400m PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 240 nice "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 1280 --height 720 --control-socket "$CANAL/s.sock" > "$T/juego.txt" 2>&1 & JUEGO=$!
ctl() { timeout 60 "$CTL" --socket "$CANAL/s.sock" "$@" 2>&1; }
o() { ctl command "$1" | grep -iE 'error|unknown|incorrect|<--' | cut -c1-200; }
desde() { ctl camera pose $(awk "BEGIN { print $X + $1, $Y + $2, $Z + $3 }") "$4" "$5" --fov "$6" | grep error; }
for _ in $(seq 200); do [ -S "$CANAL/s.sock" ] && break; sleep 0.2; done
ctl open fotos 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
for r in "spawn_mobs false" "random_tick_speed 0" "advance_time false" "show_advancement_messages false"; do o "gamerule $r"; done; o "weather clear"; o "time set 2500"
X=-320 Y=62 Z=-224 # una llanura de la semilla 8, junto al agua
o "gamemode spectator"; ctl tp $X 90 $Z > /dev/null; ctl wait-ready 60 > /dev/null; sleep 4
f() { o "fill $((X+$1)) $((Y+$2)) $((Z+$3)) $((X+$4)) $((Y+$5)) $((Z+$6)) $7"; }
s() { o "summon $1 $((X+$2)) $((Y+$3)) $((Z+$4)) ${5:-}"; }
f -14 1 -12 14 14 14 air; f -14 0 -12 14 0 14 grass_block; f -14 -2 -12 14 -1 14 dirt; o "kill @e[type=!player]"
for _ in $(seq 600); do grep -aqE 'Java (está listo|no arrancó)' "$T/juego.txt" && break; sleep 0.3; done; sleep 14 # que se vayan los carteles de la esquina

tira() { # tira NOMBRE CUANTAS    muchas fotos seguidas, y de ahí una animación con el tiempo que pasó de verdad entre una y otra
  rm -rf "$T/$1"; mkdir -p "$T/$1"; for k in $(seq -w "$2"); do ctl screenshot "$T/$1/$k-$(date +%s%3N).png" > /dev/null; done; python3 -I ../fase-15/animar.py "$T/$1" "$F/$1.gif"
}
# Un puñetazo, visto por quien lo da
o "gamemode creative"; ctl tp $(awk "BEGIN { print $X + 0.5, $Y + 1, $Z - 1.8 }") > /dev/null; o "clear @s"; ctl select 1 > /dev/null
s iron_golem 0 1 1 "{NoAI:1b,Rotation:[180f,0f]}"; sleep 1; ctl look 0 -4 > /dev/null; sleep 0.6
(sleep 1; ctl attack > /dev/null) & tira golpe 45; wait %2 2>/dev/null
ctl quit > /dev/null; wait $JUEGO; grep -a '\[rush\].*error' "$T/juego.txt" || true
