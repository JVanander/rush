# Rabbit Pathfinding Fixed: el conejo sabe llegar a las zanahorias, y se las come.
cultivo() { ctl block 5 200 0; }
hacer "gamerule mob_griefing true"; hacer "setblock 5 199 0 farmland[moisture=7]"; hacer "setblock 5 200 0 carrots[age=7]"
hacer "gamemode creative" # de un jugador en supervivencia huye
hacer "summon rabbit -4 200 0 {MoreCarrotTicks:0}"; sleep 0.5
ver "el conejo está en el mundo" 'Rabbit' "$(orden "data get entity @e[type=rabbit,limit=1] Pos")"
ver "el cultivo está completo" 'age=7' "$(cultivo)"
ver "el conejo llega y muerde las zanahorias" 'age=[0-6]|air' "$(esperar 45 'age=[0-6]|air' cultivo)"
hacer "gamemode survival"; hacer "kill @e[type=!player]"; hacer "setblock 5 200 0 air"; hacer "setblock 5 199 0 stone"
