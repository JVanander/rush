# Una vaca corre en Java mientras cambian miles de bloques a su alrededor, y sigue viva para comer trigo.
hacer "summon cow 3 200 3"; hacer "summon cow -3 200 3"; hacer "give @s wheat 4"; sleep 1.5
ver "las vacas corren en Java" 'estas especies ejecutan el código de Minecraft: .*cow' "$(cat "$SALIDA/$nombre.txt")"
for b in dirt stone; do hacer "fill -15 190 -15 15 196 15 $b"; sleep 0.4; done; sleep 1
ver "aguanta 13 000 bloques cambiados de golpe" '!demasiados|se apaga|panick' "$(grep -a '^.rush' "$SALIDA/$nombre.txt")"
# Un pasto amplio, para que no se caigan. Y cerca: el trigo solo atrae a menos de 10 bloques.
hacer "fill -15 197 -15 15 199 15 grass_block"; hacer "tp @e[type=cow] 3 200 3"
hacer "kill @e[type=item]"; ctl tp -2 200 -2 > /dev/null; ctl select minecraft:wheat > /dev/null
lejos() { ctl entities 24 minecraft:cow | grep -oE '"distance":[0-9]+' | cut -d: -f2 | sort -n | head -1; }
ver "y las vacas siguen a quien tiene trigo" '^[0-3]$' "$(esperar 12 '^[0-3]$' lejos)"
hacer "kill @e[type=cow]"
