#!/usr/bin/env bash
# Prepara y compila la fase 8. La primera vez tarda más de media hora: compila Horizon entero.
# Requisitos: Linux, JDK 25, Rust, git, los encabezados de ALSA y udev, y tu
# Minecraft 26.4.1. Indica dónde está con:
#   MINECRAFT_DIR=/ruta/a/.minecraft   (con una instancia de Fabric, que trae Mixin)
#   SERVER_JAR=/ruta/al/server.jar     (el oficial de la 26.4.1; Horizon lo exige)
#   ASSETS_DIR=/ruta/a/assets          (solo si tu launcher guarda los sonidos en otra carpeta)
set -euo pipefail
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
: "${SERVER_JAR:=$MINECRAFT_DIR/server-$MC_VERSION.jar}"
export MINECRAFT_DIR MC_VERSION

echo "==> 1/4 El código de Horizon"
bash preparar.sh
echo "==> 2/4 El lado de Java (el de la fase 7, para la $MC_VERSION)"
bash ../fase-7/build.sh > /dev/null
H=$PWD/../local/horizon
cd "$H"
echo "==> 3/4 Horizon con el gancho"
cargo build --profile fast --no-default-features -p horizon-ctl -p horizon-prepare
cargo build --profile fast -p rush-horizon
echo "==> 4/4 Los datos del juego, sacados de tu copia"
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
export HORIZON_HOME=$T HORIZON_LAUNCHER_HOME=$T XDG_DATA_HOME=$T XDG_CONFIG_HOME=$T
# --complete copia también los sonidos, las letras y los idiomas. Sin eso el juego abre, pero mudo.
target/fast/horizon-prepare --check --root . > /dev/null 2>&1 ||
  target/fast/horizon-prepare --prepare --complete --minecraft-dir "$MINECRAFT_DIR" --server-jar "$SERVER_JAR" --assets-dir "${ASSETS_DIR:-$MINECRAFT_DIR/assets}"
echo; echo "Listo. Ahora corre:  bash run.sh --mod"
