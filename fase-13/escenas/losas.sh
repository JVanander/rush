# KleeSlabs: de una losa doble se rompe solo la mitad que uno está mirando.
losa() { hacer "kill @e[type=item]"; hacer "setblock 3 200 3 minecraft:smooth_stone_slab[type=double]"; sleep 0.3; }
hacer "give @s stone_pickaxe"; sleep 0.5; ctl select stone_pickaxe > /dev/null; ctl tp 3.5 200 1.5 > /dev/null

# El cliente dibuja aire un instante, hasta que el servidor le dice qué quedó. Por eso se espera a que haya una losa.
losa; ctl look 0 34 > /dev/null; sleep 0.2; ctl mouse left down > /dev/null
ver "mirando la mitad de arriba, queda la de abajo" 'type=bottom|"type": ?"bottom"' "$(esperar 4 'bottom|top' ctl block 3 200 3)"; ctl mouse left up > /dev/null
# Se mira enseguida: a veces la losa cae cerca, y a medio segundo el jugador ya la recogió.
suelo() { orden 'data get entity @e[type=item,limit=1] Item'; }
ver "y suelta una sola losa" 'count: 1, id: .{0,3}minecraft:smooth_stone_slab' "$(esperar 3 'count' suelo)"

losa; ctl look 0 42 > /dev/null; sleep 0.2; ctl mouse left down > /dev/null
ver "mirando la de abajo, queda la de arriba" 'type=top|"type": ?"top"' "$(esperar 4 'bottom|top' ctl block 3 200 3)"; ctl mouse left up > /dev/null
hacer "kill @e[type=item]"; hacer "setblock 3 200 3 air"; hacer "clear @s"
