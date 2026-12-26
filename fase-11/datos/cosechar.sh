#!/usr/bin/env bash
# Pregunta a los mods de Fabric qué datos del juego cambian con código (plantas en los biomas,
# casas en las aldeas, premios en los cofres) y qué contestan sus condiciones de carga.
#
#   bash cosechar.sh fabric-api.jar mod.jar [otro-mod.jar...]
#
# SALIDA=archivo.json cambia dónde se escribe (por defecto, build/cosecha.json).
# CONFIG=carpeta usa esa carpeta config/ para los mods; sin ella, corren con sus valores de fábrica.
# Requisitos: los de ../extraer.sh. No descarga nada.
set -euo pipefail
[ $# -ge 1 ] || { sed -n '2,9p' "$0"; exit 1; }
mods=(); for j in "$@"; do mods+=("$(realpath "$j")"); done
SALIDA="$(realpath -m "${SALIDA:-$(dirname "$0")/build/cosecha.json}")"
[ -z "${CONFIG:-}" ] || CONFIG="$(realpath "$CONFIG")"
cd "$(dirname "$0")"
source ../../fase-2/rutas.sh
LOADER=$(find "$MC_LIBS/net/fabricmc/fabric-loader" -name 'fabric-loader-*.jar' 2>/dev/null | sort -V | tail -1)
[ -n "$LOADER" ] || { echo "Falta Fabric Loader. Instala una instancia de Fabric en el launcher."; exit 1; }
CP="$LOADER"
while read -r p; do [ -f "$MC_LIBS/$p" ] && CP="$CP:$MC_LIBS/$p"; done \
  < <(grep -oE '"path": *"[^"]+\.jar"' "$MC_JSON" | sed -E 's/.*: *"(.*)"/\1/' | grep -v natives | sort -u)
for lib in net/fabricmc/sponge-mixin org/ow2/asm/asm org/ow2/asm/asm-tree org/ow2/asm/asm-commons org/ow2/asm/asm-util org/ow2/asm/asm-analysis; do
  case "$CP" in *"/$lib/"*) continue ;; esac
  CP="$CP:$(find "$MC_LIBS/$lib" -name '*.jar' | sort -V | tail -1)"
done

carpeta=$(mktemp -d); trap 'rm -rf "$carpeta"' EXIT
B=build/cosecha
fuentes=$(find ../../capa/java ../../capa/java-fabric java -type f)
if [ ! -f $B/cosecha.jar ] || [ -n "$(find $fuentes "$MC_JAR" -newer $B/cosecha.jar 2>/dev/null)" ]; then
  rm -rf $B; mkdir -p $B/capa $B/juego "$carpeta/api"
  # Fabric API viene como un jar con jars adentro: para compilar hay que sacarlos.
  for j in "${mods[@]}"; do unzip -qoj "$j" 'META-INF/jars/*.jar' -d "$carpeta/api" 2>/dev/null || true; done
  api=$(find "$carpeta/api" -name '*.jar' | paste -sd:)
  javac -proc:none -Xlint:-deprecation -cp "$CP" -d $B/capa $(find ../../capa/java ../../capa/java-fabric -name '*.java') java/horizon/datos/Cosechar.java
  javac -proc:none -cp "$CP:$MC_JAR:$api:$B/capa" -d $B/juego java/horizon/datos/Cosecha.java
  jar --create --file $B/cosecha.jar -C $B/juego .
fi

mkdir -p "$(dirname "$SALIDA")" "$carpeta/juego"
[ -z "${CONFIG:-}" ] || cp -r "$CONFIG" "$carpeta/juego/config"
lista=$(IFS=';'; echo "${mods[*]}")
B="$PWD/$B"; cd "$carpeta/juego" # como en Minecraft: el programa corre en la carpeta del juego
java -Xmx1500m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow \
  -cp "$B/capa:$CP" horizon.datos.Cosechar "$MC_JAR" "$B/cosecha.jar" "$lista" "$carpeta/juego" "${lista#*;}" "$SALIDA"
echo "Listo: $SALIDA"
