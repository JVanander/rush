#!/usr/bin/env bash
# Compara el Medidor con el Mixin de verdad, usando los Mixins de Fabric API.
# Uso: bash verificar.sh /ruta/a/fabric-api-XXX+26.3.jar
set -euo pipefail
cd "$(dirname "$0")"
API="$(readlink -f "${1:?Falta la ruta del jar de Fabric API}")"
source ../fase-2/rutas.sh
[ -f build/clases/horizon/medir/Medidor.class ] || { echo "Primero corre: bash medir.sh"; exit 1; }
AQUI="$PWD"; CP="$AQUI/build/clases:$(cat ../fase-2/build/classpath.txt)"
LOADER="$(find "$MC_LIBS/net/fabricmc/fabric-loader" -name '*.jar' | sort -V | tail -1)"
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
mkdir "$T/api" "$T/extra"
unzip -qoj "$API" 'META-INF/jars/*.jar' -d "$T/api"
unzip -qoj "$LOADER" 'META-INF/jars/mixinextras*.jar' -d "$T/extra"
cd "$T" # Mixin puede escribir registros aquí
java -cp "$CP" horizon.medir.Medidor "Fabric API" fabric api api.json "$MC_JAR"
java -cp "$CP:$LOADER:$(echo "$T"/extra/*.jar)" horizon.medir.VerificarConMixin api.json "$MC_JAR" api 2>&1 | grep -E '^(\s+(solo|no cargó)|coinciden|[0-9]+ configs|Exception)'
