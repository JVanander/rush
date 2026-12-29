#!/usr/bin/env bash
# Juega con dos mods que cambian cómo se dibuja una criatura, y revisa que el cambio llegue al dibujo.
#   bash probar.sh
# Antes: bash ../../mod/build.sh con fabric-api, animalweights y stormiespiders
# El control: RUSH_SIN_CUERPOS=1 bash probar.sh deja el dibujo como lo hace Horizon, y falla.
set -uo pipefail
cd "$(dirname "$0")"; export ESCENAS=$PWD/escenas SALIDA=${SALIDA:-$PWD/build/pruebas} VENTANA=
exec bash ../../fase-11/probar.sh cuerpos
