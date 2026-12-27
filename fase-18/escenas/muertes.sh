# Las muertes: qué se suelta, cuánta experiencia, y los mods que se enteran.
hay() { orden "execute if entity @e[type=item,nbt={Item:{id:\"minecraft:$1\"}}]"; }
hacer "gamerule keep_inventory false"; hacer "tp @s 0.5 200 -5.5 0 0"
hacer 'summon zombie 0.5 200 4.5 {NoAI:1b,Tags:["blanco"],DeathLootTable:"minecraft:empty",equipment:{mainhand:{id:"minecraft:diamond_shovel",count:1}},drop_chances:{mainhand:2.0f}}'; sleep 0.5
hacer "damage @e[tag=blanco,limit=1] 100 minecraft:player_attack by @s"
ver "un zombi suelta la pala que llevaba, una sola vez" 'ount: 1\"' "$(esperar 5 'assed' hay diamond_shovel)"
ver "y da su experiencia" 'assed' "$(esperar 5 'assed' orden 'execute if entity @e[type=experience_orb]')"
hacer "kill @e[type=!player]"
hacer 'summon cow 0.5 200 4.5 {NoAI:1b,Tags:["blanco"]}'; sleep 0.4; hacer "damage @e[tag=blanco,limit=1] 100 minecraft:player_attack by @s"
ver "una vaca suelta su carne" 'assed' "$(esperar 5 'assed' hay beef)"
hacer "kill @e[type=!player]"
hacer "gamemode survival"; hacer "clear @s"; hacer "give @s emerald 7"; hacer "give @s diamond_pickaxe[damage=5]"; sleep 0.5
hacer "damage @s 100 minecraft:generic"; sleep 0.5
ver "un jugador suelta lo que llevaba, con su cantidad" '7' "$(orden 'data get entity @e[type=item,nbt={Item:{id:"minecraft:emerald"}},limit=1] Item.count')"
ver "y con su desgaste" '5' "$(orden 'data get entity @e[type=item,nbt={Item:{id:"minecraft:diamond_pickaxe"}},limit=1] Item.components')"
ctl respawn > /dev/null; ctl wait-ready 30 > /dev/null; sleep 0.5; hacer "kill @e[type=!player]"; ctl tp 0.5 200 0.5 > /dev/null; sleep 0.5
ver "y vuelve a aparecer con la mochila vacía" '^$' "$(orden 'data get entity @s Inventory' | grep -o emerald)"
