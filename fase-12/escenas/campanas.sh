# WindChime: campanas de viento que cuelgan de un techo.
hacer "fill -2 203 2 2 203 4 stone"; hacer "give @s windchimes:iron_chime"; hacer "give @s windchimes:bamboo_chime"; sleep 0.5
hacer "setblock 0 202 3 windchimes:iron_chime"; hacer "setblock 1 202 3 windchimes:copper_chime"; hacer "setblock -1 202 3 windchimes:bamboo_chime"; sleep 0.5
ver "las campanas cuelgan del techo" 'iron_chime' "$(ctl block 0 202 3)"
ctl select 9 > /dev/null; ctl interact 0 202 3 > /dev/null; sleep 0.5
ver "al tocarla sigue en su lugar" 'iron_chime' "$(ctl block 0 202 3)"
hacer "setblock 0 203 3 air"; sleep 0.7
ver "sin techo se cae" '"state":"minecraft:air"' "$(ctl block 0 202 3)"
hacer "fill -2 200 2 2 203 4 air"; hacer "kill @e[type=item]"; hacer "clear @s"
