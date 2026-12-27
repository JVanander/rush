# Todo lo que hace Horizon y de lo que un mod se quiere enterar: que se entere, y que el juego siga igual.
hacer "tp @s 0.5 200 0.5 0 0"; hacer "gamemode survival"
cuantos() { orden "execute if entity $1" | grep -oE '[0-9]+' | tail -1; }

# Comer y beber, y un arco: empezar, seguir, soltar y terminar.
hacer "item replace entity @s hotbar.0 with golden_apple 4" # se come aunque no haya hambre
ctl select 1 > /dev/null; ctl look 0 -30 > /dev/null; sleep 0.3
ctl mouse right down > /dev/null; sleep 2.2; ctl mouse right up > /dev/null; sleep 0.3
ver "comer algo sigue gastando uno" 'Found 3 matching' "$(orden "clear @s golden_apple 0")"
hacer "effect clear @s"; hacer "item replace entity @s hotbar.0 with bow"; hacer "item replace entity @s hotbar.1 with arrow 5"; sleep 0.3
ctl mouse right down > /dev/null; sleep 1.4; ctl mouse right up > /dev/null; sleep 0.5
ver "el arco dispara" '1' "$(cuantos '@e[type=arrow]')"
hacer "kill @e[type=arrow]"; hacer "clear @s"

# Un efecto que se quita, y pociones.
hacer "effect give @s speed 30 1"; sleep 0.3; hacer "effect clear @s speed"
ver "quitar un efecto lo quita" '!speed' "$(ctl effects)"
hacer "item replace entity @s hotbar.0 with splash_potion[potion_contents={potion:swiftness}] 3"; ctl look 0 60 > /dev/null; sleep 0.2; ctl use-item > /dev/null; sleep 0.8
ver "una poción que se lanza se rompe y hace efecto" 'speed' "$(ctl effects)"
hacer "effect clear @s"; hacer "clear @s"

# Montarse en un bote y bajarse.
hacer "summon oak_boat 0.5 200 2.5"; sleep 0.5; ctl look-at 0.5 200.3 2.5 > /dev/null; ctl use-item > /dev/null; sleep 0.8
ver "se sube al bote" '0.5d.*2.5d' "$(orden "execute on vehicle run data get entity @s Pos")"
ctl hold shift 0.4 > /dev/null; sleep 0.6
ver "y se baja" '!0.5d.*2.5d' "$(orden "execute on vehicle run data get entity @s Pos")"
hacer "kill @e[type=oak_boat]"
# Con un shulker encima, que es de los pocos con los que se choca: para saber la postura, Java mira si comparten montura.
hacer "tp @s 0.5 200 0.5 0 0"; hacer "summon horse 0.5 200 2.5 {NoAI:1b,Tame:1b,equipment:{saddle:{id:\"minecraft:saddle\"}}}"; sleep 0.5; ctl look-at 0.5 201 2.5 > /dev/null; ctl use-item > /dev/null; sleep 1
hacer "execute at @s run summon shulker ~ ~ ~ {NoAI:1b}"; sleep 1
ver "se sube al caballo" '[0-9]f' "$(orden "execute on vehicle if entity @s[type=horse] run data get entity @s Health")"
ctl hold shift 0.4 > /dev/null; sleep 0.6; hacer "kill @e[type=horse]"; hacer "kill @e[type=shulker]"

# Recoger, colocar, romper, abrir.
hacer "kill @e[type=item]"; hacer "tp @s 0.5 200 0.5 0 0"; hacer "summon item 0.5 200.5 1.2 {Item:{id:diamond,count:7}}"; sleep 1.5
ver "recoge los siete diamantes" '7' "$(orden "clear @s diamond 0")"
hacer "clear @s"; hacer "give @s cobblestone 5"; sleep 0.3; ctl place 0 200 3 > /dev/null; sleep 0.4
ver "coloca un bloque" 'cobblestone' "$(ctl block 0 200 3)"
hacer "gamemode creative"; ctl break 0 200 3 > /dev/null; sleep 0.4; ver "y lo rompe" 'air' "$(ctl block 0 200 3)"; hacer "gamemode survival"
hacer "setblock 0 200 3 chest"; sleep 0.4; ver "un cofre se abre" '"screen": ?"container"' "$(ctl interact 0 200 3)"; sleep 0.4; ctl close > /dev/null; hacer "setblock 0 200 3 air"

# Un pistón y una explosión.
hacer "setblock 3 200 0 piston[facing=up]"; hacer "setblock 3 201 0 gold_block"; hacer "setblock 4 200 0 redstone_block"; sleep 0.8
ver "el pistón empuja" 'gold_block' "$(ctl block 3 202 0)"; hacer "setblock 4 200 0 air"; sleep 0.6
ver "y se recoge" 'piston' "$(ctl block 3 200 0)"; hacer "fill 3 200 0 3 203 0 air"
hacer "tp @s -6.5 200 -6.5"; hacer "effect give @s resistance 20 4 true"; hacer "fill 4 200 4 6 200 6 dirt"; hacer "summon tnt 5.5 201 5.5 {fuse:10}"; sleep 1.8
ver "la dinamita rompe la tierra" 'air' "$(ctl block 5 200 5)"; hacer "kill @e[type=item]"; hacer "effect clear @s"

# Dormir, morir y revivir, y guardar.
hacer "fill -7 197 -7 7 199 7 stone"; hacer "tp @s 0.5 200 0.5 0 0"; hacer "setblock 0 200 2 red_bed[facing=south,part=foot]"; hacer "setblock 0 200 3 red_bed[facing=south,part=head]"; hacer "time set midnight"; sleep 0.5
ctl interact 0 200 2 > /dev/null; sleep 1.2; ver "se acuesta" 'sleeping' "$(orden "data get entity @s"; ctl state)"
ctl click-button "Leave Bed" > /dev/null; sleep 0.8; hacer "time set noon"; hacer "fill 0 200 2 0 200 3 air"; sleep 0.4
hacer "gamerule keep_inventory true"; hacer "xp set @s 5 levels"; hacer "kill @s"; sleep 1; ctl respawn > /dev/null; sleep 1.5; hacer "tp @s 0.5 200 0.5 0 0"; sleep 0.5
ver "revive con su experiencia" '5' "$(orden "experience query @s levels")"; hacer "gamerule keep_inventory false"
ctl save > /dev/null; sleep 0.5; ctl chat "/trigger nada" > /dev/null; sleep 0.3
ver "ningún mod se quejó al enterarse" '!un mod quiso|un mod falla' "$(grep -aE 'un mod quiso|un mod falla' "$SALIDA/$nombre.txt" | sort -u | cut -c1-260)"
hacer "gamemode creative"
