# More Delight usa lo de Farmer's Delight: su tabla, su olla y sus cuchillos. Es un mod encima de otro.
hacer "setblock 1 200 2 farmersdelight:cutting_board[facing=north]"; hacer "give @s potato 2"; hacer "give @s moredelight:wooden_knife"; sleep 1
ctl select potato > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5; ctl select moredelight:wooden_knife > /dev/null; ctl interact 1 200 2 > /dev/null; sleep 0.5
ver "su cuchillo corta en la tabla del otro mod" 'moredelight:diced_potatoes' "$(ctl entities 10 item; ctl inventory)"
hacer 'recipe take @s *'
ver "sus recetas de olla están cargadas" 'Unlocked [1-9]' "$(orden 'recipe give @s *')"
hacer "effect give @s hunger 5 255"; pasar 5.5; hacer "give @s moredelight:omelette"; sleep 0.5; ctl select moredelight:omelette > /dev/null; ctl look 0 -60 > /dev/null; ctl use-item --hold 1.9 > /dev/null; sleep 0.7
ver "la tortilla se come" '!moredelight:omelette' "$(ctl inventory)"
hacer "effect clear @s"; hacer "fill -2 200 2 2 203 4 air"; hacer "kill @e[type=item]"; hacer "clear @s"
