#!/usr/bin/env bash
# Prueba los datos de Farmer's Delight dentro de Horizon, sin ventana.
#
#   bash probar.sh farmersdelight.jar fabric-api.jar paquete
#
# paquete es el que hace fase-11/convertir (los bloques y objetos). Aquí se copia, se le agregan los
# datos, se compila con un mod nativo mínimo (nativo/) y se abre un mundo donde se fabrica, se rompe,
# se caza y se comercia. Antes hay que haber corrido mod/build.sh una vez. No descarga nada.
set -euo pipefail
[ $# -eq 3 ] || { sed -n '2,8p' "$0"; exit 1; }
JAR=$(realpath "$1"); API=$(realpath "$2"); PAQUETE=$(realpath "$3")
cd "$(dirname "$0")"; R=$(cd ../.. && pwd)
: "${MINECRAFT_DIR:=$R/local/minecraft}"; : "${MC_VERSION:=26.4.1}"; export MINECRAFT_DIR MC_VERSION
H=$R/local/horizon; CTL=$H/target/fast/horizon-ctl
SALIDA=${SALIDA:-$PWD/build/datos}; mkdir -p "$SALIDA"
T=$(mktemp -d); N=$T/mod; JUEGO=""
ctl() { timeout 60 "$CTL" --socket "$T/s.sock" "$@"; }
cerrar() { ctl quit >/dev/null 2>&1 || true; [ -z "$JUEGO" ] || wait "$JUEGO" 2>/dev/null || true; rm -rf "$T"; }
trap cerrar EXIT

echo "==> 1/3 Preparar los datos"
mkdir -p "$N/src"; cp -r "$PAQUETE/." "$N/"
PAQUETE=$N SALIDA=$SALIDA bash preparar.sh "$API" "$JAR"

echo "==> 2/3 Compilar el mod mínimo"
cp nativo/*.rs "$SALIDA/nativo.rs" "$N/src/"; cp ../../mod/rush/Cargo.{toml,lock} "$N/"
# Con el mismo nombre que el mod completo, la próxima vez que se compile aquel se usaría este por error.
sed -i 's/^name = "rush"$/name = "rush-datos"/' "$N"/Cargo.{toml,lock}
python3 -I - "$N/horizon-mod.toml" ../../mod/rush/horizon-mod.toml <<'P'
import re, sys
ficha, rush = open(sys.argv[1]).read(), open(sys.argv[2]).read()
# El dueño de los datos es el mod nativo: Horizon solo deja registrar recetas con un nombre propio.
ficha = re.sub(r'^id = .*', 'id = "rush"', ficha, count=1, flags=re.M)
corte = ficha.index('[[jar]]')
nativo = re.search(r'\[native\]\n(?:\w+ = .*\n)+', rush)[0]
open(sys.argv[1], 'w').write(ficha[:corte] + f'{nativo}\n' + ficha[corte:])
P
bash ../../mod/lanzador.sh native-build "$N" --version native-rush --profile optimized --trust-native-code > "$SALIDA/compilar.txt" 2>&1 || { tail -20 "$SALIDA/compilar.txt"; exit 1; }
V=$R/local/nativo/casa/versions/$(sed -n 's/^\(native-[^ ]*\) built.*/\1/p' "$SALIDA/compilar.txt")

echo "==> 3/3 Abrir el juego"
mkdir -p "$T"/{casa/jars,datos,config,juego}
ln -s "$JAR" "$T/casa/jars/$(sha512sum "$JAR" | cut -d' ' -f1).jar"
export HORIZON_HOME=$T/casa HORIZON_LAUNCHER_HOME=$T/casa XDG_DATA_HOME=$T/datos XDG_CONFIG_HOME=$T/config HORIZON_NO_AUDIO=1 HORIZON_LAUNCHER_NO_SELF_UPDATE=1
# Horizon lee los controles aunque no tenga ventana: un botón de un mando conectado podría pausar la prueba.
AISLADO=(); command -v bwrap > /dev/null && AISLADO=(bwrap --dev-bind / / --tmpfs /dev/input --die-with-parent)
timeout 300 "${AISLADO[@]}" "$V/horizon-client" --headless --control-socket "$T/s.sock" --resources "$H/.local/horizon-client/$MC_VERSION" --game-dir "$T/juego" --home "$T/casa" > "$SALIDA/horizon.txt" 2>&1 &
JUEGO=$!
for _ in $(seq 300); do [ -S "$T/s.sock" ] && break; kill -0 $JUEGO || { tail -20 "$SALIDA/horizon.txt"; exit 1; }; sleep 0.2; done
ctl open prueba 8 creative > /dev/null; ctl wait-ready 120 > /dev/null

MAL=0
orden() { ctl command "$1"; }
ver() { # ver QUÉ TEXTO RESPUESTA
  if grep -qE -- "$2" <<< "$3"; then echo "  bien   $1"; else echo "  FALLÓ  $1"; echo "         ${3:0:300}"; MAL=1; fi
}
orden "gamerule spawn_mobs false" > /dev/null
orden "fill ~-4 ~ ~-4 ~8 ~6 ~4 air" > /dev/null; orden "fill ~-4 ~-1 ~-4 ~8 ~-1 ~4 stone" > /dev/null
orden "kill @e[type=!player]" > /dev/null

echo "Recetas"
fabricador() { orden "setblock ~$1 ~1 ~ crafter[orientation=up_east]{Items:[$2]}" > /dev/null; sleep 0.5; orden "setblock ~$1 ~ ~ redstone_block" > /dev/null; }
fabricador 4 "{Slot:0b,id:'minecraft:bread',count:1},{Slot:1b,id:'minecraft:cooked_chicken',count:1},{Slot:2b,id:'farmersdelight:cabbage_leaf',count:1},{Slot:3b,id:'minecraft:carrot',count:1}"
fabricador 7 "{Slot:0b,id:'minecraft:flint',count:1},{Slot:3b,id:'minecraft:stick',count:1}"
sleep 2; salio=$(ctl entities)
ver "sándwich de pollo (cuatro etiquetas comunes c:)" '"item":"farmersdelight:chicken_sandwich"' "$salio"
ver "cuchillo de pedernal" '"item":"farmersdelight:flint_knife"' "$salio"
ver "la olla: cooking/beef_stew está cargada" 'Unlocked 1' "$(orden 'recipe give @s farmersdelight:cooking/beef_stew')"
ver "la tabla: cutting/oak_log está cargada" 'Unlocked 1' "$(orden 'recipe give @s farmersdelight:cutting/oak_log')"
ver "cajón de zanahorias (su condición es del mod)" 'Unlocked 1' "$(orden 'recipe give @s farmersdelight:carrot_crate')"

echo "Botín"
romper() { orden "setblock ~3 ~ ~2 $1" > /dev/null; orden "loot give @s mine ~3 ~ ~2 $2"; }
ver "la estufa se suelta a sí misma" 'Dropped 1 \[Stove\]' "$(romper farmersdelight:stove minecraft:iron_pickaxe)"
ver "arbusto con tijeras (condición propia del mod)" 'Dropped 1 \[Sandy Shrub\]' "$(romper farmersdelight:sandy_shrub minecraft:shears)"
ver "calabaza con cuchillo: 4 tajadas (cambia un premio de Minecraft)" 'Dropped 4 \[Pumpkin Slice\]' "$(romper minecraft:pumpkin farmersdelight:flint_knife)"
ver "calabaza con hacha: la calabaza" 'Dropped 1 \[Pumpkin\]' "$(romper minecraft:pumpkin minecraft:diamond_axe)"
ver "pastel con cuchillo: 7 tajadas (premio agregado con código)" 'Dropped 7 \[Slice of Cake\]' "$(romper minecraft:cake farmersdelight:flint_knife)"
orden "kill @e[type=!player]" > /dev/null
orden "item replace entity @s weapon.mainhand with farmersdelight:flint_knife" > /dev/null
# Cada uno lo suelta la mitad de las veces: con dieciséis, que no salga ninguno pasa una vez en 65 536.
for _ in $(seq 16); do orden "summon pig ~2 ~ ~" > /dev/null; done
orden "execute as @e[type=pig] run damage @s 100 minecraft:player_attack by @p" > /dev/null; sleep 1
ver "cerdo cazado con cuchillo: jamón" 'farmersdelight:ham' "$(ctl entities)"

echo "Etiquetas"
mano() { orden "execute if items entity @s weapon.mainhand $1 run say SI"; }
ver "#farmersdelight:tools/knives incluye el cuchillo" 'SI' "$(mano '#farmersdelight:tools/knives')"
ver "#c:tools/knife incluye el cuchillo" 'SI' "$(mano '#c:tools/knife')"
orden "setblock ~3 ~ ~2 farmersdelight:stove" > /dev/null
ver "#minecraft:mineable/pickaxe incluye la estufa" 'SI' "$(orden 'execute if block ~3 ~ ~2 #minecraft:mineable/pickaxe run say SI')"
orden "enchant @s farmersdelight:backstabbing" > /dev/null
ver "el encantamiento del mod está en #non_treasure" 'SI' "$(mano "*[enchantments~[{enchantments:'#minecraft:non_treasure'}]]")"

echo "Mundo, logros y comercio"
ver "logros del mod" 'Granted' "$(orden 'advancement grant @s only farmersdelight:main/use_cutting_board')"
ver "arroz silvestre" 'Placed' "$(orden 'place feature farmersdelight:wild_rice ~ ~10 ~')"
ofertas=""
for _ in 1 2 3 4 5 6; do
  orden "kill @e[type=!player]" > /dev/null
  orden "summon villager ~1.5 ~ ~ {NoAI:1b,VillagerData:{profession:farmer,level:2,type:plains},Xp:70}" > /dev/null; sleep 1
  # Se abre el comercio, y esta orden no contesta mientras siga abierto: no hay que esperarla.
  timeout 3 "$CTL" --socket "$T/s.sock" interact-entity "$(ctl entities | grep -o '"id":[0-9]*' | head -1 | cut -d: -f2)" > /dev/null || true
  ofertas+=$(orden "data get entity @e[type=villager,limit=1] Offers"); ctl close > /dev/null || true
  ! grep -q farmersdelight: <<< "$ofertas" || break
done
ver "un granjero compra cosas del mod" 'farmersdelight:' "$ofertas"
orden "place structure minecraft:village_plains 60 100 60" > /dev/null
ver "aldea con cultivos o abono del mod" '"count":[1-9]' "$(orden 'tp @s 60 130 60' > /dev/null; sleep 5; for b in organic_compost cabbages tomatoes onions rich_soil; do ctl find-block farmersdelight:$b 64; done)"
ctl quit > /dev/null || true; wait $JUEGO 2>/dev/null || true; JUEGO=""

echo "Lo que dijo Horizon al cargar"
python3 -I comprobar.py "$SALIDA" "$SALIDA/horizon.txt" || MAL=1
[ $MAL = 0 ] && echo "Todo bien. Informe: $SALIDA/informe.md" || { echo "Hubo fallos."; exit 1; }
