#!/usr/bin/env bash
# Juega una vuelta en Horizon con los mods de mod/build, con el mismo contador que se usa en Minecraft.
#
#   bash horizon.sh VUELTA.txt SALIDA
#
# Usa el probador de la fase 11, así que al final el árbitro también repite en Minecraft puro lo que se le preguntó a Java.
set -uo pipefail
F=$(cd "$(dirname "$0")" && pwd); mkdir -p "$2"; S=$(realpath "$2"); rm -f "$S"/horizon.{pasos,cuenta}
VUELTA=$(realpath "$1") SALIDA=$S ESCENAS=$F/escenas VENTANA= CONTADOR_MODS=$(paste -sd';' "$F/../mod/build/mods.txt") CONTADOR_SALIDA=$S/horizon.cuenta \
  JAVA_TOOL_OPTIONS="-Xmx${MEMORIA:-1800m} -javaagent:$F/contador/build/agente.jar=$F/contador/build/cuenta.jar" bash "$F/../fase-11/probar.sh" vuelta
