# rush

**Un experimento para que los mods de Java de Minecraft funcionen en un Minecraft escrito en Rust.**

> **Estado:** investigación, con mods de verdad. [51 mods de Fabric](#qué-está-probado) ya funcionan en Horizon, tal como se descargan. La meta es un [modpack completo](docs/ruta.md) que cualquiera pueda probar. Pero **hoy es una prueba, no algo para tu mundo de siempre**, y hay que compilarlo. Es un proyecto independiente, no oficial de Horizon ni de Mojang.

![Una cocina de ladrillo en Horizon, con alacenas de cerezo, dos estufas encendidas, una olla, pollo asado, pasteles y cajas de verduras](fase-11/cocina.jpg)

*Esto es Horizon, un Minecraft escrito en Rust. Las alacenas, las estufas, la olla, la comida, las cajas y la alfombra son de Farmer's Delight, un mod escrito en Java.*

![Una sala en Horizon con campanas de viento, macetas colgantes, persianas, velas y libros](fase-12/sala.jpg)

*Y aquí hay cosas de cinco mods distintos a la vez.*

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

**Sí.** Te sigue si llevas trigo, huye si la golpeas y se oyen sus sonidos. Un mod de prueba cambia lo que la atrae y cómo suena:

![Una vaca de Horizon frente a un jugador que lleva una amapola. El subtítulo del juego dice "Goat bleats"](fase-10/vaca.jpg)

*Con el mod, sigue las amapolas y bala como una cabra. El subtítulo dice "una cabra bala".*

```mermaid
flowchart LR
  P["Tú, en Horizon"] -- "dónde estás y qué llevas<br/>con qué la golpeaste" --> V["La vaca, en Java:<br/>código de Minecraft + el mod"]
  V -- "se mueve y suena" --> P
```

Java ve un jugador de Minecraft de verdad, que Horizon maneja como a un títere. Repetimos diez partidas en Minecraft puro y todas salieron idénticas, sonidos incluidos.

→ [Detalles de la fase 10](fase-10/README.md)

### ✅ Fase 11: ¿funciona un mod que la gente usa?

**Sí, uno: Farmer's Delight, tal como se descarga.** Se ven y suenan sus 135 bloques, crecen sus plantas, se corta en la tabla y se cocina en la sartén y en la olla, con su pantalla original:

![La pantalla de la olla de Farmer's Delight en Horizon: carne, zanahoria y papa, con el fuego encendido](fase-11/olla.jpg)

A Horizon le explicamos antes de jugar qué cosas trae el mod. Lo que *hacen* esas cosas lo sigue decidiendo el código original, en Java:

```mermaid
flowchart LR
  M["El mod,<br/>tal como se descarga"] -- "qué bloques, objetos<br/>y recetas trae" --> H["Horizon"]
  H -- "tocaron la olla:<br/>¿qué pasa?" --> J["El código del mod,<br/>en Java"]
  J -- "cambia esto,<br/>suena esto" --> H
```

Lo que el mod dibuja con código también es suyo: Java anota el pedido y Horizon lo pinta.

Grabamos lo que hizo el mod en dos partidas y se lo preguntamos a un Minecraft puro: casi 2 millones de cosas comparadas, y ninguna distinta. Después lo jugó una persona, y encontró fallas que las pruebas no veían. [Ya están corregidas](fase-11/README.md#lo-que-encontró-la-primera-persona-que-lo-jugó).

→ [Detalles de la fase 11](fase-11/README.md)

### ✅ Fase 12: ¿y muchos mods a la vez?

**Sí: 33 de los 36 que probamos.** Son los dos primeros grupos de Sensible MC, un modpack de Fabric con 135 mods. Hay muebles, campanas, cientos de piedras, una mesa de crafteo que muestra lo que tiene encima, y muchos cambios pequeños:

![Una mesa de crafteo en Horizon con un pico a medio armar encima](fase-12/mesa.jpg)

Lo hecho para el primer mod sirvió para los demás. Farmer's Delight tomó una fase entera, y los otros 35 entraron en esta.

Lo nuevo fue **avisarles**. Muchos mods no agregan nada: esperan a que alguien haga clic o rompa algo. Ahora, antes de actuar, Horizon les da la palabra a todos:

```mermaid
flowchart LR
  C["Haces clic<br/>en un bloque"] --> M["Hablan los mods,<br/>en Java"]
  M -- "«yo me encargo»" --> J["Pasa lo que<br/>dice el mod"]
  M -- "nadie dijo nada" --> H["Sigue Horizon,<br/>en Rust"]
```

Los tres que faltan cargan, pero esperan [piezas que todavía no construimos](fase-12/README.md#los-tres-que-esperan).

→ [Detalles de la fase 12](fase-12/README.md)

### ✅ Fase 13: ¿y los que hablan y dibujan?

**También.** Muchos mods están partidos en dos: una mitad decide lo que pasa y la otra dibuja lo que ves, y entre ellas se mandan mensajes. AppleSkin, por ejemplo, enseña cuánto alimenta una comida antes de comerla:

![Las barras de Horizon con AppleSkin: un bistec en la mano, y medio transparentes la comida y la vida que daría](fase-13/barras.png)

*Medio transparente se ve cuánta hambre quitaría el bistec y cuánta vida daría.*

```mermaid
flowchart LR
  S["La mitad que decide"] -- "«le quedan 6<br/>de saturación»" --> C["La mitad que dibuja"]
  C -- "«dibuja esto»" --> H["Horizon lo pinta<br/>sobre las barras"]
```

También funcionan FallingTree, que tira el árbol entero de un hachazo; KleeSlabs, que rompe solo media losa; y OverpoweredMending, que repara toda la mochila. Algunos agregan comandos, y esos también sirven.

De los 135 mods del modpack, los que ya encuentran hechas todas las piezas que piden pasaron **de 66 a 84**. Aquí empezamos a [apoyarnos en el otro puente](fase-13/README.md#qué-tomamos-del-otro-puente), y a veces a hacerlo de otra manera.

→ [Detalles de la fase 13](fase-13/README.md)

### ✅ Fase 14: ¿se puede probar un mod sin escribir nada para él?

**Sí.** Hasta aquí cada mod necesitaba sus comprobaciones a mano. Ahora un robot juega la misma partida en Minecraft y en Horizon, y se compara qué código de cada mod corrió en cada lado:

```mermaid
flowchart LR
  V["Una sola partida"] --> M["Minecraft"] --> C{"¿Corrió lo mismo<br/>de cada mod?"}
  V --> H["Horizon"] --> C
  C -- "no" --> F["Esto es lo<br/>que falta"]
```

Pusimos 83 mods a la vez. La prueba encontró sola cuatro errores que no conocíamos, uno de los cuales congelaba el juego, y ya están arreglados. También nos bajó los humos: de lo que los mods le cambian a Minecraft, en Horizon corre **uno de cada tres** cambios.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/graficas/fase-14-mods-oscuro.svg">
  <img alt="Gráfica de 83 mods: 9 corren todo, 19 corren una parte, 14 no corren ninguno de sus cambios, 14 solo agregan cosas, 25 son solo datos y 2 falta provocarlos" src="docs/graficas/fase-14-mods-claro.svg">
</picture>

Ahora sabemos cuáles faltan, función por función, y por dónde conviene seguir.

→ [Detalles de la fase 14](fase-14/README.md) · [Qué corre de cada mod](fase-14/resultados.md)

### ✅ Fase 15: ¿puede un mod cambiar a cualquier criatura?

**Sí.** Lo que más faltaba eran las criaturas: hasta aquí, Java solo movía a las vacas. Ahora rush averigua solo a qué especies cambiaron tus mods, y a esas las mueve Java con el código de Minecraft y el del mod. A las demás las sigue moviendo Horizon.

![Un gólem de hierro en Horizon ve a un creeper, camina hasta él y lo mata de un golpe. El creeper suelta pólvora](fase-15/golem.gif)

*En Minecraft, un gólem de hierro nunca ataca a un creeper. Aquí sí, por un mod: GolemsKillCreepers.*

También funcionan las arañas que caminan por el techo, los conejos que por fin llegan a las zanahorias, las vacas que huyen en manada y los aldeanos que cambian de mercancía. Son siete mods, y ninguno necesitó código hecho para él.

Repetimos cada turno de 35 especies en Minecraft puro con los mismos mods: 250 667 números, **todos iguales**.

→ [Detalles de la fase 15](fase-15/README.md)

### ✅ Fase 16: ¿y a los bloques de siempre?

**Sí.** Muchos mods no agregan bloques: cambian el trigo, los arbustos o los faroles que ya trae Minecraft. Ahora rush averigua solo qué parte de cada bloque cambiaron tus mods, y esa parte la hace Java. El resto sigue en Horizon.

![Dos campos de trigo iguales bajo la lluvia. El de la izquierda está al aire libre y se pone amarillo mucho antes que el de la derecha, que tiene un techo de vidrio](fase-16/lluvia.gif)

*Con el mod Crops Love Rain, los cultivos crecen más rápido si se mojan. El campo de la derecha tiene un techo de vidrio.*

También hay faroles que cuelgan de la pared y arbustos que no pinchan si llevas pantalones. En la prueba automática corren 23 cambios más que antes, y ninguno dejó de correr.

→ [Detalles de la fase 16](fase-16/README.md)

### ✅ Fase 17: ¿se puede hacer más ligero?

**Sí, los animales cuestan ahora la mitad.** Creíamos que lo lento era Java. No: cada vez que un mod movía a un animal, Horizon volvía a mirar a todos los demás. Ahora los que van seguidos pasan juntos, y los mira una sola vez.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/graficas/fase-17-tick-oscuro.svg">
  <img alt="Gráfica: un tick tardaba 29,7 ms, ahora tarda 22,7, y con los animales en manos de Horizon tarda 15,4" src="docs/graficas/fase-17-tick-claro.svg">
</picture>

*Cómo leerla: es lo que tarda el juego en avanzar un paso, en un mundo normal con 97 mods. Va fluido mientras tarde menos de 50 ms.*

→ [Detalles de la fase 17](fase-17/README.md)

### ✅ Fase 18: ¿pueden los mods cambiar una pelea?

**Sí.** Las peleas las calcula Horizon, y ahora en cada momento de un golpe le pregunta a Java si algún mod opina distinto: cuánto duele, cuánto empuja, si llega, y qué suelta el que muere.

![Un jugador en modo creativo golpea a un gólem de hierro con la mano vacía. El gólem cae de un solo golpe y suelta hierro](fase-18/golpe.gif)

*Un gólem de hierro aguanta cien puñetazos. Con el mod Creative One-Punch, cae de uno.*

También huye toda la manada cuando le pegas a una vaca, y los cuchillos de Farmer's Delight empujan menos.

→ [Detalles de la fase 18](fase-18/README.md)

### ✅ Fase 19: ¿y los mapas?

**También.** Horizon guarda y dibuja los mapas, y ahora los mods deciden qué se pinta en ellos y dónde va cada marca. Es lo primero de rush que funciona también en el Nether.

![Tres mapas en la mano: uno del Nether que es solo ruido, el mismo lugar con lagos de lava y tierra, y uno de un bosque con la flecha del jugador en el borde y el texto «700m»](fase-19/mapas.png)

*Un mapa del Nether sin mods y con Better Nether Map, y uno que dice a cuántos bloques estás, por MapDistanceFix.*

→ [Detalles de la fase 19](fase-19/README.md)

### ✅ Fase 20: ¿y lo que hace el jugador?

**También.** Comer, montarse, dormir, usar el yunque, arrastrarse: Horizon hace todo eso, y ahora en cada momento le avisa a Java. Son unos treinta avisos nuevos, y con ellos ya corren dos de cada tres cambios de los mods.

![El jugador acostado en el pasto, entrando por un hueco de un bloque en una pared de piedra](fase-20/arrastrarse.png)

*Crawl: con una tecla te acuestas, y cabes donde el techo está a un bloque.*

→ [Detalles de la fase 20](fase-20/README.md)

### ✅ Fase 21: ¿y quién llega al mundo?

**También.** Horizon crea las criaturas, y ahora les avisa a los mods cuándo aparece una, cuándo se va y cuándo empiezas a verla. Además, las dos mitades de cada mod ya se saludan antes de que entres, como en Minecraft.

![Tres aldeanos en un camino, cada uno con su nombre encima](fase-21/aldeanos.png)

*Villager Names: cada aldeano que aparece recibe un nombre.*

→ [Detalles de la fase 21](fase-21/README.md)

### ✅ Fase 22: ¿y lo que se ve?

Un botón nuevo en el cofre, una vaca verde porque está enferma, una niebla de otro color. Todo eso lo dibuja Horizon, que no sabe nada de los mods. Ahora Java hace el mismo dibujo por detrás, y rush le pasa a Horizon solo lo que un mod cambió. Los clics hacen el camino de vuelta.

![Un cofre abierto en Horizon, con los ítems ya ordenados y seis botones a la derecha](fase-22/cofre-despues.png)

*ClientSort en Horizon: los botones de la derecha son del mod.*

→ [Detalles de la fase 22](fase-22/README.md)

## Qué falta

| Falta | Por qué importa |
|---|---|
| **El resto del modpack** | De sus 135 mods, 51 están revisados a mano y 88 cargan juntos. [El plan, grupo por grupo](docs/ruta.md) |
| **Mods que agregan criaturas** | No está hecho. Los que cambian a las que ya existen sí funcionan, salvo en [unos casos](fase-15/README.md#lo-que-todavía-no-cubre) |
| **Mods que cambian lo de siempre** | De los cambios que los mods le hacen a Minecraft corren 443 de 629. Falta sobre todo lo que cambian las librerías que usan muchos mods. [Lo que falta, por tema](fase-14/README.md#lo-que-falta) |
| **Que la instalación no caduque** | Horizon retira cada versión de su lista en pocos días, y entonces hay que pasar rush a otra. [Por qué pasa](docs/ruta.md#versiones-congeladas) |
| **Instalarlo con un clic** | Ya es un mod nativo, pero hoy se compila con un script, y hay que repetirlo para agregar un mod |
| **Varios jugadores** | El código los tiene en cuenta en algunas partes, pero nunca lo hemos probado |
| **Terminar Farmer's Delight** | Faltan el libro de recetas y otros detalles. [La lista completa](fase-11/README.md#lo-que-todavía-no-cubre) |

Los mods de rendimiento, como Sodium o Lithium, quedan fuera a propósito: reemplazan el motor del juego, y Horizon ya tiene el suyo.

## Pruébalo

### Jugar con mods

> [!NOTE]
> **La instalación puede dejar de terminar por temporadas.** Horizon solo deja compilar mods con las versiones de una lista firmada, que guarda las tres más recientes. El 29 de diciembre de 2026 pasamos a `fbf1ec3`, que está en la lista, y la instalación en una carpeta vacía terminó bien. Cuando esa versión salga de la lista, las instalaciones nuevas fallarán hasta que rush cambie otra vez. [Por qué pasa](docs/ruta.md#versiones-congeladas).

Necesitas Linux de 64 bits, un [JDK](https://adoptium.net/) 25 o más nuevo, `gcc`, `git`, `curl`, `unzip`, Python 3, unos 6 GB libres y Minecraft 26.4.1, abierto al menos una vez desde un launcher.

```bash
bash instalar.sh        # la primera vez descarga Horizon y los mods
bash mod/jugar.sh       # entra con tu cuenta de Microsoft y juega
```

Instala [97 archivos de mods](packs/sensible.txt) de Sensible MC que ya probamos juntos, cada uno desde su página oficial en Modrinth. Para usar los tuyos: `bash instalar.sh carpeta-con-jars`. Pueden fallar, porque [no todos funcionan todavía](docs/ruta.md).

Todo queda dentro de la carpeta `local/`, y tu Minecraft no se toca. Es una prueba: no lo uses con un mundo que te importe.

### Correr una de las primeras fases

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

**¿Quieres ver los mods en Horizon?** Ya no hace falta compilar Horizon entero: `mod/build.sh` descarga lo necesario y saca los datos de tu Minecraft. Los pasos están en la [fase 11](fase-11/README.md#cómo-correrlo) para Farmer's Delight, y en la [12](fase-12/README.md#cómo-correrlo), la [13](fase-13/README.md#cómo-correrlo), la [15](fase-15/README.md#cómo-correrlo) y la [16](fase-16/README.md#cómo-correrlo) para varios mods.

## Preguntas frecuentes

**¿Puedo usar esto para jugar?**
Puedes abrirlo y probar los mods de las listas: [36 de la fase 12](fase-12/mods.md), [4 de la 13](fase-13/mods.md), [8 de la 15](fase-15/mods.md) y [4 de la 16](fase-16/mods.md). No lo uses en un mundo que te importe: es una prueba de que la idea funciona, no un producto.

**¿No existe ya algo así?**
Sí: [horizon-java-bridge](https://github.com/iaxivers/horizon-java-bridge) está mucho más avanzado y corre mods de Fabric en Horizon, en beta. Sirve sobre todo para mods que agregan cosas. rush empezó por lo que le falta, que es cambiar el comportamiento de lo que ya existe, como el tick de una criatura, y comprueba cada resultado contra Minecraft puro. [Aquí los comparamos](docs/horizon.md#ya-existe-un-puente-de-java).

**¿Y por qué no partir de su código?**
Porque está dentro de una copia modificada de Horizon, para Minecraft 26.3, y rush es un mod para Horizon sin modificar, en la 26.4.1. Pero su licencia también es MIT y su lado de Java sí nos sirve: de ahí salieron las ideas para los mensajes, los comandos y los dibujos en pantalla. [Qué aprovechamos](docs/horizon.md#qué-aprovechamos-de-su-código).

**¿Por qué no traducir los mods a Rust?**
Se puede, y hay [un plan para eso](docs/planes/03-portador-universal.md). Pero hay que traducir cada mod por separado y volver a hacerlo cuando cambia. Aquí probamos si se pueden usar tal como vienen.

**¿Meter Java no le quita a Horizon la ventaja de velocidad?**
En parte, solo en lo que los mods cambian. En los packs medidos, eso es del 2 al 4 % de los métodos de la lógica del juego. Cuánto código más termina corriendo en Java es una de las preguntas abiertas.

**¿Qué porcentaje de mods funciona?**
De los 83 que cargamos juntos, 16 corren completos, 14 solo agregan cosas y corren casi enteros, y 25 son solo datos. A los demás les falta una parte o todo. [La lista completa](fase-14/resultados.md). Con otros mods puede ser distinto.

**¿Esto distribuye código de Minecraft?**
No. Todo se genera en tu computadora con tu copia, y nada de eso se sube aquí.

## Qué hay en cada carpeta

| Carpeta | Qué encontrarás |
|---|---|
| [`docs/como-funciona.md`](docs/como-funciona.md) | La explicación paso a paso. **Empieza aquí** si quieres entender la idea |
| [`docs/glosario.md`](docs/glosario.md) | Qué significa cada palabra técnica |
| [`docs/horizon.md`](docs/horizon.md) | Si nuestro diseño encaja en Horizon, y el otro puente que ya existe |
| [`docs/ruta.md`](docs/ruta.md) | El modpack al que queremos llegar, y en qué orden |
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
| [`fase-11/`](fase-11/README.md) | Farmer's Delight en Horizon: las herramientas que lo preparan y sus pruebas |
| [`fase-12/`](fase-12/README.md) | 36 mods de un modpack, juntos: qué hace cada uno y sus pruebas |
| [`fase-13/`](fase-13/README.md) | Mensajes, comandos y dibujos en pantalla, con AppleSkin y otros tres mods |
| [`fase-14/`](fase-14/README.md) | La prueba automática para cualquier mod, y [qué corre de cada uno](fase-14/resultados.md) |
| [`fase-15/`](fase-15/README.md) | Siete mods que cambian criaturas: arañas, gólems, conejos, calamares, vacas y aldeanos |
| [`fase-16/`](fase-16/README.md) | Cuatro mods que cambian bloques de Minecraft: cultivos, arbustos, faroles y cercas |
| [`fase-17/`](fase-17/README.md) | Los animales de los mods, a la mitad de costo, y cómo medirlo |
| [`fase-18/`](fase-18/README.md) | Los golpes y las muertes, con lo que los mods les cambian |
| [`fase-19/`](fase-19/README.md) | Los mapas: qué se pinta y dónde va cada marca, arriba y en el Nether |
| [`fase-20/`](fase-20/README.md) | El jugador: arrastrarse, usar cosas, montarse, dormir, y la lluvia |
| [`fase-21/`](fase-21/README.md) | Quién llega al mundo, quién lo ve, y el saludo entre las dos mitades de cada mod |
| [`fase-22/`](fase-22/README.md) | Lo que los mods cambian en las pantallas, las criaturas, la niebla, las manos y los sonidos |
| [`instalar.sh`](instalar.sh) y [`packs/`](packs/) | Instala todo con una orden, y la lista de mods que usa |
| [`probar.sh`](probar.sh) | Todas las pruebas que se juegan en Horizon, en una sola ronda |
| [`comprobar.sh`](comprobar.sh) | Lo que se revisa en segundos y sin abrir el juego: scripts, Python y las firmas entre Rust y Java |
| [`docs/cambios.md`](docs/cambios.md) | Registro de lo pequeño que cambia entre fases |
| [`mod/`](mod/README.md) | El mod nativo para Horizon, que crece desde la fase 9. **Lo más avanzado del proyecto** |
| [`capa/`](capa/README.md) | El código de Java que comparten las fases 2 y 4 a 22 |

Dentro de cada fase, `rust-host/` es el lado de Rust y `java/` el lado de Java. La fase 3 solo tiene Java y un script de Python.

## Contribuir

Ayuda mucho abrir un *issue* para contar un error, algo que no se entienda en estas páginas, o tus resultados en otra computadora u otro pack de mods.

Una regla no se negocia: **nunca subas archivos de Minecraft o de mods**, ni su código descompilado o modificado. El `.gitignore` ya excluye lo que generan los scripts.

## Licencia

El código de este repositorio es [MIT](LICENSE): puedes usarlo, cambiarlo y compartirlo si conservas el aviso. Minecraft es de Mojang. Las librerías que usamos, Mixin (MIT) y ASM (BSD), no van incluidas.
