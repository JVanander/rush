#!/usr/bin/env bash
# Saca las fotos de esta página: arma una cocina y una huerta con Farmer's Delight dentro de Horizon, sin ventana.
#   bash fotos.sh [carpeta]      (por defecto, build/fotos; antes hay que correr mod/build.sh con el mod)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; F=$(realpath -m "${1:-build/fotos}"); mkdir -p "$F"
# El mundo va al disco: en muchos equipos /tmp vive en la memoria. Allá queda solo el canal para hablar con el juego.
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$CANAL"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 240 "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 1280 --height 720 --control-socket "$CANAL/s.sock" > "$T/juego.txt" 2>&1 & JUEGO=$!
ctl() { timeout 60 "$CTL" --socket "$CANAL/s.sock" "$@" 2>&1; }
o() { ctl command "$1" | grep -iE 'error|unknown|incorrect|<--' | cut -c1-200; }
foto() { sleep "${2:-1}"; ctl screenshot "$F/$1.png" > /dev/null; echo "$F/$1.png"; }
desde() { ctl camera pose $(awk "BEGIN { print $X + $1, $Y + $2, $Z + $3 }") "$4" "$5" --fov "$6" | grep error; }
for _ in $(seq 200); do [ -S "$CANAL/s.sock" ] && break; sleep 0.2; done
ctl open fotos 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
o "gamerule spawn_mobs false"; o "gamerule random_tick_speed 0"; o "time set 2500"; o "gamerule advance_time false"; o "weather clear"; o "gamerule show_advancement_messages false"
X=-320 Y=62 Z=-224 # una llanura de la semilla 8, junto al agua
o "gamemode spectator"; ctl tp $X 90 $Z > /dev/null; ctl wait-ready 60 > /dev/null; sleep 5
FD=farmersdelight
b() { o "setblock $((X+$1)) $((Y+$2)) $((Z+$3)) $4"; }; f() { o "fill $((X+$1)) $((Y+$2)) $((Z+$3)) $((X+$4)) $((Y+$5)) $((Z+$6)) $7"; }
f -14 1 -12 14 14 12 air; f -14 0 -12 14 0 12 grass_block; f -14 -2 -12 14 -1 12 dirt

# La cocina
f -5 0 0 4 0 6 spruce_planks; f -5 1 6 4 4 6 bricks; f -5 1 0 -5 4 6 stripped_oak_log; f 4 1 5 4 4 6 stripped_oak_log; f -5 5 0 4 5 6 "spruce_slab[type=bottom]"
f -4 1 5 3 1 5 "$FD:oak_cabinet[facing=north]"; b -1 1 5 "$FD:stove[lit=true,facing=north]"; b 0 1 5 "$FD:stove[lit=true,facing=north]"
b -1 2 5 "$FD:cooking_pot[facing=north]"; b 0 2 5 "$FD:skillet[facing=north]"; b 1 2 5 "$FD:cutting_board[facing=north]"; b 2 2 5 "$FD:apple_pie[facing=north]"
b 3 2 5 "$FD:honey_glazed_ham_block[facing=north]"; b -2 2 5 "$FD:roast_chicken_block[facing=north]"; b -3 2 5 "$FD:sweet_berry_cheesecake[facing=north,bites=1]"; b -4 2 5 "$FD:stuffed_pumpkin_block[facing=north]"
f -4 4 5 -2 4 5 "$FD:cherry_cabinet[facing=north]"; f 1 4 5 3 4 5 "$FD:cherry_cabinet[facing=north]"; f -1 4 5 0 4 5 "lantern[hanging=true]"
b -4 1 3 "$FD:tomato_crate"; b -4 1 2 "$FD:cabbage_crate"; b -4 2 3 "$FD:onion_crate"; b -4 2 2 "$FD:wooden_basket[facing=up]"; b -4 1 1 "$FD:rice_bale"; b 3 1 4 "$FD:carrot_crate"; f -1 1 2 1 1 3 "$FD:canvas_rug"

