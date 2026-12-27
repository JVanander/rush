# Lo que los mods dibujan encima del juego: AppleSkin en las barras y en el globo de ayuda, y nuestro «cartero» en lo demás.
foto() { rm -f "$SALIDA/$1.png"; ctl screenshot "$SALIDA/$1.png" > /dev/null; }
mirar() { python3 -I "$F/mirar.py" "$@"; }
cambio() { mirar cambio "$SALIDA/$1.png" "$SALIDA/$2.png" "${@:3}"; }
rojo() { mirar rojo "$SALIDA/$1.png" "${@:2}"; }
# La foto mide 427 por 240 cuadritos, con las barras y los objetos pegados abajo al centro. Las zonas van en partes de la foto.
corazones=(0.286 0.838 0.475 0.875); muslos=(0.525 0.838 0.700 0.875); mira=(0.482 0.471 0.518 0.533)
mano() { hacer "item replace entity @s hotbar.0 with $1"; sleep 0.6; }
# AppleSkin las hace latir, y a veces casi no se ven: se saca más de una foto y vale la que más cambia.
late() { local n m=0 q; for n in 1 2 3 4; do foto late; q=$(cambio "$1" late "${@:2}"); [ "$q" -le $m ] || m=$q; sleep 0.23; done; echo $m; }

ctl options-set chatVisibility 2 > /dev/null; ctl select 1 > /dev/null; ctl look 0 60 > /dev/null; hacer "gamerule natural_health_regeneration false"
hacer "effect give @s hunger 4 80 true"; pasar 4.5; hacer "damage @s 6"; sleep 1.5; hacer "effect clear @s"; hacer "effect give @s resistance 600 4 true"; sleep 1
mano air; foto nada; sleep 0.4; foto nada2
ver "con la mano vacía, las barras están quietas" '^0 0$' "$(cambio nada nada2 "${corazones[@]}") $(cambio nada nada2 "${muslos[@]}")"
# Sin saturación, Minecraft sacude la barra un instante cada tantos tics: si cambió, se mira otra vez.
mano "stone 1"; n=$(late nada "${muslos[@]}"); [ "$n" = 0 ] || n=$(late nada "${muslos[@]}"); ver "una piedra no quita el hambre" '^0$' "$n"
mano "cooked_beef 5"; ver "con un bistec en la mano se ve cuánta hambre quitaría" '^([5-9]|[1-9][0-9])$' "$(late nada "${muslos[@]}")"
mano air; foto sin
hacer "gamemode creative"; sleep 0.6; foto creativo; ver "en creativo no hay barras" '^([3-9][0-9]|100)$' "$(cambio sin creativo "${corazones[@]}")"; hacer "gamemode survival"; sleep 0.4
hacer "effect give @s saturation 1 20 true"; sleep 1.5; hacer "effect clear @s saturation"; foto lleno
hacer "effect give @s hunger 3 60 true"; pasar 3.4; hacer "effect clear @s hunger"; sleep 0.5; foto gastado
ver "lleno, un borde dorado cuenta la saturación, que Minecraft no muestra" '^([3-9]|[1-9][0-9])$' "$(cambio lleno gastado "${muslos[@]}")"
hacer "effect give @s instant_health 1 5 true"; sleep 0.8; hacer "effect give @s farmersdelight:nourishment 60 0 true"; sleep 0.6; foto nutrido; hacer "effect clear @s farmersdelight:nourishment"; sleep 0.6; foto sin-nutrir
ver "estar bien nutrido cambia el color de la comida" '^[1-9]' "$(cambio sin-nutrir nutrido "${muslos[@]}")"

globo() { hacer "item replace entity @s inventory.4 with $1"; ctl open-inventory > /dev/null; sleep 0.8; foto "$2"; ctl close > /dev/null; sleep 0.3; }
# Se mira solo donde irían los dibujos, y no el borde de la caja, que también crece.
hacer "clear @s"; globo stone globo-piedra; globo 'stone[custom_name="Pan"]' globo-nombre; globo 'bread[custom_name="Pan"]' globo-pan
debajo=(0.523 0.5 0.57 0.535)
ver "el globo de una piedra dice solo su nombre" '^0$' "$(cambio globo-piedra globo-nombre "${debajo[@]}")"
ver "y el del pan, además, dibuja cuánto alimenta: se ve el rojo de los muslos" '^0 [1-9]' "$(rojo globo-nombre "${debajo[@]}") $(rojo globo-pan "${debajo[@]}")"

cartel() { ctl options-set chatVisibility 0 > /dev/null; ctl chat "/micartero cartel" > /dev/null; ctl options-set chatVisibility 2 > /dev/null; sleep 0.6; } # con el chat apagado tampoco se pueden escribir comandos
hacer "clear @s"; sleep 0.5; foto cartel-0; cartel; foto cartel-1
lado=(0.267 0.912 0.281 0.996); casilla=(0.340 0.925 0.372 0.983); medio=(0.482 0.925 0.515 0.983); esquina=(0.002 0.004 0.044 0.079)
ver "un mod dibuja detrás de la barra de objetos: se asoma por el lado" '^0 100$' "$(rojo cartel-0 "${lado[@]}") $(rojo cartel-1 "${lado[@]}")"
ver "pero no la tapa" '^0$' "$(rojo cartel-1 "${casilla[@]}")"
ver "otro dibuja delante, y sí" '^100$' "$(rojo cartel-1 "${medio[@]}")"
ver "otro, sin Fabric API, encima de todo en la esquina" '^0 100$' "$(rojo cartel-0 "${esquina[@]}") $(rojo cartel-1 "${esquina[@]}")"
ver "y otro quita la mira" '^[1-9]' "$(cambio cartel-0 cartel-1 "${mira[@]}")"
cartel; foto cartel-2; ver "al apagarlo todo vuelve a como estaba" '^0$' "$(cambio cartel-0 cartel-2 0 0 1 1)"
ctl options-set chatVisibility 0 > /dev/null; hacer "gamerule natural_health_regeneration true"; hacer "effect clear @s"; hacer "effect give @s saturation 1 20 true"
