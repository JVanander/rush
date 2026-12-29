#!/usr/bin/env bash
# Juega con Farmer's Delight dentro de Horizon y revisa que cada cosa haga lo que hace el mod.
# Después, el árbitro repite en Minecraft puro (con el mismo mod) todo lo que decidió Java, y compara.
#
#   bash probar.sh [mesa] [huerta] [vaca] [dibujos] [criaturas] [olla] [carteles] [guardar]     sin nada, todas
#
# Antes: bash ../mod/build.sh farmersdelight.jar fabric-api.jar
# Son dos partidas a la vez, con varias escenas cada una. Una corre sin ventana y la otra con ella, en una pantalla que no se ve.
set -uo pipefail
cd "$(dirname "$0")"; F=$PWD; R=$(cd .. && pwd)
: "${MINECRAFT_DIR:=$R/local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
source ../fase-2/rutas.sh; source ../mod/datos-donde.sh
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")}"
H=$R/local/horizon; CTL=$H/target/fast/horizon-ctl; JAVA_LADO=$R/mod/build/java
JUEGO_DIR=${JUEGO_DIR:-$(readlink -f "$R/mod/build/juego")}; MODS=$(cat "$R/mod/build/mods.txt" ${MAS_MODS:+"$MAS_MODS"} | paste -sd';') || { echo "Primero corre mod/build.sh con el mod"; exit 1; }
# MAS_MODS: una lista de mods solo para esta partida, aparte de los que ya tiene el juego.
SALIDA=${SALIDA:-$F/build/pruebas}; ESCENAS=${ESCENAS:-$F/escenas}; mkdir -p "$SALIDA" # otra fase puede traer sus propias escenas

# Horizon lee los controles aunque no tenga ventana: si alguien está jugando a otra cosa, sus botones entrarían a la prueba.
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
export HORIZON_CONTROLLER_OUTPUT=0
# Sin un tope, Java toma hasta la cuarta parte de la memoria del equipo antes de limpiar.
export JAVA_TOOL_OPTIONS=${JAVA_TOOL_OPTIONS:--Xmx1400m}

