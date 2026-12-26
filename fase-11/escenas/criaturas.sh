# Lo que un mod hace con las criaturas, las caídas, los dispensadores y los comparadores.
aparece() { hacer "summon $1 0.5 200 3.5 {NoAI:1b${2:+,$2}}"; sleep 0.5; } # delante de quien juega
clic() { ctl look-at 0.5 200.6 3.5 > /dev/null; sleep 0.3; ctl mouse "$1" down > /dev/null; sleep 0.12; ctl mouse "$1" up > /dev/null; sleep "${2:-0.6}"; }
de() { orden "data get entity @e[type=$1,limit=1,sort=nearest] $2"; }
vida() { orden "data get entity @s Health"; }
mano() { hacer "clear @s"; hacer "give @s $1"; sleep 0.4; ctl select "$1" > /dev/null; sleep 0.3; }
yo=$(orden "data get entity @s UUID" | grep -oE '\[I;[^]]*\]'); hacer "gamerule natural_health_regeneration false"

aparece wolf "Owner:$yo,Health:9f"; mano farmersdelight:dog_food; clic right
ver "la comida para perros le da fuerza y velocidad" 'speed.*strength|strength.*speed' "$(de wolf active_effects)"
ver "y se la come" '!dog_food' "$(ctl inventory)"; hacer "kill @e[type=wolf]"
aparece horse "Tame:1b,Health:3f"; mano farmersdelight:horse_feed; clic right
ver "la comida para caballos lo cura" 'data: [1-9][0-9]\.' "$(de horse Health)"; hacer "kill @e[type=horse]"; hacer "kill @e[type=item]"
aparece cow "Health:1f"; mano farmersdelight:iron_knife; clic left 1.2
ver "con el cuchillo, la vaca suelta cuero" '"item":"minecraft:leather"' "$(ctl entities 10 item; ctl inventory)"
ver "y el cuchillo se gasta" '"damage":1' "$(ctl inventory)"; hacer "kill @e[type=item]"

hacer "setblock 1 200 2 cake"; sleep 0.5; ctl interact 1 200 2 > /dev/null; sleep 0.6
ver "el cuchillo le saca una porción al pastel de Minecraft" 'bites=1' "$(ctl block 1 200 2)"
ver "que cae entera" 'farmersdelight:cake_slice' "$(ctl entities 10 item; ctl inventory)"; hacer "kill @e[type=item]"

caer() { hacer "effect give @s instant_health 1 5"; hacer "setblock 0 200 0 $1"; ctl tp 0.5 212 0.5 > /dev/null; sleep 1.9; vida; }
ver "sobre piedra, una caída de 11 bloques duele" 'data: 1[0-3]\.' "$(caer stone)"
ver "sobre un fardo de arroz, casi nada" 'data: 1[89]\.' "$(caer farmersdelight:rice_bale)"
ver "y sobre la red de seguridad, nada" 'data: 20\.' "$(caer farmersdelight:safety_net)"
hacer "setblock 0 200 0 farmersdelight:stove[lit=true]"; ctl tp 0.5 201 0.5 > /dev/null; sleep 1.2
ver "pisar la estufa prendida quema" '!data: 20\.' "$(vida)"; ctl tp 0.5 200 -2.5 > /dev/null; hacer "setblock 0 200 0 air"; ctl tp 0.5 200 0.5 > /dev/null

hacer "setblock -3 200 3 farmersdelight:cutting_board"; hacer 'data merge block -3 200 3 {Inventory:{Items:[{Slot:0b,id:"minecraft:beef",count:1}]}}'
hacer "setblock -2 200 3 dispenser[facing=west]{Items:[{Slot:0b,id:\"farmersdelight:iron_knife\",count:1}]}"; hacer "setblock -2 201 3 redstone_block"; sleep 0.9
ver "un dispensador con cuchillo corta en la tabla" 'farmersdelight:minced_beef' "$(ctl entities 10 item; ctl inventory)"
ver "y no suelta el cuchillo" 'iron_knife.*damage: 1|damage: 1.*iron_knife' "$(datos '-2 200 3')"; hacer "kill @e[type=item]"
hacer "setblock 3 200 3 farmersdelight:cooking_pot"; hacer "setblock 4 200 3 comparator[facing=west]"; sleep 0.5
hacer 'data merge block 3 200 3 {Inventory:{Items:[{Slot:0b,id:"minecraft:carrot",count:64},{Slot:1b,id:"minecraft:beef",count:64},{Slot:2b,id:"minecraft:potato",count:64}]}}'; sleep 0.8
ver "un comparador lee qué tan llena está la olla" 'OutputSignal: [1-9]' "$(datos '4 200 3')"
hacer "setblock 6 199 3 farmersdelight:rich_soil_farmland"; hacer "setblock 6 200 3 farmersdelight:budding_tomatoes[age=2]"; hacer "summon ravager 6.5 200 3.5 {NoAI:1b}"; sleep 1
ver "un devastador rompe la mata de tomate" '"state":"minecraft:air"' "$(ctl block 6 200 3)"; hacer "kill @e[type=ravager]"; hacer "kill @e[type=item]"
hacer "setblock 5 201 5 campfire"; hacer "setblock 5 200 5 farmersdelight:rice_bale"; sleep 0.5
ver "sobre un fardo de arroz, la fogata hace señales de humo" 'signal_fire=true' "$(ctl block 5 201 5)"

hacer "effect give @s hunger 4 120"; sleep 4.3; hacer "effect clear @s"; hacer "effect give @s instant_health 1 5"; hacer "damage @s 8"; sleep 0.3; antes=$(vida)
hacer "effect give @s farmersdelight:comfort 60"; sleep 4.4; ver "con hambre, el confort cura" 'data: 1[34]\.' "$(vida)  (antes: $antes)"
hacer "effect give @s saturation 1 20"; sleep 1.2; hacer "effect clear @s"; mano minecraft:bread; ctl look 0 -60 > /dev/null
ctl use-item --hold 1.9 > /dev/null; ver "sin hambre no se puede comer pan" 'bread' "$(ctl inventory)"
hacer "effect give @s farmersdelight:nourishment 60"; sleep 0.4; ctl use-item --hold 1.9 > /dev/null; sleep 0.4; ver "bien nutrido, sí" '!bread' "$(ctl inventory)"
hacer "clear @s"; hacer "give @s mushroom_stew 3"; sleep 0.4; ctl select minecraft:mushroom_stew > /dev/null; sleep 0.3
ver "la sopa de Minecraft ahora se apila, porque el mod la cambió" 'count: 3' "$(orden "data get entity @s Inventory")"
ctl use-item --hold 1.9 > /dev/null; sleep 0.4; ver "al tomarla deja las otras dos y el tazón" 'count: 2.*bowl|bowl.*count: 2' "$(orden "data get entity @s Inventory")"
ver "y nutre tres minutos" 'duration: 3[45][0-9][0-9]' "$(orden "data get entity @s active_effects")"
hacer "gamerule natural_health_regeneration true"; hacer "effect clear @s"
