#!/usr/bin/env bash
# Compila todo: el lado Java (3 jars) y el host de Rust.
# Requisitos: JDK 21 o más nuevo, Maven y Rust (cargo).
set -euo pipefail
cd "$(dirname "$0")"

VER=$(javac -version 2>&1 | grep -oE 'javac [0-9]+' | grep -oE '[0-9]+$')
if [ -z "$VER" ] || [ "$VER" -lt 21 ]; then
  echo "Necesitas JDK 21 o más nuevo (encontré: $(javac -version 2>&1))"; exit 1
fi
# En JDK 21 la API de memoria foránea (Panama) es "preview"; desde JDK 22 es estable.
PREVIEW=""
[ "$VER" = "21" ] && PREVIEW="--enable-preview"

if compgen -G "java/lib/sponge-mixin-*.jar" > /dev/null; then
  echo "==> Uso las librerías de Java que ya están en java/lib"
else
  echo "==> Descargando librerías de Java (Mixin, ASM) a java/lib"
  mvn -q -f java/pom-deps.xml dependency:copy-dependencies -DoutputDirectory="$PWD/java/lib"
fi

rm -rf build
mkdir -p build/clases/vanilla build/clases/runtime build/clases/mod

echo "==> 1/3 vanilla-simulado.jar  (hace de 'tu jar de Minecraft')"
javac --release 21 -d build/clases/vanilla $(find java/vanilla -name '*.java')
jar --create --file build/vanilla-simulado.jar -C build/clases/vanilla .

echo "==> 2/3 capa-runtime.jar  (cascarón, servicio de Mixin, puente con Rust)"
javac --release "$VER" $PREVIEW -proc:none -Xlint:-preview -cp "java/lib/*" \
  -d build/clases/runtime $(find java/runtime -name '*.java')
cp -r java/runtime/META-INF build/clases/runtime/
jar --create --file build/capa-runtime.jar -C build/clases/runtime .

echo "==> 3/3 mod-turbo.jar  (un mod de ejemplo con un Mixin)"
# -proc:none: sin el procesador de anotaciones de Mixin (no hace falta remapear nombres).
javac --release 21 -proc:none -cp "java/lib/*:build/vanilla-simulado.jar" \
  -d build/clases/mod $(find java/mod-turbo -name '*.java')
cp java/mod-turbo/turbo.mixins.json build/clases/mod/
jar --create --file build/mod-turbo.jar -C build/clases/mod .

if [ -n "$PREVIEW" ]; then echo si > build/java-preview; else echo no > build/java-preview; fi

echo "==> Host de Rust"
cargo build --release --manifest-path rust-host/Cargo.toml

echo
echo "Listo. Ahora corre:  bash run.sh          (con el mod)"
echo "                    bash run.sh --sin-mods  (sin mods: todo corre en Rust)"
