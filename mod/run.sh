#!/usr/bin/env bash
# Abre un mundo en Horizon con la capa puesta, y deja que Java mueva a una criatura: una vaca, si no se dice otra.
# Al final el árbitro compara todo con Minecraft puro.
#   --jugador un jugador le muestra trigo, se aleja, lo guarda y la golpea
#   --campo   lo mismo, con el mod de prueba de las amapolas
#   --mod     con otro mod de prueba (la vaca huye de los zombis) y un zombi al lado
#   --zombi   con el zombi, pero sin el mod
#   --criatura ESPECIE  otra, como spider; con los mods que haya recibido build.sh, o sin ninguno
#   --medir   50 vacas, y solo mira cuánto tarda el tick
#   --rust    lo mismo, pero el turno lo hace Horizon
#   --sin     lo mismo, con nuestro mod dormido: el costo normal de Horizon
#   --vacas N cuántas vacas al medir (50)
#   --ticks N cuánto dura la comparación (3000; con jugador, 600)
#   --semilla N qué mundo (8)
# Con RUSH_JUNTAS=1 delante, todas las vacas se mueven antes que las demás criaturas.
set -euo pipefail
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
export MINECRAFT_DIR MC_VERSION
source ../fase-2/rutas.sh
ESPECIE=cow; MOD=""; ZOMBI=""; JUGADOR=""; CAMPO=""; COMIDA=wheat; MEDIR=""; RUST=""; SIN=""; TICKS=""; SEMILLA=8; VACAS=50; ESPERA=${ESPERA:-25}
while [ $# -gt 0 ]; do
  case "$1" in
    --criatura) ESPECIE=$2; shift ;; --mod) MOD=1; ZOMBI=1 ;; --zombi) ZOMBI=1 ;; --jugador) JUGADOR=1 ;; --campo) JUGADOR=1; CAMPO=1; COMIDA=poppy ;; --medir) MEDIR=1 ;; --rust) RUST=1; MEDIR=1 ;; --sin) SIN=1; RUST=1; MEDIR=1 ;; --ticks) TICKS=$2; shift ;; --vacas) VACAS=$2; shift ;; --semilla) SEMILLA=$2; shift ;;
    *) echo "opción desconocida: $1"; exit 1 ;;
  esac; shift
done
: "${TICKS:=${JUGADOR:+600}}"; : "${TICKS:=3000}"
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
H=$PWD/../local/horizon
CTL=$H/target/fast/horizon-ctl
JUEGO_DIR=$(readlink -f build/juego) || { echo "Primero corre build.sh"; exit 1; }
RECURSOS=$H/.local/horizon-client/$MC_VERSION
T=$(mktemp -d)      # todo lo que escriba el juego queda aquí y se borra al salir
mkdir -p build
CASO=$([ $ESPECIE = cow ] || echo "-$ESPECIE")${ZOMBI:+-zombi}${JUGADOR:+-jugador}${CAMPO:+-campo}${MOD:+-mod}${MEDIR:+-medir}${RUST:+-rust}-$SEMILLA
SALIDA=$PWD/build/salida$CASO.txt; GUION=$T/guion.txt
ctl() { "$CTL" --socket "$T/s.sock" "$@"; }
cerrar() { ctl quit >/dev/null 2>&1 || true; [ -z "${JUEGO:-}" ] || wait "$JUEGO" 2>/dev/null || true; rm -rf "$T"; }
trap cerrar EXIT; trap 'echo "La prueba se cortó en la línea $LINENO de run.sh. Lo último que dijo el juego:"; tail -5 "$SALIDA" 2>/dev/null' ERR

