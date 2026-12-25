#!/usr/bin/env bash
# Corre todas las comprobaciones de la fase 5 a la vez: criaturas, tolva y
# cuatro pruebas al azar distintas (menos de un minuto).
set -uo pipefail
cd "$(dirname "$0")"
[ -f build/prueba.jar ] || { echo "Primero corre: bash build.sh" >&2; exit 1; }
S=build/pruebas; mkdir -p "$S"
for n in 1 2 3 4; do
  (bash run.sh --semilla $n > "$S/semilla-$n.txt" 2>&1; echo $? > "$S/semilla-$n.codigo") &
done
wait
mal=0
for n in 1 2 3 4; do
  if [ "$(cat "$S/semilla-$n.codigo")" = 0 ]; then echo "  OK    semilla $n"
  else echo "  FALLA semilla $n (ver fase-5/$S/semilla-$n.txt)"; mal=1; fi
done
[ $mal = 0 ] && echo "Todo pasó."
exit $mal
