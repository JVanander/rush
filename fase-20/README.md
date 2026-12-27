# Fase 20: el jugador y todo lo que hace

**La pregunta:** muchos mods no agregan nada. Solo cambian algo que hace el jugador: arrastrarse, usar el yunque, comer, montarse, dormir. Todo eso lo hace Horizon. ¿Cómo se entera el mod?

**La respuesta:** Horizon le avisa. Conectamos unos treinta momentos de una vez, y con eso los cambios de los mods que corren pasaron de 271 a **384, de 582**.

![El jugador acostado en el pasto, entrando por un hueco de un bloque en una pared de piedra](arrastrarse.png)

*Crawl en Horizon: con su tecla apretada, el jugador se acuesta y cabe por un hueco de un bloque.*

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué se nota](#qué-se-nota-al-jugar) · [cómo funciona](#cómo-funciona) · [pruebas](#cómo-sabemos-que-está-bien) · [costo](#cuánto-cuesta) · [cuánto avanzamos](#cuánto-avanzamos) · [errores](#errores-que-aparecieron) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué se nota al jugar

| Mod | Qué hace |
|---|---|
| **Crawl** | Una tecla para arrastrarte. Cabes donde el techo está a un bloque |
| **Tax Free Levels** | El yunque y la mesa de encantar cobran como si fueras de nivel bajo. Ponerle nombre a algo cuesta un nivel |
| **Clumps** | Los orbes de experiencia se juntan en uno solo, aunque valgan distinto |
| **CoolRain** | La lluvia suena según dónde cae. Sobre cobre, suena a metal |
| **Seaworthy Boats** | Agachado y con la mano vacía, el bote vuelve a tu mochila |
| **Farmer's Delight** | Bien nutrido, la barra de comida cambia de color |

![La barra de comida de siempre, y a su lado la misma con los muslos rosados y dorados](comida.png)

*Con Farmer's Delight, la barra de siempre y la de quien está bien nutrido.*

Además, **las teclas que agregan los mods ya se pueden cambiar** en *Opciones > Controles*, y se guardan al salir.

Ninguno tiene código hecho para él. Varias librerías que usan cientos de mods (Architectury, Balm, Collective, Puzzles Lib) piden estos mismos avisos, así que otro mod que dependa de ellas ya encuentra parte del camino hecho.

## Cómo funciona

Un mod se entera de algo porque metió una llamada dentro de la función de Minecraft que lo hace. En Horizon esa función no corre nunca. Entonces rush hace el recado:

```mermaid
flowchart LR
  H["Horizon<br/>alguien va a comer"] --> P{"¿Algún mod<br/>metió algo ahí?"}
  P -- "no" --> S["Sigue solo,<br/>sin llamar a Java"]
  P -- "sí" --> J["Java prepara la escena:<br/>jugador, mano, objeto"]
  J --> M["Corre solo<br/>lo que metió el mod"]
  M --> R{"¿Qué dijo?"}
  R -- "nada" --> S
  R -- "no lo dejes" --> N["Horizon no lo hace"]
  R -- "que quede otra cosa" --> D["Horizon usa<br/>lo del mod"]
```

Todos los avisos pasan por la misma puerta, con un número que dice cuál es. Agregar otro son unas pocas líneas.

| Dónde pasa | Los momentos |
|---|---|
| **Usar algo** | Empezar, seguir, soltar y terminar. Tensar y disparar un arco |
| **El cuerpo** | Montarse, bajarse, acostarse, levantarse, morir y volver, perder un efecto, cumplir un logro |
| **Las cosas** | Recoger, tirar, colocar, romper, abrir un cofre, cobrar en el yunque y en la mesa de encantar |
| **El mundo** | Una explosión, un pistón, un comando, guardar la partida |
| **Tu pantalla** | Un clic al aire, una línea en el chat, la lluvia, la cámara y el campo de visión |

**Arrastrarse tuvo su truco.** Aunque juegues solo, dentro del juego hay dos mitades: el servidor, que manda, y el cliente, que se mueve sin esperarlo. Si solo se acuesta uno, el otro te frena contra la pared. rush se lo dice a los dos.

## Cómo sabemos que está bien

La [ronda completa](../docs/cambios.md#todas-las-pruebas-en-una-sola-ronda) tiene ahora **341 pruebas, y pasan todas**. De ellas, 32 son de esta fase, jugadas en Horizon:

- **Mesas:** el yunque y la mesa de encantar cobran lo que dice Tax Free Levels, también en el servidor. Los orbes de valores distintos se juntan.
- **Cuerpo:** arrastrarse deja pasar por un hueco de un bloque, y soltar la tecla ahí adentro no te para dentro de la piedra.
- **Momentos:** el jugador coloca, rompe, dispara, come, se sube a un bote y a un caballo, se acuesta, muere y revive, con los 98 mods oyendo. Todo sigue pasando como siempre, y ningún mod se queja al enterarse.
- **Clima:** la lluvia sobre cobre suena a metal, y el bote vuelve a la mochila.

Además, el [árbitro](../docs/glosario.md#de-este-proyecto) repitió todo en Minecraft puro: comparó unos 34 millones de cosas en la ronda, sin ninguna diferencia.

## Cuánto cuesta

Cada tick, Java revisa al jugador con lo que los mods le cambian. Con 98 mods puestos eso tarda **0,7 ms**, de los 50 que tiene cada tick. El juego entero, en un mundo recién creado:

| Haciendo qué | Un tick tarda |
|---|---:|
| Quieto | 14 a 15 ms |
| Caminando | 14 ms |
| Arrastrándose | 11 ms |
| Con lluvia | 15 ms |

Las diferencias entre filas son lo que varía de un momento a otro: no se nota qué hace el jugador. Es una sola partida.

Un aviso que ningún mod usa no cuesta nada, porque ni siquiera se llama a Java.

## Cuánto avanzamos

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-20-avance-oscuro.svg">
  <img alt="Gráfica: de cada 100 cambios de los mods corrían 32 en la fase 14, 37 en la 15, 41 en la 16, 44 en la 18, 47 en la 19 y 66 ahora" src="../docs/graficas/fase-20-avance-claro.svg">
</picture>

La [prueba automática](../fase-14/README.md) juega los mismos 83 mods en Minecraft y en Horizon:

| | [Fase 19](../fase-19/README.md) | Ahora |
|---|---:|---:|
| Cambios que corren en Horizon | 271 de 581 | **384 de 582** |
| Mods que corren completos | 20 | **22** |
| Mods a los que no les corre ningún cambio | 5 | **2** |

Es el salto más grande hasta ahora. En buena parte es por las librerías: cada una mete sus propios avisos en los mismos lugares. Por eso el número sube más que la cantidad de mods completos.

Que un cambio corra no garantiza que se vea bien. Los que miramos uno por uno son los de [la tabla de arriba](#qué-se-nota-al-jugar). [La lista, mod por mod](../fase-14/resultados.md).

## Errores que aparecieron

- **Comer no le avisaba a nadie.** Cuando el que come es el jugador, Horizon no pone su número en el aviso, y nosotros lo descartábamos por no saber de quién era.
- **El yunque trababa el mundo.** La pantalla calcula el precio en el hilo que dibuja, y ese hilo se quedaba con un permiso que es del servidor. Ahora lo calcula del lado del cliente, como en Minecraft.
- **Los pistones avisaban al salir, pero no al recogerse.** En ese momento, en su lugar hay otro bloque: uno que se mueve. Lo encontró la prueba automática, no nosotros.
- **Ir montado con un shulker encima daba error.** Java sabía que ibas sentado, pero no en qué. También lo encontró la prueba automática.
- **Quitar un efecto se avisaba dos veces.** Una la hacía el mod en Java, y otra Horizon, al obedecerle. La segunda además rebobinaba los dados: lo descubrió el árbitro, porque el chocolate caliente de Farmer's Delight sacó un número distinto.
- **La barra de comida se quedaba pintada** cuando el efecto ya se había ido. En Minecraft, del lado de la pantalla, la función que borra los efectos no borra nada.
- **Dos pruebas estaban mal, y no el juego.** Una comía sin hambre, y otra buscaba el cofre en el dato equivocado.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo), y los mods armados con [`mod/build.sh`](../mod/README.md).

```bash
bash probar.sh 20           # las cuatro escenas, menos de dos minutos
bash probar.sh 20:cuerpo    # solo arrastrarse
bash probar.sh              # la ronda completa
bash fase-20/fotos.sh       # las imágenes
```

## Lo que todavía no cubre

- **Cómo se ven los demás.** El que se arrastra ocupa un bloque y se ve acostado, pero las animaciones propias de un mod (Player Animation Library, dos en una cama con Room For Two) no se dibujan.
- **Los portales.** NetherPortalFix necesita que Java cambie cosas en el Nether, y todavía solo puede leerlo.
- **Las correas.** Horizon decide cuándo se rompen en una parte que no se puede cambiar desde un mod. Stretchy Leash no hace nada.
- **Los barcos mejores.** Los de Seaworthy Boats se recogen, pero no aguantan más golpes ni van más rápido.
- **El chat, sin colores.** Un mod que lea las líneas del chat las recibe sin formato. Si no las cambia, tú las ves igual que siempre.
- **Lo ya sabido.** Todo esto pasa en la superficie, y con un solo jugador.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`Momentos.java`](../capa/java-juego/horizon/juego/Momentos.java) · [`momentos.rs`](../mod/rush/src/momentos.rs) | Los avisos del servidor |
| [`Avisos.java`](../capa/java-cliente/horizon/juego/Avisos.java) · [`avisos.rs`](../mod/rush/src/avisos.rs) | Los de tu pantalla |
| [`Mesas.java`](../capa/java-juego/horizon/juego/Mesas.java) · [`mesas.rs`](../mod/rush/src/mesas.rs) | Yunque, mesa de encantar, orbes y objetos tirados |
| [`Cuerpo.java`](../capa/java-juego/horizon/juego/Cuerpo.java) · [`cuerpo.rs`](../mod/rush/src/cuerpo.rs) | La postura, y las teclas de los mods |
| [`lluvia.rs`](../mod/rush/src/lluvia.rs) | La lluvia y los sonidos que pone un mod |
| [`Injertos.java`](../capa/java/horizon/capa/Injertos.java) | Encuentra lo que cada mod metió en Minecraft, y lo corre |
| [`escenas/`](escenas) · [`fotos.sh`](fotos.sh) | Las pruebas y las imágenes |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código.
