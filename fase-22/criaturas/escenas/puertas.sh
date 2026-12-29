# Doors Closed: un aldeano cruza un pasillo con las puertas abiertas para ir a dormir, y las va cerrando.
hacer "fill -1 200 -7 1 202 7 stone"; hacer "fill 0 200 -6 0 201 6 air"
for z in -3 -1 1 3; do
  hacer "setblock 0 200 $z oak_door[half=lower,open=true,facing=south]"; hacer "setblock 0 201 $z oak_door[half=upper,open=true,facing=south]"
done
hacer "setblock 0 200 6 red_bed[part=head,facing=south]"; hacer "setblock 0 200 5 red_bed[part=foot,facing=south]"
hacer "summon villager 0.5 200 -5.5 {PersistenceRequired:1b,Silent:1b}"
ctl tp 0.5 204 -6.5 > /dev/null; hacer "time set 13000"; pasar 40
abiertas=0; for z in -3 -1 1 3; do ctl block 0 200 $z | grep -q 'open=true\|"open":"true"' && abiertas=$((abiertas + 1)); done
ver "el aldeano llegó al otro lado del pasillo" 'Pos.*|entity data' "$(orden "data get entity @e[type=villager,limit=1] Pos")"
echo "         puertas que quedaron abiertas: $abiertas; $(orden "data get entity @e[type=villager,limit=1] Pos")"
ver "no dejó ninguna puerta abierta" '^0$' "$abiertas"
hacer "kill @e[type=!player]"; hacer "time set noon"
