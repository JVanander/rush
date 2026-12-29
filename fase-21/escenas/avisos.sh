# Quién está y quién lo ve. El mod Avisador (../mod-avisador) escribe cada aviso que le da Fabric; aquí se cuentan, criatura por criatura.
A_PROPOSITO='avisador'
hacer "tp @s 0.5 200 0.5 0 0"
veces() { grep -acE "\[avisador\] $1 $2( |$)" "$SALIDA/$nombre.txt"; } # veces AVISO UUID
cual() { orden "data get entity @e[type=$1,sort=nearest,limit=1] UUID" | python3 -c 'import re,sys,uuid; n=[int(x)&0xffffffff for x in re.findall(r"-?\d+",sys.stdin.read().split("I;")[1])[:4]]; print(uuid.UUID(int=sum(v<<(96-32*i) for i,v in enumerate(n))))'; }

declare -A U
# El aldeano lo mueve Horizon; la vaca y el zombi pueden ser de Java; el bote y la pintura no están vivos.
for t in villager cow zombie oak_boat item armor_stand; do
  case $t in item) hacer "summon item 2.5 200 -2.5 {Item:{id:diamond,count:1},PickupDelay:32767}" ;; oak_boat) hacer "summon oak_boat -3.5 200 -3.5" ;; armor_stand) hacer "summon armor_stand 3.5 200 3.5" ;;
    *) hacer "summon $t 0 200 3 {NoAI:1b,PersistenceRequired:1b,Silent:1b}" ;; esac
  sleep 0.5; U[$t]=$(cual $t)
done
sleep 0.6
for t in "${!U[@]}"; do ver "$t: avisa una sola vez que apareció" '^1$' "$(veces aparece "${U[$t]}")"; ver "$t: y una sola vez que el jugador lo ve" '^1$' "$(veces ve "${U[$t]}")"; done
ver "un mod puede preguntar quién lo está viendo" "lo ven 1" "$(grep -aE "\[avisador\] aparece ${U[villager]}" "$SALIDA/$nombre.txt")"

# Lejos y de vuelta. Mientras tanto se descargan con su pedazo de mundo, o solo se dejan de ver: las dos valen, como en Minecraft.
hacer "gamemode creative"; ctl tp 400.5 200 0.5 > /dev/null; sleep 3; hacer "tp @s 0.5 200 0.5 0 0"; sleep 3; hacer "gamemode survival" # allá no hay suelo
for t in villager cow zombie; do
  ver "$t: al alejarse deja de verlo" '^1$' "$(veces pierde "${U[$t]}")"
  ver "$t: y al volver lo ve otra vez" '^2$' "$(veces ve "${U[$t]}")"
  ver "$t: entra tantas veces como sale, más una" '^1$' "$(($(veces aparece "${U[$t]}") - $(veces sale "${U[$t]}")))"
done

# Morir: sale una vez, con su razón, y nadie la ve ya.
antes=$(veces sale "${U[villager]}")
hacer "kill @e[type=villager]"; sleep 2.5 # el cuerpo tarda un segundo en desaparecer
ver "al morir avisa que se fue, y que lo mataron" 'KILLED' "$(grep -aE "\[avisador\] sale ${U[villager]}" "$SALIDA/$nombre.txt" | tail -1)"
ver "una sola vez" "^$((antes + 1))\$" "$(veces sale "${U[villager]}")"
hacer "tp @e[type=item] 0.5 200 0.5"; hacer "data merge entity @e[type=item,limit=1] {PickupDelay:0s}"; sleep 2.5
ver "lo que recoges también se va" 'DISCARDED' "$(grep -aE "\[avisador\] sale ${U[item]}" "$SALIDA/$nombre.txt" | tail -1)"
ver "el jugador también aparece en el mundo" 'player' "$(grep -aE '\[avisador\] aparece' "$SALIDA/$nombre.txt" | grep -a 'player' | tail -1)"
hacer "kill @e[type=!player]"; hacer "clear @s"
