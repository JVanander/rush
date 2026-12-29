# Fase 22: los mods cambian lo que se ve y las pantallas

**La pregunta:** cuando un mod le pone un botón al cofre, tiñe de verde a una vaca enferma o cambia la niebla, ¿se ve? Todo eso lo dibuja Horizon, que no sabe nada de los mods.

**La respuesta:** ahora sí. Java hace el dibujo por detrás, sin mostrarlo, y rush se queda solo con lo que un mod cambió. Eso se lo pasa a Horizon.

![Un cofre abierto en Horizon, con los ítems ya ordenados y seis botones a la derecha](cofre-despues.png)

*ClientSort en Horizon: los botones de la derecha son del mod. Uno acaba de juntar y ordenar lo que había en el cofre.*

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué se nota](#qué-se-nota-al-jugar) · [cómo funciona](#cómo-funciona) · [pruebas](#cómo-sabemos-que-está-bien) · [cuánto avanzamos](#cuánto-avanzamos) · [errores](#errores-que-aparecieron) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué se nota al jugar

| Mod | Qué hace |
|---|---|
| **ClientSort** | Agrega botones a los cofres y a la mochila, para ordenarlos |
| **Villager Names** | La pantalla de comercio dice cómo se llama el aldeano |
| **Animal Weights** | Un animal enfermo se ve verde |
| **Stormie's Spiders** | La araña que trepa se acuesta sobre la pared, en vez de subir de pie |
| **Penchant** | Cambia lo que se lee al pasar el ratón sobre un objeto encantado |
| **Doors Closed** | Los aldeanos cierran las puertas al pasar |
| **DropSpread** | Al morir, tus cosas caen juntas y no regadas |

![Dos vacas en Horizon: la de la izquierda está teñida de verde](vacas.png)

*Animal Weights en Horizon: la vaca de la izquierda está enferma.*

![La pantalla de comercio de un aldeano, con el título «Alfonso - Apprentice»](comercio.png)

*Villager Names: este aldeano se llama Alfonso, y ahora lo dice su pantalla. El botón de la derecha es de ClientSort.*

![Una araña acostada sobre un muro de ladrillos, vista desde atrás](arana.png)

*Stormie's Spiders: la araña trepa con las patas en la pared.*

Ninguno tiene código hecho para él. Lo mismo les sirve a los demás mods que cambien una pantalla, una criatura, la niebla, la cámara, las manos, el contorno de los bloques o los sonidos.

## Cómo funciona

### Las pantallas

Cuando abres un cofre, la pantalla la dibuja Horizon. Detrás, sin que la veas, se abre la misma pantalla en Java, con los mismos ítems:

```mermaid
flowchart LR
  H["Horizon<br/>dibuja el cofre"] --> P["Lo que ves"]
  J["Java abre el mismo<br/>cofre, sin mostrarlo"] --> S{"¿Quién dibujó<br/>cada cosa?"}
  S -- "Minecraft" --> N["Se descarta:<br/>ya está dibujado"]
  S -- "un mod" --> P
  P -- "clic en un botón<br/>del mod" --> J
```

Si haces clic en algo que puso un mod, el clic le llega a la pantalla de Java. Lo que ella mueva se repite en el cofre de verdad, con las mismas reglas que un clic tuyo.

### Las criaturas

Una vez por tick, Java prepara el dibujo de las criaturas que hay cerca, sin dibujarlas. Si el color o la postura no son los de Minecraft, es que los cambió un mod, y Horizon los usa en cada cuadro. Si ningún mod cambia ese dibujo, no se pregunta nunca.

### Lo demás que se ve y se oye

La niebla, la cámara, las manos, el contorno del bloque que miras y los sonidos los sigue haciendo Horizon. Justo antes, corre lo que los mods agregaron a esa parte, con los mismos datos, y usa la respuesta: otro color, otro tamaño, o nada.

### Otras tres piezas

- **El texto de los objetos.** Si un mod cambió cómo se arma, lo arma Minecraft entero, con el cambio puesto.
- **`/reload`.** Los mods ya se enteran de que se recargaron los datos.
- **Puertas y objetos que caen.** Los mods pueden cambiar cuándo una criatura cierra una puerta, y hacia dónde vuela lo que suelta un jugador al morir.

## Cómo sabemos que está bien

La última ronda completa, con 104 mods a la vez, dio 408 comprobaciones bien y 3 mal, de 411. Una era un error del árbitro y las otras dos, de las pruebas: están [abajo](#errores-que-aparecieron). Las corregimos y repetimos enteras las dos fases donde salieron, la 15 y la 18: 39 bien y ninguna mal. No repetimos la ronda entera después de eso.

- **Un mod testigo,** [Mirador](mod-mirador), cambia algo distinto según lo que tengas en la mano: la niebla con redstone, la inclinación de la cámara con un reloj, el tamaño de la mano con un bloque de esmeralda. Con lo demás en la mano no hace nada, y se comprueba que así sea.
- **Hacer clic de verdad.** La prueba abre un cofre con la ventana del juego, pulsa el botón de ClientSort y mira el cofre del servidor: de cinco montones quedan tres, y siguen estando los 24 ítems.
- **Los controles.** Cada pieza se puede apagar. Al apagarla, su prueba tiene que fallar, y así fue en las cinco.
- **El árbitro** repitió en Minecraft puro lo que hicieron los mods con los bloques, los objetos y las criaturas. En los bloques, los objetos y los golpes comparó unos 33 millones de datos en esa ronda, todos iguales.

## Cuánto avanzamos

La [prueba automática](../fase-14/README.md) juega los mods en Minecraft y en Horizon, y cuenta qué cambios de cada uno corren. Son los mismos 88 mods de la fase anterior:

| | [Fase 21](../fase-21/README.md) | Ahora |
|---|---:|---:|
| Cambios que corren | 400 de 630 | **444 de 628** |
| Mods a los que les corren todos sus cambios | 24 | **28** |
| Mods a los que les corre una parte | 19 | 18 |
| Mods a los que no les corre ninguno | 4 | **1** |

El total cambia un poco de una medición a otra, según lo que pase en la partida. Lo que falta está sobre todo en las librerías que usan muchos mods, como Architectury, Collective, Puzzles Lib y Balm.

## Errores que aparecieron

- **La mochila no abría en Java.** La pantalla de los efectos pregunta por el jugador, y el que le dábamos estaba a medio armar: sin permisos, sin habilidades y sin efectos. Ahora hereda todo del jugador de verdad.
- **El gólem de hierro fallaba al dibujarse por detrás.** Su dibujante cambia cosas del gólem mientras lo dibuja. Ahora trabaja sin tocar la criatura.
- **Una regla que nunca cambiamos.** La prueba de DropSpread ponía la regla del mod en otro valor, y una vez salió bien. Pero el juego la rechaza, porque Horizon no la conoce. Lo más probable es que esa vez contara objetos que habían quedado lejos. Quitamos esa comprobación, y está [abajo](#lo-que-todavía-no-cubre) como pendiente.
- **Un control que no apagaba nada.** Al repetirlo vimos que DropSpread seguía funcionando sin su cambio. El control salía bien porque fallaba otra escena. Ahora se exige que falle cada una.
- **Un mod que se topaba con Fabric.** Al marcar el contorno de un bloque corríamos también el cambio propio de Fabric API, que espera cosas que Horizon no tiene. Ahora solo corren los de los mods.
- **Dos árboles que se tocaban.** El árbitro mira 4 bloques alrededor de cada brote. Una acacia y un cerezo crecían a 7 bloques, y sus copas se cruzaban donde él no ve. En la prueba ahora crecen a 16.
- **La mesa de encantar no abría en Java.** Le faltaban los modelos de fábrica, con los que arma su libro. Nadie se había enterado, porque la prueba no miraba ese aviso. Ahora, si una pantalla no abre para los mods, la ronda falla. Y al abrir apareció otro: ese libro lo arma la tarjeta gráfica, que del lado de Java no existe, y la pantalla fallaba en cada cuadro. Ahora se deja a Horizon, que ya lo pinta.
- **Elegir un encantamiento no hacía nada.** Con un mod que agrega botones a las ventanas, rush creía que las tres opciones de la mesa también eran de un mod, y se quedaba con el clic. Lo mismo podía pasar con las listas del telar y del cortapiedras, y con el cuadro de texto del yunque. Ahora reconoce lo que es de la ventana del juego, y la prueba de las 26 ventanas falla si vuelve a confundirse.
- **El faro perdía un letrero.** Lo primero que escribe esa ventana no es su título, y rush creía que un mod se lo había cambiado. Salió al abrir de una vez las 26 ventanas de Minecraft, una prueba nueva que no necesita el juego (`pantallas/sin-juego.sh`).
- **Un gato junto al agua.** Animal Weights da más botín si hay agua cerca, y la busca a 6 bloques. El árbitro no sabía que había un charco, y creyó que el botín estaba mal. Ahora se anotan los bloques que un mod mira alrededor de una criatura.
- **Un aldeano que se queda pensando.** A veces se detenía justo después de la última puerta, antes de cerrarla, y la prueba miraba en ese instante. Lo seguimos segundo a segundo en seis viajes: la cierra al dar el paso siguiente. Ahora la prueba lo espera, y sigue exigiendo las cuatro puertas cerradas.
- **Dos efectos en otro orden.** Un zombi tenía hambre y congelación a la vez, y el árbitro creyó que había salido distinto. Eran los mismos efectos con los mismos valores: Minecraft los guarda sin orden fijo, y la lista cambia en cada arranque, también sin rush. Ahora el árbitro ordena solo esa lista. Si se altera a propósito la duración, el efecto u otro dato, sigue fallando.
- **Dos pruebas que dependían de la suerte.** Una vez el juego no tomó el clic del palo, y pareció que un palo no empujaba. Ahora la prueba lo repite si la vaca sigue entera, y lo dice. En la otra, tres cerdos se pusieron a pasear y pareció que huían. Ahora el juego se detiene y avanza un segundo y medio justo.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo), y los mods armados con [`mod/build.sh`](../mod/README.md): los siete de la tabla de arriba y los que ellos pidan. Los dos mods de prueba se arman aparte:

```bash
bash fase-22/mod-mirador/build.sh fabric-api.jar           # el testigo
bash fase-22/encantos/mod-prueba/build.sh fabric-api.jar   # el que cuenta los /reload
bash probar.sh 22                                          # todas las pruebas de esta fase
bash fase-22/probar.sh vista                               # una sola pieza
CONTROL=1 bash fase-22/probar.sh                           # sin los cambios: todo tiene que fallar
bash fase-22/fotos.sh                                      # las vacas y la araña
```

## Lo que todavía no cubre

- **Instalar rush desde cero.** Horizon retiró de su lista la versión que usamos. [Qué pasó y qué sigue](../docs/ruta.md#versiones-congeladas).
- **Dibujos propios en medio del mundo.** Un mod puede cambiar la niebla, la mano o el contorno. Pero si en esos mismos métodos dibuja algo suyo, no se ve.
- **Las reglas de juego de los mods.** Horizon no las conoce, así que `/gamerule` las rechaza. El mod usa el valor con que nació: en DropSpread, todo junto.
- **Lo que un mod cambia a través de otro.** Player Animation Library y Sound Physics Remastered cambian las manos y el sonido de una forma que aún no corremos.
- **Los textos de algunas teclas** salen con su nombre interno, como en el aviso de Penchant.
- **`/reload` avisa una vez.** El «empieza» y el «terminó» les llegan juntos a los mods, cuando ya terminó.
- **Casi todo, solo en la superficie.** En el Nether y el End estas piezas no corren.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`Espejo.java`](../capa/java-pantalla/horizon/pantalla/Espejo.java) · [`espejo.rs`](../mod/rush/src/espejo.rs) | La pantalla que se abre por detrás, y los clics |
| [`Criaturas.java`](../capa/java-pantalla/horizon/pantalla/Criaturas.java) · [`Cuerpos.java`](../capa/java-juego/horizon/juego/Cuerpos.java) · [`cuerpos.rs`](../mod/rush/src/cuerpos.rs) | El color y la postura de las criaturas |
| [`Mirada.java`](../capa/java-cliente/horizon/juego/Mirada.java) · [`mirada.rs`](../mod/rush/src/mirada.rs) | La niebla, la cámara, las manos, el contorno y los sonidos |
| [`GloboEntero.java`](../capa/java-pantalla/horizon/pantalla/GloboEntero.java) | El texto de los objetos |
| [`Recarga.java`](../capa/java-juego/horizon/juego/Recarga.java) | El aviso de `/reload` |
| [`Puertas.java`](../capa/java-juego/horizon/juego/Puertas.java) · [`puertas.rs`](../mod/rush/src/puertas.rs) | Cuándo se cierra una puerta |
| [`mod-mirador/`](mod-mirador) · [`encantos/mod-prueba/`](encantos/mod-prueba) | Los mods de prueba |
| [`escenas/`](escenas) · [`pantallas/`](pantallas) · [`encantos/`](encantos) · [`fotos.sh`](fotos.sh) | Las pruebas y las imágenes |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código.
