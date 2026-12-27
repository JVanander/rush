# GolemsKillCreepers: el gólem de hierro ataca a los creepers, que Minecraft le prohíbe tocar.
vida() { orden "data get entity @e[type=$1,limit=1] Health"; }
hacer "summon iron_golem 4 200 0"; hacer 'summon creeper -4 200 0 {NoAI:1b}'; sleep 1
ver "el gólem y el creeper están en el mundo" 'olem.*100.*reeper.*20' "$(vida iron_golem) $(vida creeper)"
ver "el gólem mata al creeper" 'No entity' "$(esperar 20 'No entity' vida creeper)"
ver "y sigue vivo" 'olem.*100' "$(vida iron_golem)"
hacer "kill @e[type=!player]"
