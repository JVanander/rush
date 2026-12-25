#!/usr/bin/env bash
# Compila la fase 2 contra el Minecraft que ya tienes instalado.
# Requisitos: JDK 25 o más nuevo, Rust, Minecraft 26.3 y una instancia de Fabric (trae Mixin y ASM).
set -euo pipefail
cd "$(dirname "$0")"
source ./rutas.sh

rm -rf build
mkdir -p build/clases/{runtime,mundo,mod}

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

echo "==> 1/3 capa-runtime.jar (cascarón, Mixin y puente con Rust)"
javac -proc:none -cp "$CP" -d build/clases/runtime $(find java/runtime -name '*.java')
cp -r java/runtime/META-INF build/clases/runtime/
jar --create --file build/capa-runtime.jar -C build/clases/runtime .

echo "==> 2/3 mundo.jar (un mundo vacío para la prueba)"
javac -proc:none -cp "$CP:$MC_JAR" -d build/clases/mundo $(find java/mundo -name '*.java')
jar --create --file build/mundo.jar -C build/clases/mundo .

echo "==> 3/3 mod-vida.jar (el mod de prueba)"
javac -proc:none -cp "$CP:$MC_JAR" -d build/clases/mod $(find java/mod-vida -name '*.java')
cp java/mod-vida/vida.mixins.json build/clases/mod/
jar --create --file build/mod-vida.jar -C build/clases/mod .

# El jar de Minecraft NO va en el classpath: lo carga el CargadorCascaron.
echo "$PWD/build/capa-runtime.jar:$CP" > build/classpath.txt

echo "==> Host de Rust"
cargo build --release --manifest-path rust-host/Cargo.toml
echo; echo "Listo. Ahora corre:  bash run.sh   o   bash run.sh --sin-mods"
