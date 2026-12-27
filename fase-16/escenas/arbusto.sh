# Thorny Bush Protection: con pantalones puestos, un arbusto de bayas no pincha. Igual te frena, como en Minecraft con el mod.
vida() { orden "data get entity @s Health" | grep -oE '[0-9.]+f' | tr -d f; }
lejos() { orden "data get entity @s Pos[2]" | grep -oE '[-0-9.]+d' | tr -d d; }
curar() { hacer "effect give @s instant_health 1 10 true"; sleep 0.4; hacer "effect clear @s"; }
cruzar() { ctl tp 6.5 200 -2.5 > /dev/null; ctl look 0 0 > /dev/null; sleep 0.6; ctl move forward 1.8 > /dev/null; sleep 0.3; }
hacer "gamerule natural_health_regeneration false"; hacer "fill 5 199 -4 7 199 12 grass_block"; hacer "fill 6 200 0 6 200 10 sweet_berry_bush[age=3]"
hacer "item replace entity @s armor.legs with air"; curar; cruzar; SIN=$(vida); Z1=$(lejos)
hacer "item replace entity @s armor.legs with leather_leggings"; curar; cruzar; CON=$(vida); Z2=$(lejos)
echo "         sin pantalones quedó con $SIN de vida y llegó a $Z1; con pantalones, con $CON y a $Z2"
ver "sin pantalones, pincha" 'si' "$(awk "BEGIN{print ($SIN < 20) ? \"si\" : \"no\"}")"
ver "con pantalones, no pincha" 'si' "$(awk "BEGIN{print ($CON == 20) ? \"si\" : \"no\"}")"
ver "pero sí frena, como en Minecraft" 'si' "$(awk -v a="$Z1" -v b="$Z2" 'BEGIN{print (b - a < 1 && a - b < 1) ? "si" : "no"}')"
hacer "item replace entity @s armor.legs with air"; hacer "fill 6 200 0 6 200 10 air"; hacer "fill 5 199 -4 7 199 12 stone"; hacer "gamerule natural_health_regeneration true"; ctl tp 0.5 200 0.5 > /dev/null
