#!/usr/bin/env bash
# Pregunta a los mods de Fabric qué agregan al juego: arranca Minecraft una vez con todos, sin abrir
# ningún mundo ni ventana, y escribe la lista de sus bloques, objetos, etc. en un JSON.
#
#   bash extraer.sh fabric-api.jar mod.jar [otro-mod.jar...]
#
# SALIDA=archivo.json cambia dónde se escribe (por defecto, build/contenido.json).
# MC_VERSION=26.4.1 elige la versión de Minecraft, que debe ser la que pide el mod.
# Requisitos: JDK 25 y un Minecraft con Fabric ya instalado (ver fase-2/rutas.sh). No descarga nada.
set -euo pipefail
[ $# -ge 1 ] || { sed -n '2,9p' "$0"; exit 1; }
mods=(); for j in "$@"; do mods+=("$(realpath "$j")"); done
SALIDA="$(realpath -m "${SALIDA:-$(dirname "$0")/build/contenido.json}")"
cd "$(dirname "$0")"
source ../fase-2/rutas.sh
LOADER=$(find "$MC_LIBS/net/fabricmc/fabric-loader" -name 'fabric-loader-*.jar' 2>/dev/null | sort -V | tail -1)
[ -n "$LOADER" ] || { echo "Falta Fabric Loader. Instala una instancia de Fabric en el launcher."; exit 1; }

# Las mismas librerías que usa la fase 7, más Fabric Loader.
CP="$LOADER"
while read -r p; do [ -f "$MC_LIBS/$p" ] && CP="$CP:$MC_LIBS/$p"; done \
  < <(grep -oE '"path": *"[^"]+\.jar"' "$MC_JSON" | sed -E 's/.*: *"(.*)"/\1/' | grep -v natives | sort -u)
for lib in net/fabricmc/sponge-mixin org/ow2/asm/asm org/ow2/asm/asm-tree org/ow2/asm/asm-commons org/ow2/asm/asm-util org/ow2/asm/asm-analysis; do
  case "$CP" in *"/$lib/"*) continue ;; esac
  CP="$CP:$(find "$MC_LIBS/$lib" -name '*.jar' | sort -V | tail -1)"
done

# Solo se compila si algo cambió.
B=$PWD/build/extraer
fuentes=$(find ../capa/java ../capa/java-fabric java -type f)
if [ ! -f $B/extractor.jar ] || [ -n "$(find $fuentes "$MC_JAR" -newer $B/extractor.jar 2>/dev/null)" ]; then
  rm -rf $B; mkdir -p $B/capa $B/juego
  javac -proc:none -Xlint:-deprecation -cp "$CP" -d $B/capa $(find ../capa/java ../capa/java-fabric -name '*.java') java/horizon/extraer/Extraer.java
  javac -proc:none -cp "$CP:$MC_JAR:$B/capa" -d $B/juego java/horizon/extraer/Extractor.java java/horizon/extraer/Interno.java
  jar --create --file $B/extractor.jar -C $B/juego .
fi

extraer() { # id;de;los;mods salida.json jars...
  local id="$1" salida="$2"; shift 2
  local carpeta lista; carpeta=$(mktemp -d); lista=$(IFS=';'; echo "$*")
  (cd "$carpeta" && java -Xmx1500m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow \
    -cp "$B/capa:$CP" horizon.extraer.Extraer "$MC_JAR" "$B/extractor.jar" "$lista" "$carpeta" "$id" "$salida" "$antes") || { rm -rf "$carpeta"; return 1; }
  rm -rf "$carpeta"
}

# Cómo son los objetos de Minecraft sin los mods (solo con Fabric API). Se guarda para la próxima.
antes="$B/sin-$(cat "$MC_JAR" "${mods[0]}" | sha1sum | cut -c1-12).json"
[ -f "$antes" ] || { echo "==> Minecraft sin los mods"; extraer "" "$antes" "${mods[0]}"; }

echo "==> Con los mods"
ids=$(for j in "${mods[@]:1}"; do unzip -p "$j" fabric.mod.json | python3 -I -c 'import json,sys; print(json.loads(sys.stdin.read(), strict=False)["id"])'; done | paste -sd';')
mkdir -p "$(dirname "$SALIDA")"
extraer "$ids" "$SALIDA" "${mods[@]}"
