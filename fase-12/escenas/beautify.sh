# Beautify: bloques de adorno que cambian al tocarlos.
estado() { ctl block "$@"; }
usar() { sleep 0.3; ctl select "$1" > /dev/null; ctl interact "${@:2}" > /dev/null; sleep 0.5; } # usar OBJETO X Y Z [--sneak]   (9 es la mano vacía). Primero se espera a que el bloque recién puesto se vea.

hacer "fill -2 200 4 2 202 4 stone"; hacer "setblock 0 202 3 beautify:oak_blinds[facing=north]"; hacer "setblock 0 201 3 beautify:oak_blinds[facing=north,hidden=true]"
antes=$(estado 0 202 3 | grep -oE 'open=(true|false)'); usar 9 0 202 3
ver "la persiana se abre o se cierra con un clic" "!$antes" "$(estado 0 202 3)"
hacer "setblock 0 202 3 air"; hacer "setblock 0 201 3 air"

hacer "setblock 1 200 2 beautify:lamp_bamboo[on=false]"; usar 9 1 200 2
ver "la lámpara se enciende con un clic" 'on=true' "$(estado 1 200 2)"
usar 9 1 200 2; ver "y se apaga con otro" 'on=false' "$(estado 1 200 2)"
hacer "setblock 2 200 2 redstone_block"; sleep 0.5
ver "la redstone también la enciende" 'powered=true' "$(estado 1 200 2)"
hacer "setblock 2 200 2 air"; hacer "setblock 1 200 2 air"

hacer "setblock 1 200 2 beautify:lamp_candelabra[on=false]"; hacer "give @s flint_and_steel"; sleep 0.5; usar flint_and_steel 1 200 2
ver "el candelabro se prende con el mechero" 'on=true' "$(estado 1 200 2)"
hacer "setblock 1 200 2 air"

hacer "setblock -1 200 2 beautify:oak_picture_frame[facing=north,frame_motive=0]"; usar 9 -1 200 2 --sneak
ver "agachado, el marco cambia de foto" '!frame_motive=0[],]' "$(estado -1 200 2)"
hacer "setblock -1 200 2 air"; hacer "setblock -1 200 2 beautify:bookstack[bookstack_model=0]"; usar 9 -1 200 2 --sneak
ver "agachado, la pila de libros cambia de forma" '!bookstack_model=0[],]' "$(estado -1 200 2)"
hacer "setblock -1 200 2 air"

hacer "setblock 1 200 2 beautify:hanging_pot[potflower=0]"; hacer "give @s poppy 4"; sleep 0.5; usar poppy 1 200 2
ver "la maceta colgante recibe una flor" '!potflower=0[],]' "$(estado 1 200 2)"
ver "y gasta una" '"minecraft:poppy":3' "$(ctl inventory)"
hacer "setblock 1 200 2 beautify:oak_trellis[facing=north,flowers=0]"; hacer "give @s rose_bush 2"; hacer "give @s vine 2"; sleep 0.5; usar rose_bush 1 200 2
ver "la celosía recibe un rosal" '!flowers=0[],]' "$(estado 1 200 2)"
hacer "setblock 1 200 2 air"

hacer "clear @s"; hacer "give @s beautify:multi_flower_pot"; hacer "give @s dandelion 2"; sleep 0.5; ctl look 0 40 > /dev/null; ctl select beautify:multi_flower_pot > /dev/null; sleep 0.3
ctl place 0 200 2 beautify:multi_flower_pot > /dev/null; sleep 0.5; ver "la maceta múltiple se coloca" 'multi_flower_pot' "$(estado 0 200 2)"
usar dandelion 0 200 2; ver "y guarda la flor adentro" 'dandelion' "$(datos '0 200 2')"
hacer "setblock 0 200 2 air"; hacer "kill @e[type=item]"; hacer "clear @s"
