# Fase 7: animales y monstruos que piensan

**La pregunta:** hasta ahora, nuestras criaturas caían y chocaban, pero no decidían nada. ¿Puede un zombi de verdad perseguir, atacar y morir si sus datos y su mundo están en Rust?

**La respuesta:** sí, y no solo un zombi. Probamos **las 92 especies de Minecraft 26.3** que tienen vida, aparte del jugador (contando el soporte para armaduras, que técnicamente también la tiene). Se comportan igual que en Minecraft puro: comparamos entre 0,7 y 1,2 millones de números por prueba y no hubo ni uno distinto.

**Todavía no es Horizon**, y en la prueba **no hay jugadores**. Es un programa nuestro que guarda las cosas de forma parecida.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## Un ejemplo que se ve

Ponemos en un prado, de día, a un zombi con un aldeano a un lado y una vaca al otro. Nadie les dice qué hacer. Además hay un [mod de prueba](java/mod-granja/mod/granja/mixin/) que cambia dos cosas: **las vacas les tienen miedo a los zombis**, y **los zombis se curan al morder**.

Esto es lo que Rust lee en su propia memoria:

```
  tick | vida del zombi | ¿arde? | vida del aldeano | a qué distancia | distancia a la vaca
  0    | 20.0           | no     | 20.0             | 6.0             | 4.0
  20   | 20.0           | no     | 20.0             | 4.9             | 5.0
  40   | 19.0           | sí     | 20.0             | 5.9             | 6.9
  60   | 18.0           | sí     | 20.0             | 6.0             | 12.1
  80   | 17.0           | sí     | 20.0             | 4.7             | 16.4
  100  | 18.0           | sí     | 17.0             | 2.2             | 18.5
  120  | 17.0           | sí     | 16.0             | 3.9             | 18.9
  140  | 16.0           | sí     | 16.0             | 7.6             | 17.5
  160  | 14.0           | sí     | 16.0             | 8.9             | 16.2
  180  | 13.0           | sí     | 16.0             | 5.5             | 14.9
  200  | 12.0           | sí     | 16.0             | 4.8             | 15.8
```

- El zombi **arde**, porque en Minecraft los zombis se queman con el sol.
- **Persigue al aldeano** y lo golpea. En ese momento recupera vida: es el mod.
- **La vaca huye**, que también es cosa del mod. En Minecraft normal, las vacas ni miran a los zombis. Sin el mod la distancia también crece, porque el zombi se va detrás del aldeano, pero la vaca no sale corriendo:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-7-vaca-oscuro.svg">
  <img alt="Gráfica: con el mod, la vaca se aleja hasta 18,9 bloques del zombi en 6 segundos; sin el mod, hasta 12,9" src="../docs/graficas/fase-7-vaca-claro.svg">
</picture>

*Cómo leerla: es la distancia entre la vaca y el zombi. La línea azul es con el mod y la gris sin él. Veinte ticks son un segundo.*

## El problema

En Minecraft, los animales y monstruos solo piensan dentro de un **servidor**. Eso vale también cuando juegas solo: el juego lleva un servidor por dentro. Un zombi le pide al suyo la hora, la dificultad, las reglas de la partida, qué suelta cada criatura al morir…

La [fase 6](../fase-6/README.md) tenía un mundo de mentira, sin servidor. Y poner uno de verdad trae tres problemas nuevos:

1. Un servidor quiere **su propio mundo**: lo genera, lo guarda en disco y calcula la luz en otros hilos.
2. Sus criaturas **crean y quitan otras criaturas** a mitad del tick: una gallina pone un huevo, un esqueleto dispara, un golem mata a un zombi y caen objetos.
3. Las criaturas **se recuerdan entre sí**. Un lobo elige su presa en un tick y la sigue mirando durante cien más.

## Cómo lo resolvimos

```mermaid
flowchart TD
  S["Servidor de Minecraft<br/>reglas, hora, botines, inteligencia"] --> N{"¿Qué necesita?"}
  N -- "Un bloque" --> B["Se lo pregunta a Rust"]
  N -- "Quién está cerca" --> B
  N -- "Crear una flecha" --> C["Java la crea<br/>y le avisa a Rust"]
  N -- "Quitar un zombi muerto" --> D["Le avisa a Rust, que deja<br/>de mencionarlo enseguida"]
  B --> R[("Rust: bloques<br/>y criaturas")]
  C --> R
  D --> R
```

