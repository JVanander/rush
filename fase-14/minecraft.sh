#!/usr/bin/env bash
# Abre Minecraft de verdad, con Fabric y los mods que se le den, y deja que el robot juegue una vuelta.
# La ventana va a una pantalla virtual que nadie ve. Es una partida nueva, en una carpeta que se borra al terminar.
#
#   bash minecraft.sh VUELTA.txt SALIDA fabric-api.jar mod.jar...
#
# Deja en SALIDA: minecraft.txt (el registro), robot.txt (a qué hora empezó cada paso) y minecraft.cuenta (qué código corrió).
set -euo pipefail
F=$(cd "$(dirname "$0")" && pwd); R=$F/..; VUELTA=$(realpath "$1"); mkdir -p "$2"; S=$(realpath "$2"); shift 2
MODS=(); for j in "$@"; do MODS+=("$(realpath "$j")"); done
: "${MINECRAFT_DIR:=$R/local/minecraft}"; : "${MC_VERSION:=26.4.1}"; cd "$F"; source ../fase-2/rutas.sh
# Lo mismo que carga un lanzador: Fabric, las librerías del juego y sus partes nativas.
CP=$(cut -d: -f2- "$R/mod/build/java/classpath.txt")
while read -r p; do [ ! -f "$MC_LIBS/$p" ] || CP="$CP:$MC_LIBS/$p"; done < <(grep -oE '"path": *"[^"]+natives-linux\.jar"' "$MC_JSON" | sed -E 's/.*: *"(.*)"/\1/' | sort -u)
T=$(mktemp -d "$S/minecraft-XXXXXX"); Z=$(mktemp -d); PANTALLA=""; JUEGO=""
trap 'kill $JUEGO $([ -z "$PANTALLA" ] || pgrep -P $PANTALLA) $PANTALLA 2>/dev/null; sleep 0.5; rm -rf "$T" "$Z"' EXIT
# Los sonidos y las letras de Minecraft: solo se leen. Si están en otro lanzador, ASSETS=/ruta/assets
: "${ASSETS:=$MINECRAFT_DIR/assets}"; INDICE=$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["assetIndex"]["id"])' "$MC_JSON")
[ -d "$ASSETS/objects" ] || { echo "Faltan los sonidos de Minecraft en $ASSETS. Indica dónde están con ASSETS."; exit 1; }
mkdir -p "$T"/{juego,natives,recursos} "$Z/pantalla"; chmod 700 "$Z/pantalla"
ln -s "$(realpath "$ASSETS/objects")" "$T/recursos/objects"; ln -s "$(realpath "$ASSETS/indexes")" "$T/recursos/indexes"
[ -z "${AJUSTES:-}" ] || cp -r "$AJUSTES" "$T/juego/config"
printf 'onboardAccessibility:false\ntutorialStep:none\nskipMultiplayerWarning:true\npauseOnLostFocus:false\nguiScale:2\nrenderDistance:4\nsimulationDistance:5\nmaxFps:30\nnarrator:0\nsoundCategory_master:0.0\n' > "$T/juego/options.txt"
XDG_RUNTIME_DIR=$Z/pantalla nice -n 10 dbus-run-session -- kwin_wayland --virtual --width 854 --height 480 --no-lockscreen --no-global-shortcuts --socket rush > "$S/pantalla.txt" 2>&1 &
PANTALLA=$!; for _ in $(seq 100); do [ -S "$Z/pantalla/rush" ] && break; sleep 0.1; done
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
cd "$T/juego"; rm -f "$S"/{robot.txt,minecraft.cuenta}
env -u DISPLAY -u RUSH_GUION_BLOQUES XDG_RUNTIME_DIR="$Z/pantalla" WAYLAND_DISPLAY=rush ROBOT_VUELTA="$VUELTA" ROBOT_SALIDA="$S/robot.txt" \
  CONTADOR_MODS="$(IFS=';'; echo "${MODS[*]}")" CONTADOR_SALIDA="$S/minecraft.cuenta" \
  timeout "${LIMITE:-400}" nice -n 10 "${AISLADO[@]}" java -Xmx"${MEMORIA:-1800m}" -XX:+UseSerialGC --enable-native-access=ALL-UNNAMED --add-exports java.base/jdk.internal.misc=ALL-UNNAMED \
  -XX:StackShadowPages=32 -Dorg.lwjgl.system.SharedLibraryExtractPath="$T/natives" -javaagent:"$F/contador/build/agente.jar=$F/contador/build/cuenta.jar" \
  -Dfabric.debug.disableClassPathIsolation=true -Dfabric.gameJarPath="$MC_JAR" -Dfabric.addMods="$(IFS=:; echo "${MODS[*]}:$F/robot/build/robot.jar")" \
  -cp "$CP:$MC_JAR" net.fabricmc.loader.impl.launch.knot.KnotClient --username Robot --version "$MC_VERSION" --gameDir "$T/juego" --assetsDir "$T/recursos" --assetIndex "$INDICE" \
  --uuid 00000000000000000000000000000001 --accessToken 0 --width 854 --height 480 > "$S/minecraft.txt" 2>&1 &
JUEGO=$!
estado=0
wait "$JUEGO" || estado=$?
JUEGO=""
tail -1 "$S/robot.txt" 2>/dev/null | grep -qE '^[0-9]+ fin$' || { echo "Minecraft no terminó la vuelta:"; grep -aE 'ERROR|FATAL|Exception|error ' "$S/minecraft.txt" "$S/robot.txt" 2>/dev/null | head -12 | cut -c1-260; exit 1; }
exit "$estado"
