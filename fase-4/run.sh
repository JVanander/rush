#!/usr/bin/env bash
# Corre la prueba de la fase 4. Opciones:
#   --sin-mods        sin el mod de prueba
#   --operaciones N   cuántas operaciones al azar (200000 si no se indica)
#   --semilla N       para repetir una prueba al azar
#   --medir           solo mide cuánto tarda leer un ítem
#   --medir-sin-rust  lo mismo, si ningún inventario está en Rust
#   --minecraft-puro  el mismo escenario sin la capa, para comparar
set -euo pipefail
cd "$(dirname "$0")"
source ../fase-2/rutas.sh
[ -f build/classpath.txt ] || { echo "Primero corre: bash build.sh"; exit 1; }
if [ -z "${JAVA_HOME:-}" ]; then
  export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
fi
if [ "${1:-}" = "--minecraft-puro" ]; then
  exec "$JAVA_HOME/bin/java" -XX:+UseZGC -cp "$(cat build/classpath.txt):$MC_JAR:build/escena.jar" horizon.prueba.Escena
fi
exec rust-host/target/release/capa-objetos --build build --minecraft "$MC_JAR" "$@"
