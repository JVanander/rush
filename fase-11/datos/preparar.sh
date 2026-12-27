#!/usr/bin/env bash
# Deja listos para Horizon los datos de uno o varios mods de Fabric: recetas, botines, etiquetas, plantas, aldeas...
#
#   PAQUETE=carpeta bash preparar.sh fabric-api.jar mod.jar [otro-mod.jar...]
#
# Corre los mods en Java para saber qué cambian con código (cosechar.sh) y escribe solo lo que falta
# o lo que Horizon no entendería (preparar.py). Con PAQUETE, lo copia encima de ese paquete de Horizon.
# COSECHADO=1 usa la cosecha.json que ya esté en SALIDA.
# SALIDA=carpeta cambia dónde quedan los archivos y el informe (por defecto, build/datos).
set -euo pipefail
[ $# -ge 2 ] || { sed -n '2,8p' "$0"; exit 1; }
A=$(cd "$(dirname "$0")" && pwd)
SALIDA=$(realpath -m "${SALIDA:-$A/build/datos}"); mkdir -p "$SALIDA"
[ -n "${COSECHADO:-}" ] || SALIDA="$SALIDA/cosecha.json" bash "$A/cosechar.sh" "$@" > "$SALIDA/cosecha.txt" 2>&1 || { tail -20 "$SALIDA/cosecha.txt"; exit 1; }
source "$A/../../fase-2/rutas.sh"
FORMATOS=$(unzip -p "$MC_JAR" version.json | python3 -I -c 'import json,sys; p=json.load(sys.stdin)["pack_version"]; print(p["data_major"], p["resource_major"])')
python3 -I "$A/preparar.py" "${@:2}" --formatos $FORMATOS --cosecha "$SALIDA/cosecha.json" --fabric-api "$1" --salida "$SALIDA" ${PAQUETE:+--sobre "$PAQUETE"}
echo "Informe: $SALIDA/informe.md"
