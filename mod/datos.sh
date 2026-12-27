#!/usr/bin/env bash
# Saca de tu Minecraft los datos que usa Horizon, sin compilar Horizon entero: solo el programa que los prepara.
# Tarda unos minutos la primera vez. Después no hace nada.
#
#   bash datos.sh CARPETA     donde quedan
#
# MINECRAFT_DIR, MC_VERSION, SERVER_JAR y ASSETS_DIR dicen dónde está cada cosa, como en fase-8/build.sh.
# HORIZON_FUENTE=carpeta usa un código de Horizon que ya tengas, en vez de bajarlo.
set -euo pipefail
SALIDA=$(realpath -m "$1"); cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"; : "${SERVER_JAR:=$MINECRAFT_DIR/server-$MC_VERSION.jar}"
HORIZON=$(sed -n 's/^horizon = "\(.*\)"/\1/p' rush/horizon-mod.toml)
T=$PWD/../local/preparador; F=$T/$HORIZON
[ ! -f "$SALIDA/horizon-prepare.json" ] || exit 0

if [ ! -x "$F/target/release/horizon-prepare" ]; then
  # Del código de Horizon solo hacen falta estas partes: unos 6 MB.
  partes=(Cargo.toml Cargo.lock research-lock.json crates/horizon-prepare mods/horizon/src/test/java)
  rm -rf "$F"; mkdir -p "$F"
  if [ -n "${HORIZON_FUENTE:-}" ]; then (cd "$HORIZON_FUENTE" && tar -c "${partes[@]}") | tar -x -C "$F"
  else
    git init -q "$F"; git -C "$F" remote add origin https://github.com/horizon-rust/horizon
    git -C "$F" config remote.origin.promisor true; git -C "$F" config remote.origin.partialclonefilter blob:none
    printf '/%s\n' "${partes[@]}" | git -C "$F" sparse-checkout set --no-cone --stdin
    git -C "$F" fetch -q --depth 1 --filter=blob:none origin "$HORIZON"; git -C "$F" checkout -q FETCH_HEAD
  fi
  # Las demás piezas de Horizon no están: que nadie las busque.
  python3 -I - "$F/Cargo.toml" <<'PY'
import re, sys
s = open(sys.argv[1]).read()
s = "".join(p for p in re.split(r"(?m)^(?=\[)", s) if not p.startswith("[patch"))
s = re.sub(r"(?ms)^exclude = \[.*?\]\n|^default-members = \[.*?\]\n", "", s)
s, n = re.subn(r"(?ms)^members = \[.*?^\]\n", 'members = ["crates/horizon-prepare"]\n', s)
assert n == 1, "Horizon cambió: no encuentro la lista de sus piezas"
open(sys.argv[1], "w").write(s)
PY
  # El compilador es el mismo que el lanzador usa para los mods. No se instala en el sistema.
  bash lanzador.sh rust install > /dev/null
  RUST=$(ls -d "$PWD"/../local/nativo/casa/rust/*/bin | sort -V | tail -1)
  (cd "$F" && PATH=$RUST:$PATH cargo build --release -p horizon-prepare)
fi

C=$(mktemp -d); trap 'rm -rf "$C"' EXIT
export HORIZON_HOME=$C HORIZON_LAUNCHER_HOME=$C XDG_DATA_HOME=$C XDG_CONFIG_HOME=$C
# Con los sonidos de Minecraft, los copia también. Sin ellos el juego abre, pero mudo.
A=${ASSETS_DIR:-$MINECRAFT_DIR/assets}; todo=(); [ ! -d "$A/objects" ] || todo=(--complete --assets-dir "$A")
"$F/target/release/horizon-prepare" --prepare "${todo[@]}" --root "$F" --output "$SALIDA" --minecraft-dir "$MINECRAFT_DIR" --server-jar "$SERVER_JAR"
