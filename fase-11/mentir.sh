#!/usr/bin/env bash
# ¿El árbitro de verdad se da cuenta? Le mete cinco errores a la última grabación y revisa que encuentre esos cinco, ni uno más.
#   bash mentir.sh      (antes: bash probar.sh)
set -euo pipefail
cd "$(dirname "$0")"; R=$(cd .. && pwd)
: "${MINECRAFT_DIR:=$R/local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
source ../fase-2/rutas.sh
J=$R/mod/build/java; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; mkdir -p "$T"/{mundo,fabric}
python3 -I mentir.py "${1:-build/pruebas/campo.guion}" "$T/mentira.guion"
cd "$T/fabric"
CARPETA_MUNDO=$T/mundo java -Xmx1500m -XX:+UseSerialGC -cp "$(cat "$J/classpath.txt"):$J/prueba.jar" horizon.juego.Juez \
  "$T/mentira.guion" "$MC_JAR" "$J/prueba.jar" "$(paste -sd';' "$R/mod/build/mods.txt")" "$T/fabric" 2> /dev/null | grep -aE '^(DISTINTO|ÁRBITRO|    )' | cut -c1-200 | tee "$T/salida" || true
grep -q '^ÁRBITRO DE BLOQUES 5 de ' "$T/salida" && echo "Encontró las cinco mentiras, y ninguna otra diferencia."
