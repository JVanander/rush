# La lluvia que suena según dónde cae (CoolRain), y los barcos que se recogen agachado y aguantan más (Seaworthy Boats).
hacer "tp @s 0.5 200 0.5 0 0"; hacer "gamemode survival"; hacer "clear @s"
hacer "fill -7 199 -7 7 199 7 copper_block"; hacer "weather rain 600"; sleep 6
ver "la lluvia que cae en metal suena a metal" 'coolrain:' "$(grep -a 'suena por un mod' "$SALIDA/$nombre.txt" | sort | uniq -c)"
hacer "weather clear"; hacer "fill -7 199 -7 7 199 7 stone"

hacer "summon oak_boat 0.5 200 2.5"; sleep 0.5; ctl look-at 0.5 200.3 2.5 > /dev/null
( ctl hold shift 1 > /dev/null ) & sleep 0.4; ctl use-item > /dev/null; wait $!; sleep 0.5
ver "agachado, el bote se recoge con la mano vacía" 'Found 1 matching' "$(orden "clear @s oak_boat 0")"
ver "y ya no está en el suelo" '!passed' "$(orden "execute if entity @e[type=oak_boat]")"
hacer "clear @s"; hacer "gamemode creative"
ver "ningún mod se quejó con la lluvia ni con los barcos" '!un mod quiso|un mod falla' "$(grep -aE 'un mod quiso|un mod falla' "$SALIDA/$nombre.txt" | sort -u | cut -c1-260)"
