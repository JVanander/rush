#!/usr/bin/env bash
# Le pregunta a Java qué bloques de los mods abren una pantalla y cómo es su menú: cuántas casillas
# tiene, cuántos números muestra (el fuego, la flecha...) y de qué casillas solo se puede sacar.
# De paso anota los comandos que agregan los mods.
# También prueba con un embudo a qué casillas llega cada cara del bloque, y mira qué fondo y qué color de letra usa cada cartel.
# Eso no está escrito en ningún archivo del mod: hay que abrir el menú. No hace falta ventana.
#
#   bash menus.sh SALIDA.json mod.jar fabric-api.jar [otros]
set -euo pipefail
[ $# -ge 3 ] || { sed -n '2,8p' "$0"; exit 1; }
SALIDA=$(realpath -m "$1"); shift
mods=(); for j in "$@"; do mods+=("$(realpath "$j")"); done
cd "$(dirname "$0")"
: "${MINECRAFT_DIR:=$PWD/../../local/minecraft}"; : "${MC_VERSION:=26.4.1}"
export MINECRAFT_DIR MC_VERSION
source ../../fase-2/rutas.sh

T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
# build.sh ya lo compiló y dice dónde quedó.
[ -n "${JAVA_LADO:-}" ] || { JAVA_LADO=$T/java; bash ../../mod/java.sh "$T/java" > "$T/java.txt" 2>&1 || { cat "$T/java.txt"; exit 1; }; }
CP=$(cat "$JAVA_LADO/classpath.txt"); mkdir -p "$T"/{mundo,juego} "$(dirname "$SALIDA")"
cp Menus.java "$T/"; cd "$T/juego" # cada mod escribe sus ajustes donde corre el programa
CARPETA_MUNDO=$T/mundo java -Xmx1500m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow \
  -cp "$CP" ../Menus.java "$MC_JAR" "$JAVA_LADO/prueba.jar" "$(IFS=';'; echo "${mods[*]}")" "$T/juego" "$T/menus.txt" "$T/lanzables.txt" "$T/carteles.txt" "$T/comandos.txt"
{ grep . "$T/comandos.txt" || true; } > "$(dirname "$SALIDA")/comandos.txt"
python3 -I - "$T/menus.txt" "$SALIDA" "$T/lanzables.txt" "$(dirname "$SALIDA")/lanzables.json" "$T/carteles.txt" "$(dirname "$SALIDA")/carteles.json" <<'P'
import json, sys
menus = {}
for linea in open(sys.argv[1], encoding="utf-8").read().splitlines():
    bloque, menu, ranuras, numeros, salidas, caras = linea.split("|")
    datos = {"ranuras": int(ranuras), "numeros": int(numeros), "resultados": [int(n) for n in salidas.split(",") if n]}
    m = menus.setdefault(menu, {"id": menu, "bloques": [], **datos, "caras": {}})
    if any(m[k] != v for k, v in datos.items()): sys.exit(f"{bloque} abre {menu} con otras casillas que {m['bloques'][0]}: {datos}")
    m["bloques"].append(bloque)
    m["caras"][bloque] = [[int(n) for n in c.split(",") if n] for c in caras.split(";")]
with open(sys.argv[2], "w", encoding="utf-8") as f: json.dump(list(menus.values()), f)
with open(sys.argv[4], "w", encoding="utf-8") as f: json.dump(dict(l.split("|") for l in open(sys.argv[3], encoding="utf-8").read().splitlines()), f)
# El fondo del editor de cada cartel, con el nombre que le da Horizon: "mod:roble" es mod:textures/gui/signs/roble.png
carteles = {}
for linea in open(sys.argv[5], encoding="utf-8").read().splitlines():
    bloque, fondo, color, brilla = linea.split("|")
    de, _, imagen = fondo.partition(":")
    c, nombre = {}, imagen.rsplit("/", 1)[-1].removesuffix(".png")
    if imagen in (f"textures/gui/signs/{nombre}.png", f"textures/gui/hanging_signs/{nombre}.png"): c["wood_type"] = nombre if de == "minecraft" else f"{de}:{nombre}"
    if color != "black": c["sign_text_color"] = color
    if brilla == "true": c["sign_text_glow"] = True
    carteles[bloque] = c
with open(sys.argv[6], "w", encoding="utf-8") as f: json.dump(carteles, f)
print(f"{len(carteles)} carteles")
print(f"{len(menus)} menús, {sum(len(m['bloques']) for m in menus.values())} bloques: {sys.argv[2]}")
P
