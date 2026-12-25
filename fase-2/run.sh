#!/usr/bin/env bash
# Corre la prueba de la fase 2. Opciones:
#   --sin-mods        sin el mod de prueba
#   --entidades N     cuántas entidades crear
#   --minecraft-puro  el mismo escenario sin la capa, para comparar
set -euo pipefail
cd "$(dirname "$0")"
source ./rutas.sh
[ -f build/classpath.txt ] || { echo "Primero corre: bash build.sh"; exit 1; }
if [ -z "${JAVA_HOME:-}" ]; then
  export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
fi
if [ "${1:-}" = "--minecraft-puro" ]; then
  exec "$JAVA_HOME/bin/java" -XX:+UseZGC -cp "$(cat build/classpath.txt):$MC_JAR:build/mundo.jar" horizon.prueba.Contraste
fi
exec rust-host/target/release/capa-entidades --build build --minecraft "$MC_JAR" "$@"
