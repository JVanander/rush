# Arrastrarse con Crawl: su tecla, que viene sin asignar, y el hueco de un bloque por el que ahora se cabe.
hacer "tp @s 0.5 200 0.5 0 0"; hacer "gamemode survival"
hacer "fill -1 201 3 1 201 5 stone"; hacer "fill -1 200 3 -1 200 5 stone"; hacer "fill 1 200 3 1 200 5 stone" # un túnel de un bloque de alto
ctl key c down > /dev/null; sleep 1; ctl state > "$SALIDA/tirado.json"
( ctl move forward 3 > /dev/null )
ver "con ella apretada se cabe por un hueco de un bloque" '^[4-6]' "$(orden "data get entity @s Pos[2]" | grep -oE -- '-?[0-9]+\.[0-9]+' | tail -1)"
ctl key c up > /dev/null; sleep 1
ver "al soltarla ahí adentro no se para dentro de la piedra" '!suffocat|in_wall' "$(ctl events 0 2>/dev/null | tail -c 1500)"
hacer "tp @s 0.5 200 0.5 0 0"; hacer "fill -1 200 3 1 201 5 air"; sleep 1; ctl move forward 1 > /dev/null
hacer "gamemode creative"
