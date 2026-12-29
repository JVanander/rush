# Nuestro mod de prueba, «cartero»: cada forma en que un mod se manda mensajes y agrega comandos.
registro() { grep -a '\[cartero\]' "$SALIDA/$nombre.txt" | tail -n +"${1:-1}"; }
dice() { esperar 10 "$1" registro | tail -30; }
charla() { ctl chat-log 12; }
yo=$(dice '\] entra ' | sed -n 's/.*\] entra \([^,]*\),.*/\1/p' | head -1) # Horizon le inventa un nombre a quien juega sin cuenta
A_PROPOSITO='este mensaje siempre falla|cartero:roto' # el mod tropieza adrede: que se sepa, pero no es un fallo
escribir() { local a b; a=$(charla); ctl chat "$1" > /dev/null; for _ in $(seq 60); do b=$(charla); [ "$b" != "$a" ] && break; sleep 0.05; done; sleep 0.1; charla; } # hasta que conteste

ver "el servidor ve entrar al jugador, y puede escribirle desde el primer momento" "entra ${yo:-nadie}, le puedo escribir: true, juegan 1" "$(dice '\] entra ')"
ver "el cliente entra con el nombre verdadero, en un mundo, y puede escribirle al servidor" "el cliente entra como ${yo:-nadie}, puede escribir: true, hay mundo: true, en su hilo: true" "$(dice 'el cliente entra')"
ver "del servidor al cliente llega un texto, un número y un objeto con nombre" 'el cliente recibe "hola" con 3 Regalo, soy yo: true, en su hilo: true' "$(dice 'el cliente recibe "hola"')"
ver "del cliente al servidor, la respuesta" 'el servidor recibe "gracias" con 2 Regalo, en su hilo: true' "$(dice 'recibe "gracias"')"
hacer "cartero regalo"; sleep 1
ver "y lo que hizo el mod al recibirla llegó a la mochila" 'Regalo.*diamond|diamond.*Regalo' "$(orden 'data get entity @s Inventory')"
ver "lo que el mod mandó apenas entró no se perdió" 'recibe "apenas entro"' "$(dice 'apenas entro')"
ver "el mod le habla al jugador por el chat" 'te mandé un regalo' "$(charla)"
ver "los mods del cliente tienen sus tics, y saben la saturación que solo sabe el servidor" '40 tics del cliente, con el mixin true, en y=[0-9]+, saturación [0-9.]+ en pocos mensajes' "$(dice '40 tics')"
ver "el tic del jugador corre en el servidor" 'el tic del jugador corre' "$(dice 'el tic del jugador')"

ver "un comando de un mod contesta en el chat" "cartero a la orden, $yo" "$(escribir /cartero)"
ver "con números" 'suma 42' "$(escribir '/cartero suma 40 2')"
ver "un número que el mod no acepta" 'less than|not be|must' "$(escribir '/cartero suma 400 2')"
ver "uno que no existe" 'Incorrect|Unknown' "$(escribir '/cartero baila')"
ver "uno que falla a propósito dice por qué" 'esto falla a propósito' "$(escribir '/cartero falla')"
ver "un mod que revienta no tumba el juego" 'unexpected error|error' "$(escribir '/cartero revienta')"
ver "con un lugar relativo cambia el mundo" 'oro en' "$(escribir '/cartero bloque ~2 ~ ~')"
ver "y el bloque está ahí" 'gold_block' "$(ctl block 2 200 0)"
hacer "cartero dame emerald"; sleep 0.5
ver "con un objeto, lo mete en la mochila" 'emerald' "$(ctl inventory)"
ver "con el nombre de un jugador" "es $yo" "$(escribir "/cartero quien $yo")"
ver "sin trucos en el mundo, Minecraft no deja usar selectores" 'Selector not allowed' "$(escribir '/cartero quien @s')"
ver "con permiso, sí" "es $yo" "$(orden 'cartero quien @s')"
ver "el mod encuentra a los jugadores cercanos, y solo a esos" 'todos 1, mundo 1, cerca 1, lejos 0' "$(escribir '/cartero vecinos')"
ver "lo que pide permiso no lo puede cualquiera" 'cartero jefe<--' "$(escribir '/cartero jefe')"
ver "pero sí quien lo tiene" 'sí, jefe' "$(orden 'cartero jefe')"
ver "dentro de execute, corre desde otro lugar" 'oro en 5, 200, 0' "$(orden 'execute positioned 5 200 0 run cartero bloque ~ ~ ~')"
hacer "setblock 3 201 3 minecraft:command_block{Command:\"cartero bloque ~ ~1 ~\"}"; hacer "setblock 3 200 3 redstone_block"; sleep 0.7
ver "lo corre un bloque de comandos" 'gold_block' "$(ctl block 3 202 3)"

ver "un comando que contesta el cliente, sin pasar por el servidor" 'esto lo contesta el cliente' "$(escribir /micartero)"
ver "los comandos de siempre siguen en su lugar" 'ahora es|Set the time|time' "$(orden 'time set noon')"

ctl hold g 0.3 > /dev/null; ver "un mod se entera de una tecla, y de cuándo la sueltan" 'apretado: la G .*apretado: nada' "$(dice 'apretado: nada' | tr '\n' ' ')"

hacer "cartero pelota 40"
ver "un mensaje que va y viene 40 veces llega hasta el final" 'la pelota paró después de varios tics' "$(dice 'la pelota paró')"
hacer "cartero enorme"
suma=$(dice 'el servidor manda' | sed -n 's/.*suman //p' | tail -1)
ver "uno de 300 000 bytes llega entero al cliente" "el cliente recibe 300000 bytes, suman ${suma:-nada}" "$(dice 'el cliente recibe 300000')"
ver "y vuelve entero al servidor" "el servidor recibe 300000 bytes, suman ${suma:-nada}" "$(dice 'el servidor recibe 300000')"
hacer "cartero roto"
ver "uno que el mod no sabe escribir igual llega, como en una partida de un jugador" 'el que no se sabe escribir, con y=200' "$(dice 'no se sabe escribir')"
sleep 0.5
ver "y si el mod falla al recibirlo, lo demás sigue" 'cartero a la orden' "$(escribir /cartero)"

hacer "setblock 3 200 3 stone_button[face=floor,powered=true]"; sleep 0.6; antes=$(ctl block 3 200 3); hacer "cartero turno 3 200 3"
ver "un mod le programa un turno a un botón de Minecraft, y el botón se suelta" 'powered.{1,6}true.*powered.{1,6}false' "$(echo $antes $(esperar 3 'powered.{1,6}false' ctl block 3 200 3))"
hacer "fill 2 200 0 5 202 3 air"; hacer "clear @s"
