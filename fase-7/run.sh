#!/usr/bin/env bash
# Corre la prueba de la fase 7 y después al árbitro: Minecraft puro, que repite
# todo y compara cada número. Opciones:
#   --sin-mods     sin el mod de prueba
#   --ticks N      cuánto dura (300 si no se indica)
#   --semilla N    para repetir una prueba al azar
#   --solo A,B     solo esas especies, como wolf,sheep
#   --todas        todas las especies del juego
#   --medir        solo mide cuánto cuesta
set -euo pipefail
cd "$(dirname "$0")"
source ../fase-2/rutas.sh
[ -f build/classpath.txt ] || { echo "Primero corre: bash build.sh"; exit 1; }
if [ -z "${JAVA_HOME:-}" ]; then
  export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
fi

# Un guion por corrida, para que varias a la vez no se pisen. El servidor de
# Minecraft exige una carpeta donde guardar su mundo, aunque aquí no guarda nada.
GUION=$(mktemp build/guion-XXXXXX.txt)
export CARPETA_MUNDO=$(mktemp -d)
trap 'rm -rf "$CARPETA_MUNDO"; [ -n "${GUARDAR:-}" ] || rm -f "$GUION"' EXIT # GUARDAR=1 conserva el guion
rust-host/target/release/capa-servidor --build build --minecraft "$MC_JAR" --guion "$GUION" "$@"

JARS="$MC_JAR;build/prueba.jar;build/mod-granja.jar"; MIXINS="azar.mixins.json;granja.mixins.json"
case " $* " in *" --sin-mods "*) JARS="$MC_JAR;build/prueba.jar"; MIXINS=azar.mixins.json ;; esac
MEDIR=""; GC=-XX:+UseSerialGC # basta para comparar, y deja procesador para las otras pruebas
case " $* " in *" --medir "*) MEDIR=medir; GC=-XX:+UseZGC ;; esac # el mismo que usa el lado de Rust
"$JAVA_HOME/bin/java" $GC -cp "$(cat build/classpath.txt):build/prueba.jar" horizon.prueba.Arbitro "$JARS" "$MIXINS" "$GUION" $MEDIR
[ -n "$MEDIR" ] || echo "FASE 7: todas las comprobaciones pasaron."