ctl() { timeout 60 "$CTL" --socket "$Z/s.sock" "$@" 2>&1; }
orden() { ctl command "$1"; }
hacer() { orden "$1" > /dev/null; }
ver() { # ver QUÉ TEXTO RESPUESTA    (con ! delante del texto, que no esté)
  [ -z "$JUEGO" ] || kill -0 "$JUEGO" 2>/dev/null || { echo "  FALLÓ  el juego se cerró antes de: $1"; exit 1; } # sin juego, lo demás no diría nada
  local bien=1; set -- "$1" "$2" "${3//$'\n'/ }"
  if [ "${2:0:1}" = "!" ]; then grep -qE -- "${2:1}" <<< "$3" && bien=0; else grep -qE -- "$2" <<< "$3" || bien=0; fi
  if [ $bien = 1 ]; then echo "  bien   $1"; else echo "  FALLÓ  $1"; echo "         ${3:0:400}"; fi
}
datos() { orden "data get block $1" | sed 's/\\"//g'; }
esperar() { # esperar SEGUNDOS TEXTO orden...    hasta que la respuesta traiga ese texto
  local fin=$((SECONDS + $1)) texto=$2 r; shift 2
  while r=$("$@"); do grep -qE -- "$texto" <<< "$r" && break; [ $SECONDS -lt $fin ] || break; sleep 0.4; done; echo "$r"
}
# Que pasen esos segundos dentro del juego, tan rápido como pueda el equipo. No sirve para esperar algo del teclado, del ratón o de la pantalla.
reloj() { orden "time query gametime" | grep -oE '[0-9]+' | tail -1; }
pasar() {
  local fin n; n=$(awk -v s="$1" 'BEGIN {print int(s * 20)}'); fin=$(($(reloj) + n)); hacer "tick sprint $n"
  for _ in $(seq 400); do [ "$(reloj)" -ge $fin ] && break; sleep 0.05; done; hacer "tick sprint stop"
}
# Horizon no hace lo mismo con ventana que sin ella, así que una partida la abre de verdad, en una pantalla virtual que nadie ve.
pantalla_virtual() {
  mkdir -m 700 "$Z/pantalla"
  XDG_RUNTIME_DIR=$Z/pantalla nice -n 10 dbus-run-session -- kwin_wayland --virtual --width 854 --height 480 --no-lockscreen --no-global-shortcuts --socket rush > "$SALIDA/pantalla.txt" 2>&1 &
  PANTALLA=$!; for _ in $(seq 100); do [ -S "$Z/pantalla/rush" ] && break; sleep 0.1; done
  DONDE=(env -u DISPLAY XDG_RUNTIME_DIR="$Z/pantalla" WAYLAND_DISPLAY=rush); FORMA=()
}
abrir() {
  LD_LIBRARY_PATH="$JAVA_HOME/lib/server" timeout 420 nice -n 10 "${AISLADO[@]}" "${DONDE[@]}" "$JUEGO_DIR/horizon-client" "${FORMA[@]}" --width 854 --height 480 --control-socket "$Z/s.sock" \
    --resources "$DATOS" --game-dir "$T/juego" --home "$T/casa" >> "$SALIDA/$1.txt" 2>&1 &
  JUEGO=$!
  for _ in $(seq 300); do [ -S "$Z/s.sock" ] && break; kill -0 $JUEGO 2>/dev/null || { echo "  FALLÓ  Horizon no abrió"; tail -5 "$SALIDA/$1.txt"; return 1; }; sleep 0.2; done
  ctl open prueba 8 survival > /dev/null; ctl wait-ready 120 > /dev/null
  for _ in $(seq 900); do [ "$(grep -acE 'Java (está listo|no arrancó)' "$SALIDA/$1.txt")" -ge "${2:-1}" ] && return; sleep 0.2; done
  echo "  FALLÓ  Java no arrancó en 3 minutos"; return 1
}
# Si el juego se cayó solo, el código dice cómo: 137 es que lo mataron, 139 o 134 que falló por dentro.
cerrar() { local c=0; ctl quit > /dev/null; wait $JUEGO 2>/dev/null || c=$?; [ $c = 0 ] || echo "  el juego terminó con el código $c"; rm -f "$Z/s.sock"; [ -z "${AL_CERRAR:-}" ] || touch "$AL_CERRAR"; } # AL_CERRAR: le avisa a ../probar.sh que ya cabe otra partida
partida() ( # partida NOMBRE escena...: varias escenas seguidas en un mismo Horizon
  local nombre=$1; shift
  # Los mundos van al disco: en muchos equipos /tmp vive en la memoria. Allá queda solo el canal para hablar con el juego.
  T=$(mktemp -d "$SALIDA/mundo-XXXXXX"); Z=$(mktemp -d); JUEGO=""; PANTALLA=""; DONDE=(env); FORMA=(--offscreen)
  trap 'kill $JUEGO $([ -z "$PANTALLA" ] || pgrep -P $PANTALLA) $PANTALLA 2>/dev/null; sleep 0.5; rm -rf "$T" "$Z"' EXIT
  mkdir -p "$T"/{casa/jars,datos,config,juego,mundo,fabric2}
  [ -z "${AJUSTES:-}" ] || for f in juego fabric2; do cp -r "$AJUSTES" "$T/$f/config"; done # los de los mods, en Horizon y en Minecraft puro
  local jar; while read -r jar; do ln -s "$jar" "$T/casa/jars/$(sha512sum "$jar" | cut -d' ' -f1).jar"; done <<< "${MODS//;/$'\n'}"
  printf "tutorialStep:none\nguiScale:3\nrenderDistance:4\nsimulationDistance:5\n" > "$T/juego/options.txt" # todo pasa en una plataforma: cargar menos mundo ahorra memoria
  [ -z "${TECLAS:-}" ] || printf '%s\n' $TECLAS > "$T/juego/horizon-mods.txt" # una tecla de un mod, como quedaría al elegirla en los controles
  export HORIZON_HOME=$T/casa HORIZON_LAUNCHER_HOME=$T/casa XDG_DATA_HOME=$T/datos XDG_CONFIG_HOME=$T/config HORIZON_NO_AUDIO=1 HORIZON_LAUNCHER_NO_SELF_UPDATE=1
  export CARPETA_MUNDO=$T/mundo RUSH_BUILD=$JAVA_LADO RUSH_MINECRAFT=$MC_JAR RUSH_MODS=$MODS RUSH_GUION_BLOQUES=$SALIDA/$nombre.guion
  rm -f "$SALIDA/$nombre".{txt,guion,turnos}
  [ -z "${TURNOS:-}" ] || export RUSH_GUION=$SALIDA/$nombre.turnos RUSH_ESPERA=$T/ya # además, cada turno de cada criatura (fase 15)
  if [ "$nombre" = "${VENTANA:-campo}" ] && command -v kwin_wayland > /dev/null && command -v dbus-run-session > /dev/null; then pantalla_virtual; fi
  abrir "$nombre" || return 1
  hacer "gamerule random_tick_speed 0"; hacer "gamerule spawn_mobs false"; hacer "gamerule advance_time false"; hacer "time set noon"
  ctl tp 0.5 200 0.5 > /dev/null
  for e in "$@"; do
    # Un piso de piedra en el aire, limpio y sin criaturas que estorben.
    # Con el equipo ocupado, ese pedazo del mundo puede tardar en cargar, y los comandos se perderían.
    for _ in $(seq 150); do [[ $(orden "fill -7 197 -7 7 199 7 stone") == *"not loaded"* ]] || break; sleep 0.4; done; hacer "fill -7 200 -7 7 204 7 air"; ctl tp 0.5 200 0.5 > /dev/null; hacer "kill @e[type=!player]"
    hacer "clear @s"; hacer "effect clear @s"
    touch "$T/ya"; echo "== $e"; source "$ESCENAS/$e.sh"
  done
  cerrar
  grep -aE '\[rush\].*(error|falló|no arrancó|no pueden cambiar la pantalla|panick)' "$SALIDA/$nombre.txt" | { [ -z "${A_PROPOSITO:-}" ] && cat || grep -avE "$A_PROPOSITO"; } | sort -u | sed 's/^/  FALLÓ  /' | cut -c1-300
  [ "$*" != vaca ] || return 0 # sola no usa ningún bloque del mod: no hay nada que comparar
  # El árbitro: Minecraft puro con el mismo mod, sin Horizon. No tiene que heredar la orden de grabar.
  mkdir -p "$T"/mundo2
  cd "$T/fabric2" # como en Minecraft: el programa corre en la carpeta del juego
  CARPETA_MUNDO=$T/mundo2 timeout 170 nice -n 10 env -u RUSH_GUION_BLOQUES -u CONTADOR_MODS "$JAVA_HOME/bin/java" -Xmx1500m -XX:+UseSerialGC -cp "$(cat "$JAVA_LADO/classpath.txt"):$JAVA_LADO/prueba.jar" horizon.juego.Juez \
    "$SALIDA/$nombre.guion" "$MC_JAR" "$JAVA_LADO/prueba.jar" "$MODS" "$T/fabric2" 2> "$SALIDA/$nombre-arbitro.txt" | grep -aE '^(DISTINTO|ÁRBITRO|    |  )' | cut -c1-300 > "$T/arbitro"
  echo "== árbitro ($*)"; { grep -v "^ÁRBITRO" "$T/arbitro" || true; } | head -${DISTINTOS:-14}; grep "^ÁRBITRO" "$T/arbitro" || true
  grep -q 'todas iguales' "$T/arbitro" || echo "  FALLÓ  el árbitro encontró diferencias, o no tuvo nada que comparar"
  # Una escena sola puede no llegar a darle turno a ninguna criatura, y ahí no hay nada que repetir.
  if [ -n "${TURNOS:-}" ] && [ ! -s "$SALIDA/$nombre.turnos" ]; then echo "  ningún turno de criatura que comparar"
  elif [ -n "${TURNOS:-}" ]; then
    CARPETA_MUNDO=$T/mundo2 timeout 170 nice -n 10 env -u RUSH_GUION -u RUSH_GUION_BLOQUES "$JAVA_HOME/bin/java" -Xmx1500m -XX:+UseSerialGC -cp "$(cat "$JAVA_LADO/classpath.txt"):$JAVA_LADO/prueba.jar" horizon.prueba.Arbitro \
      "$MC_JAR;$JAVA_LADO/prueba.jar" "azar.mixins.json;capa.mixins.json" "$RUSH_GUION" "$MODS" "$T/fabric2" > "$SALIDA/$nombre-turnos.txt" 2>&1 || echo "el árbitro terminó con el código $?" >> "$SALIDA/$nombre-turnos.txt"
    grep -aoE 'ARBITRO .*' "$SALIDA/$nombre-turnos.txt" | sed 's/^ARBITRO/ÁRBITRO DE CRIATURAS/' ||
      { echo "  FALLÓ  un turno no salió igual que en Minecraft puro"; grep -a 'terminó con el código' "$SALIDA/$nombre-turnos.txt"; grep -a -m1 -A6 'Exception' "$SALIDA/$nombre-turnos.txt" | cut -c1-600; }
  fi
)

antes=$SECONDS
if [ $# -gt 0 ]; then partida "$1" "$@" > "$SALIDA/a.log" 2>&1; : > "$SALIDA/b.log"
else
  partida campo mesa huerta vaca dibujos > "$SALIDA/a.log" 2>&1 &
  # Cada partida ocupa unos 3 GB. Si no hay para las dos, una espera a la otra.
  sleep 20; [ "$(awk '/MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo)" -ge 4 ] || { echo "Hay poca memoria libre: las dos partidas van una después de la otra."; wait; }
  partida cocina criaturas olla carteles guardar > "$SALIDA/b.log" 2>&1 &
  wait
fi
cat "$SALIDA"/{a,b}.log
echo; echo "$(cat "$SALIDA"/{a,b}.log | grep -c '^  bien') bien, $(cat "$SALIDA"/{a,b}.log | grep -c '^  FALLÓ') fallos, $((SECONDS - antes)) s"
! grep -q '^  FALLÓ' "$SALIDA"/{a,b}.log
