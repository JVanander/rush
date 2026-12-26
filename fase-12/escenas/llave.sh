# Iron Door Key: abre puertas de hierro con la mano.
hacer "setblock 0 200 3 iron_door[half=lower,facing=south]"; hacer "setblock 0 201 3 iron_door[half=upper,facing=south]"; hacer "setblock 2 200 3 iron_trapdoor"
ctl select 9 > /dev/null; ctl interact 0 200 3 > /dev/null; sleep 0.5
ver "sin la llave, la puerta de hierro no abre" 'open=false' "$(ctl block 0 200 3)"
hacer "give @s irondoorkey:iron_door_key"; sleep 0.5; ctl select irondoorkey:iron_door_key > /dev/null; ctl interact 0 200 3 > /dev/null; sleep 0.5
ver "con la llave abre" 'open=true' "$(ctl block 0 200 3)"
ctl interact 2 200 3 > /dev/null; sleep 0.5
ver "y la trampilla de hierro también" 'open=true' "$(ctl block 2 200 3)"
hacer "fill -2 200 2 2 203 4 air"; hacer "clear @s"
