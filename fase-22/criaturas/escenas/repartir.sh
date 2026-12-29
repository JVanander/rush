# DropSpread: lo que suelta un jugador al morir cae junto, según la regla del mod.
repartido() { # la distancia, en horizontal, del objeto que quedó más lejos de donde murió
  orden "execute as @e[type=item] run data get entity @s Pos" | grep -oE '\[-?[0-9][^]]*d\]' | tr -d '[]d ' |
    awk -F, '{x = $1 - 0.5; z = $3 - 0.5; r = sqrt(x * x + z * z); if (r > m) m = r; n++} END {if (n < 8) print "faltan objetos " n + 0; else printf "%s %.2f\n", (m < 1.2 ? "juntos" : "regados"), m}'
}
morir() {
  hacer "kill @e[type=!player]"; hacer "clear @s"; ctl tp 0.5 200 0.5 > /dev/null
  for c in stone dirt oak_log cobblestone sand gravel glass oak_planks bricks andesite granite diorite; do hacer "give @s $c 64"; done; sleep 0.5
  hacer "kill @s"; sleep 0.3; ctl respawn > /dev/null; ctl wait-ready 30 > /dev/null; ctl tp 0.5 203 -6.5 > /dev/null; pasar 3
}
morir
ver "con la regla como viene, todo cae junto" '^juntos' "$(repartido)"
hacer "gamerule dropspread:drop_spread 1"; morir
ver "con la regla en 1 se riega como en Minecraft" '^regados' "$(repartido)"
hacer "gamerule dropspread:drop_spread 0.1"; hacer "kill @e[type=!player]"
