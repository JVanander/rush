#!/usr/bin/env bash
# Corre la prueba de la fase 6 y después al árbitro: un Minecraft sin nada
# nuestro que repite todo y compara cada número. Opciones:
#   --sin-mods     sin el mod de prueba
#   --ticks N      cuánto dura (300 si no se indica)
#   --semilla N    para repetir una prueba al azar
#   --medir        solo mide cuánto cuesta preguntar
set -euo pipefail
cd "$(dirname "$0")"
source ../fase-2/rutas.sh
[ -f build/classpath.txt ] || { echo "Primero corre: bash build.sh"; exit 1; }
if [ -z "${JAVA_HOME:-}" ]; then
  export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
fi

H=rust-host/target/release/capa-preguntas
# Un guion por corrida, para que varias a la vez no se pisen.
GUION=$(mktemp build/guion-XXXXXX.txt)
trap 'rm -f "$GUION"' EXIT
$H --build build --minecraft "$MC_JAR" --guion "$GUION" "$@"

JARS="$MC_JAR;build/prueba.jar;build/mod-vecino.jar"; MIXINS=vecino.mixins.json
case " $* " in *" --sin-mods "*) JARS="$MC_JAR;build/prueba.jar"; MIXINS="" ;; esac
MEDIR=""; case " $* " in *" --medir "*) MEDIR=medir ;; esac
"$JAVA_HOME/bin/java" -XX:+UseZGC -cp "$(cat build/classpath.txt):build/prueba.jar" horizon.prueba.Arbitro "$JARS" "$MIXINS" "$GUION" $MEDIR
[ -n "$MEDIR" ] || echo "FASE 6: todas las comprobaciones pasaron."
