# Las demás plantas de Minecraft que un mod cambió: su turno lo hace Java. Todas tienen que crecer, y el árbitro compara cada turno.
hacer "gamerule random_tick_speed 0"; hacer "time set noon"; hacer "weather clear"
hacer "fill 4 198 -14 30 198 14 stone"; hacer "fill 4 199 -14 30 199 14 grass_block"; ctl tp 0.5 200 0.5 > /dev/null
hacer "fill 4 199 -12 4 199 12 sand"; hacer "fill 5 199 -12 5 199 12 water"; hacer "fill 4 200 -12 4 200 12 sugar_cane"
for z in -12 -10 -8 -6 -4 -2; do hacer "setblock 8 199 $z sand"; hacer "setblock 8 200 $z cactus"; hacer "setblock 11 200 $z bamboo"; hacer "setblock 13 200 $z bamboo_sapling"; done
for z in 0 2 4 6 8 10; do
  hacer "setblock 8 199 $z farmland[moisture=7]"; hacer "setblock 8 200 $z pumpkin_stem[age=7]"; hacer "setblock 9 199 $z water"
  hacer "setblock 11 199 $z soul_sand"; hacer "setblock 11 200 $z nether_wart"; hacer "setblock 13 200 $z sweet_berry_bush"
  hacer "setblock 15 200 $z jungle_log"; hacer "setblock 16 200 $z cocoa[facing=west]"
done
# Los árboles van a 16 bloques: el árbitro mira 4 alrededor del brote, y si dos copas se tocan más allá no puede saberlo.
hacer "fill 19 199 -20 40 199 20 grass_block"
i=0; for a in oak spruce birch jungle acacia cherry; do hacer "setblock $((20 + i % 2 * 16)) 200 $((-16 + i / 2 * 16)) ${a}_sapling"; i=$((i + 1)); done
contar() { orden "execute store result storage rush:n n int 1 run fill $1 air replace $2" | grep -oE 'filled [0-9]+' | grep -oE '[0-9]+' || echo 0; }
sleep 1; hacer "gamerule random_tick_speed 1500"; pasar 10; hacer "gamerule random_tick_speed 3"
mas() { ver "$1" 'si' "$([ "${3:-0}" -gt "$2" ] && echo si || echo "no: ${3:-0}")"; }
mas "la caña creció" 25 "$(contar "4 200 -12 4 203 12" sugar_cane)"
mas "el cactus creció" 6 "$(contar "8 200 -12 8 203 -2" cactus)"
mas "el bambú creció" 12 "$(contar "11 200 -12 13 215 -2" bamboo)"
mas "la calabacera dio calabazas" 0 "$(contar "7 200 0 9 200 10" pumpkin)"
mas "la verruga del Nether maduró" 0 "$(contar "11 200 0 11 200 10" 'nether_wart[age=3]')"
mas "los arbustos dieron bayas" 0 "$(contar "13 200 0 13 200 10" 'sweet_berry_bush[age=3]')"
mas "el cacao maduró" 0 "$(contar "16 200 0 16 200 10" 'cocoa[age=2]')"
mas "los árboles crecieron" 20 "$(contar "17 200 -20 44 220 20" '#minecraft:logs')"
for y in 200 205 210 215 220 225; do hacer "fill 4 $y -24 46 $((y + 4)) 24 air"; done; hacer "fill 19 199 -20 40 199 20 air"; hacer "fill 4 199 -14 30 199 14 stone"; hacer "fill 4 198 -14 30 198 14 air"; hacer "kill @e[type=item]"
