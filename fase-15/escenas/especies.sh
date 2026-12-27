# Todas las especies que mueve Java, de a ocho, medio minuto cada grupo: que ninguna falle, y que el árbitro las encuentre iguales a Minecraft.
[ -z "${ESPECIES:-}" ] && mapfile -t TODAS < <(sed -n 's/^criatura|minecraft://p' "$R/mod/build/fabric/comandos.txt") || read -ra TODAS <<< "$ESPECIES"
hacer "gamemode creative"; hacer "fill -7 200 -7 7 203 7 glass outline"; hacer "fill -6 200 -6 6 203 6 air"; hacer "fill -6 199 -6 6 199 6 grass_block"; hacer "fill -6 199 -6 -2 199 -2 water"
for ((g = 0; g < ${#TODAS[@]}; g += 8)); do
  for ((k = g; k < g + 8 && k < ${#TODAS[@]}; k++)); do hacer "summon ${TODAS[k]} $((k % 4 * 3 - 4)) 200 $((k / 4 % 2 * 4 - 1))"; done
  sleep "${CADA_GRUPO:-15}"
  ver "siguen vivas: ${TODAS[*]:g:8}" 'data' "$(orden 'execute as @e[type=!player,type=!item] run data get entity @s Health')"
  hacer "kill @e[type=!player]"
done
hacer "gamemode survival"
