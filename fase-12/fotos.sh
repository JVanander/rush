#!/usr/bin/env bash
# Saca las fotos de esta página: una casa armada con los bloques de los mods, dentro de Horizon y sin ventana.
#   bash fotos.sh [carpeta]      (por defecto, build/fotos; antes hay que correr mod/build.sh con los mods)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; F=$(realpath -m "${1:-build/fotos}"); mkdir -p "$F"
mkdir -p build; T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$CANAL"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
JAVA_TOOL_OPTIONS=-Xmx1400m PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 240 nice "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 1280 --height 720 --control-socket "$CANAL/s.sock" > "$T/juego.txt" 2>&1 & JUEGO=$!
ctl() { timeout 60 "$CTL" --socket "$CANAL/s.sock" "$@" 2>&1; }
o() { ctl command "$1" | grep -iE 'error|unknown|incorrect|<--' | cut -c1-200; }
foto() { sleep "${2:-1}"; ctl screenshot "$F/$1.png" > /dev/null; echo "$F/$1.png"; }
desde() { ctl camera pose $(awk "BEGIN { print $X + $1, $Y + $2, $Z + $3 }") "$4" "$5" --fov "$6" | grep error; }
for _ in $(seq 200); do [ -S "$CANAL/s.sock" ] && break; sleep 0.2; done
ctl open fotos 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
o "gamerule spawn_mobs false"; o "gamerule random_tick_speed 0"; o "time set 2500"; o "gamerule advance_time false"; o "weather clear"; o "gamerule show_advancement_messages false"
X=-320 Y=62 Z=-224 # una llanura de la semilla 8, junto al agua
o "gamemode spectator"; ctl tp $X 90 $Z > /dev/null; ctl wait-ready 60 > /dev/null; sleep 4
BE=beautify FD=farmersdelight WC=windchimes
b() { o "setblock $((X+$1)) $((Y+$2)) $((Z+$3)) $4"; }; f() { o "fill $((X+$1)) $((Y+$2)) $((Z+$3)) $((X+$4)) $((Y+$5)) $((Z+$6)) $7"; }
f -12 1 -10 12 14 10 air; f -12 0 -10 12 0 10 grass_block; f -12 -2 -10 12 -1 10 dirt