**1. Un servidor real, pero sin mundo.** Minecraft trae uno para sus propias pruebas automáticas. Lo arrancamos sin que abra ninguna partida ni escuche la red, y le damos un `ServerLevel` con dos piezas cambiadas: la que entrega los bloques y la que guarda las criaturas. Las dos le preguntan a Rust. **El servidor no avanza solo:** Rust decide cuándo y a quién le toca.

**2. Cada criatura tiene su lugar desde que nace.** Antes, Java preparaba a las criaturas en un espacio común, el *borrador*, y luego las pasaba a su sitio. Eso falla si una nace mientras se prepara otra. Ahora, lo primero que hace el constructor es pedir un lugar en el mostrador.

**3. El lugar se libera cuando Java la olvida, no cuando muere.** Si el lobo todavía recuerda a su presa muerta y ese lugar ya es de una vaca, el lobo leería los datos de la vaca. El recolector de basura de Java sabe exactamente cuándo nadie recuerda un objeto, así que le hacemos caso a él.

```mermaid
flowchart LR
  A["Nace:<br/>recibe un lugar"] --> B["Vive:<br/>Rust y Java<br/>lo comparten"]
  B --> C["Muere:<br/>Rust la borra,<br/>el lugar sigue ocupado"]
  C --> D["Nadie en Java<br/>la recuerda:<br/>lugar libre"]
```

**4. En cada tick se prestan todas.** En la fase 6 prestábamos solo las que hacían falta. Como ahora se recuerdan entre sí, una podría mirar datos viejos sin preguntar. Prestarlas todas es más simple y cuesta muy poco (abajo están los números).

**5. Rust avisa si cambia algo por su cuenta.** Java recuerda por dónde se puede caminar y qué altura tiene el terreno. Si Rust pone una pared, tiene que decirlo, o el golem intentará atravesarla.

## Qué comparten Rust y Java

De cada criatura, Rust tiene la vida, el daño, la muerte, la edad, cuánto le falta para crecer, si arde, cuánto ha caído, si toca el suelo, la posición, la velocidad, hacia dónde mira y su caja de choque.

**Lo demás sigue en Java:** a quién persigue, qué camino lleva, su inventario, sus efectos de poción. Funciona, pero Rust no puede ver ni guardar esas cosas.

## Cómo sabemos que está bien

Igual que en la fase 6, un **árbitro** repite toda la partida en otro proceso con Minecraft puro, sin Rust, y compara cada número hasta la última cifra. El árbitro guarda los bloques y las criaturas con las clases de Mojang.

La inteligencia tira dados todo el tiempo. Para que las dos partidas sean comparables, la prueba fija esos dados: cada turno empieza con una semilla conocida, igual en los dos lados. Es lo único que se cambia en el Minecraft del árbitro, además del mod.

| Prueba | Qué tiene | Resultado |
|---|---|---|
| Granja | 14 especies, 300 ticks, explosiones, con el mod | Idéntica |
| Granja sin el mod | Lo mismo | Idéntica |
| Con pocos lugares | Un mostrador tan chico que obliga a reutilizarlos | Idéntica |
| Todas las especies, dos veces | Las 92, incluidos el warden, el wither y el dragón | Idénticas |
| Los que escuchan | Muchos wardens, que persiguen por el sonido | Idéntica |
| Ocho errores puestos a propósito | Como olvidar un aviso o liberar un lugar antes de tiempo | Todos detectados |

En todas, Rust además mueve, empuja, hiere y quita criaturas, y cambia bloques entre ticks.

## Cuánto cuesta

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-7-costo-oscuro.svg">
  <img alt="Gráfica: el turno de una criatura tarda unos 24,6 microsegundos en Minecraft puro y 23,5 con los datos y el mundo en Rust" src="../docs/graficas/fase-7-costo-claro.svg">
</picture>

*Cómo leerla: es lo que tarda el turno de una criatura, con su inteligencia y el mod. Un µs es una millonésima de segundo.*

