# Herd Mentality: si uno golpea a una vaca, huye toda la manada. En Minecraft las demás ni se enteran.
for x in -3 0 3; do hacer "summon cow $x 200 5 {Tags:[\"otra\",\"x$x\"]}"; done; hacer "summon cow 0 200 2"; sleep 0.5
lugar() { orden "data get entity @e[type=cow,tag=x$1,limit=1] Pos" | grep -oE '\[-?[0-9].*d\]'; }
antes=("$(lugar -3)" "$(lugar 0)" "$(lugar 3)")
# Cada golpe avisa a las demás, pero una sola huye si encuentra a dónde: en una plataforma tan chica, a veces no. Por eso se insiste.
for _ in 1 2 3 4 5 6 7 8; do
  hacer "damage @e[type=cow,tag=!otra,limit=1] 1 minecraft:player_attack by @s"; hacer "effect give @e[type=cow,tag=!otra] instant_health 1 0"; sleep 0.8; i=0; movidas=0
  for x in -3 0 3; do
    a=${antes[i++]}; b=$(lugar $x); [ "$(awk -v a="$a" -v b="$b" 'BEGIN{gsub(/[][d]/,"",a);gsub(/[][d]/,"",b);split(a,p,", ");split(b,q,", ");print ((p[1]-q[1])^2+(p[3]-q[3])^2 > 2)}')" = 0 ] || movidas=$((movidas + 1))
  done
  [ $movidas -lt 2 ] || break
done
ver "huyen también las que nadie tocó" 'movidas: [23]' "movidas: $movidas de 3, antes ${antes[*]}"
hacer "kill @e[type=!player]"