# La huerta
f 0 0 -9 0 0 -5 water; f -9 0 -9 -9 0 -5 water; f -5 0 -9 -5 0 -5 dirt_path
f -8 0 -9 -6 0 -5 "farmland[moisture=7]"; f -4 0 -9 -1 0 -5 "farmland[moisture=7]"; f 1 0 -9 4 0 -5 "farmland[moisture=7]"
f -8 1 -9 -6 1 -5 "$FD:cabbages[age=7]"; f -4 1 -9 -3 1 -5 "$FD:onions[age=7]"; f -2 1 -9 -1 1 -5 "$FD:tomatoes[age=3]"; f 1 1 -9 4 1 -5 "$FD:tomatoes[age=3]"
for z in -9 -7 -5; do for x in 1 3; do b $x 2 $z "$FD:tomatoes_on_rope[age=2]"; b $x 3 $z "$FD:tomatoes_on_rope[age=3]"; b $x 4 $z "$FD:rope"; done; done
f 7 -1 -9 8 -1 -5 dirt; f 7 0 -9 8 0 -5 water; f 7 0 -9 8 0 -5 "$FD:rice[supporting=true,age=3]"; f 7 1 -9 8 1 -5 "$FD:rice_panicles[age=3]"
b 10 1 -7 "$FD:wild_tomatoes"; b 11 1 -5 "$FD:wild_cabbages"; b 10 1 -9 "$FD:wild_onions"; b 9 1 -4 "$FD:wild_carrots"
o "kill @e[type=item]"; ctl tp $X.5 $((Y+2)) $((Z-1)).5 > /dev/null; sleep 1

desde 0.0 2.7 0.9 0 10 80; foto cocina
desde -0.5 5.2 -1.0 180 32 80; foto huerta
desde 9.5 7.5 -15.5 32 20 75; foto casa

for _ in $(seq 600); do grep -aqE 'Java (está listo|no arrancó)' "$T/juego.txt" && break; sleep 0.3; done
# Lo que el mod dibuja encima de sus bloques: la carne en la sartén y el repollo en la tabla
dentro() { o "data merge block $((X+$1)) $((Y+2)) $((Z+5)) {Inventory:{Items:[{Slot:0b,id:\"$2\",count:$3}]}${4:-}}"; }
dentro 0 minecraft:beef 3 ",CookTimeTotal:600"; dentro 1 $FD:cabbage 1
desde 1.0 3.7 3.7 0 42 62; foto comida 2

# La olla cocinando, con su pantalla original
ctl camera off > /dev/null
o "gamemode survival"; o "clear @s"; ctl tp $X.5 $((Y+1)).2 $((Z+3)).5 > /dev/null; sleep 1 # un poco arriba, para no quedar dentro de la alfombra
for c in minecraft:beef:3 minecraft:carrot:3 minecraft:potato:3 minecraft:bowl:6 $FD:tomato:5 $FD:iron_knife:1 $FD:cabbage:4 $FD:onion:7; do o "give @s ${c%:*} ${c##*:}"; done; sleep 0.8
ctl interact $((X-1)) $((Y+2)) $((Z+5)) | grep error; sleep 1; for c in 0 1 2 3; do ctl click-slot $c shift > /dev/null; done
foto olla 6

# Los carteles de lona, uno de ellos a medio escribir
ctl close > /dev/null; o "clear @s"; ctl tp $X.5 $((Y+1)) $((Z-2)).5 0 8 > /dev/null; sleep 1
cartel() { b $1 1 1 "$FD:$2canvas_sign[rotation=8]{front_text:{messages:[\"$3\",\"$4\",\"\",\"\"],color:\"$5\"}}"; }
cartel -2 red_ Guiso "de res" white; cartel 0 "" "" "" black; cartel 2 green_ Tomates frescos white; sleep 0.5
ctl interact $X $((Y+1)) $((Z+1)) | grep error; sleep 1; ctl type "Sopa de hoy:" > /dev/null; ctl key down tap > /dev/null; ctl type calabaza > /dev/null
foto carteles
ctl quit > /dev/null; wait $JUEGO; grep -a '\[rush\].*error' "$T/juego.txt" || true