mkdir -p "$T"/{casa,datos,config,juego,mundo,mundo2,fabric2}
export HORIZON_HOME=$T/casa HORIZON_LAUNCHER_HOME=$T/casa XDG_DATA_HOME=$T/datos XDG_CONFIG_HOME=$T/config HORIZON_NO_AUDIO=1 HORIZON_LAUNCHER_NO_SELF_UPDATE=1
export CARPETA_MUNDO=$T/mundo # la exige el servidor vacío de Minecraft
LADO_JAVA=$PWD/build/java
export RUSH_MODS="" RUSH_CARPETA=$T/fabric
if [ -f build/mods.txt ]; then # build.sh recibió mods de Fabric: su contenido ya va en el juego
  RUSH_MODS="$(paste -sd';' build/mods.txt)"
  # Horizon busca los jars originales por su huella, para sacar de ahí las texturas.
  mkdir -p "$T/casa/jars"
  while read -r j; do ln -sfn "$j" "$T/casa/jars/$(sha512sum "$j" | cut -d' ' -f1).jar"; done < build/mods.txt
fi
export RUSH_BUILD=${RUSH_BUILD:-$LADO_JAVA}
export RUSH_CRIATURAS=${RUSH_CRIATURAS:-minecraft:$ESPECIE} # aunque ningún mod la cambie
[ -z "$MEDIR" ] || export RUSH_MEDIR_BLOQUES=1
[ -z "$RUST" ] || export RUSH_SOLO_MEDIR=1
[ -z "$SIN" ] || unset RUSH_BUILD RUSH_SOLO_MEDIR
if [ -z "$RUST" ]; then
  export RUSH_MINECRAFT=$MC_JAR RUSH_ESPERA=$T/ya
  [ -n "$MEDIR" ] || export RUSH_GUION=$GUION
  [ -z "$MOD" ] || export RUSH_MOD="$PWD/../fase-7/build/mod-granja.jar;granja.mixins.json"
  [ -z "$CAMPO" ] || export RUSH_MOD="$PWD/build/mod-campo.jar;campo.mixins.json"
fi
# Horizon lee los controles aunque no tenga ventana, y los botones de quien esté jugando a otra cosa entrarían aquí.
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
export HORIZON_CONTROLLER_OUTPUT=0
# Desde su propia carpeta, como en Minecraft: algunos mods escriben ahí sus ajustes.
LD_LIBRARY_PATH="$JAVA_HOME/lib/server" env -C "$T/juego" "${AISLADO[@]}" "$JUEGO_DIR/horizon-client" --headless --control-socket "$T/s.sock" --resources "$RECURSOS" --game-dir "$T/juego" --home "$T/casa" > "$SALIDA" 2>&1 &
JUEGO=$!
for _ in $(seq 100); do [ -S "$T/s.sock" ] && break; kill -0 $JUEGO || { tail -20 "$SALIDA"; exit 1; }; sleep 0.2; done
ctl open prueba "$SEMILLA" creative >/dev/null
ctl wait-ready 120 >/dev/null
ctl command "gamerule spawn_mobs false" >/dev/null
ctl command "kill @e[type=!player]" >/dev/null
ctl command "time set midnight" >/dev/null
# Java arranca en segundo plano. Hasta que esté listo, las vacas las mueve Horizon.
[ -n "$RUST" ] || for _ in $(seq 200); do grep -aqE 'Java (está listo|no arrancó)' "$SALIDA" && break; sleep 0.3; done
[ -z "$ZOMBI" ] || ctl summon zombie >/dev/null
DONDE=""
if [ -n "$JUGADOR" ]; then # una plataforma de pasto en el aire, para que se vea claro quién sigue a quién
  ctl tp 0.5 201 -14 >/dev/null; sleep 1
  ctl command "fill -20 200 -20 20 200 30 grass_block" >/dev/null; ctl tp 0.5 201 -10 >/dev/null; sleep 1
  DONDE="0.5 201 -18"
fi
touch "$T/ya"
VACA=$(ctl summon $ESPECIE $DONDE | grep -oE '"id": ?[0-9]+' | grep -oE '[0-9]+' | head -1)
# Con el reloj acelerado. El guion se escribe entero en cada turno, así que basta con contar.
hechos() { grep -c '^tick' "$GUION" 2>/dev/null || true; }
if [ -n "$MEDIR" ]; then
  for _ in $(seq $((VACAS - 1))); do ctl summon $ESPECIE >/dev/null; done
  sleep "$ESPERA" # a velocidad normal, como en una partida
  ctl command "tick query"
  grep -a '\[rush\]' "$SALIDA" | tail -2; exit 0
