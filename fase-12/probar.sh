#!/usr/bin/env bash
# Juega con los mods del modpack dentro de Horizon y revisa que cada uno haga lo suyo.
# Usa el probador de la fase 11, con otras escenas: al final, el árbitro repite todo en Minecraft puro y compara.
#
#   bash probar.sh [beautify] [campanas] [llave] [mas_cocina] [datos] [paquetes] [objetos] [mesa]     sin nada, todas
#
# Antes: bash ../mod/build.sh fabric-api.jar y los jars de los dos grupos
# Sin nada son dos partidas a la vez, si hay memoria para las dos. Si no, una después de la otra.
set -euo pipefail
cd "$(dirname "$0")"; S=${SALIDA:-$PWD/build/pruebas}
partida() { ESCENAS=$PWD/escenas SALIDA=$1 VENTANA= bash ../fase-11/probar.sh "${@:2}"; }
[ $# -eq 0 ] || { partida "$S" "$@"; exit; }
mkdir -p "$S"/{1,2}; antes=$SECONDS
partida "$S/1" beautify campanas llave mas_cocina > "$S/1.log" 2>&1 & a=$!
sleep 20; [ "$(awk '/MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo)" -ge 4 ] || { echo "Hay poca memoria libre: las dos partidas van una después de la otra."; wait $a || true; }
partida "$S/2" datos paquetes objetos mesa > "$S/2.log" 2>&1 & b=$!
mal=0; wait $a || mal=1; wait $b || mal=1
cat "$S"/{1,2}.log; echo "En total: $(cat "$S"/{1,2}.log | grep -c '^  bien') bien, $(cat "$S"/{1,2}.log | grep -c '^  FALLÓ') fallos, $((SECONDS - antes)) s"
exit $mal
