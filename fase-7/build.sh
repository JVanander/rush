#!/usr/bin/env bash
# Compila la fase 7 contra el Minecraft que ya tienes instalado.
# Requisitos: JDK 25 o más nuevo, Rust, Minecraft 26.3 y una instancia de Fabric (trae Mixin y ASM).
set -euo pipefail
cd "$(dirname "$0")"
source ../fase-2/rutas.sh

rm -rf build
mkdir -p build/clases/{runtime,prueba,mod}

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

echo "==> 2/3 prueba.jar (el mundo de la prueba)"
javac -proc:none -cp "$CP:$MC_JAR:build/clases/runtime" -d build/clases/prueba \
  $(find ../capa/java-juego "$CAPA_VERSION" java/mundo -name '*.java')
cp java/mundo/azar.mixins.json build/clases/prueba/
jar --create --file build/prueba.jar -C build/clases/prueba .

echo "==> 3/3 mod-granja.jar (el mod de prueba)"
javac -proc:none -cp "$CP:$MC_JAR" -d build/clases/mod $(find java/mod-granja -name '*.java')
cp java/mod-granja/granja.mixins.json build/clases/mod/
jar --create --file build/mod-granja.jar -C build/clases/mod .

# El jar de Minecraft NO va en el classpath: lo carga el CargadorCascaron.
echo "$PWD/build/capa-runtime.jar:$CP" > build/classpath.txt

# El mod de Horizon solo usa el lado de Java.
[ -z "${SIN_HOST:-}" ] || exit 0
echo "==> Host de Rust"
cargo build --release --manifest-path rust-host/Cargo.toml
echo; echo "Listo. Ahora corre:  bash run.sh   o   bash probar.sh"
