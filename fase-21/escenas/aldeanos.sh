# Mods conocidos que esperan uno de estos avisos.
hacer "tp @s 0.5 200 0.5 0 0"
nombre_de() { orden "data get entity @e[type=$1,sort=nearest,limit=1] CustomName"; }

# Villager Names: cada aldeano que aparece recibe un nombre. Al cerrar y abrir el juego lo conserva: ver nombres.sh.
hacer "summon villager 0 200 3 {NoAI:1b,PersistenceRequired:1b,Silent:1b}"; sleep 1
ver "Villager Names le pone nombre a un aldeano recién llegado" '[A-Z][a-z]+ has the following entity data: .*[A-Z][a-z]+' "$(nombre_de villager)"
ver "y no a una vaca" '!entity data:' "$(hacer "summon cow 3 200 3 {NoAI:1b}"; sleep 0.8; nombre_de cow)"
hacer "summon villager 0 200 -3 {NoAI:1b,CustomName:\"Fulano\"}"; sleep 0.8
ver "si ya tenía nombre, se lo respeta" 'Fulano' "$(orden "data get entity @e[type=villager,name=Fulano,limit=1] CustomName")"

# Universal Bone Meal: el polvo de hueso sirve en plantas que en Minecraft no lo aceptan. Lo que hace cada una está en sus archivos de datos.
hacer "kill @e[type=!player]"; hacer "setblock 0 199 2 sand"; hacer "setblock 1 199 2 water"; hacer "setblock 0 200 2 sugar_cane"; hacer "give @s bone_meal 32"; sleep 0.5
for _ in 1 2 3 4; do ctl interact 0 200 2 > /dev/null; sleep 0.3; done
ver "Universal Bone Meal hace crecer la caña" 'sugar_cane' "$(ctl block 0 201 2)"
hacer "fill 0 200 2 0 204 2 air"; hacer "fill 0 199 2 1 199 2 stone"; hacer "clear @s"
