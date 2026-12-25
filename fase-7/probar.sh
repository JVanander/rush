#!/usr/bin/env bash
# Corre todas las comprobaciones de la fase 7 a la vez, cada una con su árbitro
# (unos dos minutos y medio).
set -uo pipefail
cd "$(dirname "$0")"
[ -f build/prueba.jar ] || { echo "Primero corre: bash build.sh" >&2; exit 1; }
S=build/pruebas; rm -rf "$S"; mkdir -p "$S"
uno() { local n=$1; shift; bash run.sh "$@" > "$S/$n.txt" 2>&1; echo $? > "$S/$n.codigo"; }
uno granja & uno granja-sin-mods --sin-mods --semilla 2 & uno pocos-lugares --semilla 3 --lugares 330 &
uno todas-las-especies --todas --semilla 4 --ticks 200 & uno todas-otra-vez --todas --semilla 5 --ticks 200 &
uno los-que-escuchan --solo warden,zombie,villager,cow --semilla 6 --ticks 200 & wait
mal=0
for n in granja granja-sin-mods pocos-lugares todas-las-especies todas-otra-vez los-que-escuchan; do
  if [ "$(cat "$S/$n.codigo")" = 0 ]; then echo "  OK    $n: $(grep -oE '[0-9]+ números iguales.*' "$S/$n.txt")"
  else echo "  FALLA $n (ver fase-7/$S/$n.txt)"; mal=1; fi
done
[ $mal = 0 ] && echo "Todo pasó."
exit $mal
