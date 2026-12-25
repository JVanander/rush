# Fase 5: prestarle los datos a Java

**La pregunta:** Horizon guarda sus datos de una forma que Java no puede leer directamente ([por qué](../docs/horizon.md)). ¿Sirve prestarle a Java una copia, y cuánto cuesta?

**La respuesta:** sí sirve, y cuesta poco. Los mods de las fases 2 y 4 funcionaron con datos guardados al estilo de Horizon. Prestar los cinco datos de una criatura y recoger los cambios cuesta cerca del 2 % de lo que tarda esa criatura en actualizarse.

**Todavía no es Horizon.** Es un programa nuestro que guarda las cosas con las mismas dificultades.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## La idea: un mostrador

Hasta la fase 4, los datos vivían siempre en un lugar fijo que Rust y Java compartían. En Horizon eso no es posible: las criaturas cambian de sitio en la memoria y los ítems se guardan de otra manera.

Ahora ese lugar fijo es como el mostrador de una tienda. Nada vive ahí: Rust deja los datos, Java trabaja con ellos y Rust recoge el resultado.

```mermaid
flowchart TD
  H["Los datos de verdad,<br/>guardados como en Horizon"]
  H -- "1. Rust presta una copia" --> M["El mostrador"]
  M <-- "2. Java ejecuta Minecraft con el mod" --> J["Criaturas y barriles<br/>de Java"]
  M -- "3. Rust recoge lo que cambió" --> H
```

El código de Java que ya teníamos casi no cambió: para él, el mostrador es la misma memoria de antes.

## Las dificultades y cómo se resuelven

| En Horizon… | Qué hacemos |
|---|---|
| **Las criaturas se mueven en memoria** cuando otra desaparece | Cada una tiene un lugar propio en el mostrador, que se busca por su número de identidad y no por dónde está guardada |
| **Rust ordena los datos como quiere** | Los copiamos uno por uno, por su nombre. El orden deja de importar |
| **Un ítem es un texto**, como `minecraft:dirt` | Al empezar pedimos a Minecraft su lista de ítems, y traducimos entre texto y número |
| **Rust entiende el nombre y los encantamientos** | Los traducimos al mismo formato de texto que usa Minecraft para guardarlos |
| **El desgaste se guarda aparte** | Se separa al recoger y se vuelve a juntar al prestar |

Traducir los detalles de un ítem es lo más lento, así que se evita. Rust recuerda en qué quedaron de acuerdo él y Java la última vez, y **solo toca las casillas que cambiaron**. En la prueba de la tolva, durante 120 ticks, hizo falta traducir 3 veces.

## Qué se comprueba

| Comprobación | Resultado |
|---|---|
| El mod de la fase 2 quita vida a una criatura guardada al estilo de Horizon | De 6 a 2 en 8 ticks, igual que antes |
| Unas 200 criaturas o más, durante 300 ticks, mientras nacen, mueren y Rust las golpea | Siempre iguales a otras que no se prestan. En una corrida cambiaron de sitio 30 780 veces |
| El mod de la fase 4 funde el hierro en la tolva | Igual, tick a tick, que una tolva toda en Java |
| Rust lee el nombre de la espada | Ve `Excalibur`. Antes solo veía un número de ficha |
| Rust cambia el nombre a `Tizona` y le pone 7 de desgaste | Java lo respeta y la tolva la baja tal cual |
| 200 000 operaciones al azar de Java y unas 2500 de Rust | Siempre igual a un inventario normal, con cuatro semillas distintas |

También pusimos cuatro errores a propósito en el código que presta y recoge, por ejemplo olvidar avisar que una casilla cambió. La prueba detectó los cuatro.

## Cuánto cuesta

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-5-costo-oscuro.svg">
  <img alt="Gráfica: prestar y recoger 5 datos tarda 78 ns, copiar 100 datos más 190 ns, y el tick de Minecraft unos 4000 ns" src="../docs/graficas/fase-5-costo-claro.svg">
</picture>

*Cómo leerla: es el tiempo por criatura en cada tick, con 1000 criaturas. Las dos barras de arriba son lo que cuesta prestar. La de abajo es lo que tarda Minecraft en actualizar esa criatura, con o sin préstamo.*

