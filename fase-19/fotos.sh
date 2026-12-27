#!/usr/bin/env bash
# Saca la imagen de esta página: un mapa del Nether con Horizon solo y con los mods, y uno de la superficie visto desde lejos. Sin abrir ninguna ventana.
#   bash fotos.sh [carpeta]      (por defecto, build/fotos; antes hay que correr mod/build.sh con los mods. Usa la librería Pillow de Python)
set -uo pipefail
cd "$(dirname "$0")"; CTL=$PWD/../local/horizon/target/fast/horizon-ctl; F=$(realpath -m "${1:-build/fotos}"); mkdir -p "$F" build
T=""; CANAL=""; JUEGO=""; trap '[ -z "$JUEGO" ] || kill $JUEGO 2>/dev/null; [ -z "$T" ] || rm -rf "$T" "$CANAL"' EXIT
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
ctl() { timeout 60 "$CTL" --socket "$CANAL/s.sock" "$@" 2>&1; }
o() { ctl command "$1" | grep -iE 'error|unknown|incorrect|<--' | cut -c1-200; }
abre() { # abre VARIABLE=VALOR…
  T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); mkdir -p "$T/partida/juego"
  printf "tutorialStep:none\nguiScale:2\nchatVisibility:2\n" > "$T/partida/juego/options.txt"
  env "$@" JAVA_TOOL_OPTIONS=-Xmx1400m PARTIDA="$T/partida" HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 timeout 240 nice "${AISLADO[@]}" bash ../mod/jugar.sh --directo --offscreen --width 900 --height 720 --control-socket "$CANAL/s.sock" > "$T/juego.txt" 2>&1 & JUEGO=$!
  for _ in $(seq 200); do [ -S "$CANAL/s.sock" ] && break; sleep 0.2; done
  ctl open fotos 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
  o "gamemode survival"; for r in "spawn_mobs false" "fall_damage false" "advance_time false" "show_advancement_messages false"; do o "gamerule $r"; done; o "time set noon"
  for _ in $(seq 400); do grep -aqE 'Java (está listo|no arrancó)' "$T/juego.txt" && break; sleep 0.3; done
}
cierra() { ctl quit > /dev/null; wait $JUEGO; JUEGO=""; rm -rf "$T" "$CANAL"; T=""; }
nuevo() { o "clear @s"; o "item replace entity @s hotbar.0 with map"; ctl select 1 > /dev/null; sleep 0.4; ctl look 0 0 > /dev/null; ctl use-item > /dev/null; }
foto() { ctl look 0 65 > /dev/null; sleep 1; ctl hud off > /dev/null; ctl screenshot "$F/$1.png" > /dev/null; }
nether() { # el jugador vuela sobre el centro del mapa y lo deja pintarse
  o "effect give @s fire_resistance infinite 0 true"; o "effect give @s night_vision infinite 0 true"
  o "execute in minecraft:the_nether run fill -2 69 -2 2 74 2 air"; o "execute in minecraft:the_nether run tp @s 0.5 70 0.5"; ctl wait-ready 60 > /dev/null
  o "fill -2 69 -2 2 69 2 netherrack"; o "fill -2 70 -2 2 74 2 air"; nuevo; sleep "$1"
}
abre RUSH_SIN_BLOQUES=1; nether 10; foto solo; cierra
abre RUSH=1; nether 14; foto mods
o "execute in minecraft:overworld run tp @s 0.5 150 0.5"; ctl wait-ready 60 > /dev/null; o "effect give @s slow_falling infinite 0 true"; nuevo; sleep 8
o "tp @s 700.5 160 0.5"; ctl wait-ready 60 > /dev/null; sleep 2; foto lejos; cierra
python3 -I - "$F" <<'P' # las tres, una al lado de la otra
import sys; from PIL import Image
v = [Image.open(f'{sys.argv[1]}/{n}.png').convert('RGB') for n in ('solo', 'mods', 'lejos')]; w, h = v[0].size
o = Image.new('RGB', (w * 3 + 40, h), 'white')
for i, x in enumerate(v): o.paste(x, (i * (w + 20), 0))
o.resize((o.width // 2, h // 2), Image.LANCZOS).save(f'{sys.argv[1]}/mapas.png', optimize=True)
P
