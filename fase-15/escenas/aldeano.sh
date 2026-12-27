# Droppable Villager Trades: al morir, un aldeano suelta a veces algo de lo que vendía.
VENDE='Offers:{Recipes:[{buy:{id:"minecraft:emerald",count:1},sell:{id:"minecraft:diamond",count:1},maxUses:12,uses:3}]}'
OFICIO='VillagerData:{profession:"minecraft:farmer",level:1,type:"minecraft:plains"}'
for x in 1 2 3 4 5 6 7 8; do hacer "summon villager $x 200 3 {$OFICIO,$VENDE,Xp:1}"; done; sleep 0.5
hacer "kill @e[type=villager]"; sleep 0.5
ver "al morir sueltan lo que vendían" 'diamond' "$(orden 'execute as @e[type=item] run data get entity @s Item')"
hacer "kill @e[type=!player]"
# Shifting Wares: cada día trae mercancía distinta. En Minecraft vende lo mismo para siempre.
hacer "setblock 3 200 0 composter"; hacer "time set 26000"; hacer "gamerule advance_time true"
hacer "summon villager 1 200 0 {$OFICIO,$VENDE,Xp:1,Brain:{memories:{\"minecraft:job_site\":{value:{pos:[I;3,200,0],dimension:\"minecraft:overworld\"}}}}}"; sleep 0.5
vende() { orden "data get entity @e[type=villager,limit=1] Offers"; }
ver "vende diamantes" 'diamond' "$(vende)"
hacer "tick sprint 3000"; sleep 6 # llega a su puesto, y queda anotado qué día fue
hacer "time set 50000"; hacer "tick sprint 3000"
ver "al día siguiente trae otra cosa" 'Recipes.*emerald' "$(esperar 20 'Recipes: \[\{([^d]|d[^i]|di[^a])*$' vende | grep -v diamond)"
hacer "tick sprint stop"; hacer "gamerule advance_time false"; hacer "time set noon"; hacer "kill @e[type=!player]"
