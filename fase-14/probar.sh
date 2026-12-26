#!/usr/bin/env bash
# La prueba que sirve para cualquier mod: juega lo mismo en Minecraft y en Horizon, y compara qué código de cada mod corrió.
#
#   bash probar.sh                      las dos vueltas: la general, y la de los bloques y objetos de cada mod
#   bash probar.sh general|contenido    solo una
#   bash probar.sh ver MOD              qué le falta a ese mod, método por método, según la última vez
#
# Antes: bash ../mod/build.sh con los mods. No hay que escribir nada para un mod nuevo.
# Cada juego ocupa unos 2,5 GB. Si no hay para los dos, van uno después del otro.
set -uo pipefail
F=$(cd "$(dirname "$0")" && pwd); cd "$F"; S=${SALIDA:-$F/build/pruebas}; mkdir -p "$S"
if [ "${1:-}" = ver ]; then exec python3 -I tabla.py $(for v in general contenido; do [ ! -s "$S/$v/horizon.pasos" ] || echo "$S/$v"; done) --mod "$2"; fi
[ -s ../mod/build/mods.txt ] || { echo "Primero corre mod/build.sh con los mods"; exit 1; }
: "${MINECRAFT_DIR:=$F/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
mapfile -t MODS < ../mod/build/mods.txt; API=$(printf '%s\n' "${MODS[@]}" | grep -m1 '/fabric-api-')
[ -f contador/build/agente.jar ] || bash contador/build.sh "$(cat ../mod/build/java/classpath.txt)" || exit 1
[ -f robot/build/robot.jar ] || bash robot/build.sh "$API" > /dev/null || exit 1
antes=$SECONDS; VUELTAS=("${@:-general}"); [ $# -gt 0 ] || VUELTAS=(general contenido)
for v in "${VUELTAS[@]}"; do
  mkdir -p "$S/$v"; rm -f "$S/$v"/{robot.txt,horizon.pasos}
  if [ "$v" = contenido ]; then python3 vuelta.py ../mod/build/fabric/contenido.json --cuantos "${CUANTOS:-8}"; else python3 vuelta.py "$v"; fi > "$S/$v/vuelta-$v.txt"
  bash minecraft.sh "$S/$v/vuelta-$v.txt" "$S/$v" "${MODS[@]}" > "$S/$v/minecraft.log" 2>&1 & MC=$!
  sleep 15; [ "$(awk '/MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo)" -ge 4 ] || { echo "Hay poca memoria libre: primero Minecraft y después Horizon."; wait $MC; }
  bash horizon.sh "$S/$v/vuelta-$v.txt" "$S/$v" > "$S/$v/horizon.log" 2>&1
  wait $MC; echo "== vuelta $v"; cat "$S/$v"/{minecraft,horizon}.log | grep -vE '^$| bien, '
done
echo; python3 -I tabla.py $(printf "$S/%s " "${VUELTAS[@]}") --json "$S/tabla.json" --md "$S/resultados.md"
echo; echo "$((SECONDS - antes)) s"
