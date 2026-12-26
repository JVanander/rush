# Los cultivos del mod crecen, se cosechan y mueren como en el mod.
hacer "fill -5 199 2 -2 199 2 farmland[moisture=7]"; hacer "fill -5 199 3 -2 199 3 water"
hacer "setblock -2 200 2 farmersdelight:onions"; hacer "setblock -3 200 2 farmersdelight:cabbages"; hacer "setblock -4 200 2 farmersdelight:budding_tomatoes"
hacer "setblock 3 198 -3 dirt"; hacer "setblock 3 199 -3 water"; hacer "setblock 3 199 -3 farmersdelight:rice"
hacer "setblock -3 200 -4 farmersdelight:wild_carrots"; hacer "setblock -2 199 -4 grass_block"; hacer "setblock -2 200 -4 farmersdelight:wild_carrots"; sleep 0.5
ver "una planta silvestre no vive en piedra" '"state":"minecraft:air"' "$(ctl block -3 200 -4)"
ver "en pasto sí" 'wild_carrots' "$(ctl block -2 200 -4)"
hacer "setblock -2 199 -4 stone"; sleep 0.5
ver "si le quitan el pasto, se cae" '"state":"minecraft:air"' "$(ctl block -2 200 -4)"
hacer "gamerule random_tick_speed 1500"
ver "el tomate crece hasta dar fruto" ':tomatoes\[age=3' "$(esperar 20 ':tomatoes\[age=3' ctl block -4 200 2)"
ver "la cebolla madura" 'onions\[age=7' "$(esperar 15 'age=7' ctl block -2 200 2)"
ver "el repollo madura" 'cabbages\[age=7' "$(esperar 15 'age=7' ctl block -3 200 2)"
ver "el arroz crece y saca panículas" 'rice_panicles' "$(esperar 15 'rice_panicles' ctl block 3 200 -3)"
hacer "gamerule random_tick_speed 0"
ctl select 9 > /dev/null; ctl interact -4 200 2 > /dev/null; sleep 0.4; suelto=$(ctl entities 12 item)
ver "el tomate se cosecha con clic y vuelve a empezar" 'tomatoes\[age=0' "$(ctl block -4 200 2)"
ver "y da tomates" 'farmersdelight:tomato"' "$suelto"
ver "romper la cebolla da cebollas" 'farmersdelight:onion' "$(ctl break -2 200 2)"
ver "romper el repollo da un repollo" 'farmersdelight:cabbage"' "$(ctl break -3 200 2)"
