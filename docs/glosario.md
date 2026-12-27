# Glosario

Las palabras técnicas que aparecen en este repositorio, explicadas para alguien que no programa en Java ni en Rust.

## Del juego

| Palabra | Qué significa |
|---|---|
| **Tick** | Una actualización del juego. Minecraft hace 20 por segundo, así que cada una tiene 50 milisegundos para terminar. Si tarda más, el juego va lento |
| **Entidad** | Algo que existe en el mundo y no es un bloque: animales, monstruos, jugadores, flechas, objetos tirados |
| **`LivingEntity`** | La parte del código de Minecraft que comparten todas las entidades con vida |
| **Block entity** | Un bloque que guarda datos y se actualiza solo, como un horno o un cofre |
| **Sección** | Una caja de 16×16×16 bloques. Minecraft guarda el mundo en cajas de este tamaño |
| **Servidor** | La mitad de Minecraft que decide lo que pasa en el mundo. También existe cuando juegas solo: corre por dentro |
| **Cliente** | La otra mitad: la que ves. Dibuja el mundo, suena y le cuenta al servidor qué haces |
| **Saturación** | Una reserva de comida que Minecraft no muestra. Se gasta antes de que baje el hambre |
| **Globo de ayuda** | El recuadro que aparece al pasar el ratón sobre un objeto |
| **`ServerLevel`** | El mundo visto por el servidor. Los animales y monstruos solo piensan ahí |
| **Lógica del juego** | Las reglas: daño, movimiento, recetas, generación del mundo. Lo contrario es lo que solo dibuja o muestra pantallas |
| **Vanilla** | Minecraft tal como lo publica Mojang, sin mods |
| **Pack** o *modpack* | Un conjunto de mods preparado para jugarse junto. ATM10 (All the Mods 10) es uno muy grande |

## De los mods

| Palabra | Qué significa |
|---|---|
| **Fabric, Forge, NeoForge** | Los *cargadores*: programas que meten los mods en Minecraft. Un mod se hace para uno en particular |
| **Fabric API** | Una librería que usan casi todos los mods de Fabric |
| **Registrar** | Lo que hace un mod al arrancar para avisarle al juego que existe un bloque, un objeto o una receta nueva |
| **Botín** | Lo que suelta un bloque al romperlo o una criatura al morir. Se describe en archivos, no en código |
| **Etiqueta** | Una lista con nombre, como "todos los cuchillos". Las recetas las usan para aceptar cosas de varios mods |
| **Mixin** | La herramienta con la que un mod cambia el código de Minecraft sin reemplazar el archivo completo. También se llama así a cada cambio |
| **`@Inject`, `@Redirect`** | Tipos de cambio que ofrece Mixin: agregar código en un punto, o sustituir una llamada por otra |
| **`@Shadow`** | La forma en que un Mixin dice "este dato ya existe en Minecraft, déjame usarlo" |
| **`@Unique`** | Un dato nuevo que agrega el mod y que Minecraft no tenía |
| **Paquete de datos** | Un mod sin código: solo archivos con recetas, funciones o encantamientos |
| **Función** | En un paquete de datos, una lista de comandos que corren juntos |
| **Jar** | El archivo donde viene un programa de Java. Minecraft y cada mod son archivos `.jar` |

## De programación

| Palabra | Qué significa |
|---|---|
| **Clase** | La plantilla de un tipo de cosa. La clase `Zombie` dice qué datos tiene un zombi y qué sabe hacer |
| **Objeto** | Una cosa concreta hecha con esa plantilla: *este* zombi |
| **Campo** | Un dato dentro de un objeto, como su edad |
| **Método** | Una acción que un objeto sabe hacer, como `tick()` (actualizarse) |
| **Recolector de basura** | La parte de Java que libera la memoria de los objetos que ya nadie usa |
| **Heredar** | Una clase puede partir de otra. `Zombie` hereda de `LivingEntity`, que hereda de `Entity`, así que un zombi tiene los datos de las tres |
| **Constructor** | El código que prepara un objeto cuando se crea |
| **JVM** | El programa que ejecuta Java. HotSpot es la JVM más usada, y la que usamos |
| **Bytecode** | El formato en que viene el código Java ya compilado. Es lo que leemos y modificamos |
| **ASM** | La librería que usamos para leer y modificar bytecode |
| **JNI y Panama** | Las dos formas que ofrece Java para comunicarse con programas de otros lenguajes |
| **Struct** | En Rust, un grupo de datos que van juntos en memoria |
| **Nanosegundo (ns)** | Una milmillonésima de segundo. En un tick caben 50 millones |

