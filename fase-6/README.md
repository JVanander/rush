# Fase 6: Java pregunta a mitad del tick

**La pregunta:** para mover una criatura, el código de Minecraft necesita saber qué bloques pisa y a quién tiene al lado. Si el mundo está en Rust, ¿de dónde saca Java esas respuestas?

**La respuesta:** se las pide a Rust en el momento. Funciona, y el resultado es idéntico al de Minecraft puro: comparamos unos 1,4 millones de números en cada prueba y no hubo ni uno distinto. En nuestras mediciones, el tick tarda más o menos lo mismo que con el mundo en Java.

**Todavía no es Horizon.** Es un programa nuestro que guarda las cosas de forma parecida.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## El problema

En la [fase 5](../fase-5/README.md), Rust le prestaba a Java los datos de una criatura antes de actualizarla. Eso alcanza si el código solo mira a esa criatura, y el mundo de la prueba estaba vacío.

En un mundo con cosas, una criatura pregunta mucho. En nuestra prueba, **cada una pregunta por unos 119 bloques en cada tick**: el que pisa, los que podrían frenarla, si está en agua, si toca miel… Rust no puede prestar todo eso por adelantado, porque no sabe qué va a preguntar.

## Cómo lo resolvimos

```mermaid
flowchart TD
  T["Java actualiza una criatura,<br/>con el mod"] --> P{"¿Necesita saber algo<br/>del mundo?"}
  P -- "¿Qué bloque hay aquí?" --> B["Rust contesta<br/>con un número"]
  P -- "¿Quién está cerca?" --> C["Rust contesta quiénes son<br/>y las presta en ese instante"]
  P -- "Cambia este bloque" --> A["Rust lo anota"]
  B --> T
  C --> T
  A --> T
  P -- "No, ya terminé" --> F["Rust recoge las criaturas<br/>y aplica los bloques anotados"]
```

**1. Los bloques se piden de uno en uno.** Minecraft guarda los bloques en cajas de 16×16×16, llamadas *secciones*. Pusimos en su lugar una sección que no guarda nada y le pregunta a Rust. Es el punto más profundo donde Minecraft lee un bloque, así que todo lo demás sigue siendo código de Mojang.

