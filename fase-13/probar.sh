#!/usr/bin/env bash
# Juega con mods que se mandan mensajes y agregan comandos, y revisa que cada uno haga lo suyo.
# Usa el probador de la fase 11, con otras escenas: al final, el árbitro repite todo en Minecraft puro y compara.
#
#   bash probar.sh [cartero] [arbol] [losas] [experiencia] [tablero]     sin nada, todas
#
# Antes: bash mod-cartero/build.sh fabric-api.jar; bash ../mod/build.sh fabric-api.jar mod-cartero/build/cartero.jar fallingtree.jar balm.jar kleeslabs.jar overpoweredmending.jar appleskin.jar
set -euo pipefail
cd "$(dirname "$0")"; S=${SALIDA:-$PWD/build/pruebas}
[ $# -gt 0 ] || set -- cartero arbol losas experiencia tablero
ESCENAS=$PWD/escenas AJUSTES=$PWD/ajustes SALIDA=$S VENTANA= bash ../fase-11/probar.sh "$@"