# La sala
f -5 0 0 5 0 6 stoneworks:sandstone_tiles; f -2 0 1 2 0 4 stoneworks:mossy_purpur_bricks; f -5 1 6 5 5 6 white_terracotta; f -5 1 0 -5 5 6 stripped_oak_log; f 5 1 0 5 5 6 stripped_oak_log; f -5 5 0 5 5 6 spruce_planks
f -4 1 5 4 1 5 bookshelf; b 0 1 5 "$BE:botanist_workbench[facing=north]"; b -4 1 5 "$FD:oak_cabinet[facing=north]"; b 4 1 5 "$FD:stove[lit=true,facing=north]"
b -3 2 5 "$BE:bookstack[bookstack_model=2,facing=north]"; b -2 2 5 "$BE:lamp_candelabra[on=true,facing=north]"; b 0 2 5 "$BE:multi_flower_pot[facing=north]"; b 2 2 5 "$BE:lamp_jar[fill_level=12]"; b 3 2 5 "$BE:bookstack[bookstack_model=5,facing=north]"
b 4 2 5 "$FD:cooking_pot[facing=north]"; b -4 2 5 "$FD:apple_pie[facing=north]"
b -3 4 5 "$BE:oak_picture_frame[facing=north,frame_motive=3]"; b -1 4 5 "$BE:cherry_picture_frame[facing=north,frame_motive=8]"; b 1 4 5 "$BE:dark_oak_picture_frame[facing=north,frame_motive=12]"; b 3 4 5 "$BE:spruce_picture_frame[facing=north,frame_motive=1]"
b -3 4 3 "$BE:lamp_bamboo[hanging=true,on=true]"; b 3 4 3 "$BE:lamp_light_bulb[hanging=true,on=true]"; b 0 4 3 "$BE:lamp_candelabra_red[hanging=true,on=true,facing=north]"
b -1 4 3 "$BE:rope[axis=y]"; b -1 3 3 "$BE:hanging_pot[hanging=true,potflower=5,grown=true]"; b 1 4 3 "$BE:rope[axis=y]"; b 1 3 3 "$BE:hanging_pot[hanging=true,potflower=9,grown=true]"
b -2 4 1 "$WC:iron_chime"; b 0 4 1 "$WC:copper_chime"; b 2 4 1 "$WC:bamboo_chime"
for x in -4 -3 3 4; do b $x 4 0 "$BE:oak_blinds[facing=north,open=true]"; b $x 3 0 "$BE:oak_blinds[facing=north,open=true]"; done
b -6 1 2 "$BE:oak_trellis[facing=west,flowers=1]"; b -6 2 2 "$BE:oak_trellis[facing=west,flowers=2]"; b -6 1 3 "$BE:spruce_trellis[facing=west,flowers=3]"; b -6 2 3 "$BE:spruce_trellis[facing=west,flowers=5]"; b -6 1 4 "$BE:cherry_trellis[facing=west,flowers=4]"; b -6 2 4 "$BE:cherry_trellis[facing=west,flowers=6]"
# La mesa de crafteo, con algo a medio hacer encima, y un muro con piedras de Stoneworks
b -3 1 3 "visualworkbench:minecraft/crafting_table{Items:[{Slot:0b,id:\"minecraft:diamond\",count:1},{Slot:1b,id:\"minecraft:diamond\",count:1},{Slot:2b,id:\"minecraft:diamond\",count:1},{Slot:4b,id:\"minecraft:stick\",count:1},{Slot:7b,id:\"minecraft:stick\",count:1}]}"
n=0; for p in mossy_basalt_bricks cracked_granite_bricks diorite_tiles tuff_shingles dripstone_pavers blackstone_shingles calcite_shingles obsidian_pillar dark_prismarine_shingles cinnabar_plates mossy_purpur_bricks andesite_plates red_sandstone_shingles sandstone_tiles prismarine_pavers mossy_tuff_bricks; do
  x=$((8 + n % 8)) y=$((1 + n / 8 * 2)); f $x $y 3 $x $((y+1)) 3 stoneworks:$p; n=$((n+1)); done
o "kill @e[type=item]"; ctl tp $X.5 $((Y+2)) $((Z-1)).5 > /dev/null
for _ in $(seq 600); do grep -aqE 'Java (está listo|no arrancó)' "$T/juego.txt" && break; sleep 0.3; done; sleep 7 # que se vayan los carteles de la esquina

desde 0.5 3.0 -2.6 0 4 75; foto sala
desde 0.5 3.6 -0.6 0 -22 50; foto campanas
desde -10.5 3.0 3.5 -90 6 55; foto celosias
desde 0.5 3.2 2.2 0 24 70; foto repisa
desde -2.1 3.5 1.7 12 36 50; foto mesa
desde 12.5 2.6 -2.6 0 -3 70; foto muro
# El globo de ayuda de un objeto, con Shift; después, las pestañas del menú creativo, con los objetos de los mods
ctl camera off > /dev/null; o "gamemode creative"; ctl tp $X.5 $((Y+1)) $((Z+3)).5 > /dev/null; sleep 0.5
o "gamemode survival"; o "give @s beautify:hanging_pot"; sleep 0.4; ctl key e tap > /dev/null; sleep 0.6; ctl scroll-at 141 187 1 > /dev/null; ctl key shift down > /dev/null
foto globo 6; ctl key shift up > /dev/null; ctl key esc tap > /dev/null; o "gamemode creative"; sleep 0.5; ctl key e tap > /dev/null
foto menu 2; ctl ui 2>/dev/null | grep -oE '"[a-z_]*tab[^,]*' | sort -u | head -30
ctl quit > /dev/null; wait $JUEGO; grep -a '\[rush\].*error' "$T/juego.txt" || true
