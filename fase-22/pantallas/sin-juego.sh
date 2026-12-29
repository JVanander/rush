#!/usr/bin/env bash
# La pantalla de Java que corre detrás de la de Horizon, sin abrir el juego (capa/java-pantalla/prueba/…/PruebaEspejo.java).
#
#   bash sin-juego.sh                          antes: mod/build.sh con Fabric API y ClientSort
#   RUSH_SIN_PANTALLAS=1 bash sin-juego.sh     el control: sin el cambio, tiene que fallar
set -euo pipefail
cd "$(dirname "$0")"; R=$(cd ../.. && pwd)
: "${MINECRAFT_DIR:=$R/local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
cd "$R/fase-11"; source ../fase-2/rutas.sh; J=$R/mod/build/java
mkdir -p "$R/fase-22/pantallas/build"; T=$(mktemp -d "$R/fase-22/pantallas/build/prueba-XXXXXX"); trap 'rm -rf "$T"' EXIT; mkdir -p "$T"/{m,f,c}
CP=$(cat "$J/classpath.txt"); P=$R/capa/java-pantalla/prueba
javac -nowarn -proc:none -cp "$CP:$J/prueba.jar:$MC_JAR" -d "$T/c" "$P"/horizon/pantalla/{Leer,PruebaEspejo}.java "$P"/PruebaPantallaFabric.java
cp "$J/prueba.jar" "$T/prueba.jar"; jar --update --file "$T/prueba.jar" -C "$T/c" horizon
codigo=0; cd "$T/f" # hay mods que dejan sus ajustes en la carpeta donde se abrió Java
CARPETA_MUNDO=$T/m timeout 300 nice java -Xmx1300m -XX:+UseSerialGC -cp "$CP:$T/prueba.jar:$T/c" PruebaPantallaFabric "$MC_JAR" "$T/prueba.jar" \
  "azar.mixins.json;capa.mixins.json" "$(paste -sd";" "$R/mod/build/mods.txt")" "$T/f" horizon.pantalla.PruebaEspejo "" > "$R/fase-22/pantallas/build/sin-juego.log" 2>&1 || codigo=$?
grep -aE "STDOUT|\[rush\]|Exception|Caused by" "$R/fase-22/pantallas/build/sin-juego.log" | sed -E "s/^.*\[STDOUT\]: //" | cut -c1-300 | head -90
exit $codigo