| | Minecraft puro | Datos y mundo en Rust |
|---|---|---|
| Turno de una criatura | 24,6 µs (de 22,1 a 27,2) | 23,5 µs (de 21,8 a 26,3) |
| Prestar una criatura | no hace falta | 44 ns |
| Recogerla | no hace falta | 93 ns |

- **La diferencia en el turno no se distingue del ruido.** No significa que con Rust sea más rápido.
- **Prestarlas todas cuesta alrededor del 0,6 %** de lo que tarda su turno.
- **Pensar es caro, y eso no cambia.** Doscientas criaturas ocupan unos 5 de los 50 milisegundos de un tick, estén donde estén sus datos. Es el precio de ejecutar Java, y la razón para usarlo solo en lo que algún mod cambió.

Son cinco corridas en un Ryzen 7 4700U con OpenJDK 25: sirven como orden de magnitud. Los dos lados hacen exactamente el mismo trabajo, en procesos separados, y se cuenta solo la segunda mitad de cada corrida, cuando Java ya se optimizó.

## Cómo correrlo

Necesitas lo mismo que en la [fase 2](../fase-2/README.md#cómo-correrlo): Linux, JDK 25, Rust y Minecraft 26.3 con Fabric.

```bash
bash build.sh
bash run.sh           # el ejemplo, la prueba y el árbitro
bash probar.sh        # seis pruebas a la vez, unos dos minutos y medio
bash run.sh --medir   # las mediciones, sin nada más corriendo
```

Otras opciones de `run.sh`: `--sin-mods`, `--todas`, `--solo wolf,sheep`, `--ticks N` y `--semilla N`.

## Lo que aprendimos

**El warden se quedaba sordo.** Fue el único error de la capa que encontró la prueba con todas las especies. El warden no ve: escucha pasos. Su "oído" está registrado en una zona del mundo y debe mudarse con él, pero nosotros no pasábamos ese aviso. Con vacas y zombis no se habría notado nunca.

**El árbitro también puede equivocarse.** De los primeros errores puestos a propósito, tres pasaron sin ser detectados. En dos casos la razón era que el árbitro usaba una pieza nuestra en vez de la de Mojang, así que se equivocaba igual que nosotros. Ahora usa la original, y también compara las alturas del terreno.

**Rust no puede tocar los datos a ciegas.** El shulker ignora los empujones: en su código, cambiarle la velocidad no hace nada. Si Rust se la escribe directamente en la memoria, se salta esa regla. Lo mismo pasa con la vida, que cada especie limita a un máximo. Quien conecte esto a Horizon tendrá que respetar esas reglas.

## Lo que todavía no cubre

- **Jugadores.** No hay ninguno, así que nadie probó que un zombi persiga a uno. Un jugador de Minecraft necesita una conexión de red y mucho más.
- **La luz.** Todo está a cielo abierto y a pleno día. En una cueva, un zombi se quemaría.
- **Lo que un bloque hace después.** Java puede pedir "dentro de 5 ticks, que corra el agua". Ese pedido hoy se pierde.
- **Bloques con datos dentro**, como un cofre, cuando los cambia Rust.
- **Guardar la partida.** Lo que vive solo en Java se perdería al cerrar.
- **El Horizon verdadero, varios hilos** a la vez y un mod real completo.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `../capa/java-juego/.../ServidorVacio.java` | Arranca el servidor de Minecraft sin ningún mundo |
| `../capa/java-juego/.../NivelServidor.java` | El mundo de servidor, con las dos piezas cambiadas. **Es la pieza principal de esta fase** |
| `../capa/java-juego/.../ChunksPropios.java` | Entrega los bloques sin disco, sin generar terreno y sin otros hilos |
| `../capa/java-juego/.../GestorRust.java` | Le avisa a Rust quién nace y quién se va |
| `../capa/java-juego/.../LuzFija.java` | La luz, por ahora siempre de día |
| `../capa/java/.../Nacimientos.java` | Reparte y recupera los lugares del mostrador |
| `rust-host/src/criaturas.rs` y `mundo.rs` | Las criaturas de Rust y sus respuestas |
| `rust-host/src/main.rs` | El ejemplo, la prueba al azar y las mediciones |
| `java/mundo/.../ServidorPuro.java` | El árbitro |
| `java/mundo/.../Azar.java` | Los dados repetibles de la prueba |
| `java/mod-granja/` | El mod de prueba |
