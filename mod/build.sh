#!/usr/bin/env bash
# Compila la capa como mod nativo de Horizon, sin compilar Horizon.
# Antes hay que haber corrido fase-8/build.sh: de ahí salen los datos del juego y
# horizon-ctl, el programa que lo maneja en las pruebas.
# La primera vez descarga unos 350 MB de Horizon, más su compilador de Rust.
set -euo pipefail
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
export MINECRAFT_DIR MC_VERSION
LANZADOR=0.2.131
D=$PWD/../local/nativo
DATOS=$PWD/../local/horizon/.local/horizon-client/$MC_VERSION
HORIZON=$(sed -n 's/^horizon = "\(.*\)"/\1/p' rush/horizon-mod.toml)
NIGHTLY=nightly-2026-12-25-${HORIZON:0:7}
[ -f "$DATOS/horizon-prepare.json" ] || { echo "Primero corre fase-8/build.sh"; exit 1; }

echo "==> 1/4 El lanzador de Horizon"
if [ ! -x "$D/lanzador/horizon-launcher" ]; then
  mkdir -p "$D/descarga" "$D/lanzador"
  for f in horizon-launcher-linux-x86_64.tar.gz SHA256SUMS; do
    curl -fL --progress-bar -o "$D/descarga/$f" "https://github.com/horizon-rust/horizon/releases/download/launcher@$LANZADOR/$f"
  done
  (cd "$D/descarga" && grep ' [* ]*horizon-launcher-linux-x86_64.tar.gz$' SHA256SUMS | sha256sum -c -)
  tar -xzf "$D/descarga/horizon-launcher-linux-x86_64.tar.gz" -C "$D/lanzador"
fi
# El lanzador compila sobre una versión instalada. Solo necesita saber cuál es y dónde están los datos.
V=$D/casa/versions
for v in "$NIGHTLY" native-rush; do
  mkdir -p "$V/$v/.local/horizon-client"; touch "$V/$v/.installed"
  ln -sfn "$DATOS" "$V/$v/.local/horizon-client/$MC_VERSION"
done
printf '{"base": "%s", "horizon": "%s", "target": "client"}\n' "$NIGHTLY" "$HORIZON" > "$V/native-rush/native-mods.json"

echo "==> 2/4 El lado de Java (el de la fase 7, para la $MC_VERSION)"
bash ../fase-7/build.sh > /dev/null
(
  source ../fase-2/rutas.sh
  rm -rf build/clases; mkdir -p build/clases
  javac -proc:none -cp "$(cat ../fase-7/build/classpath.txt):$MC_JAR" -d build/clases $(find mod-campo -name '*.java')
  cp mod-campo/campo.mixins.json build/clases/
  jar --create --file build/mod-campo.jar -C build/clases .
)

echo "==> 3/4 Reunir el mod"
rm -rf build/rush; mkdir -p build
cp -r rush build/rush
cp ../fase-7/rust-host/src/criaturas.rs ../fase-2/rust-host/src/jvm.rs ../fase-6/rust-host/src/zonas.rs build/rush/src/
[ -f rush/Cargo.lock ] || { bash lanzador.sh native-lock "$PWD/build/rush"; cp build/rush/Cargo.lock rush/; }

echo "==> 4/4 Compilar el mod con el lanzador"
bash lanzador.sh native-build "$PWD/build/rush" --version native-rush --profile optimized --trust-native-code 2>&1 | tee build/compilar.txt
JUEGO=$(sed -n 's/^\(native-[^ ]*\) built.*/\1/p' build/compilar.txt)
[ -n "$JUEGO" ] || { echo "No se pudo compilar; mira $D/casa/native/build.log"; exit 1; }
ln -sfn "$V/$JUEGO" build/juego
echo; echo "Listo. Ahora corre:  bash run.sh --jugador"
