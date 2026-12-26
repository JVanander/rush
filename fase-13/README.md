# Fase 13: mods que hablan y dibujan

**La pregunta:** los mods de la [fase 12](../fase-12/README.md) ponían cosas en el mundo o esperaban un clic. Otros necesitan más: mandarse mensajes, agregar comandos, dibujar encima de la barra de comida. ¿También pueden?

**La respuesta:** sí. Lo probamos con cuatro, tal como se descargan: **AppleSkin**, **FallingTree**, **KleeSlabs** y **OverpoweredMending**. Ninguno necesitó código hecho solo para él.

![Las barras de vida y comida en Horizon, con un bistec en la mano. Los corazones y los muslos que daría se ven medio transparentes](barras.png)

*AppleSkin dentro de Horizon. Con el bistec en la mano muestra, medio transparente, cuánta hambre quitaría y cuánta vida daría. Minecraft no enseña nada de eso.*

**Sigue siendo una prueba.** Hay que compilarlo, y [faltan cosas](#lo-que-todavía-no-cubre). No lo uses en un mundo que te importe.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué mods hay](#qué-mods-hay) · [qué hubo que resolver](#qué-hubo-que-resolver) · [qué tomamos del otro puente](#qué-tomamos-del-otro-puente) · [pruebas](#cómo-sabemos-que-está-bien) · [cuánto avanzamos](#cuánto-avanzamos) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué mods hay

La versión exacta y el enlace oficial de cada uno están en [`mods.md`](mods.md).

| Mod | Qué se puede hacer | Qué necesitaba |
|---|---|---|
| **FallingTree** | Con un hacha, al romper un tronco cae el árbol entero. Agachado, cae solo ese tronco. El comando `/fallingtree toggle` lo apaga | Comandos, y cambiar cuánto tarda en romperse un bloque |
| **AppleSkin** | Muestra cuánto alimenta una comida antes de comerla, y la saturación, que es la reserva que se gasta antes que el hambre | Mensajes y dibujar en pantalla |
| **KleeSlabs** | De una losa doble se rompe solo la mitad que miras | Saber qué miras mientras picas |
| **OverpoweredMending** | La experiencia repara lo más gastado de toda la mochila, no solo lo que llevas puesto | Cambiar lo que pasa al recoger experiencia |

![El globo de ayuda de un pan: debajo del nombre, tres muslos y tres bordes dorados](globo.png)

*También funciona al pasar el ratón sobre una comida. Los muslos son el hambre que quita; los bordes dorados, la saturación.*

### Los diez que faltan por probar

Cargan junto a los demás sin romper nada, pero no revisamos uno por uno si hacen lo suyo: Better Copper Golem, Cool Rain, Faster Copper Golem, Inventory Essentials, Map Distance Fix, Natural Temperature, NetherPortalFix, Room For Two, Stretchy Leash y Tax Free Levels.

**Ya los probó un robot**, en la [fase 14](../fase-14/README.md). Better Copper Golem corre completo. A Natural Temperature, Room For Two, Stretchy Leash y Tax Free Levels les falta una parte. Los cambios de los demás todavía no corren, salvo Faster Copper Golem, que choca con otro mod y no se pudo saber.

Hay uno más, Elytra Wind Brake, que no carga. Su propio archivo dice que no admite Minecraft 26.4.1, y Fabric lo rechaza también en el juego normal.

## Qué hubo que resolver

### 1. Los mods se mandan mensajes

En Minecraft, el juego que decide y el que ves [son dos](../fase-12/README.md#3-dos-mundos-para-un-mismo-mod), aunque juegues solo. Cuánta saturación te queda solo lo sabe el primero, y AppleSkin la dibuja en el segundo. Por eso se la manda en un mensaje:

```mermaid
flowchart LR
  S["El juego que decide<br/>«le quedan 6<br/>de saturación»"] -- "el mod escribe<br/>el mensaje" --> F["Una fila<br/>en orden"]
  F -- "el mod lo lee" --> C["El juego que ves<br/>pinta el borde dorado"]
  C -. "otra fila,<br/>de vuelta" .-> S
```

Jugando solo no hay internet de por medio, y podríamos pasarlo de mano en mano. Preferimos que el mod lo escriba y lo vuelva a leer, como si viajara lejos. Así podemos comparar lo que escribió con lo que escribe en Minecraft puro.

### 2. Los comandos se preguntan antes de jugar

Horizon quiere la lista de comandos apenas abre, y Java todavía está arrancando. Por eso la sacamos **al armar el mod**: Minecraft arranca con los mods puestos, y anotamos el nombre de cada comando nuevo y quién puede usarlo.

Al jugar, Horizon reconoce el nombre y le pasa el resto al mod. El mod lo entiende, propone cómo completarlo mientras escribes, y lo ejecuta.

### 3. Escuchar en funciones que Horizon no usa

Un mod puede meter una línea suya dentro de una función de Minecraft, con un [Mixin](../docs/glosario.md#de-los-mods). Por ejemplo, en la que recibe a un jugador que entra. Pero a ese jugador lo recibe Horizon, en Rust: la función de Java nunca corre, y la línea del mod tampoco.

La fase 12 lo resolvió para lo que se mete **al comienzo** de una función. Ahora sirve también para lo que está en medio o al final: buscamos qué líneas pusieron los mods y ejecutamos **solo esas**, en su orden. No hay una lista de mods, así que vale para cualquiera.

### 4. Dibujar sobre las barras

Para dibujar usamos el mismo [lápiz falso](../fase-11/README.md#lo-que-dibuja-el-mod) de siempre: el mod pide, y Horizon pinta. Lo nuevo es que un mod no solo agrega dibujos; a veces **quita o mueve** los que ya estaban. Si pintáramos lo suyo encima, se verían las dos cosas. Por eso hay dos caminos:

```mermaid
flowchart TD
  Q{"¿Algún mod cambia<br/>las barras?"}
  Q -- "no" --> H["Las dibuja Horizon,<br/>como siempre"]
  Q -- "sí" --> M["Java hace el dibujo<br/>entero de Minecraft, con<br/>los cambios del mod"] --> P["Horizon pinta<br/>ese resultado"]
```

En lo demás que hay en pantalla, como la mira o la barra de objetos, un mod puede dibujar antes o después, o pedir que esa parte no salga.

Java prepara los dibujos 20 veces por segundo, una por [tick](../docs/glosario.md#del-juego), aunque la pantalla se pinte muchas más. Así no la frena.

### 5. Que los dos juegos vean lo mismo

Cuando picas un bloque, los dos juegos calculan cuánto falta: el que ves, para mostrar las grietas al instante, y el que decide, para comprobarlo. KleeSlabs necesita saber en ambos qué mitad de la losa miras. Ahora el juego que ves también puede mirar el mundo de Horizon mientras corre el código de un mod.

### 6. Dos detalles que frenaban a muchos

| Qué pasaba | Qué hacemos |
|---|---|
| Los mods buscan sus ajustes en la carpeta `config/` del juego, y nosotros los poníamos en otra | Ahora es la misma. Si cambias un ajuste ahí, el mod lo lee |
| Siete mods del modpack le preguntan por el teclado y el ratón a una librería que aquí no existe. El primero que lo hacía detenía a los demás | Les contesta Horizon |

## Qué tomamos del otro puente

Ya existe otro puente entre Java y Horizon: [horizon-java-bridge](../docs/horizon.md#ya-existe-un-puente-de-java). Está más avanzado que rush, y resolvió antes varias de estas cosas. Leímos cómo, y antes de usar cada idea buscamos si se podía mejorar:

| Pieza | Qué tomamos | Qué hicimos distinto |
|---|---|---|
| **Mensajes** | Cuándo se entrega cada uno, y qué hacer si el mod no sabe escribirlo: pasarlo tal cual | Cada mitad del mod los recibe a su propio ritmo, como en Minecraft. También pasan los que no usan Fabric para mandarlos |
| **Comandos** | Que el código del mod reciba el renglón completo | Él le entrega a Horizon cada comando con todas sus partes, y para eso lo modificó. Nosotros usamos el oficial y solo registramos el nombre |
| **Dibujos en pantalla** | Darles a los mods una pantalla casi vacía, solo con lo que buscan en ella | Las barras se dibujan completas en Java, así que un mod también puede quitar o mover |

No copiamos ningún archivo. Donde seguimos sus reglas, [el código lo dice](../capa/java-juego/horizon/juego/Correo.java), con su autoría y su licencia: MIT, © 2026 Ludovic Marie and the Horizon contributors.

## Cómo sabemos que está bien

Igual que en las fases 11 y 12, con dos pruebas distintas:

**1. Jugar y mirar.** `probar.sh` abre Horizon, juega y revisa 68 cosas. Por ejemplo: "al romper el tronco de abajo cae el árbol entero", "en creativo no hay barras" o "mirando la mitad de arriba, queda la de abajo". Todas pasan.

Muchas usan un mod nuestro, [`mod-cartero`](mod-cartero/), hecho para complicar las cosas: un mensaje enorme, uno que no se puede escribir, otro que va y viene 40 veces.

**2. El árbitro.** Un Minecraft puro con los mismos mods contesta las mismas preguntas, y se compara todo, también lo que dice cada mensaje:

| Partida | Preguntas a Java | Cosas comparadas | Diferencias |
|---|---|---|---|
| Mensajes, comandos y árboles | 292 | 225 060 | 0 |
| Losas, experiencia y barras | 65 | 49 842 | 0 |

**No se rompió lo anterior.** Con 51 mods puestos, siguen pasando las 102 comprobaciones de Farmer's Delight y las 69 de la fase 12, y el árbitro todavía descubre [las cinco mentiras](../fase-11/README.md#cómo-sabemos-que-está-bien). También repetimos las fases 4 a 7, que comparten este código con Minecraft 26.3.

**Lo que el árbitro no ve:** los dibujos. A esos los revisa únicamente la primera prueba, comparando los colores de dos fotos.

### Errores que encontraron las pruebas

| Qué pasaba | Qué era |
|---|---|
| El globo de ayuda del pan salía vacío | AppleSkin deja una marca en el texto y después la busca. La encontraba, pero nuestro código no le avisaba |
| Con cuatro mods todo iba bien, y con 51 AppleSkin dejaba de dibujar | Farmer's Delight también usa esas barras, y preguntaba si juegas en creativo o en supervivencia. No lo sabíamos contestar, y el error dejaba sin barras a los dos |
| Un mod quitaba la mira, y la mira seguía ahí | Fabric reconoce cada parte de la pantalla por su etiqueta original. Le dábamos una copia, igual pero no la misma |
| De vez en cuando, un error por un fuego lejano | FallingTree revisa las hojas un momento después de cortar. Si ya se habían quemado, encontraba fuego, y no sabíamos atenderlo en un bloque de Minecraft |

## Cuánto avanzamos

Cada mod pide ciertas [piezas](../docs/glosario.md#de-este-proyecto): abrir una pantalla, mandar un mensaje, agregar un comando. Contamos cuántos de los 135 mods de [Sensible MC](../docs/ruta.md) ya las encuentran todas hechas:

| | Fase 12 | Fase 13 |
|---|---|---|
| Tienen **todas sus piezas** | 66 | **84** |
| Los **probamos y funcionan** | 33 | **37** |

Tener las piezas es necesario, pero no alcanza. A cada mod hay que probarlo, y muchos además cambian el código de Minecraft a su manera.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo). Los mods se bajan de su página oficial. Este script lo hace por ti y comprueba que sean los que probamos (4 MB):

```bash
export MINECRAFT_DIR=/ruta/a/.minecraft
bash fase-13/descargar.sh mis-mods                # o "mis-mods todos", para sumar los de la fase 12
xargs -a mis-mods/lista.txt bash mod/build.sh     # unos dos minutos
bash mod/jugar.sh                                 # abre el juego
```

Para repetir las pruebas hace falta también nuestro mod. Se compila con el Fabric API que ya bajaste, y se agrega a la lista:

```bash
bash fase-13/mod-cartero/build.sh mis-mods/fabric-api-*.jar
realpath fase-13/mod-cartero/build/cartero.jar >> mis-mods/lista.txt
xargs -a mis-mods/lista.txt bash mod/build.sh
```

| Orden, desde `fase-13/` | Qué hace |
|---|---|
| `bash probar.sh` | Juega las cinco escenas y llama al árbitro. Unos tres minutos |
| `bash probar.sh tablero` | Solo esa escena, en poco más de un minuto |

Con otros mods puede salir mal, o no pasar nada. Si lo intentas, nos sirve mucho [saber qué ocurrió](../README.md#contribuir).

## Lo que todavía no cubre

- **Dibujos que dependen de un efecto de otro mod.** A la mitad que dibuja solo le llegan los efectos de Minecraft que cambian las barras, como el veneno. Por eso Farmer's Delight todavía no muestra sus íconos de "nutrido" y "reconfortado".
- **Cambios por dentro de la mira o de la barra de objetos.** Un mod puede dibujar antes, después o en su lugar. Si cambia una línea de en medio, no se nota. En las barras de vida y comida, sí.
- **Otras dimensiones.** Los comandos de los mods solo corren en el mundo principal, y los mensajes esperan a que vuelvas.
- **Mensajes antes de entrar.** Algunos mods se ponen de acuerdo con el servidor mientras te conectas. Eso no está hecho.
- **La experiencia no vuela hacia ti.** Se recoge bien, pero si un mod cambia lo que hace, desaparece sin la animación.
- **Los botones del ratón, con ventana.** Las pruebas juegan sin ventana, y falta comprobarlos con un clic de verdad.
- **Varios jugadores.** Sigue sin probarse.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`probar.sh`](probar.sh) y [`escenas/`](escenas/) | Lo que se juega y se revisa. Usa el probador de la [fase 11](../fase-11/) |
| [`mods.md`](mods.md), [`mods.txt`](mods.txt) y [`descargar.sh`](descargar.sh) | Qué mods son y cómo bajarlos |
| [`mod-cartero/`](mod-cartero/) | Nuestro mod de prueba: mensajes, comandos y dibujos en rojo, fáciles de encontrar en una foto |
| [`ajustes/`](ajustes/) | Los ajustes que FallingTree usa en la prueba |
| [`Correo.java`](../capa/java-juego/horizon/juego/Correo.java) y [`Tubo.java`](../capa/java-juego/horizon/juego/Tubo.java) | Las dos filas de mensajes, y la conexión sin internet que los recibe |
| [`Comandos.java`](../capa/java-juego/horizon/juego/Comandos.java) y [`comandos.rs`](../mod/rush/src/comandos.rs) | Los dos lados de un comando |
| [`Injertos.java`](../capa/java/horizon/capa/Injertos.java) | Encuentra y ejecuta solo lo que un mod metió en una función |
| [`Tablero.java`](../capa/java-pantalla/horizon/pantalla/Tablero.java) y [`tablero.rs`](../mod/rush/src/tablero.rs) | Lo que se dibuja sobre las barras, la mira y lo demás |
| [`Globos.java`](../capa/java-pantalla/horizon/pantalla/Globos.java) | Los globos de ayuda, con texto o con dibujos |
| [`Sesion.java`](../capa/java-cliente/horizon/juego/Sesion.java) | El turno del juego que ves: entrega sus mensajes y ejecuta sus comandos |
| [`Pica.java`](../capa/java-juego/horizon/juego/Pica.java) | Cuánto tarda en romperse un bloque, con lo que cambien los mods |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código, ni imágenes sueltas.
