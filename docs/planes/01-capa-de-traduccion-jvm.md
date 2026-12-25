# Capa de traducción para mods de Java en Horizon

25 dic 2026

> **Nota:** este es el plan original, escrito antes de programar. Algunas cosas resultaron distintas; están en [qué ha cambiado desde el plan 1](README.md#qué-ha-cambiado-desde-el-plan-1). Si buscas una explicación más sencilla, lee [Cómo funciona](../como-funciona.md).

## Resumen

Se puede llegar a una capa que corra la mayoría de los mods de código, pero no todos, y solo si Horizon deja que una JVM real corra junto al juego. La idea que lo hace posible es un **cascarón vanilla**: se genera en tu computadora, a partir de tu propio jar de Minecraft, una copia de las clases de Java del juego. Los Mixins de los mods se aplican sobre ese cascarón como siempre. Horizon solo pasa por Java en los métodos exactos que algún mod parchea, y todo lo demás sigue en Rust.

- **Cómo se maneja el rendimiento:** solo se paga el costo de Java en lo que los mods tocan. Una llamada de Java a código nativo cuesta unos 10 a 20 nanosegundos, y el estado caliente se comparte por memoria para no hacer llamadas en cada campo.
- **Mayor bloqueo:** que Horizon y Minecraft Java tengan el mismo estado en cada punto que un mod parchea. Hace falta una tabla que diga, para cada campo de Java, dónde vive ese dato en Rust, y mantenerla con cada versión de Horizon.
- **Lo que nunca cubre:** los mods que reemplazan el motor (Sodium, Iris, Lithium, C2ME). Horizon ya hace ese trabajo en Rust, así que se bloquean en vez de traducirse.
- **Postura de Horizon:** no planea cargar jars de Fabric o NeoForge. Esta capa sería un proyecto aparte, no algo que Horizon vaya a aceptar tal cual.

## Lo que Horizon hace hoy con los mods de Java

Horizon no ejecuta código de Java: lo que hace es portar los datos de cada mod. Su guía del explorador de mods dice “Horizon doesn’t run Java code” y explica que un paso llamado `horizon-port-pack` copia bloques, ítems, recetas, loot, tags y generación de mundo ([mod-browser.md](https://github.com/horizon-rust/horizon/blob/main/docs/mod-browser.md)).

| Veredicto | Qué significa | ¿Se instala? |
| --- | --- | --- |
| Works | Solo contenido; su código solo registra cosas | Sí |
| Partly | El contenido pasa; faltan block entities, menús, mobs o Mixins | Sí, con aviso |
| Doesn’t run | Mods de rendimiento, librerías o todo en código | Nunca se ofrece |

- **El título “Java mods from the Mods page (next launcher release)”:** el texto de esa sección no se pudo leer en [la documentación de mods](https://playhorizon.dev/docs/mods). Lo más probable es que sea este flujo de portar e instalar desde la página Mods, no un cargador de Java. Es una inferencia, no está verificada.
- **Ejecutar mods sin reescribir:** está en “Later” del [ROADMAP](https://github.com/horizon-rust/horizon/blob/main/ROADMAP.md), descrito como difícil y sin empezar. Las dos opciones que quieren revisar son un backend de jar a WebAssembly o un puente para mods simples de Fabric, y lo que elijan debe correr dentro del mismo sandbox que los mods nativos.
- **Propuesta rechazada:** el [issue #527](https://github.com/horizon-rust/horizon/issues/527) propuso convertir jars de Fabric a WASM. Se cerró como “not planned” el 21 de octubre de 2026, porque los Mixins parchean clases de Java que Horizon no tiene. El mantenedor escribió “Loading Fabric/NeoForge jars isn’t planned”.
- **Tamaño del problema:** en el pack ATM10, 333 de 496 mods tienen código, y Horizon solo lleva 42 al menos en parte ([ROADMAP](https://github.com/horizon-rust/horizon/blob/main/ROADMAP.md)).
- **Lo que sí avanza:** instancias de Minecraft Java normales dentro del launcher (Fabric y Quilt primero). Eso corre los mods en el Minecraft de Java de siempre, no dentro de Horizon.

## Precedentes y qué enseña cada uno

Ningún precedente resuelve el caso de Horizon solo, pero juntos dan las piezas del diseño. La clave que se repite: las capas que funcionan bien corren el código original sobre algo que se parece lo suficiente al sistema esperado.

| Técnica | Cómo funciona | Qué tomamos de ahí |
| --- | --- | --- |
| Proton / Wine | Reimplementa la API de Windows; el .exe corre tal cual en el mismo procesador | Imitar la superficie que el programa espera, no traducir el programa |
| Box64, FEX, Rosetta | Recompilan instrucciones de otra arquitectura, con caché de lo ya traducido | Traducir una vez al instalar y guardar el resultado |
| [Sinytra Connector](https://github.com/Sinytra/Connector) | Corre mods de Fabric en NeoForge: remapea nombres y aplica parches a Mixins y jars | Remapeo de nombres más una lista de parches por mod |
| [Kilt](https://modrinth.com/mod/kilt) | Corre mods de NeoForge en Fabric: recrea FML y reimplementa los parches de NeoForge como Mixins | Los parches del cargador también se pueden expresar como Mixins |
| HotSpot embebido (JNI / Panama) | El programa nativo arranca una JVM real dentro del proceso | JIT completo, Mixins y reflexión sin cambios |
| [Espresso](https://www.graalvm.org/dev/reference-manual/espresso/faq/) (GraalVM) | JVM escrita sobre Truffle; puede ir dentro de un ejecutable nativo y cargar bytecode dinámico | Mejor aislamiento, pero 2 a 3 veces más lenta que HotSpot |
| TeaVM y Java a WasmGC | Compila Java a WebAssembly antes de correr | Encaja con el sandbox WASM de Horizon, pero no hay carga dinámica de clases |
| Pojav y launchers parecidos | Corren el Minecraft de Java completo en otra plataforma | Prueban que una JVM empaquetada en un launcher es viable |

Connector y Kilt son los más cercanos, y los dos dependen de que el juego de Java exista debajo. Ese es justo el hueco que tiene que llenar el cascarón vanilla de la siguiente sección.

## Arquitectura recomendada

La arquitectura recomendada es una JVM real dentro del proceso de Horizon, con un cascarón vanilla en el medio. El juego sigue corriendo en Rust, y Java solo se activa en los puntos que los mods necesitan.

*Diagram: Java solo entra en juego donde un mod parchea algo (arquitectura de la capa · 4 capas, del jar del mod a Horizon)*

Jars de los mods (Fabric, Quilt, NeoForge) · Sin modificar, tal como se bajan de Modrinth o CurseForge\
Paso de instalación (una vez, en tu computadora) · Remapea nombres a los de Mojang y aplica parches por mod, como hace Sinytra Connector · Lista cada método que tocan los Mixins y arma la tabla de ganchos\
JVM embebida (HotSpot con ZGC)\
Cargador + Fabric API · Fabric Loader, FAPI y NeoForge · expresados como Mixins\
Código de los mods · Corre con el JIT, a la misma · velocidad que en Java\
Cascarón vanilla · Generado de tu propio jar · Sus campos son vistas a Rust\
Java a Rust: 10 a 20 ns\
Rust a Java: solo métodos con Mixin\
Horizon (Rust)\
Tabla de ganchos · Un bit por método vanilla\
Estado compartido · Structs fijos que Java lee\
Renderizador · Traduce los dibujos de mods

Los jars se preparan una vez al instalar. Al jugar, Rust consulta su tabla de ganchos: si nadie parcheó un método, lo corre en Rust; si un Mixin lo tocó, llama a la versión de Java.

1. **Paso de instalación:** remapea los nombres del jar a los oficiales de Mojang, aplica los parches de compatibilidad por mod y anota cada método vanilla que tocan los Mixins. Así funcionan Connector y los remapeadores de Fabric, y el resultado se guarda en caché.
2. **JVM embebida:** HotSpot arrancado desde Rust con la API de funciones foráneas de Java (Panama) o JNI. Se elige HotSpot porque los Mixins, la reflexión y las clases generadas en tiempo de ejecución necesitan una JVM completa. Espresso sería más aislado, pero 2 a 3 veces más lento.
3. **Cascarón vanilla:** las clases de Minecraft Java, sacadas del jar que ya tienes instalado. Cada objeto de Java es un proxy delgado con un identificador del objeto en Rust (por ejemplo, id de entidad más generación). Leer `this.health` lee la memoria de Rust, no una copia.
4. **Cargadores como Mixins:** Fabric API ya es casi todo Mixins sobre vanilla, así que funciona encima del cascarón sin cambios. Los parches de NeoForge se aplican al cascarón igual que Kilt los reimplementa como Mixins.
5. **Lado Rust:** Horizon expone tres cosas nuevas: la tabla de ganchos, estructuras de estado con un formato fijo que Java pueda leer, y una cola de comandos de dibujo para lo que los mods pintan.

## Cómo se resuelven los Mixins

Los Mixins se resuelven con **ejecución en sombra**: el método que un mod parchea corre en Java, con el cuerpo original de Mojang más el parche, y sus campos apuntan al estado real de Rust. El resto del juego no se entera.

Una versión con solo proxies (métodos vacíos que llaman a Rust) no basta. Muchos Mixins se inyectan en medio del método: antes de la tercera llamada a cierta función, cambiando una variable local o redirigiendo una llamada (`@Inject` en un `INVOKE`, `@Redirect`, `@ModifyVariable`). Esos puntos solo existen si el cuerpo es el bytecode real de vanilla, por eso el cascarón usa el código de tu jar y no una imitación.

1. **Al instalar:** se aplican todos los Mixins sobre el cascarón, igual que en Fabric. Se anota en la tabla de ganchos cada método vanilla que cambió.
2. **Al jugar, método sin gancho:** Rust lo ejecuta como siempre. Costo extra: revisar un bit, casi cero.
3. **Al jugar, método con gancho:** Rust llama al método de Java ya parcheado. Ese método lee y escribe campos que en realidad son memoria de Rust, y cuando llama a otro método vanilla vuelve a Rust, salvo que ese también tenga gancho.
4. **Campos que agrega un mod:** los `@Unique` y las interfaces inyectadas viven en el proxy de Java. Por eso el proxy dura lo mismo que el objeto de Rust: Rust guarda una referencia al proxy mientras el objeto exista, y el mismo objeto siempre da el mismo proxy (así `==` sigue funcionando).
5. **Access wideners y accessors:** se aplican al cascarón al instalar, como hace Fabric hoy. Si un mod lee un campo privado, la vista a Rust tiene que existir igual.

La condición para que esto sea correcto es dura: en cada punto que un Mixin observa, el estado de Horizon tiene que ser el mismo que tendría Minecraft Java. Horizon ya compara su comportamiento con el original (por ejemplo, un horno portado tick por tick en el [ROADMAP](https://github.com/horizon-rust/horizon/blob/main/ROADMAP.md)), y esa misma disciplina es la que la capa necesita en cada campo.

## Rendimiento esperado

Con el diseño de memoria compartida, un pack con mods debería correr parecido o mejor que el mismo pack en Minecraft Java, porque lo que nadie parchea corre en Rust. Es una estimación de diseño, no una medición. El costo crece con cuántos métodos calientes (tick de entidades, actualizaciones de bloques, generación de chunks) quedan con gancho.

| Cruce o costo | Valor | Fuente |
| --- | --- | --- |
| Llamada de Java a nativo (JNI o Panama) | 8 a 10 ns | [Java-FFI-benchmarks](https://github.com/carldea/Java-FFI-benchmarks) |
| Llamada de Java a nativo, función vacía | unos 18 ns | [panama-dev, 2022](https://mail.openjdk.org/pipermail/panama-dev/2022-February/016200.html) |
| Llamada de nativo a Java (upcall) | 50 a 200 ns | Estimación, no verificada |
| Leer un campo por memoria compartida | 1 a 2 ns | Estimación: una lectura normal tras el JIT |
| Pausa del recolector ZGC | menos de 1 ms | [JEP 439](https://openjdk.org/jeps/439) |
| Espresso frente a HotSpot | 2 a 3 veces más lento | [GraalVM FAQ](https://www.graalvm.org/dev/reference-manual/espresso/faq/) |

Un ejemplo con números estimados: un tick del servidor tiene 50 ms (20 ticks por segundo). Si un mod parchea el tick de las entidades y ese método toca 200 campos, con una llamada nativa por campo cuesta unos 2 µs por entidad. Con 1 000 entidades son 2 ms por tick, el 4 % del presupuesto. Con memoria compartida baja a unos 0,2 ms.

- **Memoria compartida:** las estructuras calientes de Horizon (entidades, estados de bloque, stacks de ítems) tienen un formato fijo (`#[repr(C)]`). Java las lee con `MemorySegment` y `VarHandle` de Panama, que el JIT convierte en lecturas normales, sin cruzar la frontera.
- **Ganchos bajo demanda:** solo los métodos con Mixin pagan la llamada a Java. Un pack de contenido casi no paga nada.
- **Lotes:** eventos frecuentes (bloque colocado, entidad dañada) se juntan y se envían una vez por tick, no uno por uno.
- **Lo pesado del lado que toca:** el bucle interno de un mod corre entero en Java; el de Horizon, entero en Rust. Lo que mata el rendimiento es ir y venir dentro de un bucle.
- **Hilos:** el código de Java corre en el hilo del tick del mundo, como en vanilla. Si Horizon reparte trabajo en varios hilos, una región con ganchos tiene que esperar su turno, y eso es un costo real en mods de máquinas.
- **Recolector de basura:** ZGC mantiene las pausas por debajo de 1 ms, así que no se notan tirones. Los proxies son pequeños y viven tanto como su objeto de Rust.

## Qué mods cubriría

Calculo que entre la mitad y dos tercios de los mods populares de código podrían correr, con los mods de rendimiento fuera porque Horizon ya los reemplaza. Son estimaciones de diseño, no mediciones: el número real sale de la fase 3 de abajo.

| Tipo de mod | Ejemplos | Cobertura estimada | Qué limita |
| --- | --- | --- | --- |
| Solo contenido y datos | Bloques, recetas, biomas | Casi todos | Horizon ya los porta hoy sin la capa |
| Solo Fabric API | Bloques con lógica, block entities, menús | 85 a 95 % | Que Fabric API funcione sobre el cascarón |
| Gameplay con muchos Mixins | Mobs, magia, armas | 60 a 80 % | Campos de vanilla sin vista a Rust |
| Interfaz y mapas | JEI, EMI, Xaero, JourneyMap | 50 a 70 % | Dibujo a texturas y GUI propia |
| Generación de mundo con código | Features y generadores propios | 60 a 80 % | Corre en un camino caliente: cuesta rendimiento |
| Máquinas tipo Create | Create, Mekanism | 30 a 60 % | Flywheel y su renderizado propio, muchos ganchos calientes |
| Rendimiento y render | Sodium, Iris, Lithium, C2ME, ModernFix | 0 % | Reemplazan el motor; se bloquean a propósito |
| Código nativo o OpenGL directo | Mods con LWJGL propio | Casi ninguno | No hay contexto de OpenGL que compartir |

- **El caso de Create:** su lógica entraría en la categoría de Mixins, pero su renderizado usa Flywheel, que dibuja con instancias directo en la GPU. Haría falta un backend de Flywheel para el renderizador de Horizon. Ya existe una reescritura en Rust (Create-Horizon), y para mods de ese tamaño reescribir sigue siendo mejor.
- **El dibujo en general:** las llamadas comunes (`GuiGraphics`, modelos de entidad, `BlockEntityRenderer`) se pueden capturar como una lista de comandos y pasarlas al renderizador de Horizon. Lo que habla con OpenGL directo no.
- **NeoForge frente a Fabric:** NeoForge parchea muchos más métodos de vanilla, así que un pack de NeoForge deja más ganchos activos y corre más en Java. Se espera que cueste más rendimiento que uno de Fabric.

## Fases para construirlo

El primer paso es una prueba de concepto pequeña: un solo Mixin de un solo mod corriendo sobre una entidad de Horizon. Cada fase tiene una condición para pasar a la siguiente.

1. **Puente mínimo:** arrancar HotSpot desde un programa de Rust con el crate `jni` o con Panama, y llamar en las dos direcciones. Pasa cuando midas tus propios tiempos de llamada en tu computadora.
2. **Un campo en sombra:** cargar la clase `LivingEntity` de tu jar, conectar `health` a un struct de Rust por memoria compartida y aplicar un Mixin de prueba con `@Inject` en `tick()`. Pasa cuando el Mixin cambie la vida y Rust lo vea.
3. **Medir la cobertura real:** escribir una herramienta que lea los jars de un pack (por ejemplo ATM10), liste cada método y campo vanilla que tocan sus Mixins y lo cuente. Esto te da el tamaño exacto de la tabla de campos y reemplaza las estimaciones de este documento.
4. **Un mod real de Fabric API:** elegir un mod pequeño con lógica (un bloque con block entity) y hacerlo correr entero. Pasa cuando se comporte igual que en Minecraft Java en una prueba lado a lado.
5. **Fabric API completo y más campos:** generar la tabla de campos de forma semiautomática, comparándola con los nombres de Horizon. Pasa cuando corran los 20 mods de Fabric más descargados que no sean de rendimiento.
6. **Dibujo y GUI:** capturar `GuiGraphics` y los renderizadores de entidades como comandos para Horizon.
7. **NeoForge:** aplicar sus parches al cascarón como lo hace Kilt y medir cuánto sube el costo.
8. **Optimización:** perfilar los métodos con más cruces, pasar más estado a memoria compartida y, si hace falta, compilar con anticipación los mods ya tejidos.

Las fases 1 a 3 caben en un proyecto de estudio y te enseñan Rust, FFI y la JVM por dentro. La fase 3 es la más valiosa: dice si la idea escala antes de invertir meses.

## Riesgos

El riesgo más grande no es técnico sino de mantenimiento: la capa depende de partes internas de Horizon que cambian con cada versión, y Horizon no planea darles soporte.

| Riesgo | Por qué importa | Cómo reducirlo |
| --- | --- | --- |
| Estado que no coincide | Un Mixin ve un valor distinto al de Java y el mod falla en silencio | Pruebas lado a lado contra Minecraft Java, como hace Horizon |
| Horizon cambia seguido | El launcher saca versiones muy seguido (la lista de releases va por la 0.2.128); cada cambio puede romper la tabla de campos | Generar la tabla con herramientas, no a mano |
| Sin sandbox | Horizon exige que todo corra con sus controles de permisos; una JVM con acceso total no los cumple | Ofrecerlo como complemento opcional con advertencia clara |
| Tamaño | Hay que llevar un JDK junto al launcher | Descargarlo solo si el usuario activa la capa |
| Mods que asumen todo Java | Reflexión sobre clases internas, hilos propios, OpenGL directo | Lista de incompatibles y parches por mod, como Connector |
| Legal: Mojang | El [EULA](https://www.minecraft.net/es-es/eula) prohibe distribuir versiones modificadas del juego o código de Mojang | Generar el cascarón en la computadora del usuario, desde su jar; nunca subirlo |
| Legal: licencias de mods | Muchos mods son “todos los derechos reservados”; redistribuir jars transformados puede violarlas | Transformar solo en local; nunca publicar jars tejidos ni cachés |

Generar todo en local es lo mismo que ya hacen Fabric al remapear y Horizon al preparar su versión con el `server.jar` del usuario. No soy abogado: si algún día se publica, conviene revisar el EULA y las licencias con calma.

## Fuentes y lo que no se pudo verificar

- [Horizon: docs/mod-browser.md](https://github.com/horizon-rust/horizon/blob/main/docs/mod-browser.md)
- [Horizon: ROADMAP.md](https://github.com/horizon-rust/horizon/blob/main/ROADMAP.md)
- [Horizon: issue #527](https://github.com/horizon-rust/horizon/issues/527)
- [Horizon: documentación de mods](https://playhorizon.dev/docs/mods)
- [Horizon: release 0.2.114](https://newreleases.io/project/github/horizon-rust/horizon/release/launcher@0.2.114)
- [Feed the Mods, 16 de noviembre de 2026](https://www.feed-the-mods.com/horizon-project-sets-out-to-reimplement-minecraft-java/)
- [Sinytra Connector](https://github.com/Sinytra/Connector)
- [Kilt](https://modrinth.com/mod/kilt)
- [Espresso, preguntas frecuentes](https://www.graalvm.org/dev/reference-manual/espresso/faq/)
- [Java-FFI-benchmarks](https://github.com/carldea/Java-FFI-benchmarks)
- [panama-dev, costo de llamadas, 2022](https://mail.openjdk.org/pipermail/panama-dev/2022-February/016200.html)
- [JEP 439, ZGC generacional](https://openjdk.org/jeps/439)
- [EULA de Minecraft](https://www.minecraft.net/es-es/eula)

No verificado:

- El texto de la sección “Java mods from the Mods page (next launcher release)” de Horizon; no se pudo leer.
- El costo de una llamada de nativo a Java (upcall); el rango de la tabla es una estimación.
- Cómo guarda Horizon su estado por dentro; el diseño supone que se puede exponer con un formato fijo.
- Todos los porcentajes de cobertura; salen de la fase 3.
