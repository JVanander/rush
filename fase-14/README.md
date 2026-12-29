# Fase 14: una prueba que sirve para cualquier mod

**La pregunta:** hasta aquí, cada mod necesitaba sus propias comprobaciones, escritas a mano. Con 37 mods ya eran más de 200, y todavía quedaban decenas que cargaban sin que nadie supiera si hacían algo. ¿Se puede probar un mod sin escribir nada para él?

**La respuesta:** sí. Un robot juega la misma partida en Minecraft y en Horizon, y un contador anota qué código de cada mod corrió en cada lado. Lo que corre en uno y no en el otro es lo que falta.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-14-mods-oscuro.svg">
  <img alt="Gráfica de 83 mods: 9 corren todo, 19 corren una parte, 14 no corren ninguno de sus cambios, 14 solo agregan cosas, 25 son solo datos y 2 falta provocarlos" src="../docs/graficas/fase-14-mods-claro.svg">
</picture>

*83 mods, todos puestos a la vez. «Corre» quiere decir que Horizon llegó a esa parte del mod, no que se vea perfecto. [La lista completa, mod por mod](resultados.md).*

**No todo son buenas noticias, y para eso sirve.** Antes decíamos que a 84 mods no les faltaba ninguna pieza. Ahora sabemos cuáles de esos, además, hacen lo suyo.

