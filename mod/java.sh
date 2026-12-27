#!/usr/bin/env bash
# Compila el lado de Java para usar mods de Fabric: la capa, el cargador de Fabric y el mundo
# que Horizon le presta a Minecraft. Tarda unos segundos y no compila nada de Rust.
#   bash java.sh [carpeta]     (por defecto, build/java)
# run.sh usa esa carpeta cuando hay mods de Fabric (RUSH_BUILD y RUSH_MODS).
set -euo pipefail
SALIDA=$(realpath -m "${1:-$(dirname "$0")/build/java}")
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
source ../fase-2/rutas.sh

CP=$(find "$MC_LIBS/net/fabricmc/fabric-loader" -name 'fabric-loader-*.jar' 2>/dev/null | sort -V | tail -1)
[ -n "$CP" ] || { echo "Falta Fabric Loader. Instala una instancia de Fabric en el launcher."; exit 1; }
while read -r p; do [ -f "$MC_LIBS/$p" ] && CP="$CP:$MC_LIBS/$p"; done \
  < <(grep -oE '"path": *"[^"]+\.jar"' "$MC_JSON" | sed -E 's/.*: *"(.*)"/\1/' | grep -v natives | sort -u)
for lib in net/fabricmc/sponge-mixin org/ow2/asm/asm org/ow2/asm/asm-tree org/ow2/asm/asm-commons org/ow2/asm/asm-util org/ow2/asm/asm-analysis; do
  case "$CP" in *"/$lib/"*) continue ;; esac
  CP="$CP:$(find "$MC_LIBS/$lib" -name '*.jar' | sort -V | tail -1)"
done

T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
mkdir -p "$T"/{capa,mundo,listo}
# Aquí no va META-INF/services: con mods de Fabric, el servicio de Mixin es el de Fabric Loader.
javac -proc:none -Xlint:-deprecation -cp "$CP" -d "$T/capa" $(find ../capa/java ../capa/java-fabric -name '*.java')
jar --create --date=2026-01-01T00:00:00Z --file "$T/listo/capa-runtime.jar" -C "$T/capa" .
javac -proc:none -cp "$CP:$MC_JAR:$T/capa" -d "$T/mundo" $(find ../capa/java-juego "$CAPA_VERSION" ../capa/java-cliente ../capa/java-pantalla/horizon ../capa/java-mixins ../capa/java-arbitro ../fase-7/java/mundo -name '*.java')
cp ../fase-7/java/mundo/azar.mixins.json ../capa/java-mixins/capa.mixins.json "$T/mundo/"
jar --create --date=2026-01-01T00:00:00Z --file "$T/listo/prueba.jar" -C "$T/mundo" .
echo "$SALIDA/capa-runtime.jar:$CP" > "$T/listo/classpath.txt"
mkdir -p "$SALIDA"; mv "$T"/listo/* "$SALIDA/"
echo "Java listo en $SALIDA"
