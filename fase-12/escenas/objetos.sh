# Mods que escuchan los avisos de Fabric: usar algo en el aire, usar un bloque, romper uno.
xp() { orden "experience query @s $1" | grep -oE '[0-9]+' | tail -1; }
hacer "gamemode survival"; hacer "experience set @s 0 points"; hacer "experience set @s 10 levels"; hacer "give @s glass_bottle 3"; sleep 0.5
ctl look 0 -60 > /dev/null; ctl select glass_bottle > /dev/null; sleep 0.3
ctl use-item > /dev/null; sleep 0.6; ver "de pie, la botella vacía no hace nada" '"minecraft:glass_bottle":3' "$(ctl inventory)"
ctl key shift down > /dev/null; sleep 0.4; ctl use-item > /dev/null; sleep 0.8; ctl key shift up > /dev/null
ver "agachado, guarda la experiencia en la botella" 'experience_bottle' "$(ctl inventory)"
ver "y le baja el nivel (de 10)" '^[0-9]$' "$(xp levels)"
hacer "clear @s"; hacer "experience set @s 0 levels"; hacer "effect give @s instant_health 1 5"

hacer "fill -3 199 1 3 199 7 stone"; hacer "setblock 0 200 4 beacon"; hacer "give @s iron_block 20"; sleep 0.5
ctl select iron_block > /dev/null; ctl interact 0 200 4 --sneak > /dev/null; sleep 0.7
ver "agachado, un bloque de hierro sobre el faro va a la pirámide" 'iron_block' "$(for x in -1 0 1; do for z in 3 4 5; do ctl block $x 199 $z; done; done)"
hacer "setblock 0 200 4 air"; hacer "fill -7 197 -7 7 199 7 stone"; hacer "clear @s"

# Una cama lejos, en un trozo del mundo que ya no está cargado.
hacer "forceload add 400 400"; sleep 1.5; hacer "fill 398 199 398 404 199 404 stone"; hacer "setblock 401 200 401 red_bed[part=foot,facing=east]"; hacer "setblock 402 200 401 red_bed[part=head,facing=east]"
hacer "spawnpoint @s 402 200 401"; hacer "forceload remove 400 400"; sleep 1
hacer "give @s waybackstone:way_back_stone"; sleep 0.5; ctl select waybackstone:way_back_stone > /dev/null; ctl look 0 -60 > /dev/null; ctl use-item > /dev/null; sleep 2.5
ver "la piedra de regreso lleva a la cama" '(39[89]|40[0-4])\.[0-9]*d?, *(200|201)\.' "$(orden "data get entity @s Pos")"
ver "y necesita descansar" 'waybackstone' "$(ctl inventory)"
ctl tp 0.5 200 0.5 > /dev/null; sleep 1; hacer "clear @s"; hacer "spawnpoint @s 0 200 0"
