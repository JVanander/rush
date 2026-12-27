#!/usr/bin/env bash
# Abre Horizon con ventana y con los mods que armó build.sh, para jugar de verdad.
#   bash jugar.sh                  el menú del juego, con tu cuenta de Microsoft
#   bash jugar.sh --fullscreen     lo que se agregue va directo a Horizon
#   bash jugar.sh --directo        sin pasar por el lanzador ni por la cuenta, para desarrollar
# El lanzador oficial de Horizon pide una cuenta que tenga Minecraft: Java Edition. La primera vez abre tu navegador
# para que entres ahí. rush nunca ve tu contraseña.
# Los mundos y las opciones quedan en local/partida, y los ajustes de los mods en local/partida/juego/config. No toca tu Horizon ni tu Minecraft, si los tienes.
# Java arranca en segundo plano mientras el juego abre. Unos 20 segundos después ya responden los bloques de los mods.
set -euo pipefail
DIRECTO=; [ "${1:-}" != --directo ] || { DIRECTO=1; shift; }
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
source ../fase-2/rutas.sh; source datos-donde.sh
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
JUEGO_DIR=$(readlink -e build/juego) || { echo "Primero corre instalar.sh, en la carpeta de arriba"; exit 1; }
P=${PARTIDA:-$PWD/../local/partida}; mkdir -p "$P"/{juego,casa/jars,datos,config}; P=$(realpath "$P")
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
export HORIZON_HOME=$P/casa HORIZON_LAUNCHER_HOME=$P/casa XDG_DATA_HOME=$P/datos XDG_CONFIG_HOME=$P/config HORIZON_LAUNCHER_NO_SELF_UPDATE=1
export CARPETA_MUNDO=$T RUSH_MINECRAFT=$MC_JAR RUSH_BUILD=$PWD/../fase-7/build
if [ -f build/mods.txt ]; then
  export RUSH_MODS="$(paste -sd';' build/mods.txt)" RUSH_BUILD=$PWD/build/java
  # Horizon busca los jars originales por su huella, para sacar de ahí las texturas.
  while read -r j; do ln -sfn "$j" "$P/casa/jars/$(sha512sum "$j" | cut -d' ' -f1).jar"; done < build/mods.txt
fi
export LD_LIBRARY_PATH="$JAVA_HOME/lib/server"
[ -z "$DIRECTO" ] || { "$JUEGO_DIR/horizon-client" --resources "$DATOS" --game-dir "$P/juego" --home "$P/casa" "$@"; exit; }

# La cuenta la guarda el lanzador. Los datos del juego siguen en local/partida.
L=$PWD/../local/nativo; export HORIZON_LAUNCHER_HOME=$L/casa
if "$L/lanzador/horizon-launcher" account list --json | grep -q '"accounts": \[\]'; then
  echo "Entra con tu cuenta de Microsoft, la que tiene Minecraft:"; "$L/lanzador/horizon-launcher" account sign-in
fi
extra=(); for a in --game-dir "$P/juego" "$@"; do extra+=("--arg=$a"); done
"$L/lanzador/horizon-launcher" play --version "$(basename "$JUEGO_DIR")" "${extra[@]}"
