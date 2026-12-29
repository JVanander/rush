# HerdMentality: si le pegan a una, huye toda la manada.
# Hay seis testigos porque los animales también pasean solos, y uno asustado a veces no encuentra adónde correr.
# El reloj del juego se detiene y avanza un segundo y medio justo: si no, un equipo lento les da más tiempo de pasear.
sitio() { orden "data get entity @e[tag=t$1,limit=1] Pos" | grep -oE '[-0-9.]+d' | tr -d d | paste -sd' '; }
corren() { # cuántos de los seis se movieron: quiénes miran, y con qué fuerza se les pega a otras dos
  local n antes=() r=0
  hacer "kill @e[type=!player]"; for n in 1 2; do hacer "summon cow $n.5 200 3.5 {Silent:1b,NoAI:1b,Tags:[\"golpeada$n\"]}"; done
  for n in 0 1 2 3 4 5; do hacer "summon $1 $((n - 3)).5 200 $((n % 2 * 3 + 1)).5 {Silent:1b,Tags:[\"t$n\"]}"; done
  sleep 0.6; hacer "tick freeze"; for n in 0 1 2 3 4 5; do antes[n]=$(sitio $n); done
  for n in 1 2; do [ "$2" != 0 ] && hacer "damage @e[tag=golpeada$n,limit=1] $2 minecraft:player_attack by @s"; done
  hacer "tick step 30"; sleep 2
  for n in 0 1 2 3 4 5; do
    r=$((r + $(awk -v a="${antes[n]}" -v b="$(sitio $n)" 'BEGIN {split(a, p, " "); split(b, q, " "); print (sqrt((p[1]-q[1])^2 + (p[3]-q[3])^2) > 1)}')))
  done
  hacer "tick unfreeze"; echo $r
}
hacer "tp @s 0.5 200 -5.5 0 0"; hacer "time set midnight"
vacas=$(corren cow 1); muerta=$(corren cow 50); cerdos=$(corren pig 1); nada=$(corren cow 0)
echo "corren: $vacas vacas, $muerta si la matan, $cerdos cerdos, y $nada vacas sin golpe"
ver "le pegan a una vaca, y las demás huyen con ella" '^[3-6]$' "$vacas"
ver "si la matan de un golpe, también" '^[3-6]$' "$muerta"
ver "a los cerdos que lo ven no les importa" '^[0-2]$' "$cerdos"
ver "y sin golpe, nadie corre" '^[0-2]$' "$nada"
hacer "kill @e[type=!player]"