**2. Los cambios se anotan.** En Horizon, mientras una criatura se actualiza, [el mundo se puede leer pero no cambiar](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/crates/horizon-client/src/mobs.rs#L4015). Respetamos esa regla: si un mod rompe un bloque, Rust lo anota y lo aplica al final. Pero si alguien pregunta por ese bloque antes, Rust ya contesta con el cambio.

**3. Las criaturas cercanas se prestan al vuelo.** Una criatura puede empujar a otra que no tenía turno en Java. Rust la presta en el momento en que aparece en una respuesta, y después recoge lo que le haya pasado.

**4. La posición y la velocidad también viven en el mostrador.** Así, si una criatura se mueve y la siguiente pregunta quién está cerca, Rust contesta con la posición nueva.

## Un ejemplo que se ve

El [mod de prueba](java/mod-vecino/mod/vecino/mixin/VecinoMixin.java) hace dos cosas antes de cada tick: la criatura **se come el bloque de oro que tiene debajo** para recuperar vida, y **le da vida a la vecina** que tenga menos. Está escrito como cualquier mod de Fabric.

Ponemos dos criaturas sobre piedra, la primera parada en un bloque de oro. Esto es lo que Rust lee en su propia memoria:

```
  tick | bloque bajo la 1 | vida 1 | altura 1 | vida 2
  0    | gold_block       | 10     | 66.000   | 5
  1    | air              | 13.5   | 66.000   | 5.5
  2    | air              | 13     | 65.922   | 6
  3    | air              | 12.5   | 65.766   | 6.5
  8    | air              | 10     | 65.000   | 9
  16   | air              | 9.5    | 65.000   | 9.5
```

El oro desaparece, la criatura cae un bloque y las dos terminan con la misma vida. La segunda nunca tuvo turno: Java la encontró al preguntar.

## Cómo sabemos que está bien

Usamos un **árbitro**. Rust escribe en un archivo todo lo que pasó: dónde había cada bloque, qué criatura nació, a cuál empujó. Después, **otro proceso con Minecraft puro**, sin Rust y sin ninguna clase modificada por nosotros, repite lo mismo y compara cada número, hasta la última cifra.

| Comprobación | Resultado |
|---|---|
| Los 35 723 bloques y variantes de Minecraft 26.3 | Van de Rust a Java y vuelven sin confundirse |
| 300 ticks con unas 400 criaturas en un terreno con agua, lava, hielo, slime, miel, telarañas, escaleras, vallas… | Idénticos a Minecraft puro, con cuatro semillas |
| Lo mismo sin el mod | Idéntico |
| Rust mueve, empuja, cura, agrega y quita criaturas, y cambia bloques entre ticks | Idéntico |
| Seis errores puestos a propósito, como olvidar un bloque anotado | Todos detectados |

En la prueba con la semilla 1, Rust prestó criaturas al vuelo 13 372 veces.

## Cuánto cuesta

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-6-costo-oscuro.svg">
  <img alt="Gráfica: el tick de una criatura tarda unos 14,3 microsegundos en Minecraft puro y 14,1 con el mundo en Rust" src="../docs/graficas/fase-6-costo-claro.svg">
</picture>

*Cómo leerla: es lo que tarda una criatura en un tick completo, con el mod, en un mundo con 200. Un µs es una millonésima de segundo.*

| | Minecraft puro | Mundo en Rust |
|---|---|---|
| Tick de una criatura | 14,3 µs (de 11,5 a 15,2) | 14,1 µs (de 13,6 a 16,0) |
| Preguntar por un bloque | 26 ns (de 22 a 27) | 30 ns (de 29 a 33) |
| Buscar criaturas cercanas | 537 ns (de 437 a 550) | 595 ns (de 565 a 703) |
| Prestar una criatura y recogerla | no hace falta | unos 90 ns |

- **La diferencia en el tick no se distingue del ruido.** No significa que con Rust sea más rápido. Las corridas de Minecraft puro varían entre sí más que la diferencia entre los dos.
- **Cada pregunta cuesta un poco más**, alrededor de un 10 o 15 %.
- **Lo caro sigue siendo ejecutar Java.** Doscientas criaturas toman casi 3 de los 50 milisegundos de un tick, en Rust o en Java.

Son cinco corridas en un Ryzen 7 4700U con OpenJDK 25: sirven como orden de magnitud. Los dos mundos se miden en procesos separados.

## Cómo correrlo

Necesitas lo mismo que en la [fase 2](../fase-2/README.md#cómo-correrlo): Linux, JDK 25, Rust y Minecraft 26.3 con Fabric.

```bash
bash build.sh
bash run.sh           # la prueba y el árbitro, menos de medio minuto
bash probar.sh        # cinco pruebas al azar a la vez, poco más de un minuto
bash run.sh --medir   # las mediciones, sin nada más corriendo
```

Otras opciones de `run.sh`: `--sin-mods`, `--ticks N` y `--semilla N`.

## Lo que aprendimos

**El orden de las respuestas importa.** Si dos criaturas empujan a una tercera, el resultado depende de cuál empuja primero. Para ser idénticos a Minecraft, Rust tiene que contestar en el mismo orden: por zonas del mundo y, dentro de cada zona, por orden de llegada. No sabemos si Horizon usa ese orden.

**Buscar criaturas era lento por culpa nuestra.** La primera versión tardaba más del doble que Minecraft, porque buscaba cada criatura por su identidad en tablas lentas. Ahora usa directamente su lugar en el mostrador.

**Preguntar es viable.** Temíamos que cruzar de Java a Rust más de cien veces por criatura fuera demasiado caro. No lo es: Java permite llamar funciones muy cortas de Rust casi como si fueran suyas.

## Lo que todavía no cubre

- **Criaturas con inteligencia.** Las de la prueba caen, chocan, nadan y se empujan, pero no piensan. Los animales y monstruos de verdad exigen la clase de servidor completa de Minecraft (`ServerLevel`), que además se encarga del daño. Es lo más grande que falta.
- **Recordar una criatura de un tick a otro.** Si un mod guarda "mi objetivo es esa" y la usa después sin preguntar, leerá los datos de la última vez que se prestó.
- **Otras preguntas:** la luz, el clima, los cofres, los jugadores o la hora. Cada una necesita su respuesta.
- **Bloques con datos dentro**, como un cofre o un horno, colocados desde un mod.
- **Mods que leen los bloques por otro camino.** Si alguno abre la sección por dentro en vez de preguntarle, el programa se detiene con un error claro.
- **El Horizon verdadero, varios hilos** a la vez y un mod real completo.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `rust-host/src/bloques.rs` | Los bloques de Rust y los cambios anotados |
| `rust-host/src/criaturas.rs` | Las criaturas, lo que se presta de cada una y dónde buscarlas |
| `rust-host/src/mundo.rs` | Las respuestas de Rust. **Es la pieza principal de esta fase** |
| `rust-host/src/main.rs` | El ejemplo, la prueba al azar y las mediciones |
| `../capa/java/.../PreguntasRust.java` | Las preguntas, vistas desde Java |
| `../capa/java-juego/.../SeccionRust.java` | La sección de bloques que no guarda nada |
| `../capa/java-juego/.../CriaturasRust.java` | Responde "¿quién está cerca?" |
| `java/mundo/.../Guion.java` y `Arbitro.java` | El árbitro |
| `java/mod-vecino/` | El mod de prueba |