> **Después de esta fase:** conectamos las criaturas, que eran lo que más faltaba ([fase 15](../fase-15/README.md#cuánto-avanzamos)), los bloques de siempre ([fase 16](../fase-16/README.md#cuánto-avanzamos)), los golpes ([fase 18](../fase-18/README.md#cuánto-avanzamos)), los mapas ([fase 19](../fase-19/README.md#cuánto-avanzamos)) y el jugador ([fase 20](../fase-20/README.md#cuánto-avanzamos)). Ahora 22 mods corren todo, y la [lista mod por mod](resultados.md) ya lo refleja. Los números de esta página son los de la primera vez.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [cómo funciona](#cómo-funciona) · [cómo leer los resultados](#cómo-leer-los-resultados) · [qué encontró](#qué-encontró) · [qué sigue](#qué-sigue) · [cómo sabemos que mide bien](#cómo-sabemos-que-mide-bien) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-no-ve)

## Cómo funciona

```mermaid
flowchart TB
  V["Una sola partida escrita<br/>«pica, come, duerme,<br/>abre el cofre…»"]
  V --> M["Un robot la juega en<br/>Minecraft de verdad"]
  V --> H["Otro la juega<br/>en Horizon"]
  M --> A["Qué código de<br/>cada mod corrió"]
  H --> B["Qué código de<br/>cada mod corrió"]
  A --> T{"¿Iguales?"}
  B --> T
  T -- "falta algo" --> F["Dice qué función<br/>y en qué paso"]
  T -- "sí" --> L["✅"]
```

### 1. La partida

Son dos vueltas, y los dos juegos hacen lo mismo, botón por botón:

| Vuelta | Qué hace | De dónde sale |
|---|---|---|
| **General** | 26 cosas que hace cualquiera: picar, comer, pelear, dormir, navegar, comerciar, encantar, morir, cruzar un portal | [Está escrita una vez](vuelta/general.txt), sin pensar en ningún mod |
| **De contenido** | Pone, toca y rompe los bloques de cada mod, y usa sus objetos | Se genera sola, con lo que cada mod registró al armarse |

### 2. El contador

Antes de que arranque el juego, le agregamos una línea a cada función de cada mod: «sumar uno». También a lo que el mod mete dentro de Minecraft con [Mixins](../docs/glosario.md#de-los-mods), que es donde solíamos quedarnos cortos sin enterarnos.

El mismo contador va en los dos juegos. No cambia lo que hacen los mods, y no sabe nada de Horizon.

### 3. En qué se diferencia del árbitro

El [árbitro](../docs/glosario.md#de-este-proyecto) revisa lo que Horizon **le preguntó** a Java, y dice si la respuesta fue la de Minecraft. No puede ver lo que Horizon **olvidó preguntar**. Esta prueba es la otra mitad: busca los olvidos. Se corren juntas.

## Cómo leer los resultados

| Resultado | Qué quiere decir |
|---|---|
| ✅ **Corre todo** | Todo lo que el mod cambió y corrió en Minecraft corrió también en Horizon |
| 🟡 **Corre una parte** | Unos cambios corren y otros no |
| ❌ **Sus cambios no corren** | Carga sin errores, pero Horizon nunca pasa por donde el mod cambió algo |
| 🧱 **Solo agrega cosas** | No toca el código de Minecraft. Se cuenta su propio código |
| ❔ **Falta provocarlo** | La partida no pasó por ahí, ni en Minecraft |
| 📦 **Solo datos** | Recetas, botines o dibujos. No hay código que contar, y los revisa la [fase 12](../fase-12/README.md) |

**«Corre» no es lo mismo que «funciona perfecto».** Quiere decir que Horizon llegó a esa función al menos una vez. Que además dé el resultado correcto lo revisa el árbitro, y cómo se ve hay que mirarlo. Al revés también pasa: AppleSkin y Farmer's Delight salen en 🟡, y se pueden jugar.

**Tampoco todo lo que falta es un error.** Muchos cambios son de dibujo, y Horizon dibuja a su manera. Algunos nunca harán falta.

## Qué encontró

Pusimos 97 archivos a la vez: 83 mods y las librerías que piden. Nunca habíamos cargado tantos.

### Lo que ya arreglamos

Estos errores salieron solos, sin que nadie los buscara:

| Qué pasaba | Qué era |
|---|---|
| Usar la piedra de WaybackStone sin tener cama **congelaba el juego para siempre** | Minecraft sortea dónde dejarte y espera a que otro hilo cargue el terreno. Aquí el terreno es de Horizon y ese hilo no lo puede tocar. Ahora te deja en el punto de inicio exacto, sin sorteo y sin esperar |
| Un mod fallaba en cada turno, y los que venían después se quedaban sin el suyo | Take a Seat preguntaba si la ventana está al frente. No le dábamos ninguna ventana |
| Con Roughly Enough Items puesto, fallaba la pantalla de cualquier mod | Preguntaba quién está jugando, y avisaba que se iba a escribir en su buscador. No sabíamos contestar ninguna de las dos |
| Collective fallaba al dibujar | Preguntaba si está abierto el F3 |

Los cuatro son cosas que casi cualquier mod puede pedir. Por eso el arreglo les sirve a todos.

### Lo que no era culpa nuestra

El gólem de cobre daba error. Resultó que Better Copper Golem y Faster Copper Golem cambian la misma línea, y chocan **también en Minecraft puro**. Sin el robot del otro lado, habríamos perdido la tarde buscando el error en Horizon.

Tampoco lo eran dos comprobaciones de la [fase 13](../fase-13/README.md) que fallaban de vez en cuando. Una medía con el reloj de la computadora, y la otra miraba el suelo cuando el jugador ya había recogido la losa. Ahora no dependen de la suerte.

### Lo que falta

De los cambios que los mods le hacen a Minecraft, en Minecraft corrieron **575** y en Horizon **182** de esos: uno de cada tres. Así estaba al cerrar esta fase. Con las siguientes, y con cinco mods más, ya son **443 de 629**. Esta era la lista:

| Qué cambian los mods | Corre en Horizon | Mods y librerías a los que les falta algo |
|---|---|---|
| Criaturas | 65 de 177 | 21 |
| Dibujos y pantallas | 19 de 106 | 16 |
| El mundo y el servidor | 39 de 97 | 11 |
| Teclas, sonidos y avisos de lo que ves | 15 de 68 | 15 |
| Bloques y objetos | 20 de 70 | 16 |
| Jugadores | 24 de 57 | 10 |

Lo que más mods deja afuera es una sola clase, `LivingEntity`: el código común de todo lo que está vivo. Ahí se pierden cambios de once mods y librerías. Tiene sentido: a las criaturas las mueve Horizon, y a Java solo le presta las vacas y un rato las demás.

## Qué sigue

Antes elegíamos el siguiente mod por las piezas que pedía. Ahora se empieza por lo que deja afuera a más mods:

| Qué conectar | A quién le sirve |
|---|---|
| ✅ **Las criaturas que un mod cambia** ([fase 15](../fase-15/README.md)). Que Horizon le preste a Java no solo las vacas, sino cualquier especie que un mod haya tocado | GolemsKillCreepers, SquidNoGlitch, Rabbit Pathfinding Fixed, Stormie's Spiders, Shifting Wares, Droppable Villager Trades |
| ✅ **Los bloques de siempre** ([fase 16](../fase-16/README.md)). Que un cultivo, un arbusto o una cerca de Minecraft pase por Java si un mod lo cambió. Los portales esperan a que lleguemos al Nether | Crops Love Rain, Thorny Bush Protection, Lanterns Belong on Walls |
| ✅ **Los golpes y las muertes** ([fase 18](../fase-18/README.md)) | Creative One-Punch, HerdMentality, Farmer's Delight |
| ✅ **Los mapas** ([fase 19](../fase-19/README.md)) | Better Nether Map, MapDistanceFix, Interdimensional Map Markers |
| ✅ **El jugador** ([fase 20](../fase-20/README.md)) | Crawl, Tax Free Levels, Clumps, CoolRain, Seaworthy Boats |
| ✅ **Lo que se dibuja** ([fase 22](../fase-22/README.md)): poses, colores, niebla, pantallas y la caja de texto de los objetos | Room For Two, Player Animation Library, Architectury |

Cada una debería arreglar varios mods a la vez, incluso algunos que todavía no probamos. [La ruta completa](../docs/ruta.md).

## Cómo sabemos que mide bien

- **Coincide con lo que ya sabíamos.** De los que habíamos probado a mano y funcionan, ninguno salió en ❌.
- **Se repite.** En dos partidas seguidas, en Horizon corrieron exactamente los mismos cambios. En Minecraft coincidió el 98 %: la diferencia son cosas al azar, como qué cultivo creció.
- **El robot acierta.** Anota qué tenía delante en cada clic. Así vimos que al principio no alcanzaba el bote, y que no se dormía porque le estorbaba un zombi recién muerto.
- **El árbitro sigue mirando.** En la vuelta de contenido comparó 395 514 cosas con Minecraft puro, sin ninguna diferencia. En la general hay cinco, todas del mismo gólem de cobre, que [falla también allá](#lo-que-no-era-culpa-nuestra). Si un mod manda una lista con los mismos datos en otro orden, el árbitro la acepta, pero lo avisa.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo), y unos 6 GB de memoria libres. Con menos también se puede: juega primero uno y después el otro.

```bash
export MINECRAFT_DIR=/ruta/a/.minecraft
bash mod/build.sh fabric-api.jar tu-mod.jar     # los mods que quieras probar
bash fase-14/probar.sh                          # unos cinco minutos con 97 archivos
```

| Orden, desde `fase-14/` | Qué hace |
|---|---|
| `bash probar.sh` | Las dos vueltas, y escribe `build/pruebas/resultados.md` con tus mods |
| `bash probar.sh general` | Solo esa vuelta |
| `bash probar.sh ver takeaseat` | Función por función, qué corrió de ese mod en cada juego, y en qué paso |

La orden devuelve **0** cuando las vueltas terminan bien. Si falta una traza, un contador o la tabla, devuelve **1**. Si hay datos para comparar pero falló una partida, el árbitro encontró diferencias o el robot perdió una acción, devuelve **3** y marca la tabla como diagnóstico. Revisa los archivos `robot.txt`, `minecraft.log` y `horizon.log` de esa vuelta. El choque de los dos mods del gólem de cobre puede producir este último resultado.

`ver` consulta las vueltas de la última medición en esa carpeta. Para conservar varias mediciones, usa una carpeta por prueba con `SALIDA` y repite ese valor al consultar. Compara las mismas vueltas con la misma lista de mods. El mod de prueba `cartero` de la fase 13 se usa en la ronda de escenas y se excluye de esta comparación.

El robot juega en una pantalla que nadie ve, y para eso usa `kwin_wayland`, que viene con el escritorio KDE. También necesita los sonidos y las letras de tu Minecraft, que solo se leen: si están en otro lanzador, indícalo con `ASSETS=/ruta/a/assets`.

No hay que escribir nada para un mod nuevo. Si pruebas uno y falla, nos sirve mucho [saber qué ocurrió](../README.md#contribuir).

## Lo que no ve

- **Lo que se ve y lo que suena.** Un mod puede correr entero y verse mal. Los dibujos y los sonidos siguen necesitando una foto o un par de ojos.
- **Lo que la partida no provoca.** Un mod que solo actúa en un templo del Nether sale como «falta provocarlo». Se arregla agregando un paso a la vuelta, y les sirve a todos los mods.
- **Cuántas veces.** Si algo corre mil veces en Minecraft y una en Horizon, cuenta como que corre. `ver MOD` enseña los dos números.
- **Mods que chocan entre sí.** Se prueban todos juntos, así que un choque ensucia a los dos.
- **Varios jugadores.** Sigue sin probarse.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`probar.sh`](probar.sh) | Juega las dos vueltas en los dos juegos y escribe los resultados |
| [`resultados.md`](resultados.md) | Qué corre de cada mod. Lo escribe la prueba |
| [`vuelta/general.txt`](vuelta/general.txt) y [`vuelta.py`](vuelta.py) | La partida: la escrita y la que se genera sola |
| [`robot/`](robot/) | El que juega en Minecraft. Es un mod de Fabric cualquiera |
| [`jugar.py`](jugar.py) | El que juega en Horizon |
| [`contador/`](contador/) | Le agrega el «sumar uno» a cada función de los mods |
| [`minecraft.sh`](minecraft.sh) y [`horizon.sh`](horizon.sh) | Abren cada juego sin ventana, en una carpeta que se borra al terminar |
| [`tabla.py`](tabla.py) | Compara las dos cuentas |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código, ni imágenes.
