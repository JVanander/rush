# Los mods que no traen código, solo datos: recetas, etiquetas y funciones. No pasan por Java, los lee Horizon.
hacer "recipe take @s *"; olvido=$SECONDS # el mod las devuelve cada 10 segundos: se mira al final
receta() { hacer "recipe take @s $1"; ver "existe la receta $1" 'nlocked|1 recipe|No new recipes' "$(orden "recipe give @s $1")"; }
for r in craemon:trident craemon:diamond_horse_armor crafting:bell saplingrecipe:sapstick ks_shields:diamond_shield minecraft:uncraft_oak_slab \
         waybackstone:way_back_stone gardenersdream:sc_barrel beautify:hanging_pot dnv.cuttable_wood:oak/1button; do receta "$r"; done
ver "y una inventada no" '!nlocked|No new recipes' "$(orden 'recipe give @s beautify:no_existe')"
ver "no quedan recetas sin ingredientes" '!no placement candidates' "$(grep -a 'no placement candidates' "$SALIDA/$nombre.txt" | head -3)"

# Dos mods solo cambian cuánto rinde una receta: un fabricador la arma y se cuenta lo que sale.
fabricar() { # fabricar X objeto casilla...    en Minecraft las casillas van de 0 a 8
  local x=$1 o=$2 l="" c; shift 2; for c in "$@"; do l+="{Slot:${c%%:*}b,id:\"${o:-${c#*:}}\",count:1},"; done
  hacer "setblock $x 200 4 crafter[orientation=up_east]{Items:[${l%,}]}"; sleep 0.3; hacer "setblock $x 199 4 redstone_block"
}
fabricar -3 oak_planks 0 3 4 6 7 8; fabricar 3 "" 0:iron_nugget 3:iron_ingot 6:iron_nugget; sleep 1.2; caido=$(ctl entities 12 item)
ver "seis tablas dan seis escaleras" '"count":6,"item":"minecraft:oak_stairs"' "$caido"
ver "un lingote da ocho cadenas" '"count":8,"item":"minecraft:iron_chain"' "$caido"
for x in -3 3; do hacer "setblock $x 200 4 air"; hacer "setblock $x 199 4 stone"; done; hacer "kill @e[type=item]"

hacer "item replace entity @s weapon.mainhand with diamond_sword"; hacer "enchant @s sharpness 3"
ver "una espada puede llevar filo y castigo a la vez" 'Applied' "$(orden "enchant @s smite 3")"
hacer "item replace entity @s weapon.mainhand with diamond_chestplate"; hacer "enchant @s protection 3"
ver "y una armadura, protección y protección contra fuego" 'Applied' "$(orden "enchant @s fire_protection 3")"
hacer "clear @s"

hacer "setblock 0 200 3 stoneworks:tuff_shingles"
ver "una piedra de Stoneworks se pica y se recoge" 'Dropped 1 \[Tuff Shingles\]' "$(orden 'loot give @s mine 0 200 3 minecraft:diamond_pickaxe')"
hacer "setblock 0 200 3 air"; hacer "clear @s"

# En Minecraft, una esfera de experiencia se acerca sola desde 8 bloques. Con este mod, desde más lejos.
hacer "experience set @s 0 points"; hacer "experience set @s 0 levels"; hacer "fill -7 199 8 7 199 20 stone"; hacer "summon experience_orb 0 200 14 {Value:5}"
ver "la experiencia viene desde 14 bloques" ' [1-9][0-9]* experience points' "$(esperar 6 ' [1-9][0-9]* experience points' orden 'experience query @s points')"
hacer "fill -7 199 8 7 199 20 air"; hacer "experience set @s 0 points"

vida() { orden "data get entity @s Health" | grep -oE '[0-9.]+f' | head -1; }
hacer "gamemode survival"; hacer "effect give @s instant_health 1 5"; sleep 0.5; antes=$(vida)
hacer "setblock 0 199 3 stonecutter"; ctl tp 0.5 200 3.5 > /dev/null; sleep 2.5
ver "el cortapiedras lastima al que se para encima ($antes)" "!^${antes%f}f$" "$(vida)"
ctl tp 0.5 200 0.5 > /dev/null; hacer "setblock 0 199 3 stone"; hacer "effect give @s instant_health 1 5"

hacer "summon glow_squid 3 201 3 {NoAI:1b,NoGravity:1b}"; sleep 1.5
ver "el calamar brillante alumbra donde está" 'hanged|illed|laced|eplaced|[1-9][0-9]* block' "$(orden "fill 0 199 0 6 204 6 air replace light")"
hacer "kill @e[type=glow_squid]"

hacer "effect give @s instant_health 1 5"; hacer "item replace entity @s weapon.offhand with totem_of_undying"; sleep 0.5
hacer "tp @s 0.5 -135 0.5"; sleep 3
ver "con un tótem, el vacío no mata" '!Death' "$(ctl screen)"
ver "y el tótem se gasta" '!totem_of_undying' "$(ctl inventory)"
[[ $(ctl screen) != *Death* ]] || { ctl click respawn > /dev/null; sleep 1; }
ctl tp 0.5 200 0.5 > /dev/null; hacer "effect clear @s"; hacer "clear @s"

while [ $((SECONDS - olvido)) -lt 12 ]; do sleep 0.5; done
ver "las recetas olvidadas vuelven solas" 'No new recipes' "$(orden 'recipe give @s *')"
