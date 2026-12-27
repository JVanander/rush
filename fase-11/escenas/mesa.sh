# La tabla de cortar, comer, y colocar cosas a mano.
hacer "setblock 1 200 2 farmersdelight:cutting_board[facing=north]"
hacer "give @s farmersdelight:cabbage 3"; hacer "give @s farmersdelight:iron_knife"; sleep 1
ctl select farmersdelight:cabbage > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5
ver "los repollos quedan sobre la tabla" 'count: 3, Slot: 0b, id: farmersdelight:cabbage' "$(datos '1 200 2')"
ctl select farmersdelight:iron_knife > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5
ver "el cuchillo corta uno: quedan dos" 'count: 2, Slot: 0b, id: farmersdelight:cabbage' "$(datos '1 200 2')"
ver "caen dos hojas de repollo" '"count":2,"item":"farmersdelight:cabbage_leaf"' "$(ctl entities 10 item)"
ver "el cuchillo se gasta" '"damage":1' "$(ctl inventory)"
ctl select 9 > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5
ver "con la mano vacía se recogen" 'Items: \[\]' "$(datos '1 200 2')"
ctl select farmersdelight:cabbage > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5
hacer "setblock 1 199 2 air"; sleep 0.5
ver "sin apoyo, la tabla se cae" '"state":"minecraft:air"' "$(ctl block 1 200 2)"
ver "y suelta la tabla y los repollos" 'cabbage".*cutting_board"|cutting_board".*cabbage"' "$(ctl entities 10 item; ctl inventory)"
hacer "kill @e[type=item]"; hacer "clear @s"

hacer "setblock -1 200 3 farmersdelight:apple_pie"; hacer "effect give @s hunger 5 255"; pasar 5.5
ctl select 9 > /dev/null; ctl interact -1 200 3 > /dev/null; sleep 0.5
ver "la tarta se come por porciones" 'bites=1' "$(ctl block -1 200 3)"
hacer "give @s farmersdelight:beef_stew"; sleep 0.5; ctl select farmersdelight:beef_stew > /dev/null
ctl look 0 -60 > /dev/null; ctl use-item --hold 1.9 > /dev/null; sleep 0.7
ver "el guiso devuelve el tazón" '"minecraft:bowl":1' "$(ctl inventory)"
hacer "effect clear @s"; hacer "effect give @s speed 100"; hacer "effect give @s weakness 100"; hacer "give @s farmersdelight:hot_cocoa"; sleep 0.5
ctl select farmersdelight:hot_cocoa > /dev/null; ctl use-item --hold 1.9 > /dev/null; sleep 0.7
efectos=$(ctl effects); ver "el chocolate quita el efecto malo" '!weakness' "$efectos"; ver "y deja el bueno" 'speed' "$efectos"

hacer "clear @s"; hacer "fill -7 200 -7 7 204 7 air"; hacer "give @s farmersdelight:wooden_basket"; hacer "give @s farmersdelight:full_tatami_mat"; sleep 0.5
ctl look 0 20 > /dev/null; ctl select farmersdelight:wooden_basket > /dev/null; sleep 0.5; ctl place 0 200 3 farmersdelight:wooden_basket > /dev/null; sleep 0.5
ver "el cesto mira hacia quien lo coloca" 'wooden_basket\[.*facing=north' "$(ctl block 0 200 3)"
hacer "setblock 0 200 3 air"; ctl select farmersdelight:full_tatami_mat > /dev/null; sleep 0.3; ctl place 0 200 3 farmersdelight:full_tatami_mat > /dev/null; sleep 0.5
ver "el tatami ocupa dos bloques" 'part=foot.*part=head|part=head.*part=foot' "$(ctl blocks -2 200 1 2 200 5)"
