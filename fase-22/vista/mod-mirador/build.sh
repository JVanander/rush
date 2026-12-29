#!/usr/bin/env bash
# Compila el mod de prueba. Es un mod de Fabric como cualquier otro: no sabe nada de rush.
#   bash build.sh fabric-api.jar     deja build/mirador.jar
set -euo pipefail
API=$(realpath "$1"); cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../../../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
source ../../../fase-2/rutas.sh
rm -rf build; mkdir -p build/{api,clases}
unzip -qo "$API" 'META-INF/jars/*.jar' -d build/api
unzip -qo "$(find "$MC_LIBS/net/fabricmc/fabric-loader" -name '*.jar' | sort -V | tail -1)" 'META-INF/jars/*.jar' -d build/api # trae MixinExtras
CP=$(find "$MC_LIBS" build/api -name '*.jar' | paste -sd:)
javac -proc:none -Xlint:-deprecation -cp "$MC_JAR:$CP" -d build/clases $(find java -name '*.java')
cp fabric.mod.json mirador.mixins.json build/clases/
jar --create --file build/mirador.jar -C build/clases .
echo "Listo: $PWD/build/mirador.jar"
