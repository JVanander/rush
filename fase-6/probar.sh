#!/usr/bin/env bash
# Corre todas las comprobaciones de la fase 6 a la vez: cuatro pruebas al azar
# con el mod y una sin mods, cada una con su árbitro (menos de un minuto).
set -uo pipefail
cd "$(dirname "$0")"
[ -f build/prueba.jar ] || { echo "Primero corre: bash build.sh" >&2; exit 1; }
S=build/pruebas; mkdir -p "$S"
uno() { local n=$1; shift; bash run.sh "$@" > "$S/$n.txt" 2>&1; echo $? > "$S/$n.codigo"; }
uno semilla-1 & uno semilla-2 --semilla 2 & uno semilla-3 --semilla 3 & uno semilla-4 --semilla 4 & uno sin-mods --sin-mods --semilla 5 & wait
mal=0
for n in semilla-1 semilla-2 semilla-3 semilla-4 sin-mods; do
  if [ "$(cat "$S/$n.codigo")" = 0 ]; then echo "  OK    $n: $(grep -oE '[0-9]+ números iguales.*' "$S/$n.txt")"
  else echo "  FALLA $n (ver fase-6/$S/$n.txt)"; mal=1; fi
done
[ $mal = 0 ] && echo "Todo pasó."
exit $mal
