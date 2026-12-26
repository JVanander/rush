# Fase 12: muchos mods a la vez

**La pregunta:** Farmer's Delight funcionó solo. ¿Qué pasa al ponerle al lado otros 35 mods, que nunca habíamos mirado?

**La respuesta:** 33 de los 36 funcionan juntos, tal como se descargan. Son los dos primeros grupos de **Sensible MC**, un modpack público de 135 mods. [Aquí contamos por qué ese modpack y qué sigue](../docs/ruta.md).

![Una sala dentro de Horizon: campanas de viento, macetas colgantes con flores, persianas, cuadros, velas encendidas, libros y una estufa con su olla](sala.jpg)

*Horizon, el Minecraft escrito en Rust. En esta sala hay cosas de cinco mods de Java distintos.*

**Sigue siendo una prueba.** Hay que compilarlo, y [faltan cosas](#lo-que-todavía-no-cubre). No lo uses en un mundo que te importe.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué mods hay](#qué-mods-hay) · [qué hubo que resolver](#qué-hubo-que-resolver) · [pruebas](#cómo-sabemos-que-está-bien) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué mods hay

La lista completa, con la versión exacta y el enlace oficial de cada uno, está en [`mods.md`](mods.md).

### Mods con código

| Mod | Qué se puede hacer |
|---|---|
| **Farmer's Delight** | Todo lo de la [fase 11](../fase-11/README.md): cultivar, cortar y cocinar |
| **More Delight** | Más comidas y cuchillos para ese mod. Su cuchillo corta en la tabla del otro |
| **Beautify** | Persianas, celosías con flores, lámparas, cuadros, libros y macetas |
| **Stoneworks** | Cientos de piedras nuevas, con sus escaleras, losas y muros |
| **Wind Chimes Rebuild** | Campanas de viento que cuelgan del techo y suenan |
| **Visual Workbench** | La mesa de crafteo guarda lo que le pones y lo muestra encima |
| **Iron Door Key** | Una llave que abre puertas y trampillas de hierro |
| **WaybackStone** | Una piedra que te lleva a tu cama, aunque esté lejos |
| **Bottle Your Xp** | Agachado, guardas tu experiencia en una botella |
| **Better Beacon Placement** | Agachado, un bloque de hierro sobre el faro va solo a la pirámide |

![Una mesa de crafteo con los diamantes y los palos de un pico, apoyados encima](mesa.jpg)

*Visual Workbench. Los diamantes y los palos se ven desde afuera, y encima flota el pico que saldría.*

![Un muro con dieciséis clases de piedra, dos de cada una](muro.jpg)

*Dieciséis de las piedras de Stoneworks.*

### Mods de solo datos

Estos 22 no necesitan Java. Son recetas, funciones y encantamientos escritos en archivos de texto, que Horizon ya sabe leer. Los que no leía bien los arreglamos antes de jugar.

| Qué cambian | Mods |
|---|---|
| **Recetas** | Craftable Trident, Craftable Horse Armor, Craftable Bell, Tiered Shields, slab back, Saplings to Sticks, Cuttable Wood, More Chains, 6 Stairs, Unlock All Recipes |
| **Criaturas** | Vexxed, Mounts stay still, Simple Fast Happy Ghasts, Glow Squids Actually Glow |
| **Peligros y encantamientos** | Void Totem, Stonecutter Damage, Compatible Protection Enchantments, Compatible Sword Enchantments |
| **El mundo** | Gardener's Dream, Taller Forests, Re vault, Simple Homing XP |

El que falta para llegar a 33 es Prickle, una librería que el modpack cuenta como mod.

### Los tres que esperan

Cargan sin romper nada, pero todavía no hacen lo suyo:

| Mod | Qué le falta |
|---|---|
| **Armor Statues** | Manda mensajes propios entre cliente y servidor. Ya existen desde la [fase 13](../fase-13/README.md), pero su pantalla todavía no se abre |
| **Superflat World No Slimes** | Quiere que le avisen cuando va a aparecer una criatura |
| **Bound!** (doble salto) | Usa encantamientos que actúan en cada tick. Horizon todavía no los ejecuta |

## Qué hubo que resolver

### 1. Juntar muchos mods

Un mod nativo de Horizon es **un solo programa**. Antes lo armábamos para un mod de Java; ahora recibe la lista entera:

```mermaid
flowchart LR
  A["36 mods<br/>y sus librerías"] --> B["Arrancan juntos en Java<br/>y anotamos qué agregó<br/>cada uno"]
  B --> C["Un solo paquete<br/>para Horizon"] --> D["Una sola<br/>compilación"]
```

Cuando dos mods traen el mismo archivo, gana el último de la lista, igual que en Minecraft.

### 2. Avisarle a cada mod

Muchos mods no agregan nada: **esperan a que pase algo**. "Alguien hizo clic", "alguien va a romper un bloque". Fabric tiene una lista de esos avisos, y ahora Horizon los dispara al usar, romper y golpear, al entrar y salir, y en cada tick.

Pero no todos esperan ahí. Better Beacon Placement engancha su código al comienzo de una función de Minecraft, con un [Mixin](../docs/glosario.md#de-los-mods) de su propia librería. Podríamos haber escrito algo especial para esa librería, y para la siguiente, y para la otra. En vez de eso, **ejecutamos solo el comienzo de la función original:**

```mermaid
flowchart TD
  C["Clic en un bloque"] --> F["Empieza la función<br/>de Minecraft"]
  F --> M["Hablan todos los mods<br/>que se engancharon ahí"]
  M --> Q{"¿Alguno dijo<br/>«yo me encargo»?"}
  Q -- "sí" --> J["Se hace lo que<br/>dijo el mod"]
  Q -- "no" --> P["Paramos ahí, y del resto<br/>se encarga Horizon"]
```

Así sirve para cualquier mod que se enganche en ese lugar, sin conocerlo.

### 3. Dos mundos para un mismo mod

En Minecraft, el juego que ves y el que decide son dos, aunque juegues solo. Un mod pregunta a cada rato en cuál de los dos está, y a veces hace cosas distintas. Le dábamos siempre el mismo. Ahora le damos los dos, y cada uno se comporta como el que dice ser.

### 4. Archivos que Horizon no leía igual

| Qué pasaba | Qué hacemos antes de jugar |
|---|---|
| Un mod escribe `stick`, y Horizon solo entiende `minecraft:stick` | Completamos el nombre |
| Una función pregunta qué lleva puesto el jugador, y a veces Horizon no sabe contestar | Convertimos la pregunta en otra que sí contesta |
| Un mismo archivo trae variantes para varias versiones de Minecraft | Elegimos la que toca |

## Cómo sabemos que está bien

Igual que en la fase 11, con dos pruebas distintas:

**1. Jugar y mirar.** `probar.sh` abre Horizon, juega y revisa 69 cosas, al menos una por mod. Por ejemplo: "sin la llave, la puerta de hierro no abre", "al romper la mesa, suelta lo que tenía" o "el caballo se queda quieto cuando te bajas". Todas pasan.

**2. El árbitro.** Un Minecraft puro con los mismos mods contesta las mismas preguntas, y se compara todo:

| Partida | Preguntas a Java | Cosas comparadas | Diferencias |
|---|---|---|---|
| Muebles, campanas, llave y cocina | 230 | 170 540 | 0 |
| Datos, criaturas, objetos y mesa de crafteo | 136 | 100 461 | 0 |

**No se rompió lo anterior.** Con los 36 mods puestos, las 102 comprobaciones de Farmer's Delight siguen pasando, y el árbitro todavía descubre [las cinco mentiras](../fase-11/README.md#cómo-sabemos-que-está-bien). También repetimos las fases 4 a 7, que comparten este código con Minecraft 26.3.

**Lo que el árbitro no ve:** los mods de solo datos no pasan por Java, así que a esos los revisa únicamente la primera prueba. Tampoco repite los avisos de cada tick.

### Errores que encontraron las pruebas

| Qué pasaba | Qué era |
|---|---|
| El árbitro veía una mesa de herrería donde había una de crafteo | Un mod registra sus bloques en un orden distinto en cada arranque. Ahora la grabación guarda el orden |
| Agacharse no servía para los mods | Java recibía "está agachado", pero no la postura del cuerpo, y algunos mods miran la postura |
| Al entrar, un mod fallaba porque el jugador "no tenía hambre" | Horizon avisa de la llegada antes de que el jugador tenga cuerpo. Ahora esperamos |
| Un pico a medio hacer, puesto por un comando, salía como azadón | Horizon cuenta las casillas de la pantalla, donde la primera es el resultado, y el mod no. Cada objeto quedaba corrido un lugar. **Lo vimos al sacar la foto de la mesa** |
| Al golpear a una vaca, el árbitro veía una herida de más | Los mods que escuchan cada tick adelantaban el reloj de Java, y el golpe quedaba anotado un tick tarde. Ahora cada golpe lleva su propia hora |
| Sin Java, Horizon se congelaba al poner un bloque | Nuestro mod esperaba a Java aunque nadie lo hubiera pedido. Ahora sabe que no va a llegar |
| La piedra de regreso no encontraba la cama | La cama estaba en una parte del mundo sin cargar. Ahora se carga antes de responder |

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo). Los mods los bajas tú, de su página oficial. Este script lo hace por ti y comprueba que sean los que probamos (20 MB):

```bash
export MINECRAFT_DIR=/ruta/a/.minecraft
bash fase-12/descargar.sh mis-mods
xargs -a mis-mods/lista.txt bash mod/build.sh     # unos dos minutos
bash mod/jugar.sh                                 # abre el juego
```

También puedes darle a `mod/build.sh` otra lista de archivos, con Fabric API entre ellos.

| Orden, desde `fase-12/` | Qué hace |
|---|---|
| `bash probar.sh` | Juega las ocho escenas y llama al árbitro. Unos tres minutos, o menos si hay memoria para dos partidas a la vez |
| `bash probar.sh mesa` | Solo esa escena, en un minuto |
| `bash fotos.sh` | Arma la sala y saca las fotos de esta página |

Con otros mods puede salir mal, o no pasar nada. Si lo intentas, nos sirve mucho [saber qué ocurrió](../README.md#contribuir).

## Lo que todavía no cubre

- **Criaturas nuevas.** Son de los [grupos que siguen](../docs/ruta.md#la-ruta). Los mensajes, los comandos y las teclas llegaron en la [fase 13](../fase-13/README.md).
- **Abrir sin que nadie abra.** Para saber qué hay en cada casilla, la capa abre por dentro la pantalla del bloque. Si un mod calcula algo al abrirla, lo hace antes que en Minecraft: por eso el pico de la foto flota aunque nadie tocó la mesa.
- **Otras dimensiones.** Los mods solo actúan en el mundo principal. Si tu cama está en otra, la piedra de regreso te lleva al inicio del mundo.
- **El total de experiencia.** El nivel cambia bien, pero el puntaje acumulado que se ve al morir, no.
- **Varios jugadores.** Sigue sin probarse.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`probar.sh`](probar.sh) y [`escenas/`](escenas/) | Lo que se juega y se revisa. Usa el probador de la [fase 11](../fase-11/) |
| [`mods.md`](mods.md), [`mods.txt`](mods.txt) y [`descargar.sh`](descargar.sh) | Qué mods son y cómo bajarlos |
| [`fotos.sh`](fotos.sh) | Las fotos de esta página |
| [`Comienzo.java`](../capa/java-juego/horizon/juego/Comienzo.java) y [`ComienzosMixin.java`](../capa/java-mixins/horizon/juego/mixin/ComienzosMixin.java) | Ejecutar solo el comienzo de una función |
| [`Eventos.java`](../capa/java-juego/horizon/juego/Eventos.java) | Los avisos de Fabric |
| [`capa/java-cliente/`](../capa/java-cliente/horizon/juego/) | El mundo del lado de quien juega |
| [`preparar.py`](../fase-11/datos/preparar.py) | Los arreglos a los archivos de datos |
| [`unir.py`](../mod/unir.py) | Junta todo en un solo mod nativo |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código, ni imágenes sueltas.
