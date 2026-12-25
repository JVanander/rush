#!/usr/bin/env bash
# Corre todas las comprobaciones de la fase 4 a la vez (menos de un minuto):
#   1. con el mod, 2. sin mods, 3. otras dos pruebas al azar, 4. Minecraft puro.
set -uo pipefail
cd "$(dirname "$0")"
[ -f build/escena.jar ] || { echo "Primero corre: bash build.sh" >&2; exit 1; }
S=build/pruebas; mkdir -p "$S"
uno() { local n=$1; shift; bash run.sh "$@" > "$S/$n.txt" 2>&1; echo $? > "$S/$n.codigo"; }
uno con-mod & uno sin-mods --sin-mods & uno azar-2 --semilla 2 & uno azar-3 --semilla 3 & uno puro --minecraft-puro & wait

mal=0
for n in con-mod sin-mods azar-2 azar-3 puro; do
  if [ "$(cat "$S/$n.codigo")" = 0 ]; then echo "  OK    $n"; else echo "  FALLA $n (ver fase-4/$S/$n.txt)"; mal=1; fi
done
# Sin mods, los 120 ticks deben ser iguales a los de Minecraft sin nada de este proyecto.
a=$(grep -oE 'HISTORIA .*' "$S/sin-mods.txt"); b=$(grep -oE 'HISTORIA .*' "$S/puro.txt")
if [ -n "$a" ] && [ "$a" = "$b" ]; then echo "  OK    sin mods, igual que Minecraft puro"
else echo "  FALLA distinto de Minecraft puro:"; echo "    $a"; echo "    $b"; mal=1; fi
[ $mal = 0 ] && echo "Todo pasó."
exit $mal
