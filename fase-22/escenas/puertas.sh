# Doors Closed: un aldeano cruza un pasillo con las puertas abiertas para ir a dormir, y las va cerrando.
hacer "fill -1 200 -7 1 202 7 stone"; hacer "fill 0 200 -6 0 201 6 air"
for z in -4 -2 0 2; do
  hacer "setblock 0 200 $z oak_door[half=lower,open=true,facing=south]"; hacer "setblock 0 201 $z oak_door[half=upper,open=true,facing=south]"
done
hacer "setblock 0 200 6 red_bed[part=head,facing=south]"; hacer "setblock 0 200 5 red_bed[part=foot,facing=south]"
hacer "summon villager 0.5 200 -5.5 {PersistenceRequired:1b,Silent:1b}"
ctl tp 0.5 204 -6.5 > /dev/null; hacer "time set 13000"
# Cuentan solo si de verdad cruzó: la última puerta está en z=2 y la cama en z=5. Cada puerta se cierra cuando el aldeano
# da el paso siguiente, y a veces se queda parado un rato justo después de la última: por eso se mira cada segundo.
donde() { orden "data get entity @e[type=villager,limit=1] Pos" | grep -oE -- '-?[0-9]+\.[0-9]+' | tail -1; }
abiertas() { local z; for z in -4 -2 0 2; do ctl block 0 200 $z | grep -q 'open=true\|"open":"true"' && printf ' z=%s' $z; done; }
cruzo=""; quedan=todas
for _ in $(seq 60); do
  pasar 1; z=$(donde); awk -v z="${z:-0}" 'BEGIN {exit !(z >= 3)}' || continue
  cruzo=bien; quedan=$(abiertas); [ -n "$quedan" ] || break
done
ver "el aldeano llegó al otro lado del pasillo" '^bien$' "${cruzo:-se quedó en z=$z}"
ver "y cerró las cuatro puertas" '^$' "$quedan"
hacer "kill @e[type=!player]"; hacer "time set noon"
