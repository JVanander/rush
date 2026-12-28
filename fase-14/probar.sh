#!/usr/bin/env bash
# Juega lo mismo en Minecraft y en Horizon, y compara qué código de cada mod corrió.
#
#   bash probar.sh                      las vueltas general y de contenido
#   bash probar.sh general|contenido    solo una
#   bash probar.sh ver MOD              qué le falta a ese mod, método por método, según la última medición
#
# Antes: bash ../mod/build.sh con los mods. Cada juego ocupa unos 2,5 GB.
# Salida 0 si todo salió bien, 1 si falta la medición, 3 si hay cobertura pero falló una partida o el árbitro.
set -uo pipefail
cd "$(dirname "$0")" || exit 1
F=$PWD
S=${SALIDA:-$F/build/pruebas}
mkdir -p "$S" || exit 1
S=$(realpath "$S") || exit 1
# Dos mediciones que escriben en la misma carpeta mezclarían sus contadores.
exec 9<"$S" || exit 1
flock -n 9 || { echo "Ya hay otra medición en $S. Usa otra carpeta con SALIDA."; exit 1; }

# «paso fin» es la última instrucción. Solo «fin» confirma que el robot la terminó.
completa() {
  local f
  for f in robot.txt horizon.pasos; do
    tail -n 1 "$1/$f" 2>/dev/null | grep -qE '^[0-9]+ fin$' || { echo "$1/$f quedó incompleto"; return 1; }
  done
  for f in minecraft.cuenta horizon.cuenta; do
    [ -s "$1/$f" ] || { echo "Falta el contador $1/$f"; return 1; }
  done
}

CARPETAS=()
if [ "${1:-}" = ver ]; then
  [ $# -eq 2 ] || { echo "Uso: bash probar.sh ver MOD"; exit 1; }
  if [ -e "$S/ultima.txt" ]; then
    mapfile -t vueltas < "$S/ultima.txt" || exit 1
  else # Mediciones anteriores a ultima.txt
    vueltas=()
    for v in general contenido; do
      [ ! -s "$S/$v/horizon.pasos" ] || vueltas+=("$v")
    done
  fi
  [ ${#vueltas[@]} -gt 0 ] || { echo "Falta una medición completa en $S"; exit 1; }
  for v in "${vueltas[@]}"; do
    completa "$S/$v" || exit 1
    CARPETAS+=("$S/$v")
  done
  exec python3 -I tabla.py "${CARPETAS[@]}" --mod "$2"
fi

[ $# -gt 0 ] || set -- general contenido
for v in "$@"; do
  [[ $v =~ ^[[:alnum:]_-]+$ ]] && [[ $v == contenido || -f vuelta/$v.txt ]] || { echo "Vuelta desconocida: $v"; exit 1; }
done
# Evita que «ver» complete una vuelta con la de otro día o con otros mods.
: > "$S/ultima.txt" || exit 1
rm -f "$S"/{tabla.json,resultados.md} || exit 1
[ -s ../mod/build/mods.txt ] || { echo "Primero corre mod/build.sh con los mods"; exit 1; }
: "${MINECRAFT_DIR:=$F/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
mapfile -t MODS < ../mod/build/mods.txt || exit 1
if [ ! -f contador/build/agente.jar ] || [ ! -f contador/build/cuenta.jar ]; then
  bash contador/build.sh "$(cat ../mod/build/java/classpath.txt)" || exit 1
fi
if [ ! -f robot/build/robot.jar ] || [ robot/java/robot/Robot.java -nt robot/build/robot.jar ] || [ robot/fabric.mod.json -nt robot/build/robot.jar ]; then
  API=$(grep -m1 '/fabric-api-' ../mod/build/mods.txt) || { echo "Falta Fabric API para compilar el robot"; exit 1; }
  bash robot/build.sh "$API" > /dev/null || exit 1
fi

antes=$SECONDS
fallos=()
for v in "$@"; do
  D=$S/$v
  CARPETAS+=("$D")
  mkdir -p "$D" || exit 1
  rm -f "$D"/{robot.txt,horizon.pasos,minecraft.cuenta,horizon.cuenta} || exit 1
  if [ "$v" = contenido ]; then
    python3 vuelta.py ../mod/build/fabric/contenido.json --cuantos "${CUANTOS:-8}"
  else
    python3 vuelta.py "$v"
  fi > "$D/vuelta-$v.txt" || { echo "No se pudo preparar la vuelta $v"; exit 1; }

  bash minecraft.sh "$D/vuelta-$v.txt" "$D" "${MODS[@]}" > "$D/minecraft.log" 2>&1 & MC=$!
  sleep 15
  mc=""
  if [ "$(awk '/MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo)" -lt 4 ]; then
    echo "Hay poca memoria libre: primero Minecraft y después Horizon."
    wait "$MC"; mc=$?
  fi
  bash horizon.sh "$D/vuelta-$v.txt" "$D" > "$D/horizon.log" 2>&1
  hz=$?
  if [ -z "$mc" ]; then wait "$MC"; mc=$?; fi

  echo "== vuelta $v"
  grep -hEv '^$| bien, ' "$D"/{minecraft,horizon}.log
  completa "$D" || { echo "Medición incompleta. Revisa los registros en $D"; exit 1; }
  if [ "$mc" -ne 0 ] || [ "$hz" -ne 0 ] ||
     grep -qE '^[0-9]+ (error |(usa|pega) con una pantalla abierta)' "$D/robot.txt" ||
     grep -qE '^  (FALLÓ|ojo \()' "$D/horizon.log"; then
    echo "Falló la vuelta $v (Minecraft $mc, Horizon $hz). Revisa los registros en $D"
    fallos+=("$v")
  fi
done

python3 -I tabla.py "${CARPETAS[@]}" --json "$S/tabla.json" --md "$S/resultados.md" || {
  rm -f "$S"/{tabla.json,resultados.md}
  echo "No se pudo generar la tabla"
  exit 1
}
printf '%s\n' "$@" > "$S/ultima.txt" || exit 1
echo "$((SECONDS - antes)) s"
if [ ${#fallos[@]} -gt 0 ]; then
  sed -i "1i> **Solo para diagnóstico.** Falló la prueba en ${fallos[*]}. Revisa los registros de la vuelta.\n" "$S/resultados.md" || exit 1
  echo "Hay cobertura, pero falló la prueba en ${fallos[*]}. La tabla solo sirve para diagnóstico."
  exit 3
fi
