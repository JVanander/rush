# Los mapas: estrenar uno, pintarlo y ver dónde va cada marca, en la superficie y en el Nether.
marcas() { ctl status | tr -d ' \n' | grep -oE '"decorations":\[[^]]*\]' | tail -1; }
ultima() { grep -a '^hizo contesta marcas' "$SALIDA/$nombre.guion" | tail -1; } # cómo quedaron para Java, con su lugar y su texto
puntos() { # puntos MAPA COLOR: cuántos puntos de ese color de Minecraft tiene el mapa guardado, en cualquiera de sus cuatro tonos
  ctl save > /dev/null; sleep 0.5
  python3 -I - "$(find "$T" -path "*minecraft/maps/$1.dat" | head -1)" "$2" <<'P'
import gzip, sys
b = gzip.open(sys.argv[1]).read(); i = b.index(b'\x07\x00\x06colors') + 13
print(sum(c >> 2 == int(sys.argv[2]) for c in b[i:i + 16384]))
P
}
ORO=30; PIEDRA=11; TIERRA=10
hacer "tp @s 0.5 200 0.5 0 0"; hacer "fill -7 199 -7 7 199 7 gold_block"

# Estrenar un mapa.
hacer "item replace entity @s hotbar.0 with map"; ctl select 1 > /dev/null; sleep 0.4; ctl look 0 0 > /dev/null; ctl use-item > /dev/null; sleep 1.5
m=$(orden "data get entity @s SelectedItem")
ver "el mapa vacío se estrena" 'filled_map' "$m"
ver "Better Nether Map le anota a qué altura se hizo" 'nethermap:map_height[^0-9]*200' "$m"
ver "se pinta lo que hay alrededor: 15 por 15 bloques de oro" '^22[0-9]$' "$(puntos 0 $ORO)"
hacer "fill -7 199 -7 0 199 7 stone"; sleep 2
ver "y se pone al día cuando el terreno cambia" '^10[0-9]$' "$(puntos 0 $ORO)"
ver "la flecha del jugador está" 'decorations/player"' "$(marcas)"

# Lejos del mapa. Minecraft quita la flecha a los 320 puntos; MapDistanceFix la deja, y dice cuánto falta.
hacer "effect give @s slow_falling infinite 0 true"; hacer "tp @s 500.5 250 0.5"
ver "muy lejos, la flecha sigue en el borde" 'decorations/player"' "$(sleep 3; marcas)"
ver "y dice a cuántos bloques está" '500' "$(ultima)"

# En el Nether, con el mapa de la superficie: cada bloque allá son ocho aquí. El mod cambia la flecha por una marca roja.
hacer "execute in minecraft:the_nether run forceload add 0 0 15 15"
esperar 20 'filled' orden "execute in minecraft:the_nether run fill 0 41 0 15 60 15 air" > /dev/null
hacer "execute in minecraft:the_nether run fill 0 38 0 15 40 15 gold_block"
hacer "execute in minecraft:the_nether run tp @s 5.5 41 2.5"; ctl wait-ready 60 > /dev/null
ver "en el Nether, el mapa de la superficie también dice dónde está el jugador" 'red_marker"' "$(esperar 10 'red_marker"' marcas)"
ver "y en su lugar: (5, 2) en el Nether es (44, 20) arriba" 'x=88,_y=40' "$(ultima)"
ver "con una sola marca, no dos" '^"decorations":."[^,]*$' "$(marcas)"

# Un mapa hecho en el Nether. En Minecraft solo sale ruido de tierra y piedra, por el techo.
hacer "item replace entity @s hotbar.0 with map"; sleep 0.4; ctl use-item > /dev/null; sleep 2.5
ver "un mapa del Nether muestra lo que hay a la altura 40" '^2[45][0-9]$' "$(puntos 1 $ORO)"
hacer "execute in minecraft:overworld run tp @s 0.5 200 0.5"; ctl wait-ready 60 > /dev/null; sleep 1
ver "arriba, ese mapa sigue diciendo dónde está el jugador" 'frame"' "$(marcas)"
hacer "clear @s"
