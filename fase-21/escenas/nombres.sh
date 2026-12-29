# El nombre que puso un mod se guarda con el mundo, y al abrirlo otra vez no le pone otro.
hacer "tp @s 0.5 200 0.5 0 0"; hacer "summon villager 0 200 3 {NoAI:1b,PersistenceRequired:1b,Silent:1b}"; sleep 1
antes=$(orden "data get entity @e[type=villager,limit=1] CustomName" | grep -oE 'data: .*')
ver "tiene nombre" '[A-Z][a-z]+' "$antes"
ctl save > /dev/null; cerrar; mv "$SALIDA/$nombre.guion" "$SALIDA/$nombre-1.guion"; abrir "$nombre" 2; sleep 2
despues=$(orden "data get entity @e[type=villager,limit=1] CustomName")
ver "al volver a abrir el mundo se llama igual" "^bien\$" "$([ "$antes" = "$(grep -oE 'data: .*' <<< "$despues")" ] && echo bien || echo "antes, $antes; después, $despues")"
ver "y sigue siendo uno solo" '1' "$(orden "execute if entity @e[type=villager]" | grep -oE '[0-9]+' | tail -1)"
cerrar; mv "$SALIDA/$nombre.guion" "$SALIDA/$nombre-2.guion"; mv "$SALIDA/$nombre-1.guion" "$SALIDA/$nombre.guion"; JUEGO=""
