# Lo que dibuja el código del mod: se saca una foto antes y otra después, y se compara.
foto() { rm -f "$SALIDA/$1.png"; ctl screenshot "$SALIDA/$1.png" > /dev/null; }
cambio() { python3 -I "$F/mirar.py" cambio "$SALIDA/$1.png" "$SALIDA/$2.png" "${@:3}"; }
rojo() { python3 -I "$F/mirar.py" rojo "$SALIDA/$1.png" "${@:2}"; }
centro=(0.45 0.4 0.55 0.55)
ctl options-set chatVisibility 2 > /dev/null # los mensajes del chat taparían las fotos
hacer "setblock 0 200 2 farmersdelight:cutting_board[facing=north]"; ctl look-at 0.5 200 2.5 > /dev/null
# El humo de las criaturas de antes puede tapar la cámara un buen rato: se espera a que no se mueva nada.
for _ in 1 2 3 4 5 6 7 8; do sleep 1; foto tabla-1; sleep 0.3; foto tabla-2; [ "$(cambio tabla-1 tabla-2 0 0 1 1)" -gt 0 ] || break; done
ver "si no pasa nada, la foto es la misma" '^[0-2]$' "$(cambio tabla-1 tabla-2 "${centro[@]}")"
hacer 'data merge block 0 200 2 {Inventory:{Items:[{Slot:0b,id:"minecraft:beef",count:1}]}}'; sleep 0.8; foto tabla-3
ver "la carne se ve sobre la tabla" '^([5-9]|[1-9][0-9])$' "$(rojo tabla-3 "${centro[@]}")"
# Son cinco migas pequeñas, al azar, y duran menos de un segundo: se mira de cerca, con varias fotos mientras se corta.
hacer "give @s farmersdelight:iron_knife"; ctl tp 0.5 200 1.2 > /dev/null; ctl look-at 0.5 200.3 2.5 > /dev/null; sleep 0.6; ctl select farmersdelight:iron_knife > /dev/null
for n in 1 2 3 4 5 6; do
  (sleep 0.3; ctl interact 0 200 2 > /dev/null) & for k in 1 2 3 4 5 6 7 8; do foto migas-$k; sleep 0.1; done; wait $!
  # La carne de la tabla también es roja, pero está más abajo de lo que se mira.
  migas=$(for k in 1 2 3 4 5 6 7 8; do rojo migas-$k 0.42 0.2 0.58 0.42; done | sort -n | tail -1); [ "$migas" = 0 ] || break
  hacer 'data merge block 0 200 2 {Inventory:{Items:[{Slot:0b,id:"minecraft:beef",count:1}]}}'; sleep 0.8
done
ver "al cortarla saltan migas de carne" '^[1-9]' "$migas"
hacer "clear @s"; hacer "kill @e[type=item]"; ctl tp 0.5 200 0.5 > /dev/null; ctl look-at 0.5 200 2.5 > /dev/null
hacer "setblock 0 200 2 farmersdelight:skillet[facing=north]" # las migas de antes tardan hasta dos segundos en irse
for _ in 1 2 3 4 5; do sleep 0.8; foto sarten-1; [ "$(rojo sarten-1 "${centro[@]}")" != 0 ] || break; done
ver "la sartén vacía no tiene nada rojo" '^0$' "$(rojo sarten-1 "${centro[@]}")"
hacer 'data merge block 0 200 2 {Inventory:{Items:[{Slot:0b,id:"minecraft:beef",count:1}]}}'; sleep 0.8; foto sarten-2
ver "la carne se ve en la sartén" '^([4-9]|[1-9][0-9])$' "$(rojo sarten-2 "${centro[@]}")"

hacer "setblock 0 200 2 air"; hacer "setblock 1 200 1 campfire"; hacer "give @s farmersdelight:skillet"; sleep 0.4; ctl select farmersdelight:skillet > /dev/null
hacer "item replace entity @s weapon.offhand with minecraft:beef 2"; ctl look 0 -40 > /dev/null; sleep 0.8; mano=(0.55 0.78 0.95 0.93); foto mano-1
ctl mouse right down > /dev/null; sleep 1.2; foto mano-2; ver "y en la que se lleva en la mano, mientras cocina" '^([2-9]|[1-9][0-9])$' "$(( $(rojo mano-2 "${mano[@]}") - $(rojo mano-1 "${mano[@]}") ))"
sleep 9; ctl mouse right up > /dev/null; sleep 0.4; ver "que sale cocida" 'minecraft:cooked_beef' "$(ctl inventory; ctl entities 6 item)"
hacer "setblock 1 200 1 air"; hacer "clear @s"

globo() { hacer "item replace entity @s inventory.4 with $1"; ctl open-inventory > /dev/null; sleep 0.8; foto "$2"; ctl close > /dev/null; sleep 0.3; }
globo minecraft:stick globo-1; globo 'farmersdelight:cooking_pot[farmersdelight:meal={count:3,id:"farmersdelight:beef_stew"},farmersdelight:container={count:1,id:"minecraft:bowl"}]' globo-2
globo farmersdelight:cooking_pot globo-3; ver "la olla dice en su globo de ayuda qué guiso lleva" '^([1-9]|[1-9][0-9])$' "$(cambio globo-2 globo-3 0.5 0.4 0.8 0.65)"
hacer "clear @s"; ctl options-set chatVisibility 0 > /dev/null
