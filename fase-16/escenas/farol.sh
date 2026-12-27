# Lanterns Belong on Walls: un farol de Minecraft puesto contra una pared cuelga de ella. En Minecraft no se puede.
hacer "fill 5 200 5 9 203 5 stone"; hacer "item replace entity @s hotbar.0 with lantern 3"; ctl tp 7.5 200 2.5 > /dev/null; ctl select 1 > /dev/null; ctl look 0 0 > /dev/null; sleep 0.6
ctl use-item > /dev/null; sleep 0.8
ver "el farol cuelga de la pared" 'walllanterns:wall_lantern' "$(ctl block 7 201 4)"
ver "y gastó uno" 'count: 2|[^0-9]2[^0-9]' "$(orden "data get entity @s SelectedItem")"
ctl look 0 60 > /dev/null; sleep 0.5; ctl use-item > /dev/null; sleep 0.8
ver "en el piso queda como siempre" 'minecraft:lantern' "$(for z in 3 4; do ctl block 7 200 $z; done)"
hacer "fill 5 200 2 9 203 5 air"; hacer "clear @s"; ctl tp 0.5 200 0.5 > /dev/null
