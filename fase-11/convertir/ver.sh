#!/usr/bin/env bash
# Abre Horizon sin ventana con un paquete convertido y le saca fotos a todo lo que trae.
#   ver.sh PAQUETE FOTOS mod.jar [otro.jar...] [-- ESCENA...]
# Los jars son los mismos con los que se hizo el paquete.
# Sin escenas, coloca todos los bloques en filas y muestra la pestaña creativa.
# Una escena es un archivo con órdenes: `ctl …` maneja el juego,
# `camara X Y Z  X Y Z` se para en un punto mirando a otro, y `foto NOMBRE [segundos]` lo guarda.
# Al final cuenta lo que Horizon rechazó y, si CONTENIDO apunta al contenido.json, comprueba
# que cada estado de cada bloque sea el mismo que en Java (ver estados.py).
set -euo pipefail
AQUI=$(cd "$(dirname "$0")" && pwd); R=$(cd "$AQUI/../.." && pwd)
[ $# -ge 3 ] || { sed -n '2,4p' "$0"; exit 1; }
PAQUETE=$(readlink -f "$1"); mkdir -p "$2"; FOTOS=$(readlink -f "$2"); shift 2
JARES=(); while [ $# -gt 0 ]; do [ "$1" != -- ] || { shift; break; }; JARES+=("$(readlink -f "$1")"); shift; done
JUEGO_DIR=$(readlink -f "$R/mod/build/juego") || { echo "Primero corre mod/build.sh"; exit 1; }
CTL=$R/local/horizon/target/fast/horizon-ctl
DATOS=${DATOS:-$R/local/horizon/.local/horizon-client/26.4.1}
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
T=$(mktemp -d); LOG=$FOTOS/juego.txt
ctl() { "$CTL" --socket "$T/s.sock" "$@"; }
orden() { ctl command "$1" > "$T/orden" || cat "$T/orden"; }
# Pone al jugador en un punto, sobre un bloque invisible para que no se caiga, mirando a otro.
camara() { orden "fill $(($1 - 1)) $(($2 - 1)) $(($3 - 1)) $(($1 + 1)) $(($2 - 1)) $(($3 + 1)) barrier"; ctl tp "$1" "$2" "$3" > /dev/null; ctl look-at "$4" "$5" "$6" > /dev/null; }
foto() { sleep "${2:-1}"; ctl screenshot "$FOTOS/$1.png" > /dev/null; echo "foto: $1.png"; }
cerrar() {
  ctl quit > /dev/null 2>&1 || true
  if [ -n "${JUEGO:-}" ]; then
    for _ in $(seq 60); do kill -0 "$JUEGO" 2> /dev/null || break; sleep 0.25; done
    kill "$JUEGO" 2> /dev/null || true; wait "$JUEGO" 2> /dev/null || true
  fi
  rm -rf "$T"
}
trap cerrar EXIT

# Horizon busca el jar original por su huella, no por su nombre.
mkdir -p "$T"/{casa/jars,datos,config,juego}
for j in "${JARES[@]}"; do ln -s "$j" "$T/casa/jars/$(sha512sum "$j" | cut -d' ' -f1).jar"; done
for h in $(sed -n 's/^sha512 = "\(.*\)"/\1/p' "$PAQUETE/horizon-mod.toml"); do [ -e "$T/casa/jars/$h.jar" ] || { echo "Falta uno de los jars con que se hizo el paquete"; exit 1; }; done
export HORIZON_HOME=$T/casa HORIZON_LAUNCHER_HOME=$T/casa XDG_DATA_HOME=$T/datos XDG_CONFIG_HOME=$T/config HORIZON_LAUNCHER_NO_SELF_UPDATE=1 HORIZON_NO_AUDIO=1
printf "tutorialStep:none\nguiScale:3\nchatVisibility:2\n" > "$T/juego/options.txt"
# mod/build.sh ya deja su paquete dentro del juego. Cualquier otro se agrega aquí.
EXTRA=(--dev-mod "$PAQUETE"); [ "$PAQUETE" != "$(readlink -f "$R/mod/build/paquete")" ] || EXTRA=()
LD_LIBRARY_PATH="$JAVA_HOME/lib/server" "$JUEGO_DIR/horizon-client" --offscreen --width 1280 --height 720 --control-socket "$T/s.sock" \
  --resources "$DATOS" --game-dir "$T/juego" --home "$T/casa" "${EXTRA[@]}" > "$LOG" 2>&1 &
JUEGO=$!
for _ in $(seq 200); do [ -S "$T/s.sock" ] && break; kill -0 "$JUEGO" 2> /dev/null || { tail -20 "$LOG"; exit 1; }; sleep 0.2; done
ctl open prueba 8 creative > /dev/null; ctl wait-ready 120 > /dev/null
orden "gamerule spawn_mobs false"; orden "gamerule random_tick_speed 0"; orden "time set noon"; orden "weather clear"
camara 0 220 0 0 201 10; sleep 1
if [ $# -gt 0 ]; then for e in "$@"; do source "$e"; done; else source "$AQUI/muestrario.sh"; fi
ctl quit > /dev/null 2>&1 || true
python3 -I "$AQUI/rechazos.py" "$LOG"
if [ -n "${CONTENIDO:-}" ]; then
  python3 -I "$AQUI/estados.py" "$CONTENIDO" "$(dirname "$(ls "$T"/juego/.horizon-cache/mod-content/*/facts.json)")" "$DATOS"
fi