fi
until [ "$(hechos)" -gt 0 ] 2>/dev/null; do kill -0 $JUEGO; sleep 0.3; done
# Un jugador de verdad, a velocidad normal: le muestra comida, se aleja, la guarda y golpea a la vaca.
if [ -n "$JUGADOR" ]; then
  ctl give $COMIDA 1 >/dev/null; sleep 0.5; ctl select $COMIDA >/dev/null; sleep 3
  ctl look-at 0.5 201 60 >/dev/null; ctl move forward 2.5 >/dev/null; sleep 4
  ctl select 9 >/dev/null; sleep 1
  ctl move forward 1 >/dev/null; sleep 2
  # Se acerca a dos bloques de donde haya quedado la vaca, y la golpea.
  ctl tp $(ctl entities 40 cow | grep -oE '"(pos|position)": ?\[[^]]+' | head -1 | grep -oE '[-0-9.]+' | awk 'NR==1{x=$1} NR==3{print x, 201, $1+2}') >/dev/null; sleep 0.3
  ctl attack "$VACA" >/dev/null; sleep 4
  ctl command "tp @e[type=cow,limit=1,sort=nearest] ~ ~7 ~" >/dev/null; sleep 2 # una caída que duele
fi
ctl command "tick sprint $TICKS" >/dev/null
for _ in $(seq 150); do
  if [ "$(hechos)" -ge "$TICKS" ] || grep -aqE 'el guion termina|error en el turno' "$SALIDA"; then break; fi
  sleep 0.4
done
cp "$GUION" build/guion$CASO.txt
if [ -n "$JUGADOR" ]; then # una caída que mata: el botín lo pone Horizon
  ctl command "tick sprint stop" >/dev/null; ctl command "tp @e[type=cow,limit=1,sort=nearest] ~ 240 ~" >/dev/null; ctl tp 0.5 201 -4 >/dev/null; sleep 4
  echo "después de una caída mortal, la vaca $(ctl entities 60 cow | grep -qE "\"id\": ?$VACA\b" && echo "sigue ahí" || echo "ya no está"), y en el suelo hay: $(ctl entities 40 item | grep -oE '"(item|stack)": ?"[^"]+"' | tr '\n' ' ')"
fi
ctl quit >/dev/null 2>&1 || true
grep -a '\[rush\]' "$SALIDA" || true
python3 -I ../fase-8/resumen.py build/guion$CASO.txt
B=$PWD/../fase-7/build; JARS="$MC_JAR;$LADO_JAVA/prueba.jar"; MIXINS="azar.mixins.json;capa.mixins.json"
[ -z "$CAMPO" ] || { JARS="$JARS;$PWD/build/mod-campo.jar"; MIXINS="$MIXINS;campo.mixins.json"; }
[ -z "$MOD" ] || { JARS="$JARS;$B/mod-granja.jar"; MIXINS="$MIXINS;granja.mixins.json"; }
CARPETA_MUNDO=$T/mundo2 env -C "$T/fabric2" -u RUSH_GUION "$JAVA_HOME/bin/java" -XX:+UseSerialGC -cp "$(cat $LADO_JAVA/classpath.txt):$LADO_JAVA/prueba.jar" horizon.prueba.Arbitro "$JARS" "$MIXINS" "$PWD/build/guion$CASO.txt" "$RUSH_MODS" "$T/fabric2" > "build/arbitro$CASO.txt" 2>&1 || true
grep -aoE 'ARBITRO .*' "build/arbitro$CASO.txt" || { echo "FALLÓ  el árbitro no encontró lo mismo que Minecraft puro:"; grep -a -m1 -A8 'Exception' "build/arbitro$CASO.txt" | cut -c1-600; exit 1; }
