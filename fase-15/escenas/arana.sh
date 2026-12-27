# Stormie's Spiders: la araña camina por debajo de un techo. En Minecraft trepa la pared y en el borde del techo se queda pegada.
# El jugador está arriba de un hongo: un tronco de un bloque con una tapa más ancha. Para llegar hay que caminar cabeza abajo.
araña() { orden "data get entity @e[type=spider,limit=1] Pos[1]"; }
hacer "time set midnight"; hacer "effect give @s resistance 60 4 true"
hacer "fill 0 200 0 0 202 0 stone"; hacer "fill -1 203 -1 1 203 1 stone"; ctl tp 0.5 204 0.5 > /dev/null
hacer "summon spider 6 200 0"; sleep 0.3
ver "la araña está abajo" 'Spider.*20[0-2]\.' "$(araña)"
ver "llega arriba dando la vuelta por el techo" 'Spider.*20[4-6]\.' "$(esperar 25 'Spider.*20[4-6]\.' araña)"
hacer "kill @e[type=!player]"; hacer "time set noon"; hacer "fill -1 200 -1 1 203 1 air"; ctl tp 0.5 200 0.5 > /dev/null; hacer "effect clear @s"
