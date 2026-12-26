#!/usr/bin/env bash
# Abre Horizon con ventana y con los mods que armó build.sh, para jugar de verdad.
#   bash jugar.sh                  el menú del juego
#   bash jugar.sh --fullscreen     lo que se agregue va directo a Horizon
# Los mundos y las opciones quedan en local/partida, y los ajustes de los mods en local/partida/juego/config. No toca tu Horizon ni tu Minecraft, si los tienes.
# Java arranca en segundo plano mientras el juego abre. Unos 20 segundos después ya responden los bloques de los mods.
set -euo pipefail
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
source ../fase-2/rutas.sh
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
JUEGO_DIR=$(readlink -e build/juego) || { echo "Primero corre build.sh"; exit 1; }
P=${PARTIDA:-$PWD/../local/partida}; mkdir -p "$P"/{juego,casa/jars,datos,config}; P=$(realpath "$P")
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
export HORIZON_HOME=$P/casa HORIZON_LAUNCHER_HOME=$P/casa XDG_DATA_HOME=$P/datos XDG_CONFIG_HOME=$P/config HORIZON_LAUNCHER_NO_SELF_UPDATE=1
export CARPETA_MUNDO=$T RUSH_MINECRAFT=$MC_JAR RUSH_BUILD=$PWD/../fase-7/build
if [ -f build/mods.txt ]; then
  export RUSH_MODS="$(paste -sd';' build/mods.txt)" RUSH_BUILD=$PWD/build/java
  # Horizon busca los jars originales por su huella, para sacar de ahí las texturas.
  while read -r j; do ln -sfn "$j" "$P/casa/jars/$(sha512sum "$j" | cut -d' ' -f1).jar"; done < build/mods.txt
fi
LD_LIBRARY_PATH="$JAVA_HOME/lib/server" "$JUEGO_DIR/horizon-client" --resources "$PWD/../local/horizon/.local/horizon-client/$MC_VERSION" --game-dir "$P/juego" --home "$P/casa" "$@"
