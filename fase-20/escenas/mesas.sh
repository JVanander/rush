# El yunque y la mesa de encantar con Tax Free Levels, los orbes de Clumps y lo que se lanza con DropSpread.
niveles() { orden "experience query @s levels" | grep -oE '[0-9]+ experience' | grep -oE '[0-9]+'; }
puntos() { orden "experience query @s points" | grep -oE '[0-9]+ experience' | grep -oE '[0-9]+'; }
orbes() { ctl entities 12 experience_orb | tr -d ' \n' | grep -oE 'minecraft:experience_orb' | wc -l; }
en() { hacer "experience set @s 0 points"; hacer "experience set @s $1 levels"; }
hacer "tp @s 0.5 200 0.5 0 0"; hacer "gamemode survival"; hacer "clear @s"
hacer "setblock 2 200 2 anvil"; hacer "setblock -2 200 2 enchanting_table"

# El yunque: cambiar un nombre cuesta un nivel, y con 100 niveles se paga como si fueran pocos.
en 100; hacer "item replace entity @s hotbar.0 with diamond_sword[damage=100,repair_cost=7]"
ctl interact 2 200 2 > /dev/null; sleep 0.8; ctl click-slot 0 shift > /dev/null; sleep 0.4; ctl type Filo > /dev/null; sleep 0.8
ver "cambiar el nombre cuesta un solo nivel, aunque la espada ya haya pasado por el yunque" '"anvil_cost": ?1\b' "$(ctl menu)"
SACA=$(ctl screen | tr -d ' \n' | grep -oE '"(id|slot)":6[0-9]+' | tail -1 | grep -oE '[0-9]+'); ctl click-slot "${SACA:-602}" shift > /dev/null; sleep 0.8; ctl close > /dev/null
ver "la espada sale con su nombre" 'Filo' "$(orden "data get entity @s Inventory")"
ver "de 100 niveles no se pierde uno entero, sino los puntos de un nivel barato" '^99 [1-9][0-9]*$' "$(niveles) $(puntos)"

# La mesa de encantar.
en 100; hacer "item replace entity @s hotbar.0 with iron_pickaxe"; hacer "item replace entity @s hotbar.1 with lapis_lazuli 3"
ctl interact -2 200 2 > /dev/null; sleep 0.8; ctl click-slot 0 shift > /dev/null; ctl click-slot 1 shift > /dev/null; sleep 0.8
ctl click-at 239 60 > /dev/null; sleep 0.8; ctl close > /dev/null # la primera de las tres opciones
ver "la mesa de encantar también cobra barato" '^99 [1-9][0-9]*$' "$(niveles) $(puntos)"

# Orbes de distinto valor: en Minecraft no se juntan.
hacer "tp @s 6.5 200 6.5"; hacer "clear @s"; en 0
for v in 3 7 17 37; do hacer "summon experience_orb -5.5 200.2 -5.5 {Value:$v,Count:1}"; done
ver "cuatro orbes de distinto valor quedan en uno" '^1$' "$(esperar 5 '^1$' orbes)"
ver "que vale por los cuatro" '64' "$(orden "data get entity @e[type=experience_orb,limit=1] Value")"
hacer "tp @s -5.5 200 -5.5"; sleep 1
ver "y al recogerlo se ganan los 64 puntos" '^5 9$' "$(niveles) $(puntos)"

# Lanzar: DropSpread hace que todo caiga más junto o más lejos.
hacer "tp @s 0.5 200 0.5 0 0"; en 0; hacer "item replace entity @s hotbar.0 with diamond 3"; ctl select 1 > /dev/null; ctl look 0 0 > /dev/null; sleep 0.3
lejos() { orden "data get entity @e[type=item,limit=1,sort=nearest] Pos" | grep -oE -- '-?[0-9]+\.[0-9]+d?' | tail -1 | awk '{print ($1 > 1.2) ? "lejos " $1 : "cerca " $1}'; }
ctl drop > /dev/null; sleep 1; ver "al soltar algo, sale hacia adelante" '^lejos' "$(lejos)"
hacer "kill @e[type=item]"; hacer "gamerule drop_spread:drop_spread 0"; sleep 0.3; ctl drop > /dev/null; sleep 1
ver "y con la regla de DropSpread en 0 también sale" '"id": ?"minecraft:diamond"|diamond' "$(orden "data get entity @e[type=item,limit=1,sort=nearest] Item")"
hacer "gamerule drop_spread:drop_spread 0.1"
hacer "gamemode creative"; hacer "clear @s"; hacer "kill @e[type=item]"
