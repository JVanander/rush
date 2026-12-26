# Visual Workbench: la mesa de crafteo guarda lo que le pones y lo muestra encima.
hacer "give @s oak_planks 8"; hacer "give @s crafting_table"; sleep 0.5; ctl select crafting_table > /dev/null; ctl place 0 200 3 > /dev/null; sleep 0.6
ctl select 9 > /dev/null; ctl interact 0 200 3 > /dev/null
ver "la mesa abre su pantalla" 'oak_planks' "$(esperar 5 oak_planks ctl screen)"
ver "la mesa de Minecraft pasó a ser la del mod" 'visualworkbench' "$(ctl block 0 200 3)"
ctl click-slot 0 > /dev/null; ctl click-slot 301 right > /dev/null; ctl click-slot 304 right > /dev/null; ctl click-slot 0 > /dev/null; sleep 0.5
ver "dos tablas dan palos" 'stick' "$(ctl screen)"
ctl close > /dev/null; sleep 0.7
ver "al cerrarla, las tablas se quedan en la mesa" 'oak_planks' "$(datos '0 200 3')"
ctl interact 0 200 3 > /dev/null; sleep 1; ver "y siguen ahí al volver a abrirla" 'oak_planks' "$(ctl menu)"
ctl close > /dev/null; hacer "kill @e[type=item]"; hacer "clear @s"; hacer "setblock 0 200 3 air destroy"; sleep 0.8
ver "al romperla, suelta lo que tenía" 'oak_planks' "$(ctl entities)$(ctl inventory)"
hacer "kill @e[type=item]"; hacer "clear @s"

# Puesta por un comando, como la pondría una construcción: cada cosa tiene que quedar en su casilla.
D='id:"minecraft:diamond",count:1' P='id:"minecraft:stick",count:1'
hacer "setblock 0 200 3 visualworkbench:minecraft/crafting_table{Items:[{Slot:0b,$D},{Slot:1b,$D},{Slot:2b,$D},{Slot:4b,$P},{Slot:7b,$P}]}"; sleep 0.5
ctl interact 0 200 3 > /dev/null; sleep 0.8; ver "con objetos puestos por un comando, sale el pico y no otra cosa" 'diamond_pickaxe' "$(ctl menu)"
ctl close > /dev/null; hacer "setblock 0 200 3 air"; hacer "kill @e[type=item]"; hacer "clear @s"
