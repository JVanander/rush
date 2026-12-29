# DropSpread: lo que suelta un jugador al morir cae junto. Sin el cambio, se riega como en Minecraft.
repartido() { # la distancia, en horizontal, del objeto que quedó más lejos de donde murió. Lo que haya a más de 32 bloques no salió de él
  orden "execute positioned 0.5 200 0.5 as @e[type=item,distance=..32] run data get entity @s Pos" | grep -oE '\[-?[0-9][^]]*d\]' | tr -d '[]d ' |
    awk -F, '{x = $1 - 0.5; z = $3 - 0.5; r = sqrt(x * x + z * z); if (r > m) m = r; n++} END {if (n < 8) print "faltan objetos " n + 0; else printf "%s %.2f\n", (m < 1.2 ? "juntos" : "regados"), m}'
}
morir() {
  hacer "kill @e[type=!player]"; pasar 2; hacer "kill @e[type=item]" # lo que soltaron los animales que había lejos no cuenta
  hacer "clear @s"; hacer "tp @s 0.5 200 0.5 0 0"
  esperar 5 '\[0\.5[0-9]*d, 200\.[0-9]+d, 0\.5' orden "data get entity @s Pos" > /dev/null # si muere antes de llegar, sus cosas caen en otro lado
  for c in stone dirt oak_log cobblestone sand gravel glass oak_planks bricks andesite granite diorite; do hacer "give @s $c 64"; done; sleep 0.5
  hacer "kill @s"; sleep 0.3; ctl respawn > /dev/null; ctl wait-ready 30 > /dev/null; ctl tp 0.5 203 -6.5 > /dev/null; pasar 3
}
morir
ver "todo lo que soltó cae junto" '^juntos' "$(repartido)"
hacer "kill @e[type=!player]"
