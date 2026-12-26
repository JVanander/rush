# Los carteles de lona: se escribe en ellos, se corrigen, se tiñen y se enceran igual que los de Minecraft.
escribir() { local l primera=1; for l in "$@"; do [ $primera = 1 ] || ctl key down tap > /dev/null; primera=0; ctl type "$l" > /dev/null; done; ctl close > /dev/null; sleep 0.5; } # un renglón por palabra
abierto() { esperar 3 '"screen":"sign"' ctl screen; }
hacer "fill -4 200 4 4 203 4 stone"; hacer "fill -4 203 1 4 203 4 stone" # una pared y un techo
hacer "give @s oak_sign"; hacer "give @s farmersdelight:canvas_sign 2"; hacer "give @s farmersdelight:hanging_canvas_sign 2"; hacer "give @s farmersdelight:black_canvas_sign"
hacer "give @s red_dye"; hacer "give @s glow_ink_sac"; hacer "give @s honeycomb"; sleep 0.5

ctl place 3 200 2 --item minecraft:oak_sign > /dev/null; ver "el cartel de Minecraft abre su editor al ponerlo" '"screen":"sign"' "$(abierto)"
escribir Roble; ver "y guarda lo escrito" 'front_text.*messages: \[Roble, ' "$(datos '3 200 2')"

ctl place 1 200 2 --item farmersdelight:canvas_sign > /dev/null; ver "el de lona también lo abre" '"screen":"sign"' "$(abierto)"
escribir Menú calabaza; ver "guarda los dos renglones" 'front_text.*messages: \[Menú, calabaza, ' "$(datos '1 200 2')"
ctl select 9 > /dev/null; ctl interact 1 200 2 > /dev/null; ver "con un clic se vuelve a abrir" '"screen":"sign"' "$(abierto)"
escribir " 2"; ver "y se corrige" 'Menú 2, calabaza, ' "$(datos '1 200 2')"

ctl select farmersdelight:canvas_sign > /dev/null; ctl interact 1 201 4 north > /dev/null; ver "en una pared queda el de pared" 'canvas_wall_sign\[facing=north' "$(ctl block 1 201 3)"
abierto > /dev/null; escribir Pared; ver "y también se escribe" 'messages: \[Pared, ' "$(datos '1 201 3')"
ctl select farmersdelight:hanging_canvas_sign > /dev/null; ctl interact -1 203 2 down > /dev/null; ver "el que cuelga del techo abre el suyo" '"screen":"sign"' "$(abierto)"
escribir Cuelga; ver "y guarda lo escrito" 'messages: \[Cuelga, ' "$(datos '-1 202 2')"
ctl select farmersdelight:hanging_canvas_sign > /dev/null; ctl interact -2 201 4 north > /dev/null; ver "el colgante de pared también" '"screen":"sign"' "$(abierto)"
escribir Brazo; ver "y guarda lo escrito" 'wall_hanging_canvas_sign.*messages: \[Brazo, ' "$(ctl block -2 201 3; datos '-2 201 3')"

ctl place -1 200 2 --item farmersdelight:black_canvas_sign > /dev/null; abierto > /dev/null; escribir Noche
ver "sobre la lona negra se escribe en blanco" 'front_text: \{[^}]*color: white[^}]*Noche|front_text: \{[^}]*Noche[^}]*color: white' "$(datos '-1 200 2')"

ctl select minecraft:red_dye > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5; ver "el tinte cambia el color de la letra" 'front_text: \{[^}]*color: red' "$(datos '1 200 2')"
ver "y se gasta" '!red_dye' "$(ctl inventory)"
ctl select minecraft:glow_ink_sac > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5; ver "la tinta brillante la hace brillar" 'front_text: \{[^}]*has_glowing_text: 1b' "$(datos '1 200 2')"
ver "sin borrar lo escrito" 'Menú 2, calabaza, ' "$(datos '1 200 2')"
ctl tp 1.5 200 3.4 180 0 > /dev/null; sleep 0.5; ctl select 9 > /dev/null; ctl interact 1 200 2 > /dev/null; abierto > /dev/null; escribir Atrás
ver "por detrás se escribe aparte" 'back_text: \{[^}]*Atrás' "$(datos '1 200 2')"; ctl tp 0.5 200 0.5 0 20 > /dev/null; sleep 0.5
ctl select minecraft:honeycomb > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5; ver "la cera lo protege" 'is_waxed: 1b' "$(datos '1 200 2')"
ctl select 9 > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.7; ver "y ya no se deja escribir" '!"screen":"sign"' "$(ctl screen)"
hacer "setblock 1 199 2 air"; sleep 0.5; ver "sin suelo, se cae y suelta el cartel" 'canvas_sign' "$(ctl entities 10 item; ctl inventory)"
