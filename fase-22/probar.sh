#!/usr/bin/env bash
# Las piezas de la fase 22 por separado, cada una en su partida. Para probarla entera es más rápido: bash ../probar.sh 22
#
#   bash probar.sh                     las cinco piezas
#   bash probar.sh vista encantos      solo esas
#   CONTROL=1 bash probar.sh ...       sin el cambio de cada pieza: aquí lo correcto es que TODAS fallen
#
# Antes: bash ../mod/build.sh con los mods que dice README.md. SALIDA cambia dónde quedan las fotos y los registros.
set -uo pipefail
cd "$(dirname "$0")" || exit 1
F=$PWD; S=$(realpath -m "${SALIDA:-$F/build/${CONTROL:+control-}pruebas}"); mkdir -p "$S" || exit 1
[ $# -gt 0 ] || set -- vista cuerpos criaturas pantallas encantos

ls "$F/mod-mirador/build/mirador.jar" > "$S/mods.txt" || exit 1
escenas() { env ESCENAS="$F/escenas" MAS_MODS="$S/mods.txt" RUSH_OYE=1 "${@:2}" SALIDA="$S/$1" bash ../fase-11/probar.sh ${piezas[$1]}; }
declare -A piezas=([vista]=vista [cuerpos]=cuerpos [criaturas]="repartir puertas")
pieza() { # pieza NOMBRE: la prueba de esa pieza, y qué se apaga en su control
  local c=${CONTROL:+1}
  case $1 in
    vista)     escenas vista ${c:+RUSH_SIN_MIRADA=1} ;;
    cuerpos)   escenas cuerpos ${c:+RUSH_SIN_CUERPOS=1} ;;
    criaturas) escenas criaturas ${c:+RUSH_SIN_BLOQUES=1} ;;
    pantallas) env ${c:+RUSH_SIN_PANTALLAS=1} bash pantallas/probar.sh "$S/pantallas" ;;
    encantos)  env SALIDA="$S/encantos" bash encantos/probar.sh ${c:+control} ;;
    *) echo "Pieza desconocida: $1"; return 2 ;;
  esac
}

mal=0
for p in "$@"; do
  pieza "$p" > "$S/$p.log" 2>&1; codigo=$?
  bien=$(grep -c '^  bien' "$S/$p.log"); fallos=$(grep -c '^  FALLÓ' "$S/$p.log")
  echo "$p: $bien bien, $fallos fallos"
  if [ -n "${CONTROL:-}" ]; then
    # Que el juego no abra también da error, y eso no prueba nada: tiene que haber fallado una comprobación.
    [ "$fallos" -gt 0 ] || { echo "  FALLÓ  el control de $p no falló (código $codigo)"; mal=1; }
    # Y en cada escena, no solo en una: si no, el control de una pieza taparía que el de otra no apaga nada.
    igual=$(awk '/^== /{if (e != "" && !f) print e; e = /árbitro/ ? "" : $2; f = 0} /^  FALLÓ/{f = 1} END {if (e != "" && !f) print e}' "$S/$p.log")
    [ -z "$igual" ] || { echo "  FALLÓ  sin el cambio siguió igual: "$igual; mal=1; }
  elif [ $codigo -ne 0 ] || [ "$bien" -eq 0 ]; then grep -A1 '^  FALLÓ' "$S/$p.log" | cut -c1-300; echo "  código $codigo, registro en $S/$p.log"; mal=1; fi
done
exit $mal
