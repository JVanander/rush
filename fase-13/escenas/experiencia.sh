# OverpoweredMending: la experiencia repara lo que haya en la mochila con Reparación, y no solo lo que uno lleva puesto.
gasto() { orden "data get entity @s Inventory" | sed 's/\\"//g' | grep -oE 'minecraft:damage: ?[0-9]+' | grep -oE '[0-9]+$' | paste -sd' '; }
puntos() { orden "experience query @s points" | grep -oE '[0-9]+ experience' | grep -oE '[0-9]+'; }
orbe() { hacer "summon experience_orb ~ ~ ~ {Value:$1,Count:${2:-1}}"; }

ctl tp 0.5 200 0.5 > /dev/null; hacer "experience set @s 0 levels"; hacer "experience set @s 0 points"
hacer 'item replace entity @s container.20 with diamond_pickaxe[damage=100,enchantments={mending:1}]'
hacer 'item replace entity @s container.21 with iron_shovel[damage=30]'
sleep 0.5; ctl select 1 > /dev/null
orbe 10; ver "repara el pico guardado en la mochila, dos por cada punto" '^80 30$' "$(sleep 1; gasto)"
ver "y esa experiencia no la gana el jugador" '^0$' "$(puntos)"
orbe 10 3; ver "tres orbes juntos cuentan como tres" '^20 30$' "$(sleep 1.5; gasto)"
orbe 15; ver "lo que sobra después de reparar sí es para el jugador" '^30$' "$(sleep 1; gasto)"
ver "y es lo justo" '^5$' "$(puntos)"
ver "lo que no tiene Reparación sigue gastado" '^30$' "$(gasto)"
hacer "clear @s"; orbe 3; ver "sin nada que reparar, la experiencia llega completa" '^[1-9]' "$(sleep 1; puntos)"
hacer "experience set @s 0 levels"; hacer "experience set @s 0 points"
