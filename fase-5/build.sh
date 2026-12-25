#!/usr/bin/env bash
# Compila la fase 5 contra el Minecraft que ya tienes instalado.
# Requisitos: JDK 25 o más nuevo, Rust, Minecraft 26.3 y una instancia de Fabric (trae Mixin y ASM).
set -euo pipefail
cd "$(dirname "$0")"
source ../fase-2/rutas.sh

rm -rf build
mkdir -p build/clases/{runtime,prueba,mod-vida,mod-fundidor}

echo "==> Buscando librerías"
CP=""
while read -r p; do
  if [ -f "$MC_LIBS/$p" ]; then CP="$CP:$MC_LIBS/$p"; fi
done < <(grep -oE '"path": *"[^"]+\.jar"' "$MC_JSON" | sed -E 's/.*: *"(.*)"/\1/' | grep -v natives | sort -u)
for lib in net/fabricmc/sponge-mixin org/ow2/asm/asm org/ow2/asm/asm-tree org/ow2/asm/asm-commons org/ow2/asm/asm-util org/ow2/asm/asm-analysis; do
  case "$CP" in *"/$lib/"*) continue ;; esac
  jar=$(find "$MC_LIBS/$lib" -name '*.jar' 2>/dev/null | sort -V | tail -1)
  [ -n "$jar" ] || { echo "Falta $lib. Instala una instancia de Fabric en el launcher."; exit 1; }
  CP="$CP:$jar"
done
CP="${CP#:}"

echo "==> 1/3 capa-runtime.jar (la capa común)"
javac -proc:none -Xlint:-deprecation -cp "$CP" -d build/clases/runtime $(find ../capa/java -name '*.java')
cp -r ../capa/java/META-INF build/clases/runtime/
jar --create --file build/capa-runtime.jar -C build/clases/runtime .

echo "==> 2/3 prueba.jar (inventarios, y las escenas de las fases 2, 4 y 5)"
javac -proc:none -cp "$CP:$MC_JAR:build/clases/runtime" -d build/clases/prueba \
  $(find ../capa/java-juego "$CAPA_VERSION" ../fase-2/java/mundo ../fase-4/java/escena java -name '*.java')
jar --create --file build/prueba.jar -C build/clases/prueba .

echo "==> 3/3 los mods de las fases 2 y 4"
for m in ../fase-2/java/mod-vida ../fase-4/java/mod-fundidor; do
  n=$(basename "$m")
  javac -proc:none -cp "$CP:$MC_JAR" -d "build/clases/$n" $(find "$m" -name '*.java')
  cp "$m"/*.mixins.json "build/clases/$n/"
  jar --create --file "build/$n.jar" -C "build/clases/$n" .
done

# El jar de Minecraft NO va en el classpath: lo carga el CargadorCascaron.
echo "$PWD/build/capa-runtime.jar:$CP" > build/classpath.txt

echo "==> Host de Rust"
cargo build --release --manifest-path rust-host/Cargo.toml
echo; echo "Listo. Ahora corre:  bash run.sh   o   bash probar.sh"
