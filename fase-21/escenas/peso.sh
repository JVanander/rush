# Animal Weights: los animales de granja engordan y sueltan más. Y dos avisos que salían de más en una partida normal.
hacer "tp @s 0.5 200 0.5 0 0"; ctl options-set chatVisibility 0 > /dev/null
tocar() { ctl interact-entity "$(ctl entities | tr '{' '\n' | grep "\"$1\"" | grep -oE '"id":[0-9]+' | head -1 | cut -d: -f2)" > /dev/null; sleep 0.7; }
charla() { ctl chat-log 14; }
hacer "summon cow 0 200 3 {NoAI:1b,PersistenceRequired:1b,Silent:1b}"; hacer "give @s animalweights:magnifying_glass"; hacer "give @s lead"; sleep 0.8
ctl select animalweights:magnifying_glass > /dev/null; tocar minecraft:cow
ver "la lupa dice cuánto pesa la vaca" 'Weight 1/8' "$(charla)"
ctl select minecraft:lead > /dev/null; tocar minecraft:cow
ctl select animalweights:magnifying_glass > /dev/null; tocar minecraft:cow
ver "con la rienda puesta empieza a llevarle el peso" 'Weight' "$(charla)"
hacer "animalweights set 8 @e[type=cow]"; sleep 0.6; tocar minecraft:cow
ver "y el comando del mod la engorda" 'Weight 8/8' "$(charla)"
hacer "kill @e[type=cow]"; sleep 1.5
n=$(orden "execute as @e[type=item] run data get entity @s Item" | grep -oE 'count: [0-9]+' | awk '{s+=$2} END {print s+0}')
ver "una vaca gorda suelta más de lo que suelta una de Minecraft (6 cosas a lo sumo, con la rienda)" '^([7-9]|[1-9][0-9]+)$' "$n"
hacer "kill @e[type=!player]"; hacer "clear @s"

# Con agua cerca suelta más, y el mod la busca a 6 bloques. El árbitro no conoce ese lugar: hay que anotarle lo que el mod miró.
hacer "setblock 5 199 5 water"; for x in -1 0 1; do hacer "summon cow $x 200 3 {NoAI:1b,Silent:1b}"; done; sleep 0.5; hacer "kill @e[type=cow]"; sleep 1
ver "el árbitro sabe del agua que miró el mod" '^bloque 5 199 5 ' "$(grep -am1 '^bloque 5 199 5 ' "$SALIDA/$nombre.guion")"
hacer "setblock 5 199 5 stone"; hacer "kill @e[type=!player]"

# La olla de Farmer's Delight abre su pantalla con datos propios; y la grava que se cae ya no está cuando le toca su turno.
hacer "setblock 0 200 2 farmersdelight:cooking_pot"; sleep 0.4; ctl interact 0 200 2 > /dev/null; sleep 0.8
ver "se abre la pantalla de la olla" 'farmersdelight:cooking_pot|Cooking Pot' "$(ctl screen)"; ctl key escape > /dev/null; sleep 0.3
hacer "setblock 3 206 3 gravel"; sleep 1.5
ver "sin quejas por la pantalla ni por la grava" '^$' "$(grep -aE 'ExtendedMenu|no se pudo programar un tic' "$SALIDA/$nombre.txt" | head -2)"
ver "los mods se saludaron antes de entrar" '^$' "$(grep -aE 'saludar|se quedó esperando' "$SALIDA/$nombre.txt" | head -2)"
hacer "setblock 0 200 2 air"; hacer "setblock 3 200 3 air"
