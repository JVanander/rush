# SquidNoGlitch: un calamar con caída lenta cae despacio también fuera del agua. En Minecraft cae como una piedra.
altura() { orden "data get entity @e[type=squid,limit=1] Pos[1]"; }
hacer 'summon squid 0 226 0 {active_effects:[{id:"minecraft:slow_falling",duration:600}]}'; sleep 2.2
ver "dos segundos después sigue en el aire" 'Squid.*2(0[4-9]|[12][0-9])\.' "$(altura)"
hacer "kill @e[type=squid]"
# Y en el agua nada, sin salirse.
hacer "fill -5 200 -5 5 204 5 glass outline"; hacer "fill -4 200 -4 4 203 4 water"; hacer "summon squid 0 201.5 0"; sleep 4
lugar() { orden "data get entity @e[type=squid,limit=1] Pos"; }
a=$(lugar); sleep 2; b=$(lugar)
ver "en el agua se mueve" 'distinto' "$([ "$a" != "$b" ] && echo distinto || echo "igual: $a")"
ver "y no se sale" 'Squid.*\[-?[0-4]\.[0-9]*d, 20[0-3]\.[0-9]*d, -?[0-4]\.' "$b"
hacer "kill @e[type=!player]"; hacer "fill -5 200 -5 5 204 5 air"
