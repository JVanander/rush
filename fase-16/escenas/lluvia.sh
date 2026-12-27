# Crops Love Rain: bajo la lluvia los cultivos crecen más rápido. Dos campos iguales, uno al aire libre y otro con techo de vidrio.
hacer "gamerule random_tick_speed 0"; hacer "gamerule advance_weather false"; hacer "weather rain"; hacer "time set noon"
for x in 4 28; do
  hacer "fill $x 199 -4 $((x + 16)) 199 4 farmland[moisture=7]"; hacer "fill $x 199 0 $((x + 16)) 199 0 water"
  hacer "fill $x 200 -4 $((x + 16)) 200 4 wheat"; hacer "fill $x 200 0 $((x + 16)) 200 0 air"
done
hacer "fill 27 204 -5 45 204 5 glass"
edad() { # edad X: cuánto creció cada planta, en centésimas. Cuenta las de cada edad, y las va quitando
  local suma=0 n total=0 a
  for a in 0 1 2 3 4 5 6 7; do
    n=$(orden "fill $1 200 -4 $(($1 + 16)) 200 4 air replace wheat[age=$a]" | grep -oE 'filled [0-9]+' | grep -oE '[0-9]+'); suma=$((suma + a * ${n:-0})); total=$((total + ${n:-0}))
  done
  echo "$((suma * 100 / (total ? total : 1))) $total"
}
sleep 1; hacer "gamerule random_tick_speed 300"; sleep 9; hacer "gamerule random_tick_speed 0"
read -r MOJADO N1 <<< "$(edad 4)"; read -r SECO N2 <<< "$(edad 28)"
echo "         con lluvia, $N1 plantas crecieron $MOJADO centésimas de etapa en promedio; con techo, $N2 crecieron $SECO"
ver "las dos parcelas crecieron" "si" "$([ "$SECO" -gt 40 ] && echo si || echo no)"
ver "con lluvia creció más" "si" "$([ "$MOJADO" -gt $((SECO * 125 / 100)) ] && echo si || echo no)"
hacer "weather clear"; hacer "gamerule random_tick_speed 3"; for x in 4 28; do hacer "fill $x 199 -5 $((x + 17)) 204 5 air"; done
hacer "kill @e[type=item]"
