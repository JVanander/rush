# Lo que se ve y se oye. El mod Mirador (../mod-mirador) enciende cada cambio con un objeto en la mano; se comprueba en la foto, en el mundo y en el registro.
export A_PROPOSITO='mirador'
MIRAR=$ESCENAS/../mirar.py
foto() { sleep "${2:-1.5}"; ctl screenshot "$SALIDA/$1.png" > /dev/null; sleep 0.5; }
parte() { python3 -I "$MIRAR" "$SALIDA/$1.png" "${@:2}"; }
con() { hacer "clear @s"; [ -z "$1" ] || hacer "item replace entity @s weapon.mainhand with minecraft:$1"; }
mira() { ctl look "$1" "$2" > /dev/null; }
hacer "gamerule show_advancement_messages false"; hacer "weather clear"; hacer "tp @s 0.5 200 -5.5 0 0"; mira 0 0

con ""; foto normal 4
con redstone; foto niebla
ver "la niebla del mod llega a la pantalla: el cielo se ve rojo" '^([5-9][0-9][0-9]|1000)$' "$(parte niebla rojo 0.1 0.05 0.9 0.4)"
ver "y sin el objeto no" '^0$' "$(parte normal rojo 0.1 0.05 0.9 0.4)"

con compass; foto camara
ver "la cámara mira al suelo: se ve mucho menos cielo" '^([0-9]|[1-9][0-9]|1[0-9][0-9])$' "$(parte camara cielo 0.05 0.05 0.95 0.45)"
ver "y sin brújula se ve el cielo" '^([7-9][0-9][0-9]|1000)$' "$(parte normal cielo 0.05 0.05 0.95 0.45)"
con clock; foto ladeo

con emerald_block; foto mano-grande
ver "la mano del mod: la esmeralda ocupa media pantalla" '^([3-9][0-9][0-9]|1000)$' "$(parte mano-grande verde 0.4 0.4 1 1)"
con stick; foto mano-nada

hacer "fill -3 200 -3 3 203 -3 quartz_block"; mira 0 10
con ""; foto contorno-si
con feather; foto contorno-no
si=$(parte contorno-si negro 0.3 0.3 0.7 0.8); no=$(parte contorno-no negro 0.3 0.3 0.7 0.8)
ver "el contorno del bloque se puede quitar (líneas oscuras: $si sin pluma, $no con ella)" '^bien$' "$([ "$si" -gt 0 ] && [ "$no" -lt $((si / 2 + 1)) ] && echo bien || echo mal)"
hacer "fill -3 200 -3 3 203 -3 air"; con ""

hacer "playsound minecraft:entity.cow.ambient neutral @s ~ ~ ~"; hacer "playsound minecraft:entity.pig.ambient neutral @s ~ ~ ~"; sleep 1.5
ver "el mod calla a las vacas" 'calla minecraft:entity.cow.ambient' "$(grep -a 'un mod calla' "$SALIDA/$nombre.txt" | sort -u)"
ver "y no a los cerdos" '!pig' "$(grep -a 'un mod calla' "$SALIDA/$nombre.txt" | sort -u)"

hacer "setblock -2 200 -4 dirt"; hacer "setblock 2 200 -4 dirt"; hacer "tp @s 0.5 200 -5.5 0 0"; sleep 0.8
ctl break -2 200 -4 > /dev/null; ctl break 2 200 -4 > /dev/null; sleep 1
ver "lo que el mod protege no se puede picar" 'minecraft:dirt' "$(ctl block -2 200 -4)"
ver "y lo demás sí" 'minecraft:air' "$(ctl block 2 200 -4)"

con stone; sleep 0.5; ctl place 0 200 -4 > /dev/null; sleep 1
ver "un sonido puesto en el mundo pasa por el mod" 'mirador. suena en el mundo' "$(grep -a 'suena en el mundo' "$SALIDA/$nombre.txt" | tail -1)"
ver "sin quejas de Java" '^$' "$(grep -aE 'Mirada|no se notará|Otros' "$SALIDA/$nombre.txt" | head -3)"
hacer "setblock -2 200 -4 air"; hacer "setblock 0 200 -4 air"; con ""
ctl save > /dev/null; cerrar; sleep 1
JUEGO=""; ver "al salir del mundo el mod se entera" 'mirador. sale del mundo' "$(grep -a 'sale del mundo' "$SALIDA/$nombre.txt" | tail -1)"
