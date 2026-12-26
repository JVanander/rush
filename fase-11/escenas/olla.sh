# La olla, usada desde su pantalla, y un armario.
hacer "setblock 0 200 3 farmersdelight:stove[lit=true]"; hacer "setblock 0 201 3 farmersdelight:cooking_pot"
for c in beef carrot potato; do hacer "give @s minecraft:$c 1"; done; hacer "give @s minecraft:bowl 3"; sleep 1
ctl interact 0 201 3 > /dev/null; sleep 1
ver "se abre la pantalla de la olla" 'farmersdelight:cooking_pot|Cooking Pot' "$(ctl screen)"
for c in 0 1 2 3; do ctl click-slot $c shift > /dev/null; done; sleep 1.5
d=$(datos '0 201 3')
ver "con shift, los tazones van a su casilla" 'count: 3, Slot: 7b, id: minecraft:bowl' "$d"
ver "y los ingredientes a las suyas" 'Slot: 0b, id: minecraft:beef.*Slot: 1b, id: minecraft:carrot.*Slot: 2b, id: minecraft:potato' "$d"
ver "empieza a cocinar" 'CookTime: [1-9]' "$d"
ver "a los 10 segundos hay guiso" 'Slot: 8b, id: farmersdelight:beef_stew' "$(esperar 15 'Slot: 8b' datos '0 201 3')"
ver "gastó un tazón y los ingredientes" '!Slot: [012]b' "$(datos '0 201 3')"
ctl close > /dev/null; ctl select 9 > /dev/null; sleep 0.5
ctl break 0 201 3 > /dev/null; sleep 0.6; cayo=$(ctl entities 10 item; ctl inventory)
ver "al romperla suelta un guiso, no dos" '"count":1,"item":"farmersdelight:beef_stew"' "$cayo"
ver "y los dos tazones que quedaban" '"count":2,"item":"minecraft:bowl"' "$cayo"

hacer "clear @s"; hacer "kill @e[type=item]"; hacer "setblock 2 200 3 farmersdelight:oak_cabinet[facing=north]"; hacer "give @s minecraft:apple 5"; sleep 0.5
ctl interact 2 200 3 > /dev/null; sleep 1; ctl click-slot 0 shift > /dev/null; sleep 0.5
ver "el armario guarda" '"count":5,"item":"minecraft:apple"' "$(ctl container 2 200 3)"
ver "la puerta sigue abierta mientras lo miran" 'open=true' "$(ctl block 2 200 3)"
ctl close > /dev/null; sleep 0.6
ver "y se cierra al salir" 'open=false' "$(ctl block 2 200 3)"
hacer "setblock 2 201 3 hopper"; ctl container 2 201 3 minecraft:carrot 2 > /dev/null; sleep 1.2
ver "un embudo le mete cosas" '"count":2,"item":"minecraft:carrot"' "$(ctl container 2 200 3)"
hacer "setblock 2 201 3 air"; ctl break 2 200 3 > /dev/null; sleep 0.6
ver "al romperlo suelta lo guardado, una vez" '"count":5,"item":"minecraft:apple"' "$(ctl entities 10 item; ctl inventory)"

hacer "setblock -3 200 3 hopper"; hacer "setblock -3 201 3 farmersdelight:cooking_pot"; hacer "setblock -3 202 3 hopper"; hacer "setblock -4 201 3 hopper[facing=east]"
ctl container -3 202 3 minecraft:beef 1 > /dev/null; ctl container -4 201 3 minecraft:bowl 1 > /dev/null; sleep 1
d=$(datos '-3 201 3')
ver "en la olla, por arriba entran los ingredientes" 'Slot: 0b, id: minecraft:beef' "$d"
ver "y por el lado los tazones" 'Slot: 7b, id: minecraft:bowl' "$d"
ver "por abajo no se lleva lo que falta cocinar" '!beef' "$(ctl container -3 200 3)"
hacer "setblock 4 200 3 farmersdelight:stove[lit=false]"; hacer "setblock 4 201 3 farmersdelight:cooking_pot"; sleep 0.5
orden 'data merge block 4 201 3 {Inventory:{Items:[{Slot:0b,count:9,id:"minecraft:beef"}]}}' > /dev/null; sleep 1.5
ver "un comando le mete carne, y Horizon la ve" '"count":9,"item":"minecraft:beef"' "$(ctl container 4 201 3)"

orden 'data merge block -3 201 3 {Inventory:{Items:[{Slot:8b,count:2,id:"farmersdelight:beef_stew"}]}}' > /dev/null; sleep 1.5
ver "por abajo sale la comida servida" '"item":"farmersdelight:beef_stew"' "$(ctl container -3 200 3)"
hacer "setblock 6 200 3 farmersdelight:wooden_basket[facing=north]"; hacer "setblock 6 201 3 hopper"; ctl container 6 201 3 minecraft:egg 3 > /dev/null; sleep 1.8
ver "el cesto también guarda" '"count":3,"item":"minecraft:egg"' "$(ctl container 6 200 3)"
