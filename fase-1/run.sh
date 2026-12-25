#!/usr/bin/env bash
# Corre el host de Rust. Pasa los argumentos extra (--sin-mods, --hornos N, --sin-medir).
set -euo pipefail
cd "$(dirname "$0")"
[ -f build/capa-runtime.jar ] || { echo "Primero corre ./build.sh"; exit 1; }

# El crate jni busca libjvm a partir de JAVA_HOME. Si no está puesto, lo
# deducimos del 'java' que esté en el PATH.
if [ -z "${JAVA_HOME:-}" ]; then
  export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
fi
exec rust-host/target/release/capa-horizon --build build --lib java/lib "$@"
