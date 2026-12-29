# Dos mods que cambian cómo se dibuja una criatura: Animal Weights tiñe a los animales enfermos, y
# Stormie's Spiders acuesta la araña sobre la pared que trepa.
hacer "tp @s 0.5 200 -2.5 0 10"
dibujo() { esperar 8 "$1" cat "$SALIDA/$nombre.txt" | grep -a "se dibuja con $1" | head -1; }

hacer "summon cow 1.5 200 3 {NoAI:1b,PersistenceRequired:1b,Silent:1b}"; hacer "give @s animalweights:magnifying_glass"; sleep 0.8
ctl select animalweights:magnifying_glass > /dev/null; hacer "animalweights set 1 @e[type=cow]"
ver "el animal enfermo se dibuja teñido" 'el tinte' "$(dibujo 'el tinte')"
ctl screenshot "$SALIDA/tinte.png" > /dev/null

hacer "kill @e[type=!player]"; hacer "fill -4 200 5 4 205 5 stone"
hacer "summon spider -1.5 201 4.3 {PersistenceRequired:1b,Silent:1b}"
ver "la araña pegada a la pared se dibuja acostada sobre ella" 'la postura' "$(dibujo 'la postura')"
ctl screenshot "$SALIDA/arana.png" > /dev/null
