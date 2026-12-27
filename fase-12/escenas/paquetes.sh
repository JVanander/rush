# Más mods de solo datos, de los que reaccionan a lo que hace alguien.
hay() { orden "execute if entity @e[$1]"; } # "Test passed" si hay alguna
hacer "gamemode survival"; hacer "difficulty normal"

hacer "summon evoker 3 200 3 {NoAI:1b,Silent:1b}"; sleep 0.5; hacer "summon vex 4 201 3 {NoAI:1b,Silent:1b}"; sleep 0.7
ver "el espíritu queda unido a su invocador" 'passed' "$(hay type=vex,tag=vexxed)"
hacer "kill @e[type=evoker]"; sleep 1.2
ver "y se va cuando el invocador muere" '!passed' "$(hay type=vex)"
hacer "kill @e[type=vex]"; hacer "kill @e[type=item]"

montar() { ctl interact-entity "$(ctl entities | tr '{' '\n' | grep "\"$1\"" | grep -oE '"id":[0-9]+' | head -1 | cut -d: -f2)"; }
hacer 'summon horse 0 200 3 {Tame:1b,Silent:1b,equipment:{saddle:{id:"minecraft:saddle",count:1}}}'; esperar 6 minecraft:horse ctl entities > /dev/null; sleep 0.3; ctl select 9 > /dev/null; montar minecraft:horse > /dev/null
ver "el caballo con dueño queda marcado como montura" 'passed' "$(esperar 6 passed hay type=horse,tag=mountsstaystill_is_mount)"
ctl key shift down > /dev/null; sleep 0.5; ctl key shift up > /dev/null
ver "y al bajarse se queda quieto esperando" 'slowness' "$(esperar 6 slowness orden "data get entity @e[type=horse,limit=1] active_effects")"
hacer "kill @e[type=horse]"; hacer "kill @e[type=item]"; ctl tp 0.5 200 0.5 > /dev/null

hacer 'summon happy_ghast 0 201 5 {Silent:1b,equipment:{body:{id:"minecraft:red_harness",count:1}}}'; sleep 0.7; hacer "ride @s mount @e[type=happy_ghast,limit=1]"; sleep 1
ver "el ghast feliz vuela más rápido con alguien encima" 'fast_ghasts_speed_up' "$(orden "data get entity @e[type=happy_ghast,limit=1] attributes")"
hacer "ride @s dismount"; sleep 1.5
ver "y vuelve a lo normal al bajarse" '!fast_ghasts_speed_up' "$(orden "data get entity @e[type=happy_ghast,limit=1] attributes")"
hacer "kill @e[type=happy_ghast]"; ctl tp 0.5 200 0.5 > /dev/null; sleep 0.5

hacer "setblock 0 200 0 decorated_pot"; hacer "give @s rose_bush 2"; sleep 0.5; ctl select rose_bush > /dev/null; ctl tp 0.5 201 0.5 > /dev/null; sleep 0.4
ctl key shift down > /dev/null; sleep 1.2; ctl key shift up > /dev/null; sleep 0.5
ver "agachado sobre una vasija, la planta queda sembrada en ella" 'passed' "$(hay type=block_display)"
ver "y gasta una" '"minecraft:rose_bush":1' "$(ctl inventory)"
hacer "kill @e[type=!player]"; hacer "setblock 0 200 0 air"; hacer "clear @s"; ctl tp 0.5 200 0.5 > /dev/null

# La bóveda se abre una vez por persona. Con este mod, pasado un tiempo se puede abrir otra vez.
hacer 'setblock 0 200 3 vault[facing=north]{config:{key_item:{id:"minecraft:trial_key",count:1}}}'; hacer "give @s trial_key 2"; sleep 1; ctl select trial_key > /dev/null
ctl interact 0 200 3 > /dev/null; sleep 1
ver "al abrir una bóveda, empieza a contar" 'passed' "$(hay type=marker,tag=revault.vault_timer)"
ver "y la bóveda recuerda a quién ya premió" 'I;' "$(datos '0 200 3')"
hacer "scoreboard players set @e[type=marker,tag=revault.vault_timer] revault.time 0"; sleep 1.7
ver "cumplido el tiempo, olvida y se puede volver a abrir" '!I;' "$(datos '0 200 3')"
hacer "setblock 0 200 3 air"; hacer "kill @e[type=!player]"; hacer "clear @s"

# Un abedul de Minecraft tiene de 5 a 7 troncos. Con este mod, de 6 a 10: entre ocho, alguno llega a 8.
hacer "gamemode creative"; hacer "fill -7 199 -7 7 199 7 dirt"; altos=0
for x in -6 -2 2 6; do for z in -5 5; do hacer "place feature minecraft:birch $x 200 $z"; orden "execute if block $x 207 $z birch_log" | grep -q passed && altos=$((altos + 1)); done; done
ver "los árboles crecen más altos" '^[1-8]$' "$altos"
hacer "fill -7 200 -7 7 215 7 air"; hacer "kill @e[type=item]"; hacer "gamemode survival"

# Falta: el doble salto de Bound. Horizon todavía no corre los efectos «por tic» de los encantamientos (minecraft:tick), y de ahí sale.
