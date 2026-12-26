# ¿Encaja nuestro diseño en Horizon?

Hasta la [fase 4](../fase-4/README.md), un programa nuestro hizo el papel de Horizon. El 25 de diciembre de 2026 leímos el código verdadero para saber si lo que construimos serviría ahí.

**La respuesta corta:**

1. **Compartir la memoria directamente, como en nuestras pruebas, no funciona.** Horizon guarda sus datos de una forma que Java no puede leer.
2. **Hay una alternativa razonable:** prestarle a Java una copia de los datos mientras corre el código del mod. Funcionó primero en [una prueba nuestra](../fase-5/README.md) y después, con una vaca, [dentro de Horizon](../fase-8/README.md), incluso [sin modificarlo](../fase-9/README.md).
3. **Ya existe otro puente de Java para Horizon**, y está mucho más avanzado que este proyecto. Le falta justo la parte que nosotros investigamos.

Esta página salió de leer código y documentación. Después, en las fases 8 y 9, ejecutamos Horizon; el otro puente no lo hemos ejecutado. Las palabras técnicas están en el [glosario](glosario.md).

## Cómo guarda Horizon sus datos

| | En nuestras pruebas | En Horizon | ¿Encaja? |
|---|---|---|---|
| **Una criatura** | 24 bytes, cada dato en un lugar fijo | Una estructura grande, [`Mob`](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/crates/horizon-client/src/mobs.rs#L1750), con más de cien datos. Rust decide dónde va cada uno y puede cambiarlo al compilar | ❌ |
| **La lista de criaturas** | No se mueven nunca | [Se mueven en memoria](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/crates/horizon-core/src/run.rs) cuando otra desaparece o la lista crece | ❌ |
| **Qué ítem es** | Un número | [Un texto](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/crates/horizon-items/src/items.rs#L455), como `minecraft:diamond_sword` | ❌ |
| **Nombre y encantamientos** | Rust no los entiende y guarda una ficha | Rust sí los entiende y los guarda él | Mejor que lo nuestro |
| **Un cofre** | Casillas seguidas, siempre en el mismo sitio | [Una lista de Rust](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/crates/horizon-client-render/src/chunk/block_entity.rs#L46) por cada bloque | ❌ |
| **Los datos en sí** | Vida, tiempo de daño, edad, caída… | Los mismos, casi siempre con el nombre de Minecraft anotado al lado | ✅ |

Nuestras pruebas dependían de que cada dato estuviera siempre en el mismo sitio. En Horizon no es así, y pedirle que cambie su forma de guardar todo no es realista.

La buena noticia es la última fila: **los datos son los mismos**. Horizon sigue el comportamiento de Minecraft de cerca, así que cada dato que un mod espera suele tener su pareja.

## La alternativa: prestar los datos

> **Actualización:** ya lo probamos, en la [fase 5](../fase-5/README.md). Con una imitación de los datos de Horizon funciona, y prestar cinco datos cuesta cerca del 2 % de lo que tarda la criatura en actualizarse.

En vez de que los dos lados usen siempre la misma memoria, Rust presta una copia mientras corre Java:

```mermaid
flowchart TD
  A["A una criatura le toca actualizarse<br/>y un mod cambió ese método"] --> B["Rust copia sus datos<br/>a nuestro bloque de memoria"]
  B --> C["Java ejecuta el método<br/>de Minecraft con el mod"]
  C --> D["Rust recoge los cambios<br/>y los guarda en su criatura"]
```

Casi todo lo construido sigue sirviendo: la preparación de las clases, la tabla de métodos cambiados, el bloque de memoria y las casillas de inventario. Cambia un solo punto: el bloque deja de ser la casa de los datos y pasa a ser un mostrador donde se entregan y se devuelven.

Lo que había que averiguar, y lo que falta:

- **Cuánto cuesta copiar.** Unos 78 ns por criatura con cinco datos, y unos 190 más si fueran cien datos extra. Es poco al lado de los 4000 ns que tarda su `tick()`.
- **Qué hacer si el código de Java pregunta por otra cosa** a mitad del método, como un bloque del mundo o la criatura de al lado. Rust le contesta en el momento: lo probamos en la [fase 6](../fase-6/README.md), y en la [fase 7](../fase-7/README.md) con todas las especies del juego. Horizon ya [presta su mundo para leer](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/crates/horizon-client/src/mobs.rs#L4015) mientras actualiza una criatura, así que en principio podría contestar igual.
- **Quién ejecuta qué.** Si Java corre el `tick()` de una criatura, Rust no debe correr también el suyo, o todo pasaría dos veces.

### Cómo conectarlo sin modificar Horizon

Horizon tiene sus propios Mixins, [escritos en Rust](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/docs/modding/src/concepts/native-route/2-mixins.md). Un mod nativo puede poner código al principio de una función del juego y cancelarla. Así se puede desviar el turno de una criatura hacia Java, sin mantener una copia propia de Horizon.

**Ya lo probamos.** La [fase 8](../fase-8/README.md) puso el desvío a mano, y la [fase 9](../fase-9/README.md) lo hizo con un mod nativo sobre el Horizon oficial. Encontramos dos límites:

- **No todas las funciones se dejan cambiar.** La que mueve a cada criatura no está en la lista, y el bucle que la llama tampoco se puede. Lo que sí funciona es el aviso que Horizon da antes de cada turno, que un mod puede cancelar.
- **Avisar por cada criatura cuesta caro.** Después de cada aviso, Horizon rehace su lista de criaturas, así que el costo crece rápido cuando hay muchas.

La [fase 10](../fase-10/README.md) usó ese mismo camino para pasarle a Java el jugador y los golpes, y devolverle a Horizon los sonidos. No hizo falta cambiar ninguna otra función del juego.

La [fase 11](../fase-11/README.md) usó sobre todo la puerta normal para mods: Horizon deja que un mod nativo declare bloques, objetos, recetas y pantallas, y que conteste cuando alguien los usa. Solo hizo falta meterse en una función más, la que decide a qué casilla va un objeto con Shift y clic.

**Un cuidado que nos costó un error:** Horizon numera los bloques casi igual que Minecraft, pero no del todo. De los 40 420 estados que hay con Farmer's Delight puesto, 2580 tienen otro número. Todo lo que cruza de Java a Rust con un número de bloque tiene que traducirse, hasta el aviso de "se rompió este bloque". Uno se nos pasó, y los cultivos sonaban a cadena.

La [fase 12](../fase-12/README.md) hizo muchas preguntas más, con 36 mods a la vez, y encontró cosas que la versión de Horizon que usamos (`0342a42`) todavía no hace como Minecraft:

| En Minecraft | En esa versión de Horizon | Qué hacemos |
|---|---|---|
| Una función que corre sola puede preguntar qué lleva puesto el jugador, si va montado o si cae | No tiene esos datos y contesta que no | Cambiamos la pregunta por otra parecida que sí contesta, cuando la hay |
| Un encantamiento puede actuar en cada tick | Lee el archivo, pero no lo ejecuta | Nada: por eso falta el doble salto de Bound |
| Las recetas aceptan `stick` sin decir `minecraft:` | No encuentra el objeto | Completamos el nombre |
| Un mod puede traer variantes de un archivo para cada versión | Las ignora | Elegimos la que toca |
| Un comando puede ser muy largo | Lo rechaza si pasa de 128 palabras | Lo partimos |

## Ya existe un puente de Java

[horizon-java-bridge](https://github.com/iaxivers/horizon-java-bridge) mete Java dentro de Horizon y corre mods de Fabric sin modificarlos. Es la misma idea que la nuestra, con mucho más camino hecho.

**Según su propia documentación**, que no hemos comprobado:

- De los 60 mods de Fabric 26.3 más descargados, 39 funcionan bien, 16 funcionan a medias, 4 quedan fuera a propósito y 1 no arranca.
- Corre un pack de 81 archivos, con pantallas, multijugador y generación del mundo.
- Ese pack gasta unos 4 GB. En una máquina de 2 núcleos y sin tarjeta gráfica tardó unos 3 minutos en arrancar, y cada tick pasó de los 50 milisegundos disponibles.

**Su situación, al 25 de diciembre de 2026:** el original parece detenido.

- El equipo de Horizon [no lo incorporó](https://github.com/horizon-rust/horizon/pull/10216) y pidió llevarlo a otra copia del proyecto, que después [quedó solo para corregir errores](https://github.com/arismoko/horizon).
- Su último cambio público es del 10 de noviembre. Está hecho para Minecraft 26.3, y Horizon ya va por la 26.4.1.
- Está metido dentro de una copia completa de Horizon. Según su documentación, cambia unos 140 archivos de ese código, así que ponerlo al día no es sencillo.

**Hay una versión derivada que sigue activa:** [Skyline](https://github.com/Antsahw/Skyline), con cambios del 22 de diciembre. Se dedica sobre todo a sumar mods de versiones antiguas de Minecraft, sobre un Horizon 26.3. Tiene el mismo hueco con las criaturas: esos archivos son idénticos a los del original. Sus documentos se contradicen sobre la licencia (uno dice LGPL-3.0 y otro MIT), así que no tomaríamos código de ahí sin aclararlo.

**La licencia del original es MIT, igual que la nuestra.** Podemos reutilizar partes si conservamos su aviso de autoría. Horizon, en cambio, pasó después a la LGPL-3.0.

### En qué se diferencia del nuestro

Ese puente mantiene en Java un **espejo** del mundo. Los bloques, las criaturas y los objetos que agregan los mods viven en Java, y de lo que es de Horizon hay copias que se actualizan en cada tick.

Eso funciona muy bien para mods que **agregan** cosas. El caso difícil son los que **cambian** lo que ya existe:

| Un mod que… | horizon-java-bridge | rush |
|---|---|---|
| Agrega bloques, ítems o pantallas | ✅ Sí | 🟡 Sí, con [36 mods de un modpack](../fase-12/README.md), incluido lo que dibujan con código |
| Agrega criaturas o dimensiones | ✅ Sí | ❌ No |
| Cambia una acción que ese puente desvía a Java (romper un bloque, usar un ítem…) | ✅ Sí, preparadas una por una | 🟡 Usar, romper y golpear, [para cualquier mod](../fase-12/README.md#2-avisarle-a-cada-mod) |
| Cambia cómo se actualiza una criatura normal, como el mod que quita vida | ❌ No: sus copias de las criaturas de Horizon no se actualizan en Java | 🟡 Sí, en nuestras pruebas pequeñas |
| Se puede usar hoy para jugar | 🟡 Beta | ❌ Solo para probar |

Su documentación lo dice así: *"A mod's Mixin into it does nothing unless Horizon fires it"* (un Mixin a código que ejecuta Rust no hace nada, salvo que Horizon lo dispare o desvíe esa acción).

Leímos su código y coincide. De cada criatura de Horizon cercana a un jugador guarda una copia en Java, pero sin inteligencia y sin ejecutar su turno. Además, al arrancar anota qué métodos cambia cada mod y dónde corren: los de las criaturas quedan marcados, salvo unas pocas acciones, como "no se aplica".

Ese hueco es lo que rush investiga: **ejecutar el método original de Minecraft, con los cambios del mod, sobre datos que son de Rust**.

También existe [Decaf](https://github.com/Solenopsisbot/decaf), que intenta correr mods de Java sin una JVM. No lo hemos estudiado.

## Qué piensa Horizon de esto

- [Sus reglas](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/CONTRIBUTING.md#vendor-libraries-and-java-mods) aceptan un puente de Java solo como **descarga aparte y opcional**, nunca activada por defecto. Para dejar de ser beta tendría que comparar su velocidad y memoria con el juego de Java.
- Exigen que quien lo use tenga Minecraft comprado.
- Rechazaron dos intentos anteriores por enormes: [42 000](https://github.com/horizon-rust/horizon/pull/5053) y [116 000](https://github.com/horizon-rust/horizon/pull/10409) líneas en un solo cambio. Piden cambios pequeños.
- Su hoja de ruta lo describe como difícil y sin empezar: antes van los mods reescritos en Rust.
- Su licencia ahora es LGPL-3.0. Aquí no hay código suyo, y así debe seguir para que este repositorio siga siendo MIT.

## Qué proponemos

> **Actualización:** en la [fase 11](../fase-11/README.md) hicimos parte de lo que aquí decíamos que no íbamos a hacer: bloques, objetos y pantallas de un mod. El puente que existe está hecho para Horizon 26.3 y su último cambio es de noviembre, así que no podíamos apoyarnos en él para la 26.4.1. Y sin un mod que se pueda ver y usar, era difícil saber si íbamos bien.

**No repetir lo que ya hizo horizon-java-bridge.** Rehacer pantallas, multijugador y generación del mundo sería perder meses en algo que ya existe.

### Qué aprovechamos de su código

**¿Por qué no partimos de él?** Porque vive dentro de una copia de Horizon con unos 140 archivos cambiados, y es para Minecraft 26.3. rush funciona como un mod sobre Horizon sin modificar, en la 26.4.1. Su lado de Rust no se puede traer tal cual.

**Su lado de Java, en cambio, sí puede ahorrarnos trabajo.** Habla con Minecraft y con Fabric, que son los mismos para los dos, y su licencia MIT permite reutilizarlo con su aviso de autoría. Al revisarlo encontramos resuelta buena parte de lo que nos falta:

| Lo que sigue en [la ruta](ruta.md#la-ruta) | Dónde lo resolvió | Qué nos sirve |
|---|---|---|
| Mensajes entre cliente y servidor (grupo 3) | `HorizonLoop.java` y dos Mixins a Fabric API | Casi todo. Se apoya en Minecraft y Fabric; de su lado de Rust, esa pieza solo usa el registro de errores |
| Comandos de los mods (grupo 3) | `HorizonServer.java` y `HorizonClientCommands.java` | La parte de Java |
| Teclas y avisos en pantalla (grupos 4 y 6) | `HorizonClient.java` | La idea. El dibujo pasa por su Horizon modificado |
| Criaturas nuevas (grupo 7) | `HorizonEntities.java` y `HorizonEntityRender.java` | La idea y la lista de tropiezos |

También sirve lo que anotó en el camino. Por ejemplo, un sonido doble al romper bloques, parecido al que [nos costó encontrar en la fase 11](../fase-11/README.md#lo-que-encontró-la-primera-persona-que-lo-jugó).

Esta tabla sale de leer su código. Todavía no hemos traído ninguna pieza, así que puede haber sorpresas.

Así que, desde el grupo 3, **antes de escribir una pieza miramos cómo la hizo él**. Si la usamos, su nombre va en el archivo y en la licencia. Y pasa por el mismo árbitro que todo lo demás.

**Concentrarnos en el hueco**, en este orden:

1. ✅ **Probar el préstamo de datos** en nuestro programa, con criaturas que se mueven en memoria e ítems identificados por texto. Es la [fase 5](../fase-5/README.md).
2. **Contar cuánto importa.** La fase 3 dice qué métodos cambian los mods. Falta separar cuántos caen en este hueco y cuántos ya resuelve el otro puente.
3. **Hablar con quien hizo horizon-java-bridge**, con esos números en la mano. Si el hueco es grande, lo nuestro podría ser una pieza de su proyecto en vez de otro distinto.
