# Se cierra el juego y se vuelve a abrir: todo tiene que seguir ahí.
hacer "setblock 1 200 2 farmersdelight:cutting_board"; hacer "setblock 0 200 3 farmersdelight:cooking_pot"; hacer "setblock 2 200 3 farmersdelight:oak_cabinet[facing=north]"
hacer "give @s farmersdelight:cabbage 3"; hacer "give @s minecraft:potato 4"; hacer "give @s minecraft:apple 5"; sleep 1
ctl select farmersdelight:cabbage > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5
ctl interact 0 200 3 > /dev/null; sleep 1; ctl click-slot 1 shift > /dev/null; sleep 0.5; ctl close > /dev/null
ctl interact 2 200 3 > /dev/null; sleep 1; ctl click-slot 2 shift > /dev/null; sleep 0.5; ctl close > /dev/null
hacer "give @s farmersdelight:canvas_sign"; sleep 0.5; ctl place -1 200 2 --item farmersdelight:canvas_sign > /dev/null; sleep 0.7; ctl type Abierto > /dev/null; ctl close > /dev/null; sleep 0.5
ctl save > /dev/null; cerrar; mv "$SALIDA/$nombre.guion" "$SALIDA/$nombre-1.guion"; abrir "$nombre" 2; sleep 1
ver "la tabla conserva los repollos" 'count: 3, Slot: 0b, id: farmersdelight:cabbage' "$(esperar 8 'Slot: 0b' datos '1 200 2')"
ver "la olla conserva las papas" 'count: 4, Slot: 0b, id: minecraft:potato' "$(datos '0 200 3')"
ver "el armario conserva las manzanas" 'count: 5, .*id: minecraft:apple' "$(datos '2 200 3')"
ver "el cartel conserva lo escrito" 'messages: \[Abierto, ' "$(datos '-1 200 2')"
# Un clic dado justo al entrar puede perderse, y quien juega lo repetiría. Se dice cuántos hicieron falta.
ctl select 9 > /dev/null; clic=""
for n in 1 2 3; do clic+="$n: $(ctl interact 1 200 2 | tr -d '\n') "; TIENE=$(esperar 3 'farmersdelight:cabbage' ctl inventory); ! grep -q 'farmersdelight:cabbage' <<< "$TIENE" || break; done
[ $n = 1 ] || echo "         hicieron falta $n clics: ${clic:0:300}"
ver "y Java los sigue manejando: se recogen con la mano" '"farmersdelight:cabbage":3' "$(grep -oE '"counts":[^}]*' <<< "$TIENE") (los clics: $clic)"
cerrar; mv "$SALIDA/$nombre.guion" "$SALIDA/$nombre-2.guion"; mv "$SALIDA/$nombre-1.guion" "$SALIDA/$nombre.guion"; JUEGO="" # el árbitro repite la primera parte
