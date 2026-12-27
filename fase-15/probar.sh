#!/usr/bin/env bash
# Juega con seis mods que cambian criaturas de Minecraft, y revisa que cada uno haga lo suyo.
# Usa el probador de la fase 11, con otras escenas. Al final hay dos árbitros, y los dos repiten todo en Minecraft puro:
# uno compara lo que los mods hicieron con los bloques y los avisos, y el otro cada turno de cada criatura, número por número.
#
#   bash probar.sh [golem] [calamar] [arana] [conejo] [manada] [aldeano] [especies]     sin nada, todas
#
# Antes: bash ../mod/build.sh con los jars de mods.md
# Sin nombres son dos partidas a la vez; si hay menos de 4 GB libres, una después de la otra.
# Para ver que la prueba de verdad mira algo: RUSH_CRIATURAS=minecraft:axolotl bash probar.sh deja a todas en manos de Horizon, y falla.
set -uo pipefail
cd "$(dirname "$0")"; S=${SALIDA:-$PWD/build/pruebas}; mkdir -p "$S"
export TURNOS=1 VENTANA= ESCENAS=$PWD/escenas
if [ $# -gt 0 ]; then SALIDA=$S exec bash ../fase-11/probar.sh "$@"; fi
SALIDA=$S/mods bash ../fase-11/probar.sh golem calamar arana conejo manada aldeano > "$S/mods.log" 2>&1 &
sleep 20; [ "$(awk '/MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo)" -ge 4 ] || { echo "Hay poca memoria libre: las dos partidas van una después de la otra."; wait; }
SALIDA=$S/todas bash ../fase-11/probar.sh especies > "$S/todas.log" 2>&1 &
wait
cat "$S"/{mods,todas}.log
! cat "$S"/{mods,todas}.log | grep -q '^  FALLÓ'
