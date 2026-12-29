#!/usr/bin/env bash
# Prueba de objetos y avisos de datos, con Penchant y el mod de prueba de esta carpeta.
#   bash probar.sh            con el cambio: todo debe salir bien
#   bash probar.sh control    sin el cambio (RUSH_SIN_ENCANTOS): deben FALLAR las cuatro comprobaciones
# Antes: bash mod-prueba/build.sh fabric-api.jar, y bash ../../mod/build.sh fabric-api.jar penchant.jar mod-prueba/build/pruebaencantos.jar
# MODS_TXT y JUEGO_DIR permiten usar un juego ya armado con más mods, siempre que incluya a Penchant.
set -uo pipefail
cd "$(dirname "$0")"; F=$PWD; R=$(cd ../.. && pwd)
: "${MINECRAFT_DIR:=$R/local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
source ../../fase-2/rutas.sh; source ../../mod/datos-donde.sh
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
CTL=$R/local/horizon/target/fast/horizon-ctl
JUEGO_DIR=${JUEGO_DIR:-$(readlink -f "$R/mod/build/juego")}; MODS_TXT=${MODS_TXT:-$R/mod/build/mods.txt}
SALIDA=$(realpath -m "${SALIDA:-$F/build}")/${1:-cambio}; mkdir -p "$SALIDA"
[ "${1:-}" != control ] || export RUSH_SIN_ENCANTOS=1
T=$(mktemp -d "$SALIDA/mundo-XXXXXX"); Z=$(mktemp -d); JUEGO=""
trap 'kill ${JUEGO:-} 2>/dev/null; sleep 1; rm -rf "$T" "$Z"' EXIT
mkdir -p "$T"/{casa/jars,datos,config,juego,mundo}
{ cat "$MODS_TXT"; echo "$F/mod-prueba/build/pruebaencantos.jar"; } | awk -F/ '!visto[$NF]++' > "$T/mods.txt"
while read -r j; do ln -s "$j" "$T/casa/jars/$(sha512sum "$j" | cut -d' ' -f1).jar"; done < "$T/mods.txt"
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\nrenderDistance:4\nsimulationDistance:5\n" > "$T/juego/options.txt"
export HORIZON_HOME=$T/casa HORIZON_LAUNCHER_HOME=$T/casa XDG_DATA_HOME=$T/datos XDG_CONFIG_HOME=$T/config HORIZON_LAUNCHER_NO_SELF_UPDATE=1 HORIZON_NO_AUDIO=1 HORIZON_CONTROLLER_OUTPUT=0
export CARPETA_MUNDO=$T/mundo RUSH_BUILD=$R/mod/build/java RUSH_MINECRAFT=$MC_JAR RUSH_MODS=$(paste -sd';' "$T/mods.txt")
export JAVA_TOOL_OPTIONS=${JAVA_TOOL_OPTIONS:--Xmx1500m}
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
LOG=$SALIDA/juego.txt
LD_LIBRARY_PATH="$JAVA_HOME/lib/server" timeout 600 nice -n 10 "${AISLADO[@]}" "$JUEGO_DIR/horizon-client" --offscreen --width 1280 --height 720 \
  --control-socket "$Z/s.sock" --resources "$DATOS" --game-dir "$T/juego" --home "$T/casa" > "$LOG" 2>&1 & JUEGO=$!
ctl() { timeout 90 "$CTL" --socket "$Z/s.sock" "$@" 2>&1; }
hacer() { ctl command "$1" > /dev/null; }
FALLOS=0; BIEN=0; antes=$SECONDS; echo "== encantos"
ver() { if grep -qE -- "$2" <<< "$3"; then echo "  bien   $1"; BIEN=$((BIEN + 1)); else echo "  FALLÓ  $1"; echo "         ${3:0:300}"; FALLOS=$((FALLOS + 1)); fi; }
for _ in $(seq 600); do [ -S "$Z/s.sock" ] && break; kill -0 $JUEGO 2>/dev/null || { echo "Horizon no abrió"; tail -20 "$LOG"; exit 1; }; sleep 0.2; done
ctl open prueba 8 creative > /dev/null; ctl wait-ready 180 > /dev/null
for _ in $(seq 900); do grep -qaE 'Java (está listo|no arrancó)' "$LOG" && break; sleep 0.2; done
grep -aq 'Java está listo' "$LOG" || { echo "Java no arrancó"; tail -30 "$LOG"; exit 1; }
hacer "gamerule spawn_mobs false"; hacer "time set noon"; hacer "fill -5 199 -5 5 199 5 stone"; hacer "tp @s 0.5 200 0.5 0 0"; ctl wait-ready 60 > /dev/null

# 1. El globo de un objeto encantado. Lo arma el objeto y ahí van los injertos de Penchant: en un libro
# quita el nivel del nombre; en una herramienta deja el nivel y avisa de la tecla que muestra el avance.
# Se toma el objeto del primer hueco de la barra y se vuelve a dejar: el ratón queda encima y sale el globo.
# click-at usa píxeles de interfaz (los de la imagen de 1280x720 entre 3).
globo() {
  hacer "clear @s"; hacer "give @s $1"; sleep 1
  ctl open-inventory > /dev/null; sleep 0.5
  ctl click-at 133 172 > /dev/null; sleep 0.6; ctl click-at 133 172 > /dev/null; sleep 2
  ctl screenshot "$SALIDA/$2.png" > /dev/null; ctl close > /dev/null; sleep 0.5
  grep -a '\[prueba\] globo:' "$LOG" | grep -a 'Sharpness' | tail -1 | sed 's/.*globo: //'
}
ver "en un libro el encantamiento sale sin nivel" 'Sharpness( \||$)' "$(globo 'enchanted_book[stored_enchantments={"minecraft:sharpness":5}]' libro)"
ver "en una espada sale el aviso del avance" 'show_progress|See progress' "$(globo 'diamond_sword[enchantments={"minecraft:sharpness":5}]' espada)"

# 2. Comer cualquier cosa: el mod de prueba cambió ItemStack.finishUsingItem.
hacer "clear @s"; hacer "gamemode survival"; hacer "effect give @s hunger 3 100"; sleep 4; hacer "give @s bread 4"; sleep 0.5
ctl select bread > /dev/null; ctl look 0 0 > /dev/null; ctl use-item --hold 2.5 > "$SALIDA/comer.json"; sleep 1; ctl inventory > "$SALIDA/inventario.json"
ver "al terminar de comer corre lo del mod" 'glowing' "$(ctl effects)"

# 3. /reload avisa a los mods.
hacer "reload"; for _ in $(seq 100); do grep -aq '\[prueba\] recarga' "$LOG" && break; sleep 0.3; done
ver "el mod se entera del /reload" 'recarga true' "$(grep -a '\[prueba\] recarga' "$LOG" | tail -1)"

ctl quit > /dev/null; wait $JUEGO 2>/dev/null; JUEGO=""
echo "$BIEN bien, $FALLOS fallos, $((SECONDS - antes)) s"; [ -z "${AL_CERRAR:-}" ] || touch "$AL_CERRAR"
[ $FALLOS = 0 ]
