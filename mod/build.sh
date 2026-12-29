#!/usr/bin/env bash
# Compila la capa como mod nativo de Horizon, sin compilar Horizon.
# La primera vez descarga unos 350 MB de Horizon, más su compilador de Rust, y saca los datos de tu Minecraft.
# Para jugar no hace falta nada más. Las pruebas necesitan además horizon-ctl, el programa que maneja
# el juego desde afuera: lo compila fase-8/build.sh.
#
#   bash build.sh                                  la vaca, y los mods de prueba
#   bash build.sh fabric-api.jar mod.jar [otros]   además, esos mods de Fabric con todo lo que agregan
#
# Los jars se usan tal como se descargan, y Fabric API puede ir en cualquier lugar de la lista. Si un mod
# pide otro, van los dos. Cuando dos mods traen el mismo archivo, gana el que va después.
set -euo pipefail
API=""; MODS=()
for j in "$@"; do
  j=$(realpath "$j")
  if [ "$(unzip -p "$j" fabric.mod.json | python3 -I -c 'import json,sys; print(json.loads(sys.stdin.read(), strict=False)["id"])')" = fabric-api ]; then API=$j; else MODS+=("$j"); fi
done
[ ${#MODS[@]} -eq 0 ] || [ -n "$API" ] || { echo "Falta el jar de Fabric API"; exit 1; }
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
export MINECRAFT_DIR MC_VERSION
LANZADOR=0.2.161
D=$PWD/../local/nativo
source datos-donde.sh
HORIZON=$(sed -n 's/^horizon = "\(.*\)"/\1/p' rush/horizon-mod.toml)
NIGHTLY=nightly-2026-12-29-${HORIZON:0:7}

echo "==> 1/5 El lanzador de Horizon"
if [ ! -x "$D/lanzador/horizon-launcher" ]; then
  mkdir -p "$D/descarga" "$D/lanzador"
  for f in horizon-launcher-linux-x86_64.tar.gz SHA256SUMS; do
    curl -fL --progress-bar -o "$D/descarga/$f" "https://github.com/horizon-rust/horizon/releases/download/launcher@$LANZADOR/$f"
  done
  (cd "$D/descarga" && grep ' [* ]*horizon-launcher-linux-x86_64.tar.gz$' SHA256SUMS | sha256sum -c -)
  tar -xzf "$D/descarga/horizon-launcher-linux-x86_64.tar.gz" -C "$D/lanzador"
fi
[ -f "$DATOS/horizon-prepare.json" ] || { echo "    Los datos del juego, sacados de tu Minecraft"; bash datos.sh "$DATOS"; }
# El lanzador compila sobre una versión instalada. Solo necesita saber cuál es y dónde están los datos.
V=$D/casa/versions
for v in "$NIGHTLY" native-rush; do
  mkdir -p "$V/$v/.local/horizon-client"; touch "$V/$v/.installed"
  ln -sfn "$DATOS" "$V/$v/.local/horizon-client/$MC_VERSION"
done
printf '{"base": "%s", "horizon": "%s", "target": "client"}\n' "$NIGHTLY" "$HORIZON" > "$V/native-rush/native-mods.json"

source guardado.sh
F=$PWD/../fase-11; mkdir -p build/fabric; JARS=(); [ ${#MODS[@]} -eq 0 ] || JARS=("$API" "${MODS[@]}")
MC=$MINECRAFT_DIR/versions/$MC_VERSION/$MC_VERSION.jar

echo "==> 2/5 El lado de Java, y lo que agregan los mods de Fabric"
vaca() { # el de la fase 7, para la prueba de la vaca y para correr sin mods
  SIN_HOST=1 bash ../fase-7/build.sh
  source ../fase-2/rutas.sh
  rm -rf build/clases; mkdir -p build/clases
  javac -proc:none -cp "$(cat ../fase-7/build/classpath.txt):$MC_JAR" -d build/clases $(find mod-campo -name '*.java')
  cp mod-campo/campo.mixins.json build/clases/
  jar --create --file build/mod-campo.jar -C build/clases .
  rm -rf build/fase-7; mkdir -p build/fase-7; cp ../fase-7/build/*.jar ../fase-7/build/classpath.txt build/fase-7/
}
guardado java "../capa ../fase-7/java java.sh $MC" "java" bash java.sh
guardado vaca "../capa ../fase-7/java ../fase-7/build.sh mod-campo $MC" "mod-campo.jar fase-7" vaca & VACA=$!

rm -rf build/paquete; rm -f build/mods.txt
if [ ${#MODS[@]} -gt 0 ]; then
  ESTOS=$(printf '%s ' "${JARS[@]}") # el orden cuenta: también va en la orden
  # Los tres arrancan Minecraft con los mods, y ninguno necesita a los otros. Cada uno ocupa hasta 1,5 GB.
  CARGA="$MC ../capa/java ../capa/java-fabric"
  SALIDA=$PWD/build/fabric/contenido.json guardado contenido "$ESTOS $CARGA $F/extraer.sh $F/java" fabric/contenido.json bash "$F/extraer.sh" "${JARS[@]}" & CONTENIDO=$!
  JAVA_LADO=$PWD/build/java guardado menus "$ESTOS build/java/prueba.jar build/java/capa-runtime.jar $F/convertir/Menus.java $F/convertir/menus.sh" "fabric/menus.json fabric/lanzables.json fabric/carteles.json fabric/comandos.txt" \
    bash "$F/convertir/menus.sh" build/fabric/menus.json "${JARS[@]}" & MENUS=$!
  [ "$(awk '/MemAvailable/ {print int($2 / 1024)}' /proc/meminfo)" -ge 5000 ] || wait $CONTENIDO
  SALIDA=$PWD/build/fabric/cosecha.json guardado cosecha "$ESTOS $CARGA $F/datos/cosechar.sh $F/datos/java" fabric/cosecha.json bash "$F/datos/cosechar.sh" "${JARS[@]}" & COSECHA=$!
  wait $CONTENIDO; wait $MENUS; wait $COSECHA

  echo "==> 3/5 Convertirlo a lo que entiende Horizon"
  convertir() {
    python3 "$F/convertir/convertir.py" build/fabric/contenido.json "$DATOS" build/paquete "${MODS[@]}" --menus build/fabric/menus.json --lanzables build/fabric/lanzables.json --carteles build/fabric/carteles.json
    COSECHADO=1 PAQUETE=$PWD/build/paquete SALIDA=$PWD/build/fabric bash "$F/datos/preparar.sh" "${JARS[@]}"
    { echo -n 'r##"'; python3 -I ../fase-11/convertir/lista.py build/fabric/contenido.json build/fabric/lanzables.json; cat build/fabric/comandos.txt; echo '"##'; } > build/fabric/contenido.rs
  }
  L=build/fabric; guardado convertir "$ESTOS $L/contenido.json $L/menus.json $L/lanzables.json $L/carteles.json $L/comandos.txt $L/cosecha.json $F/convertir $F/datos $DATOS/horizon-prepare.json" "paquete fabric" convertir ${RUSH_RECURSOS:+"$RUSH_RECURSOS"} # lo lee preparar.py; aquí solo cambia la llave
  printf '%s\n' "${MODS[@]}" "$API" > build/mods.txt # run.sh los carga desde aquí
fi
wait $VACA; mkdir -p ../fase-7/build; cp build/fase-7/* ../fase-7/build/

echo "==> 4/5 Reunir el mod"
rm -rf build/rush; mkdir -p build
cp -r rush build/rush
cp ../fase-7/rust-host/src/criaturas.rs ../fase-2/rust-host/src/jvm.rs ../fase-6/rust-host/src/zonas.rs ../fase-11/datos/nativo/datos.rs build/rush/src/
if [ -d build/paquete ]; then
  for c in assets data; do [ ! -d build/paquete/$c ] || cp -r build/paquete/$c build/rush/; done # hay mods que no traen ninguno
  cp build/fabric/nativo.rs build/rush/src/
  # Horizon solo compila archivos .rs: las listas van dentro de uno.
  cp build/fabric/contenido.rs build/rush/src/
  { echo -n 'r##"'; cat build/fabric/menus.json; echo '"##'; } > build/rush/src/menus.rs
  { echo -n 'r##"'; grep -E '^(criatura|momento)[|]' build/fabric/comandos.txt || true; echo '"##'; } > build/rush/src/especies.rs # a cuáles las mueve Java, y cuándo se le pregunta por las demás
  python3 -I unir.py build/paquete/horizon-mod.toml build/rush/horizon-mod.toml
else
  echo '"{}"' > build/rush/src/nativo.rs; echo '""' > build/rush/src/contenido.rs; echo '"[]"' > build/rush/src/menus.rs; echo '""' > build/rush/src/especies.rs
fi
[ -f rush/Cargo.lock ] || { bash lanzador.sh native-lock "$PWD/build/rush"; cp build/rush/Cargo.lock rush/; }

echo "==> 5/5 Compilar el mod con el lanzador"
LLAVE=$GUARDADO/juego/$(cd build/rush && huella .)-${HORIZON:0:7}
JUEGO=$(cat "$LLAVE" 2>/dev/null || true)
if [ -z "${REPETIR:-}" ] && [ -n "$JUEGO" ] && [ -x "$V/$JUEGO/horizon-client" ]; then echo "    igual que la otra vez"
else
  bash lanzador.sh native-build "$PWD/build/rush" --version native-rush --profile optimized --trust-native-code 2>&1 | tee build/compilar.txt
  JUEGO=$(sed -n 's/^\(native-[^ ]*\) built.*/\1/p' build/compilar.txt)
  [ -n "$JUEGO" ] || { echo "No se pudo compilar; mira $D/casa/native/build.log"; exit 1; }
  mkdir -p "$GUARDADO/juego"; echo "$JUEGO" > "$LLAVE"
fi
ln -sfn "$V/$JUEGO" build/juego
touch build/compilado # ../probar.sh mira si algo cambió después
echo; echo "Listo. Para jugar:  bash jugar.sh      Para repetir la prueba de la vaca:  bash run.sh --jugador"
