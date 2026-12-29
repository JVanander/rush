#!/usr/bin/env bash
# Los mods cambian las pantallas del juego. Abre un cofre, un comerciante y la mochila, hace clic en lo que agregó un mod,
# revisa que haya hecho lo suyo y saca fotos.
#
#   bash probar.sh [carpeta]                   (por defecto, build/pruebas)
#   RUSH_SIN_PANTALLAS=1 bash probar.sh        el control: sin el cambio, tiene que fallar
#
# Antes: bash ../../mod/build.sh con Fabric API, ClientSort, Villager Names, Collective.
set -uo pipefail
cd "$(dirname "$0")"; R=$(cd ../.. && pwd); CTL=$R/local/horizon/target/fast/horizon-ctl
S=$(realpath -m "${1:-${SALIDA:-build/pruebas}}"); mkdir -p "$S" build
T=$(mktemp -d "$PWD/build/mundo-XXXXXX"); CANAL=$(mktemp -d); trap 'kill ${JUEGO:-} 2>/dev/null; rm -rf "$T" "$CANAL"' EXIT; mkdir -p "$T/partida/juego"
printf "tutorialStep:none\nguiScale:3\nrenderDistance:4\nsimulationDistance:5\n" > "$T/partida/juego/options.txt"
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
JAVA_TOOL_OPTIONS=${JAVA_TOOL_OPTIONS:--Xmx1400m} PARTIDA=$T/partida HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0 \
  timeout 400 nice "${AISLADO[@]}" bash "$R/mod/jugar.sh" --directo --offscreen --width 1280 --height 720 --control-socket "$CANAL/s.sock" > "$S/juego.txt" 2>&1 & JUEGO=$!

ctl() { timeout 60 "$CTL" --socket "$CANAL/s.sock" "$@" 2>&1; }
hacer() { ctl command "$1" > /dev/null; }
foto() { sleep "${2:-1}"; ctl screenshot "$S/$1.png" > /dev/null; echo "         foto: $S/$1.png"; }
fallos=0; bien=0; antes=$SECONDS
ver() { # ver QUÉ TEXTO RESPUESTA
  kill -0 "$JUEGO" 2>/dev/null || { echo "  FALLÓ  el juego se cerró antes de: $1"; exit 1; }
  if grep -qE -- "$2" <<< "${3//$'\n'/ }"; then echo "  bien   $1"; bien=$((bien + 1)); else echo "  FALLÓ  $1"; echo "         ${3:0:400}"; fallos=$((fallos + 1)); fi
}
for _ in $(seq 300); do [ -S "$CANAL/s.sock" ] && break; sleep 0.2; done
ctl open pantallas 8 survival > /dev/null; ctl wait-ready 120 > /dev/null
for _ in $(seq 900); do grep -aqE 'Java (está listo|no arrancó)' "$S/juego.txt" && break; sleep 0.2; done
hacer "gamerule spawn_mobs false"; hacer "gamerule advance_time false"; hacer "time set noon"
hacer "fill -7 199 -7 7 199 7 stone"; hacer "tp @s 0.5 200 0.5 0 30"; sleep 2; hacer "clear @s"

echo "== pantallas"
# Un cofre desordenado, con el mismo ítem repartido.
cofre() { ctl command "data get block 0 200 2 Items" | sed 's/\\"//g'; }
casillas() { cofre | grep -oE 'Slot: [0-9]+b' | wc -l; }
hacer "setblock 0 200 2 chest[facing=north]{Items:[{Slot:4b,id:\"minecraft:stone\",count:10},{Slot:9b,id:\"minecraft:apple\",count:2},{Slot:13b,id:\"minecraft:diamond\",count:3},{Slot:22b,id:\"minecraft:stone\",count:7},{Slot:26b,id:\"minecraft:diamond\",count:2}]}"
sleep 1; ctl interact 0 200 2 > /dev/null; foto cofre-antes 3
ver "el cofre empieza con cinco casillas ocupadas" '^5$' "$(casillas)"
# El botón de ordenar el cofre que puso ClientSort.
ctl click-at ${BOTON_ORDENAR:-303 60} > /dev/null; foto cofre-ordenado 2
ver "el botón de ClientSort juntó y ordenó el cofre" '^3$' "$(casillas)"
ver "y no se perdió nada" '^24$' "$(cofre | grep -oE 'count: [0-9]+' | awk '{s += $2} END {print s}')"
ctl close > /dev/null; sleep 0.5

# Un aldeano con oficio: Villager Names pone su nombre y oficio en la pantalla de comercio.
hacer "summon villager 0 200 2 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f],VillagerData:{type:\"minecraft:plains\",profession:\"minecraft:farmer\",level:2},Xp:10}"
hacer "setblock 0 200 2 air"; hacer "tp @s 0.5 200 0.5 0 10"; sleep 1.5
aldeano=$(ctl entities | python3 -I -c 'import json,sys; d=json.load(sys.stdin); l=d.get("entities", d) if isinstance(d, dict) else d; print(next(e["id"] for e in l if "villager" in str(e)))' 2>/dev/null)
ctl interact-entity "$aldeano" > /dev/null; foto comercio 3
ver "la pantalla de comercio dice cómo se llama el aldeano" 'cambió el título de la pantalla: [A-Z]' "$(grep -a 'cambió el título' "$S/juego.txt" | tail -1)"
ctl close > /dev/null

# La mochila: si la de Java falla detrás de la de Horizon, queda anotado y sale abajo.
hacer "give @s stone 5"; ctl open-inventory > /dev/null; foto mochila 3
ver "la mochila se abre con lo que hay dentro" 'inventory' "$(ctl state)"
ctl close > /dev/null; sleep 0.5

ctl quit > /dev/null; wait $JUEGO 2>/dev/null; JUEGO=""
grep -aE '\[rush\].*(error|falló|panick|no se entendió|no aceptó|no pueden cambiar)' "$S/juego.txt" | sort -u | cut -c1-300 | sed 's/^/  FALLÓ  /' | tee "$S/quejas.txt"
echo "$bien bien, $((fallos + $(wc -l < "$S/quejas.txt"))) fallos, $((SECONDS - antes)) s"; [ -z "${AL_CERRAR:-}" ] || touch "$AL_CERRAR"
[ $fallos = 0 ] && [ ! -s "$S/quejas.txt" ]
