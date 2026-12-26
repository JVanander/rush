# Fase 11: Farmer's Delight, un mod de verdad

**La pregunta:** hasta aquí, todos los mods que corrimos los escribimos nosotros. ¿Funciona uno que la gente de verdad usa, tal como se descarga?

**La respuesta:** sí, uno. [Farmer's Delight](https://github.com/MehVahdJukaar/FarmersDelightRefabricated) agrega cocina, cultivos y muebles, y es de los mods más conocidos de Minecraft. En Horizon ya se ven sus 135 bloques y sus 189 objetos, crecen sus plantas, se corta en su tabla y se cocina en su olla y su sartén. Lo que hacen lo decide su propio código de Java, y en nuestras pruebas sale **idéntico a Minecraft puro**.

![Una cocina de ladrillo dentro de Horizon: alacenas rosadas de cerezo, dos estufas encendidas con una olla y una sartén, pollo asado, pasteles, cajas de verduras y una alfombra de lona](cocina.jpg)

*Horizon, el Minecraft escrito en Rust. Las alacenas, las estufas, la olla, la comida, las cajas y la alfombra son de Farmer's Delight.*

**Ya se puede abrir, pero es una prueba.** Hay que compilarlo y [faltan cosas](#lo-que-todavía-no-cubre). Ya lo jugó una persona, y encontró [varios huecos](#lo-que-encontró-la-primera-persona-que-lo-jugó) que las pruebas no veían. No lo uses en un mundo que te importe.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué se puede hacer](#qué-se-puede-hacer) · [cómo entra el mod](#cómo-entra-un-mod-de-java-en-horizon) · [qué pasa al tocar un bloque](#qué-pasa-cuando-tocas-un-bloque) · [cómo se dibuja](#lo-que-dibuja-el-mod) · [pruebas](#cómo-sabemos-que-está-bien) · [costo](#cuánto-cuesta) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué se puede hacer

| | Qué funciona |
|---|---|
| 🌱 **Cultivar** | Tomates, cebollas, repollos y arroz crecen solos. El tomate se cosecha con un clic y vuelve a dar |
| 🔪 **Cortar** | Pones el repollo en la tabla, usas el cuchillo y caen las hojas. El cuchillo se gasta |
| 🍲 **Cocinar** | La olla abre su pantalla original, calienta si tiene fuego debajo y entrega el guiso en un tazón. La sartén cocina puesta en la estufa o en tu mano |
| 🥧 **Comer** | La tarta se come por porciones, y el guiso devuelve el tazón. Un plato que *nutre* quita el hambre por un rato, y uno que *reconforta* cura |
| 🐕 **Cuidar animales** | La comida para perros les da fuerza y velocidad; la de caballos los cura. Con el cuchillo, las vacas siempre sueltan cuero |
| 🚪 **Guardar** | Alacenas y cestos guardan cosas. La puerta queda abierta mientras alguien mira adentro |
| ⚙️ **Automatizar** | Una tolva llena la olla: ingredientes por arriba, tazones por los lados, y la comida sale por abajo. Un dispensador con cuchillo corta en la tabla |
| 🔊 **Ver y oír** | La comida se ve sobre la tabla y la sartén, saltan migas al cortar, sale vapor, la sartén chisporrotea y cada bloque suena como debe |
| 🍜 **Lo de siempre, cambiado** | El mod también retoca Minecraft: sus sopas ahora se apilan de a 16 y nutren, y un cuchillo saca porciones de un pastel común |
| 🪧 **Escribir** | Los carteles de lona abren su editor al ponerlos o al hacerles clic, por los dos lados. Se tiñen, brillan y se enceran, y en las lonas oscuras la letra empieza clara |
| 💾 **Cerrar y volver** | Al abrir el mundo otra vez, todo sigue donde estaba |

![Una huerta en Horizon con repollos, cebollas, tomates que trepan por cuerdas y arroz](huerta.jpg)

*Los tomates trepan por las cuerdas, como en el mod original. A la derecha se asoman el arroz y una planta silvestre.*

![El editor de un cartel de lona, con "Sopa de hoy: calabaza" a medio escribir. Detrás, la cocina y otros dos carteles](carteles.jpg)

*Cada cartel de lona abre el editor con su propio fondo.*

## Cómo entra un mod de Java en Horizon

Un mod de este tipo son dos cosas mezcladas en un archivo `.jar`:

- **Cosas quietas:** qué bloques hay, cómo se ven, las recetas, qué suelta cada planta.
- **Código:** qué pasa cuando tocas la olla o cuando al tomate le toca crecer.

Las primeras se las explicamos a Horizon antes de jugar. El código sigue en Java y se ejecuta en el momento.

```mermaid
flowchart TD
  J["El mod, tal como se descarga"] --> A["1. Arranca en Java y<br/>anotamos qué agregó"]
  A --> B["2. Se escribe la lista de<br/>bloques y objetos para Horizon"]
  J --> C["3. Se adaptan los archivos<br/>que Horizon no entendería"]
  B --> D["4. Todo se junta en<br/>nuestro mod nativo"]
  C --> D
  D --> H["Horizon"]
  J -- "imágenes, modelos y nombres,<br/>directo del archivo original" --> H
```

**1. Le preguntamos al mod.** Nadie escribió una lista de lo que trae. Farmer's Delight arranca de verdad, con [Fabric](../docs/glosario.md#de-los-mods), y cuando termina de registrar sus cosas miramos qué hay de nuevo en Minecraft.

**2. Cada bloque parte de uno parecido.** En Horizon, un bloque nuevo se declara diciendo a cuál de Minecraft se parece y en qué se diferencia. El [conversor](convertir/README.md) lo decide mirando de qué clase hereda en Java, y después anota las diferencias: su luz, su forma, su dureza.

**3. La mayoría de los archivos sirve igual.** De los 1059 que revisamos, Horizon entiende 689 sin cambios. Los demás son sobre todo recetas de la olla y cosas que el mod hace con código, como poner plantas silvestres en los biomas. La carpeta [`datos/`](datos/README.md) explica cada caso.

**No copiamos nada del mod.** Horizon toma las imágenes del archivo que tú descargaste.

### ¿Sirve para otros mods?

**Sí.** Los programas no nombran a Farmer's Delight, salvo por tres piezas que generan sus plantas en el mundo y que tradujimos a mano. La [fase 12](../fase-12/README.md) usó los mismos programas con otros 35 mods a la vez, y cuenta qué hubo que agregar.

## Qué pasa cuando tocas un bloque

Horizon tiene el mundo, y el mod tiene las reglas. Cuando le das un clic a la olla, Horizon se detiene un instante y le pregunta a Java:

```mermaid
sequenceDiagram
  participant T as Tú
  participant H as Horizon
  participant J as El mod, en Java
  T->>H: clic en la tabla con el cuchillo
  H->>J: ¿qué pasa aquí?
  J->>H: ¿qué hay guardado en la tabla?
  H-->>J: tres repollos
  Note over J: corre el código original:<br/>busca la receta y corta
  J->>H: quedan dos, suelta hojas,<br/>suena, gasta el cuchillo
  H-->>T: lo ves y lo oyes
```

Pasa lo mismo cuando a una planta le toca crecer, cuando avanza una olla, cuando pones o rompes un bloque del mod y cuando terminas de comer. De los bloques que el mod no cambia, se sigue encargando Horizon solo.

**Los dados son los mismos.** Minecraft decide muchas cosas al azar, siempre sacando números de una misma fila. Horizon le presta su fila a Java y la recupera donde quedó. Por eso podemos comparar con Minecraft hasta el último número.

**A veces la pregunta es sobre otra cosa.** Un mod también quiere saber si alguien le dio de comer a un perro, si se cayó sobre un fardo de arroz o si un dispensador apunta a su tabla. Cuando hay una criatura de por medio, Horizon le presta a Java una copia, el mod la cambia, y de vuelta solo viaja lo que cambió.

## Lo que dibuja el mod

Un bloque quieto es fácil: Horizon lee su modelo del archivo del mod. Pero la carne que se ve en la sartén, el guiso que muestra la olla en su globo de ayuda o la flecha que avanza en su pantalla **las dibuja el mod con código**.

![Una sartén con tres filetes sobre la estufa encendida, al lado de una tabla con un repollo](comida.jpg)

La solución es la misma para todos: al código original le damos un lápiz falso. Cree que está dibujando, pero solo anotamos el pedido, y Horizon lo pinta.

```mermaid
flowchart LR
  A["El código del mod:<br/>«pon carne aquí,<br/>girada así»"] -- "lápiz falso" --> B["Lista de pedidos"]
  B --> C["Horizon la pinta con<br/>sus propios modelos"]
```

Así no hay que rehacer cada dibujo de cada mod, y Java no necesita la tarjeta gráfica.

| Qué dibuja | Dónde se ve |
|---|---|
| Comida encima de un bloque | La tabla y la sartén |
| Un objeto que cambia por dentro | La sartén en tu mano, con la carne y su barra de avance |
| Líneas y dibujos en el globo de ayuda | La olla dice qué guiso lleva y cuántas porciones, en tu idioma |
| Una pantalla entera | La olla |

### La pantalla de la olla

![La pantalla de la olla: carne, zanahoria y papa en sus casillas, el fuego encendido, la flecha avanzando y los tazones abajo](olla.jpg)

**Es la original, sin saber que está en Horizon.** Las casillas las maneja Horizon, y el fuego, la flecha y los textos salen del lápiz falso.

## Cómo sabemos que está bien

Dos pruebas distintas, porque cada una ve lo que la otra no:

**1. Jugar y mirar.** Un programa abre Horizon, juega y revisa 102 cosas, como "el cuchillo corta uno y quedan dos" o "al romper la olla suelta un guiso, no dos". También saca fotos y comprueba que la carne se vea en la sartén. Una de las dos partidas corre con ventana, en una pantalla que no se ve. Todas pasan.

**2. El árbitro.** Se graba cada pregunta que Horizon le hace a Java, con todo lo que había alrededor. Después, un Minecraft puro con el mismo mod responde las mismas preguntas, y se compara todo: bloques, cosas guardadas, sonidos, partículas, objetos que caen, golpes, efectos y números al azar.

| Partida | Preguntas a Java | Cosas comparadas | Diferencias |
|---|---|---|---|
| Tabla, comida, muebles, cultivos y dibujos | 610 | 455 127 | 0 |
| Criaturas, caídas, olla, alacenas, tolvas, carteles, y cerrar y volver a abrir | 2149 | 1 586 759 | 0 |

**¿Y si el árbitro no se diera cuenta de nada?** Para saberlo, `mentir.sh` cambia cinco detalles de una grabación: una cantidad guardada, un bloque, un número al azar, un sonido y un objeto de la mochila. Encuentra los cinco, y ninguna otra diferencia.

La vaca de la [fase 10](../fase-10/README.md) también sigue idéntica, con el mod puesto y sin él.

**Lo que el árbitro no compara:** hacia dónde queda mirando un bloque al ponerlo, hacia dónde salta un objeto al caer, lo que se dibuja y lo que de verdad sale por el parlante. Lo primero y lo tercero los revisa la otra prueba. Para lo último grabamos el audio del juego y lo comparamos con los archivos de sonido, pero a mano: esa prueba no se repite sola.

### Errores que encontraron las pruebas

Todos están corregidos:

| Qué pasaba | Quién lo vio |
|---|---|
| Al romper la olla caían dos guisos en vez de uno | Jugar y mirar |
| La puerta de la alacena se cerraba sola mientras mirabas adentro | El árbitro |
| Las tolvas ignoraban la olla y las alacenas | Jugar y mirar |
| Si cambiaban muchos bloques de golpe, la capa se apagaba | Jugar y mirar |
| Un comando que llenaba la olla la dejaba vacía | La medición de abajo |
| Con la sartén en la mano, su barra de avance fallaba | Jugar y mirar |
| Las sopas del mod no se apilaban de a 16 | Revisar a mano qué cambia el mod en Minecraft |
| Al cortar no saltaban migas. Se perdían **todas** las partículas que un mod pide desde el servidor | Mirar las fotos de cerca. Ahora también las compara el árbitro |

### Lo que encontró la primera persona que lo jugó

Todas las pruebas pasaban, y aun así faltaban cosas a la vista. Ya están corregidas:

| Qué notó | Qué era |
|---|---|
| La carne no se veía en la sartén, ni las verduras en la tabla | Las dibuja el código del mod, y nadie lo estaba ejecutando |
| La tabla de cortar no servía | Al hacer clic, el jugador ponía la verdura con una mano y la quitaba con la otra |
| Casi nada sonaba, ni en Minecraft normal | Al preparar Horizon nos habíamos saltado los archivos de sonido |
| Al romper un cultivo se oía además **una cadena** | Java avisa "se rompió el bloque número tal", y esos números no son iguales en Horizon. El del cultivo era, allá, el de un letrero colgante |
| Los carteles de lona no dejaban escribir | Java decía "ya abrí el editor", pero esa pantalla la tiene Horizon. Ahora los carteles los atiende Horizon, y Java solo entra si un mod cambió esa parte |
| Otro día, **nada del mod se dibujaba** y la terminal decía `Unknown error` | Java rechazaba al hilo que dibuja. Se explica abajo |

**La cadena** nos enseñó algo: el árbitro no podía verla, porque Java pedía el sonido correcto. El error estaba en la traducción, después de Java. Ahora todos los avisos con un número de bloque pasan por el mismo traductor.

**Los carteles** destaparon otro error: con ciertos mods puestos, *cada* bloque normal colocado a mano daba la vuelta por Java sin necesidad. Ya no.

**El hilo rechazado** era cuestión de suerte. Cada hilo tiene una *pila*, un espacio para sus tareas a medio hacer, y Java suponía que la del hilo principal mide 1 MB (1024 KB). Horizon llega a Java con unos 1030 KB ya usados:

```mermaid
flowchart LR
  A["Hilo principal de Horizon,<br/>con unos 1030 KB usados"] --> P{"¿Más de<br/>1 MB?"}
  P -- "sí, casi siempre" --> B["Java ve que se equivocó,<br/>pregunta el tamaño real<br/>y todo funciona"]
  P -- "no, por unos pocos KB" --> C["Java cree que la pila está<br/>por llenarse y lo rechaza"]
```

Esos pocos KB cambian con cada terminal y con cada arranque, y en nuestras partidas siempre caían del lado bueno. Lo reprodujimos moviendo el límite a propósito: salió el mismo error, con la tabla vacía y la estufa sin llama. Ahora le decimos a Java el tamaño verdadero, 8 MB, y con eso no volvió a pasar.

## Cuánto cuesta

Es la duración del tick completo, que no debe pasar de 50 milisegundos:

| Situación | Sin ellas | Con ellas | Diferencia |
|---|---|---|---|
| 100 ollas vacías sobre 100 estufas encendidas | 8 a 15 ms | 10 a 12 ms | No se distingue del ruido |
| Las mismas, todas cocinando | 6 a 7 ms | 11 a 14 ms | **4 a 8 ms** |

Es decir, entre 40 y 80 millonésimas de segundo por cada olla que cocina. Una cocina normal no se nota; una fábrica de cientos, sí.

**Mira la diferencia, no el total.** Son tres partidas en un Ryzen 7 4700U, y el mismo mundo sin ollas cambia bastante de una a otra. Medimos dos más y no las contamos: en una, otros programas ocupaban todo el procesador; la otra dio 42 ms con las ollas cocinando y no se repitió, pero no sabemos por qué pasó.

**Java tarda entre 12 y 20 segundos en estar listo**, según qué más tengas abierto. Arranca en segundo plano mientras Horizon carga. Si entras antes, los bloques del mod se ven, pero todavía no responden.

## Cómo correrlo

Necesitas lo mismo que en la [fase 8](../fase-8/README.md#cómo-correrlo), y haber corrido antes su `build.sh`. Descarga tú el mod y Fabric API, para Minecraft 26.4:

- [Farmer's Delight Refabricated](https://modrinth.com/mod/farmers-delight-refabricated)
- [Fabric API](https://modrinth.com/mod/fabric-api)

```bash
cd mod
export MINECRAFT_DIR=/ruta/a/.minecraft
bash build.sh fabric-api.jar farmersdelight.jar     # minuto y medio; la primera vez descarga unos 350 MB
bash jugar.sh                                       # abre el juego
```

Los objetos del mod están en su propia pestaña del modo creativo. Tus mundos de prueba quedan en `local/partida`, y tu Horizon y tu Minecraft no se tocan.

Para repetir las pruebas de esta página:

| Orden, desde `fase-11/` | Qué hace |
|---|---|
| `bash probar.sh` | Juega, revisa y llama al árbitro. Unos tres minutos. Usa hasta 7 GB de memoria; si no los hay, juega una partida después de la otra y tarda cuatro |
| `bash mentir.sh` | Comprueba que el árbitro encuentre errores puestos a propósito |
| `bash medir.sh` | Cuánto cuestan cien ollas |
| `bash fotos.sh` | Arma la cocina y la huerta, y saca las fotos |

## Lo que todavía no cubre

**De Farmer's Delight:**

- **El libro de recetas** de la olla. Se quita el botón.
- **La sartén pierde sus encantamientos** al romperla, y en la mano no hace la voltereta ni cambia la pose del brazo.
- **Los íconos sobre la barra de comida** que avisan que estás nutrido o reconfortado. Los efectos sí funcionan.
- **Algunos cambios del mod al combate**, como el golpe por la espalda con cuchillo.
- **Aldeanos, aldeas y plantas silvestres.** Se cargan sin errores, pero no comparamos el resultado con Minecraft puro.

**De la capa:**

- **Mods que agregan criaturas o dimensiones.** No está hecho. Los bloques solo funcionan en el mundo principal.
- **Varios jugadores.** No lo hemos probado con bloques ni con pantallas.
- **Los detalles de los objetos en las pantallas.** A Java le llega qué es y cuántos hay, pero no su nombre ni sus encantamientos.
- **Las reglas del juego y la dificultad** de Horizon no llegan a Java.
- **Mods que cambian criaturas o bloques de Minecraft** con Mixin. Fuera de las vacas, esos cambios no se notan.
- **Las partículas con color propio**, como el polvo de colores. Salen, pero sin su color.
- **Los mensajes propios de un mod** entre servidor y cliente. Farmer's Delight casi no los usa; otros sí.
- **Instalarlo sin compilar.** Sigue siendo un script.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`extraer.sh`](extraer.sh) y `java/` | Arrancan el mod y anotan todo lo que agrega |
| [`convertir/`](convertir/README.md) | Escribe los bloques y objetos como los entiende Horizon |
| [`datos/`](datos/README.md) | Revisa las recetas, los botines y las plantas, y adapta lo que haga falta |
| [`escenas/`](escenas/) | Lo que juega `probar.sh`: la mesa, la huerta, la vaca, los dibujos, las criaturas, la olla, los carteles y guardar |
| [`mirar.py`](mirar.py) | Compara fotos, para probar lo que se dibuja |
| [`capa/java-fabric/`](../capa/java-fabric/horizon/capa/PuenteFabric.java) | Arranca el cargador Fabric dentro de Horizon |
| [`Bloques.java`](../capa/java-juego/horizon/juego/Bloques.java) y [`bloques.rs`](../mod/rush/src/bloques.rs) | Los dos extremos de cada pregunta sobre un bloque. **Son la pieza principal** |
| [`Toques.java`](../capa/java-juego/horizon/juego/Toques.java) y [`toques.rs`](../mod/rush/src/toques.rs) | Lo mismo para criaturas, caídas, efectos, dispensadores y globos de ayuda |
| [`Huespedes.java`](../capa/java-juego/horizon/juego/Huespedes.java) | Las copias de criaturas que Horizon le presta al mod |
| [`Entidades.java`](../capa/java-juego/horizon/juego/Entidades.java) | Lo que guardan por dentro los bloques, como la olla |
| [`capa/java-pantalla/`](../capa/java-pantalla/horizon/pantalla/Pantalla.java) y [`pantalla.rs`](../mod/rush/src/pantalla.rs) | Las pantallas: Java dice qué dibujar y Horizon lo dibuja |
| [`Dibujante.java`](../capa/java-pantalla/horizon/pantalla/Dibujante.java) y [`vista.rs`](../mod/rush/src/vista.rs) | Lo que el mod dibuja sobre sus bloques, su vapor y sus sonidos |
| [`Testigo.java`](../capa/java-juego/horizon/juego/Testigo.java) y [`Repetidor.java`](../capa/java-arbitro/horizon/juego/Repetidor.java) | La grabación y el árbitro |
| [`jugar.sh`](../mod/jugar.sh) | Abre el juego con ventana |

Farmer's Delight es de vectorwing, y la versión para Fabric que usamos, de MehVahdJukaar y otros colaboradores. Su licencia es MIT. Aquí no se incluye nada de su código.
