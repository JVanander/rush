#!/usr/bin/env bash
# Corre la prueba de la fase 5. Opciones:
#   --operaciones N   cuántas operaciones al azar (200000 si no se indica)
#   --semilla N       para repetir una prueba al azar
#   --medir           solo mide cuánto cuesta prestar
set -euo pipefail
cd "$(dirname "$0")"
source ../fase-2/rutas.sh
[ -f build/classpath.txt ] || { echo "Primero corre: bash build.sh"; exit 1; }
if [ -z "${JAVA_HOME:-}" ]; then
  export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
fi
exec rust-host/target/release/capa-prestamo --build build --minecraft "$MC_JAR" "$@"
