# Dos mods que cambian cómo se dibuja una criatura: Animal Weights tiñe a los animales enfermos, y
# Stormie's Spiders acuesta la araña sobre la pared que trepa.
hacer "tp @s 0.5 200 -2.5 0 10"
dibujo() { esperar 8 "$1" cat "$SALIDA/$nombre.txt" | grep -a "se dibuja con $1" | head -1; }

hacer "summon cow 1.5 200 3 {NoAI:1b,PersistenceRequired:1b,Silent:1b}"; hacer "give @s animalweights:magnifying_glass"; sleep 0.8
ctl select animalweights:magnifying_glass > /dev/null; hacer "animalweights set 0 @e[type=cow]" # con 0 está enferma
ver "el animal enfermo se dibuja teñido" 'el tinte' "$(dibujo 'el tinte')"
ctl screenshot "$SALIDA/tinte.png" > /dev/null

# La araña persigue a quien está arriba de un muro: de noche, y con los otros tres lados cerrados, solo puede trepar.
hacer "kill @e[type=!player]"; hacer "clear @s"; hacer "difficulty normal"; hacer "time set midnight"; hacer "effect give @s resistance 120 4 true"
hacer "fill -3 200 1 3 208 7 glass"; hacer "fill -2 200 2 2 208 5 air"; hacer "fill -3 200 6 3 206 7 stone"; hacer "fill -3 207 6 3 208 7 air"
hacer "tp @s 0.5 207 6.5 180 60"; hacer "effect give @s night_vision 120 0 true"
hacer "summon spider 0.5 200 3.5 {PersistenceRequired:1b,Silent:1b}"
ver "la araña pegada a la pared se dibuja acostada sobre ella" 'la postura' "$(dibujo 'la postura')"
ctl screenshot "$SALIDA/arana.png" > /dev/null
hacer "kill @e[type=!player]"; hacer "time set noon"; hacer "fill -3 200 1 3 208 7 air" # la escena que sigue usa el mismo lugar
