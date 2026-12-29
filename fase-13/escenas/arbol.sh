# FallingTree: con un hacha, al romper un tronco cae el árbol entero.
# De fábrica cortarlo todo cuesta lo mismo que un tronco. Aquí va con ajustes/fallingtree.json, que hace que cueste lo de todos.
arbol() { # un roble en 3 200 3: cinco troncos y sus hojas, con el tallo despejado
  hacer "fill 1 200 1 5 206 5 air"; hacer "kill @e[type=item]"
  hacer "fill 2 203 2 4 205 4 oak_leaves[distance=1,persistent=false]"; hacer "fill 3 200 3 3 204 3 oak_log"; sleep 0.3
}
troncos() { ctl blocks 1 200 1 5 206 5; }
cuantos() { troncos | grep -oE "\"$1\": ?[0-9]+" | grep -oE '[0-9]+$' || echo 0; }
# Cuánto tarda, en turnos del juego. Con el reloj de la computadora, un momento de mucha carga hacía fallar la prueba.
turno() { orden 'time query gametime' | grep -oE '[0-9]{2,}' | tail -1; }
picar() { local a=$(turno); ctl break 3 200 3 > /dev/null; echo $(($(turno) - a)); }

hacer "give @s stone_axe"; sleep 0.5; ctl select stone_axe > /dev/null; ctl tp 3.5 200 1.5 > /dev/null; ctl look 0 20 > /dev/null
arbol; entero=$(picar); sleep 0.5
ver "al romper el tronco de abajo cae el árbol entero" '^0 ' "$(cuantos minecraft:oak_log) troncos"
ctl collect 8 > /dev/null; sleep 0.5
ver "y suelta los cinco troncos" '"minecraft:oak_log": ?5' "$(ctl inventory)"
ver "el hacha se gasta uno por cada tronco" 'damage.{0,4}: ?5' "$(orden 'data get entity @s SelectedItem' | sed 's/\\"//g')"
hacer "gamerule random_tick_speed 3" # el mod espera a que caiga la primera hoja, y las demás la siguen
ver "las hojas caen en segundos, y no en minutos" '^0 ' "$(esperar 40 '^0' cuantos minecraft:oak_leaves) hojas"
hacer "gamerule random_tick_speed 0"

hacer "clear @s oak_log"; arbol; ctl key shift down > /dev/null; sleep 0.3; uno=$(picar); ctl key shift up > /dev/null; sleep 0.3
ver "agachado, corta solo uno" '^4 ' "$(cuantos minecraft:oak_log) troncos"
# Con hacha de piedra, un tronco son 15 turnos y cinco son 75. Apuntar agrega unos 20 a cada uno, y varía.
ver "cortar el árbol entero toma más tiempo que cortar un tronco" '^sí' "$([ $((entero - uno)) -gt 30 ] && echo sí || echo no): $entero turnos y $uno turnos"

arbol; hacer "fallingtree toggle"; ver "un comando del mod lo apaga, y lo dice sobre la barra" 'actionbar":"FallingTree disabled' "$(esperar 4 'FallingTree disabled' ctl messages)"
picar > /dev/null; sleep 0.3; ver "apagado, corta solo uno" '^4 ' "$(cuantos minecraft:oak_log) troncos"
hacer "fallingtree toggle"; arbol; picar > /dev/null; sleep 0.5
ver "y el mismo comando lo prende" '^0 ' "$(cuantos minecraft:oak_log) troncos"

hacer "clear @s"; arbol; ctl select 9 > /dev/null; picar > /dev/null; sleep 0.3
ver "sin hacha, corta solo uno" '^4 ' "$(cuantos minecraft:oak_log) troncos"
hacer "fill 1 200 1 5 206 5 air"; hacer "kill @e[type=item]"; ctl tp 0.5 200 0.5 > /dev/null