| | Mediana | Entre |
|---|---|---|
| Prestar 5 datos | 33 ns | 26 y 34 |
| Recoger 5 datos | 46 ns | 37 y 51 |
| `tick()` con datos prestados | 3981 ns | 3559 y 4104 |
| `tick()` con datos fijos | 4000 ns | 3568 y 4212 |
| Copiar 100 datos más, ida y vuelta | 190 ns | 180 y 199 |
| Una tolva y dos barriles (59 casillas), sin cambios | 2,3 µs | 2,3 y 2,4 |
| Lo mismo, si cambió una cantidad | 2,3 µs | 2,3 y 2,4 |
| Lo mismo, si cambió un nombre | 8,1 µs | 7,5 y 8,5 |

Un µs son 1000 ns.

- **Prestar es barato.** Para 1000 criaturas son unos 0,08 milisegundos, de los 50 que tiene cada tick.
- **Lo caro es ejecutar Java.** Esas mismas 1000 criaturas tardan unos 4 milisegundos en actualizarse con el código de Minecraft. Por eso conviene mandar a Java solo lo que un mod cambió.
- **Con los inventarios hay que tener más cuidado.** Revisar 59 casillas en cada tick no es gratis, aunque nada haya cambiado. Si Horizon supiera qué cofres cambiaron, bastaría con prestar esos.

Son cinco corridas en un Ryzen 7 4700U con OpenJDK 25: sirven como orden de magnitud. La criatura es un soporte para armadura, que no tiene inteligencia. Un zombi tardaría más en su `tick()` y también necesitaría más datos.

## Cómo correrlo

Necesitas lo mismo que en la [fase 2](../fase-2/README.md#cómo-correrlo): Linux, JDK 25, Rust y Minecraft 26.3 con Fabric.

```bash
bash build.sh
bash run.sh           # la prueba, menos de medio minuto
bash probar.sh        # cuatro pruebas al azar a la vez
bash run.sh --medir   # las mediciones, sin nada más corriendo
```

## Lo que aprendimos

**Decir "ponle 2 de desgaste" a una espada que ya tenía 2 no es un cambio.** La prueba al azar falló una vez, tras 182 213 operaciones, por un caso así. El error estaba en la prueba: cambiaba el inventario de comparación cuando para Java no había pasado nada.

**Medir bien volvió a costar.** La primera medición decía que el tick con datos prestados era un 10 % más lento. No era cierto: las criaturas de comparación volvían a empezar con edad y caída cero en cada vuelta, así que hacían otro trabajo. Al igualarlas, la diferencia desapareció.

**Las fichas ya no reutilizan números.** Antes, una ficha liberada podía volver a usarse con otros detalles. Ahora cada cambio da un número nuevo, y a Rust le basta comparar el número para saber si algo cambió.

## Lo que todavía no cubre

- **Preguntas a mitad del trabajo.** Si el código de Java pregunta por un bloque o por la criatura de al lado, el mostrador no tiene la respuesta. Aquí el mundo está vacío. La [fase 6](../fase-6/README.md) lo resuelve.
- **Más datos por criatura.** Prestamos cinco. La gráfica estima lo que costaría copiar cien números más, pero no están conectados a Java.
- **Datos que no son números**, como los efectos de poción o el objetivo de un monstruo.
- **El Horizon verdadero.** Falta comprobar que un mod nativo puede desviar el tick de una criatura hacia Java.
- **Marcas propias de Horizon en los ítems.** Horizon lleva un registro de dónde salió cada pila. Al recoger un ítem distinto, aquí se crea uno nuevo y ese registro se perdería.
- **Varios hilos** a la vez, y un mod real completo.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `rust-host/src/horizonte.rs` | Criaturas e ítems guardados con las dificultades de Horizon. Son nuestros, no es código suyo |
| `rust-host/src/mostrador.rs` | El bloque de memoria que ven Rust y Java |
| `rust-host/src/prestamo.rs` | Prestar y recoger. **Es la pieza nueva de esta fase** |
| `rust-host/src/main.rs` | Las pruebas y las mediciones |
| `java/horizon/prueba/Mostrador.java` | Las criaturas de Java que usan el mostrador |
| `../capa/java-juego/.../Detalles.java` | Traduce nombres, encantamientos y desgaste entre Java y texto |

Las escenas y los mods de prueba son los de las fases [2](../fase-2/README.md) y [4](../fase-4/README.md).
