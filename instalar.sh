#!/usr/bin/env bash
# Instala rush con mods de Fabric, listo para jugar.
#
#   bash instalar.sh                    con la lista de mods probados (packs/sensible.txt)
#   bash instalar.sh carpeta            con los jars que haya en esa carpeta
#
# Todo queda en esta carpeta, dentro de local/. No toca tu Minecraft ni tu Horizon, si los tienes.
# Después se juega con: bash mod/jugar.sh
set -euo pipefail
[ $# -le 1 ] && [[ ${1:-} != -* ]] || { sed -n '2,8p' "$0"; exit 1; }
MIOS=${1:+$(realpath "$1")}; cd "$(dirname "$0")"; antes=$SECONDS

falta=()
[ "$(uname -sm)" = "Linux x86_64" ] || { echo "Por ahora rush solo funciona en Linux de 64 bits (x86_64)."; exit 1; }
for p in python3 curl unzip git sha512sum; do command -v $p > /dev/null || falta+=("$p"); done
command -v cc > /dev/null || falta+=("gcc")
j=$(javac -version 2>&1 | grep -oE '[0-9]+' | head -1) || true
[ "${j:-0}" -ge 25 ] || falta+=("JDK 25 o más nuevo (https://adoptium.net)")
[ ${#falta[@]} -eq 0 ] || { echo "Antes instala lo que falta:"; printf '  - %s\n' "${falta[@]}"; exit 1; }
libre=$(df -Pk . | awk 'NR==2 {print int($4 / 1048576)}')
[ "$libre" -ge 6 ] || { echo "Hacen falta unos 6 GB libres, y aquí quedan $libre."; exit 1; }
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}" MC_VERSION=26.4.1

echo "1/3 Tu Minecraft"
M=${MINECRAFT_REUNIDO:-$PWD/local/minecraft}
[ -f "$M/fabric.json" ] || python3 mod/minecraft.py "$M" "$MC_VERSION"

echo "2/3 Los mods"
if [ -n "$MIOS" ]; then
  LISTA=$PWD/local/mis-mods.txt; find "$MIOS" -maxdepth 1 -name '*.jar' | sort > "$LISTA"
  [ -s "$LISTA" ] || { echo "No hay ningún .jar en $MIOS"; exit 1; }
else
  LISTA=$PWD/packs/sensible.txt bash fase-12/descargar.sh local/pack; LISTA=$PWD/local/pack/lista.txt
fi

echo "3/3 Armar el juego. La primera vez tarda varios minutos, porque descarga Horizon"
export MINECRAFT_DIR=$M; R=$PWD/local/instalar.txt
xargs -d '\n' -a "$LISTA" bash mod/build.sh > "$R" 2>&1 || {
  tail -20 "$R"
  ! grep -q "releases list doesn't pin" "$R" || echo "Horizon ya no ofrece la versión que usa rush. No es un problema de tu equipo: https://github.com/JVanander/rush/blob/main/docs/ruta.md#versiones-congeladas"
  echo "No se pudo armar. Todo lo que pasó está en local/instalar.txt"; exit 1
}
echo; echo "Listo en $(((SECONDS - antes + 59) / 60)) min, con $(wc -l < "$LISTA") archivos de mods. Para jugar:"; echo "  bash mod/jugar.sh"