## De este proyecto

| Palabra | Qué significa |
|---|---|
| **Cascarón** | Una clase real de Minecraft a la que le cambiamos el lugar donde guarda sus datos: en vez de Java, en Rust. Conserva el código, pero por dentro está "vacía" |
| **Gancho** | Un método de Minecraft que algún mod cambió. Son los que hay que ejecutar en Java |
| **Tabla de ganchos** | La lista de esos métodos. Rust la consulta para saber qué puede ejecutar por su cuenta |
| **Tabla de campos** | La lista de datos compartidos y el lugar exacto de cada uno en la memoria de Rust |
| **Memoria compartida** | Memoria de Rust que Java lee y escribe directamente, sin pedir permiso ni hacer copias |
| **Proxy** | El objeto de Java que representa a una entidad cuyos datos están en Rust |
| **Borrador** | Un espacio de memoria que no es de nadie, donde escriben los constructores para no pisar datos reales |
| **En lote** | Hacer una sola llamada para muchos objetos, en vez de una por objeto |
| **Pila** | Un montón de ítems iguales que ocupa un espacio del inventario. En el código es un `ItemStack` |
| **Pieza** | Algo que un mod puede necesitar de la capa, como abrir una pantalla o mandar un mensaje. Se construye una vez y les sirve a todos |
| **Casilla** | El lugar de la memoria de Rust que corresponde a un espacio del inventario |
| **Ficha** | Un número que representa los detalles de un ítem, como el nombre de una espada. Los detalles los guarda Java. Rust puede mover la ficha sin entenderlos, o pedir que se los traduzcan |
| **Versión** | Un contador que sube cuando Rust cambia una casilla. Sirve para saber que una referencia vieja ya no vale |
| **Prestar** | Copiar los datos de Rust a un lugar que Java puede leer, dejar que corra el mod y recoger los cambios |
| **Mostrador** | El lugar de la memoria donde Rust deja esas copias. Nada vive ahí de forma permanente |
| **Prestar al vuelo** | Prestar una criatura en el momento en que Java la encuentra, aunque no tuviera turno |
| **Lugar** | El espacio del mostrador que ocupa una criatura desde que nace hasta que Java la olvida |
| **Anfitrión** | El programa que arranca Horizon con nuestro puente dentro |
| **Turno** | La actualización de una criatura dentro de un tick. Rust decide quién tiene turno en Java |
| **Momento** | Algo que le pasa a una criatura fuera de su turno, como morir. Lo decide Horizon, y Java agrega solo lo que puso un mod |
| **Anotar** | Guardar un cambio que pidió Java para aplicarlo al terminar el tick. Mientras tanto, Rust ya contesta como si estuviera hecho |
| **Mod nativo** | Un mod de Horizon escrito en Rust. Puede meterse en funciones del juego, y se compila para una versión exacta |
| **Enlace** | La parte de nuestro mod nativo que conoce los tipos internos de Horizon y los traduce a datos sencillos |
| **Aviso** | Lo que hace Horizon justo antes de que pase algo, como mover una criatura o romper un bloque, para que un mod pueda opinar o hacerlo en su lugar. Fabric API tiene su propia lista de avisos para los mods |
| **Mensaje** | Lo que una mitad de un mod le cuenta a la otra, entre el servidor y el cliente |
| **Títere** | El jugador que creamos en Java. Es un jugador de Minecraft auténtico, pero Horizon decide todo lo que hace |
| **Huésped** | Una copia de una criatura de Horizon que Java recibe por un momento, para que un mod la toque. Al terminar, solo vuelve lo que cambió |
| **Lápiz falso** | Lo que le damos al código de un mod cuando quiere dibujar. No pinta: anota el pedido, y lo pinta Horizon |
| **Árbitro** | Un Minecraft sin nada nuestro que repite una prueba y compara cada número |
| **Extraer** | Arrancar un mod en Java y anotar todo lo que registró |
| **Convertir** | Escribir esa lista de la forma en que Horizon la entiende |
| **Entrada** | Cada vez que Horizon le pregunta a Java qué hace un bloque o un objeto de un mod |
| **Contador** | Lo que anota qué funciones de un mod corrieron, en Minecraft y en Horizon, para compararlas |
| **Vuelta** | Una partida escrita que un robot juega igual en los dos juegos |
| **Guion** | La grabación de una prueba, con todo lo que Java recibió. Es lo que repite el árbitro |
| **Semilla** | El número con el que empieza una prueba al azar. Con la misma semilla se repite igual |
