# rush

**Un experimento para que los mods de Java de Minecraft funcionen en un Minecraft escrito en Rust.**

> **Estado:** investigación. Un mod de prueba ya cambia cómo se comporta y cómo suena una vaca dentro del Horizon verdadero, sin modificar Horizon. Pero **todavía no puedes jugar con mods usando esto**: solo funciona con vacas. Es un proyecto independiente, no oficial de Horizon ni de Mojang.

![Una vaca de Horizon frente a un jugador que lleva una amapola. El subtítulo del juego dice "Goat bleats"](fase-10/vaca.jpg)

*Esto es Horizon, y la vaca la mueve Java. Un mod de prueba hace que siga las amapolas y bale como una cabra, cosas que en Minecraft no pasan. El subtítulo dice "una cabra bala".*

**En esta página:** [el problema](#el-problema) · [la idea](#la-idea) · [qué está probado](#qué-está-probado) · [qué falta](#qué-falta) · [pruébalo](#pruébalo) · [preguntas](#preguntas-frecuentes) · [carpetas](#qué-hay-en-cada-carpeta)

## El problema

Minecraft Java Edition está escrito en Java, y sus mods también. [Horizon](https://github.com/horizon-rust/horizon) es otro proyecto que vuelve a escribir ese juego desde cero en **Rust**, un lenguaje distinto y más cercano a la máquina.

Eso deja fuera a los mods, por dos razones:

1. **Horizon no ejecuta Java.** Un mod es un archivo `.jar` lleno de código Java.
2. **Los mods modifican el juego por dentro.** No solo agregan cosas: cambian partes del código de Minecraft. Un mod puede decir, por ejemplo, "cada vez que una criatura se actualice, quítale medio punto de vida". Para eso necesita que exista el código original de esa criatura, y en Horizon ese código es otro.

Lo segundo es lo difícil. Poner Java dentro de Horizon no basta si el mod no encuentra lo que quiere modificar.

## La idea

Usar las dos cosas a la vez: **Rust guarda los datos del juego, y Java ejecuta solo las partes que algún mod cambió.**

Sigamos el ejemplo del mod que quita vida:

1. Tomamos el código original de las criaturas del Minecraft **que ya tienes instalado**.
2. Le aplicamos el mod, con la misma herramienta que usa Fabric (se llama *Mixin*).
3. Cambiamos un detalle: donde ese código leía la vida de la memoria de Java, ahora la lee de la memoria de Rust.
4. Al jugar, cuando toca actualizar una criatura, se ejecuta esa versión de Java. El mod resta la vida, y como el dato está en Rust, **Rust ve el cambio al instante**.

El mod no nota la diferencia: cree que está en el Minecraft de siempre. Y lo que ningún mod toca puede seguir corriendo en Rust.

```mermaid
flowchart TB
  T{"Toca actualizar algo del juego.<br/>¿Algún mod cambió esa parte?"}
  T -- "No" --> N["Corre la versión de Rust"]
  T -- "Sí" --> C["Corre la versión de Java:<br/>código de Minecraft + el mod"]
  N --> M[("Datos del juego<br/>en memoria de Rust")]
  C --> M
```

La explicación completa, paso a paso y con ese mismo ejemplo, está en **[Cómo funciona](docs/como-funciona.md)**. También hay un [glosario](docs/glosario.md).

## Qué está probado

El trabajo avanza por fases. Cada una responde una pregunta con una prueba que puedes repetir.

### ✅ Fase 1: ¿pueden Rust y Java trabajar juntos sin ser lentos?

**Sí.** Un programa de Rust arrancó Java por dentro y le aplicó un mod a un horno de imitación (escrito por nosotros, sin nada de Minecraft). El mod hacía que cocinara cuatro veces más rápido, y Rust vio los resultados en su propia memoria.

También medimos el costo. Pasar de Rust a Java tarda menos de 0,1 millonésimas de segundo. Es poco, pero se acumula, así que conviene cruzar una vez para muchos objetos y no una vez por cada uno.

→ [Detalles de la fase 1](fase-1/README.md) · [Mediciones](fase-1/RESULTADOS.md)

### ✅ Fase 2: ¿funciona con el Minecraft de verdad?

**Sí, en pequeño.** Repetimos la prueba con `LivingEntity`, la clase de Minecraft 26.3 de la que salen todas las criaturas y los jugadores. Un mod de prueba quita medio punto de vida en cada actualización:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/graficas/fase-2-vida-oscuro.svg">
  <img alt="Gráfica: con el mod, la vida baja de 6 a 2 en 8 ticks; sin el mod se queda en 6" src="docs/graficas/fase-2-vida-claro.svg">
</picture>

*Cómo leerla: un "tick" es una actualización del juego; hay 20 por segundo. La línea azul es la vida que Rust ve en su memoria con el mod puesto. La gris es la misma prueba sin el mod.*

Funciona con cinco datos por criatura (vida, tiempo de daño, tiempo de muerte, edad y distancia de caída), en un mundo vacío.

→ [Detalles de la fase 2](fase-2/README.md)

### ✅ Fase 3: ¿cuánto trabajo haría falta para mods reales?

**Una cantidad manejable, pero con un problema importante por resolver.** Escribimos una herramienta que lee mods y anota qué partes de Minecraft tocan. La usamos con cuatro packs, que suman 546 mods distintos.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/graficas/fase-3-crecimiento-oscuro.svg">
  <img alt="Gráfica: los datos de Minecraft que usan los mods crecen cada vez más despacio al agregar mods" src="docs/graficas/fase-3-crecimiento-claro.svg">
</picture>

*Cómo leerla: un "campo" es un dato de Minecraft, como la vida o el inventario. Cada línea es un pack. La línea se va aplanando porque los mods nuevos suelen usar datos que otro mod ya usaba.*

- **La buena noticia:** un pack grande necesita unos 1500 datos de Minecraft, no los 9000 o 10 000 que existen.
- **El problema:** más de la mitad son cosas complejas, como inventarios y listas. La fase 4 empieza a resolverlo.

→ [Detalles de la fase 3](fase-3/README.md)

### ✅ Fase 4: ¿se puede compartir algo más complejo que un número?

**Sí, los inventarios.** Una tolva de Minecraft pasó ítems de un barril a otro con todo guardado en Rust. Un mod de prueba fundió el hierro por el camino, y una espada llamada "Excalibur" llegó con su nombre:

```mermaid
flowchart TD
  A["Barril de arriba<br/>5 de hierro crudo · Excalibur · 3 de tierra"] --> T["Tolva<br/>con el mod: funde el hierro crudo"]
  T --> B["Barril de abajo<br/>5 lingotes · Excalibur · 3 de tierra"]
```

Rust sabe qué ítem hay y cuántos. Los detalles que no entiende, como el nombre, los representa con un número, igual que la ficha de un guardarropa.

Para buscar errores, comparamos un inventario normal con uno en Rust durante 200 000 operaciones al azar, y siempre quedaron iguales. Si el barril se guarda y se vuelve a cargar, sigue en Rust. Leer un ítem tarda entre 2 y 3 veces más que en Minecraft puro: unas 6 milmillonésimas de segundo.

→ [Detalles de la fase 4](fase-4/README.md)

### ✅ Fase 5: ¿y si Rust guarda los datos a su manera?

**También funciona, prestándolos.** Horizon guarda sus datos de una forma que Java no puede leer. Así que Rust le presta a Java una copia, Java ejecuta el código del mod y Rust recoge los cambios:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/graficas/fase-5-costo-oscuro.svg">
  <img alt="Gráfica: prestar y recoger 5 datos tarda 78 ns, copiar 100 datos más 190 ns, y el tick de Minecraft unos 4000 ns" src="docs/graficas/fase-5-costo-claro.svg">
</picture>

*Cómo leerla: es el tiempo por criatura en cada tick. Las dos barras de arriba son lo que cuesta prestar; la de abajo, lo que tarda Minecraft en actualizar la criatura.*

Los mods de las fases 2 y 4 dieron los mismos resultados con datos guardados al estilo de Horizon. Además, Rust ahora entiende el nombre de la espada y puede cambiarlo. Es una imitación nuestra; la fase 8 la lleva al juego real.

→ [Detalles de la fase 5](fase-5/README.md)

### ✅ Fase 6: ¿y si el mod pregunta algo a mitad del trabajo?

**Rust contesta en el momento.** Para mover una criatura, Minecraft pregunta por unos 119 bloques y por las criaturas que tiene cerca. Todo eso está en Rust, así que Java se lo pide:

```mermaid
flowchart TD
  J["Java actualiza una criatura"] -- "¿Qué bloque piso?<br/>¿Quién está cerca?" --> R["Rust contesta<br/>desde su memoria"]
  R --> J
  J -- "Cambia este bloque" --> A["Rust lo anota y<br/>lo aplica al final"]
```

Para comprobarlo, otro proceso con **Minecraft puro** repite la misma partida y compara. En cada prueba son unos 1,4 millones de números, y todos salieron idénticos hasta la última cifra. En nuestras mediciones, el tick tarda más o menos lo mismo que en Minecraft puro.

→ [Detalles de la fase 6](fase-6/README.md)

### ✅ Fase 7: ¿pueden pensar los animales y monstruos?

**Sí, los de verdad.** Un zombi con sus datos en Rust persigue a un aldeano, arde al sol y suelta cosas al morir. Todo eso es código original de Minecraft. Nuestro mod de prueba hace que las vacas les tengan miedo a los zombis, y se nota:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/graficas/fase-7-vaca-oscuro.svg">
  <img alt="Gráfica: con el mod, la vaca se aleja hasta 18,9 bloques del zombi en 6 segundos; sin el mod, hasta 12,9" src="docs/graficas/fase-7-vaca-claro.svg">
</picture>

*Cómo leerla: es la distancia entre la vaca y el zombi. Veinte ticks son un segundo. Sin el mod también crece, porque el zombi se va detrás del aldeano.*

Probamos las 92 especies con vida que tiene el juego, además del jugador, y todas se comportaron igual que en Minecraft puro. Todavía no hay jugadores en la prueba, y la luz es siempre la de pleno día.

→ [Detalles de la fase 7](fase-7/README.md)

### ✅ Fase 8: ¿funciona dentro del Horizon verdadero?

**Sí, con una vaca.** Abrimos un mundo normal en Horizon y dejamos que el turno de la vaca lo hiciera Java. Con el mod, huye de un zombi que mueve Horizon:

```mermaid
flowchart TD
  H["Horizon mueve al zombi<br/>en Rust"] --> V["Toca mover a la vaca"]
  V --> J["Java ejecuta el código de Minecraft<br/>con el mod: ¡hay un zombi!"]
  J --> R["Horizon recibe la vaca,<br/>que ya se está alejando"]
```

Sus movimientos son idénticos a los de Minecraft 26.4.1 puro. Con Java ya caliente, su turno tarda unas cuatro veces más que el de Horizon: 30 millonésimas de segundo en vez de 8. Los primeros son bastante más lentos. Por eso conviene usarlo solo en lo que un mod cambió.

→ [Detalles de la fase 8](fase-8/README.md)

### ✅ Fase 9: ¿se puede sin modificar Horizon?

**Sí.** La misma vaca funciona ahora en el Horizon oficial, y nuestra capa va como un mod más. Horizon avisa antes de mover cada vaca, y el mod responde "de esta me encargo yo":

```mermaid
flowchart LR
  H["Horizon oficial<br/>avisa: toca esta vaca"] --> M["Nuestro mod nativo"]
  M --> J["Java: código de Minecraft<br/>+ el mod de Java"]
  J --> M
  M --> H
```

Los movimientos siguen siendo idénticos a los de Minecraft puro. Además, Java arranca mientras carga el juego y ya no congela la partida. Lo que hay que mejorar es el aviso: con cientos de vacas cuesta más que Java.

→ [Detalles de la fase 9](fase-9/README.md)

### ✅ Fase 10: ¿la vaca puede saber que estás ahí?

**Sí.** Te sigue si llevas trigo, huye si la golpeas y se oyen sus sonidos. Es lo que se ve en la foto de arriba, con un mod que cambia lo que la atrae y cómo suena:

```mermaid
flowchart LR
  P["Tú, en Horizon"] -- "dónde estás y qué llevas<br/>con qué la golpeaste" --> V["La vaca, en Java:<br/>código de Minecraft + el mod"]
  V -- "se mueve y suena" --> P
```

Java ve un jugador de Minecraft de verdad, que Horizon maneja como a un títere. Repetimos diez partidas en Minecraft puro y todas salieron idénticas, sonidos incluidos.

→ [Detalles de la fase 10](fase-10/README.md)

## Qué falta

| Falta | Por qué importa |
|---|---|
| **Compartir los demás objetos** (mapas, listas que crecen) | Unos 9 de cada 10 mods que cambian la lógica del juego necesitan algún objeto. Solo están resueltos los inventarios |
| **Que Java pueda cambiar al jugador** | Las vacas ya lo ven, lo siguen y le huyen. Falta que un mod pueda quitarle vida o darle un ítem, y probarlo con varios jugadores |
| **Responder las demás preguntas** | Rust ya contesta por bloques y criaturas cercanas. Faltan la luz, el clima y muchas otras |
| **Más que vacas en Horizon** | Las 92 especies ya funcionan en nuestro programa de prueba. Falta conectarlas al juego, empezando por las que use un mod real |
| **Instalarlo con un clic** | Ya es un mod nativo, pero hoy se compila con un script y encuentra Java con ajustes escritos a mano |
| **Correr un mod real completo** | Los mods que ejecutamos hasta ahora los escribimos nosotros para probar |
| **Pantallas y gráficos** | Todavía no se ha empezado |

Los mods de rendimiento, como Sodium o Lithium, quedan fuera a propósito: reemplazan el motor del juego, y Horizon ya tiene el suyo.

## Pruébalo

La fase 7 es la más completa de las que no necesitan compilar Horizon. Necesitas:

- Linux
- [JDK](https://adoptium.net/) 25 o más nuevo (las herramientas para compilar Java)
- [Rust](https://rustup.rs/)
- Minecraft 26.3 con Fabric, ya instalado desde un launcher

```bash
cd fase-7
bash build.sh   # compila todo, la primera vez tarda más
bash run.sh     # corre la prueba, alrededor de medio minuto
```

El script usa tu copia de Minecraft y no la modifica. La busca en la carpeta de Horizon Launcher; si la tienes en otro lugar, mira [cómo indicárselo](fase-2/README.md#cómo-correrlo).

¿No tienes Minecraft instalado? La [fase 1](fase-1/README.md#cómo-compilarlo-y-correrlo) no lo necesita.

## Preguntas frecuentes

**¿Puedo usar esto para jugar?**
No todavía. Es una prueba de que la idea funciona, no un producto.

**¿No existe ya algo así?**
Sí: [horizon-java-bridge](https://github.com/iaxivers/horizon-java-bridge) está mucho más avanzado y corre mods de Fabric en Horizon, en beta. Sirve sobre todo para mods que agregan cosas. rush investiga lo que le falta: los mods que cambian el comportamiento de lo que ya existe, como el tick de una criatura. [Aquí los comparamos](docs/horizon.md#ya-existe-un-puente-de-java).

**¿Por qué no traducir los mods a Rust?**
Se puede, y hay [un plan para eso](docs/planes/03-portador-universal.md). Pero hay que traducir cada mod por separado y volver a hacerlo cuando cambia. Aquí probamos si se pueden usar tal como vienen.

**¿Meter Java no le quita a Horizon la ventaja de velocidad?**
En parte, solo en lo que los mods cambian. En los packs medidos, eso es del 2 al 4 % de los métodos de la lógica del juego. Cuánto código más termina corriendo en Java es una de las preguntas abiertas.

**¿Qué porcentaje de mods funcionaría?**
No lo sabemos. Los porcentajes del plan son estimaciones, y la fase 3 midió el tamaño del trabajo, no la compatibilidad.

**¿Esto distribuye código de Minecraft?**
No. Todo se genera en tu computadora con tu copia, y nada de eso se sube aquí.

## Qué hay en cada carpeta

| Carpeta | Qué encontrarás |
|---|---|
| [`docs/como-funciona.md`](docs/como-funciona.md) | La explicación paso a paso. **Empieza aquí** si quieres entender la idea |
| [`docs/glosario.md`](docs/glosario.md) | Qué significa cada palabra técnica |
| [`docs/horizon.md`](docs/horizon.md) | Si nuestro diseño encaja en Horizon, y el otro puente que ya existe |
| [`docs/planes/`](docs/planes/README.md) | Los tres planes de los que nació el proyecto, y qué ha cambiado desde entonces |
| [`docs/graficas/`](docs/graficas/) | Las gráficas y el script que las dibuja |
| [`fase-1/`](fase-1/README.md) | El horno de imitación y las mediciones |
| [`fase-2/`](fase-2/README.md) | La prueba con una entidad real de Minecraft |
| [`fase-3/`](fase-3/README.md) | La herramienta que mide mods, y sus resultados |
| [`fase-4/`](fase-4/README.md) | Los inventarios guardados en Rust |
| [`fase-5/`](fase-5/README.md) | Los datos guardados como en Horizon y prestados a Java |
| [`fase-6/`](fase-6/README.md) | Java le pregunta a Rust por bloques y criaturas a mitad del tick |
| [`fase-7/`](fase-7/README.md) | Animales y monstruos que piensan, con sus datos en Rust |
| [`fase-8/`](fase-8/README.md) | Una vaca del Horizon verdadero, movida por Java |
| [`fase-9/`](fase-9/README.md) | Lo mismo como mod nativo, en el Horizon oficial |
| [`fase-10/`](fase-10/README.md) | La vaca ve al jugador, siente los golpes y suena |
| [`mod/`](mod/) | El mod nativo para Horizon, que crece desde la fase 9. **Lo más avanzado del proyecto** |
| [`capa/`](capa/) | El código de Java que comparten las fases 2 y 4 a 10 |

Dentro de cada fase, `rust-host/` es el lado de Rust y `java/` el lado de Java. La fase 3 solo tiene Java y un script de Python.

## Contribuir

Ayuda mucho abrir un *issue* para contar un error, algo que no se entienda en estas páginas, o tus resultados en otra computadora u otro pack de mods.

Una regla no se negocia: **nunca subas archivos de Minecraft o de mods**, ni su código descompilado o modificado. El `.gitignore` ya excluye lo que generan los scripts.

## Licencia

El código de este repositorio es [MIT](LICENSE): puedes usarlo, cambiarlo y compartirlo si conservas el aviso. Minecraft es de Mojang. Las librerías que usamos, Mixin (MIT) y ASM (BSD), no van incluidas.
