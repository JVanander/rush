#!/usr/bin/env bash
# Juega con cuatro mods que cambian bloques de Minecraft, y revisa que cada uno haga lo suyo.
# Usa el probador de la fase 11, con otras escenas. Al final, el árbitro repite todo en Minecraft puro y compara.
#
#   bash probar.sh [lluvia] [arbusto] [farol] [cercas] [plantas]     sin nada, todas
#
# Antes: bash ../mod/build.sh con los jars de mods.md
# Para ver que la prueba de verdad mira algo: RUSH_SIN_BLOQUES=1 bash probar.sh deja esos bloques en manos de Horizon, y falla.
set -uo pipefail
cd "$(dirname "$0")"
[ $# -gt 0 ] || set -- lluvia arbusto farol cercas plantas
SALIDA=${SALIDA:-$PWD/build/pruebas} VENTANA= ESCENAS=$PWD/escenas exec bash ../fase-11/probar.sh "$@"
