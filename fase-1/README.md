# Fase 1: unir Rust y Java con un horno de imitación

**La pregunta:** ¿puede un programa de Rust ejecutar un mod de Java sobre datos que guarda Rust, sin volverse lento?

**La respuesta:** sí. El mod funcionó, Rust vio los cambios en su propia memoria, y medimos cuánto cuesta cada paso.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## Por qué un horno de imitación

Antes de tocar el código de Minecraft, que es enorme, convenía probar el mecanismo con algo pequeño que pudiéramos controlar. Escribimos un horno parecido al del juego, con cuatro datos: combustible, progreso, tiempo por objeto y objetos terminados. En cada tick gasta combustible y avanza la cocción.

El horno está escrito **dos veces**: en Java, haciendo el papel de Minecraft, y en Rust, haciendo el papel de Horizon. Así se puede comprobar que las dos versiones dan lo mismo.

No hay nada de Minecraft ni de Horizon en esta carpeta.

## Qué hace el mod de prueba

Está en [`FurnaceTurboMixin.java`](java/mod-turbo/mod/turbo/mixin/FurnaceTurboMixin.java), escrito igual que un mod de Fabric. Cambia tres cosas, y cada una prueba algo distinto:

| Cambio | Qué prueba |
|---|---|
| El horno avanza 4 pasos por tick en vez de 1 | Que un mod puede cambiar algo **en medio** de un método |
| Si se queda sin combustible, le regala más | Que un mod puede leer y escribir un dato que está en Rust |
| Lleva su propia cuenta de ticks | Que un mod puede agregar datos nuevos, que se quedan en Java |

## Qué se demostró

1. **Rust puede arrancar Java por dentro.** Los dos corren en el mismo programa, no en dos que se hablan entre sí.
2. **Mixin funciona sin Fabric.** Mixin necesita que alguien le sirva las clases del juego. Normalmente lo hace Fabric; aquí lo hace un servicio nuestro de unas 100 líneas.
3. **Los datos pueden vivir en Rust.** Al cargar el horno de Java, cada lectura y escritura de sus datos se redirige a la memoria de Rust.
4. **Rust sabe qué cambió el mod.** Se compara cada método antes y después. Si nadie cambió `tick()`, Rust usa su propia versión; si alguien lo hizo, llama a la de Java.
5. **No hay que copiar nada de vuelta.** Cuando Java termina, los valores nuevos ya están en la memoria de Rust.

## Requisitos

No necesitas Minecraft para esta fase.

- JDK 21 o más nuevo (con JDK 21 la API de memoria de Panama es "preview"; `build.sh` lo detecta y pone las banderas que hacen falta).
- Maven (solo para descargar Mixin y ASM). No hace falta si los jars ya están en `java/lib`; el launcher de Horizon los trae en `~/.local/share/horizon-launcher/minecraft/libraries` (sponge-mixin, asm, guava, failureaccess y gson).
- Rust estable con `cargo`.
- Probado en Linux x86_64. En macOS debería funcionar igual. En Windows hace falta WSL, o adaptar los scripts (el separador del classpath en `javac` es `;` en vez de `:`).

## Cómo compilarlo y correrlo

```bash
bash build.sh                          # compila los 3 jars de Java y el host de Rust
bash run.sh                            # con el mod: tick() corre en Java con el Mixin, más mediciones
bash run.sh --sin-mods                 # sin mods: la tabla de ganchos queda vacía, todo corre en Rust
bash run.sh --sin-mods --forzar-java   # corre el tick() vanilla en Java y comprueba que da lo mismo que Rust
bash run.sh --sin-medir                # solo la demostración, sin las mediciones
bash run.sh --hornos 10000             # más hornos
```

Lo que vas a ver con `bash run.sh` (los números cambian en cada máquina):

```
[rust] 1000 hornos en memoria de Rust, 16 bytes cada uno, desde 0x55a509e8be40
[jvm]  HotSpot arrancado dentro del proceso en 57.1 ms
[java] cascarón listo, 1 config(s) de Mixin, 151.2 ms
[java] clase vanilla.simulado.FurnaceBlockEntity cargada en 110.6 ms
[rust] tabla de ganchos: {"tick()V"}

Después de 400 ticks:
  horno   | Rust puro (sin mod)                 | con la capa (tick en Java con Mixin)
  #0      | lit=0    prog=150 cocinados=0       | lit=50   prog=0   cocinados=8
  total de ítems cocinados: Rust puro = 1428, con la capa = 8000
  campo @Unique del mod (vive en Java) en el horno #0: turboTicks = 400

OK: Rust ve en su propia memoria los cambios que hizo el Mixin.
```

### Cómo leer esa salida

- **`tabla de ganchos: {"tick()V"}`**: el mod cambió un solo método, `tick()`. (La `V` indica que no devuelve nada.)
- **`lit`**: combustible que queda. **`prog`**: cuánto lleva cocinado el objeto actual, de 200. **`cocinados`**: objetos terminados.
- **Rust puro, 1428**: lo que cocinan los 1000 hornos en 400 ticks sin mod. Muchos se quedan sin combustible.
- **Con la capa, 8000**: lo mismo con el mod. Con combustible infinito y 4 pasos por tick, cada horno termina 8 objetos (400 × 4 ÷ 200).
- **`turboTicks = 400`**: el dato que agregó el mod. Contó los 400 ticks, y vive en Java.

## Cómo está armado

```
fase-1/
├── build.sh, run.sh                 compilar y correr
├── RESULTADOS.md                    las mediciones y qué significan
├── rust-host/                       EL LADO RUST (hace de Horizon)
│   └── src/
│       ├── main.rs                  la demostración completa y las mediciones del lado Rust
│       ├── estado.rs                HornoEstado (#[repr(C)]), su tick() en Rust y la tabla de campos
│       └── jvm.rs                   arrancar la JVM y las funciones de Rust que Java llama
└── java/
    ├── vanilla/                     IMITACIÓN de una clase de Minecraft (FurnaceBlockEntity)
    ├── mod-turbo/                   un mod de ejemplo: un Mixin y su turbo.mixins.json
    └── runtime/horizon/capa/        EL LADO JAVA DE LA CAPA
        ├── Puente.java              la puerta que usa Rust (iniciar, crear proxies, ganchos)
        ├── CargadorCascaron.java    cargador de clases: Mixin, luego cascarón, y la tabla de ganchos
        ├── GeneradorCascaron.java   reescribe los campos para que vivan en Rust (con ASM)
        ├── MemoriaRust.java         lecturas y escrituras a la memoria de Rust (Panama)
        ├── Banco.java               mediciones del lado Java
        └── mixin/                   el servicio que Mixin necesita para correr fuera de Fabric
```

## El recorrido de un tick con gancho

Esta sección y las siguientes son para quien quiera leer el código.

1. `estado.rs` define `HornoEstado` con `#[repr(C)]`, así su forma en memoria es fija: `litTime` en el byte 0, `cookingProgress` en el 4, y así. Rust genera la **tabla de campos** con `offset_of!` y se la pasa a Java.
2. `Puente.iniciar` crea el `CargadorCascaron` y arranca Mixin con `turbo.mixins.json`.
3. Al cargar `FurnaceBlockEntity`, el cargador:
   - le aplica el Mixin al bytecode vanilla real (por eso `@Redirect` encuentra la llamada a `getCookSpeed()`),
   - anota que `tick()V` cambió (tabla de ganchos),
   - y el `GeneradorCascaron` cambia cada `GETFIELD litTime` por `horizon$leer$litTime(this)`, que lee `horizon$dir + 0` con `MemoriaRust`.
4. Rust crea un proxy de Java por cada horno, con la dirección de su struct, y guarda una referencia global a cada uno.
5. En cada tick, Rust revisa la tabla: `tick()` tiene gancho, así que llama al `tick()` del proxy por JNI.
6. Ese `tick()` es el de Mojang más el parche del mod, pero cada campo que toca es memoria de Rust. Cuando vuelve, Rust lee su struct y ya tiene los valores nuevos.

## Para ver la clase transformada

`bash run.sh` guarda la clase final (después de Mixin y del cascarón) en `build/clases-transformadas/`. Puedes verla con:

```bash
javap -p -c build/clases-transformadas/vanilla/simulado/FurnaceBlockEntity.class
```

Vas a ver el `tick()` original con las llamadas `handler$...turbo$refuel` y `redirect$...turbo$speedUp` que metió Mixin, y los `invokestatic horizon$leer$...` en lugar de los campos.

## Experimentos para aprender

- Cambia el `return 4;` del Mixin por otro número y mira cómo cambia el total de ítems.
- Quita el `@Redirect` y deja solo el `@Inject`: la tabla de ganchos sigue marcando `tick()V`.
- Agrega un campo nuevo a `HornoEstado` y a `FurnaceBlockEntity`, y su línea en `tabla_campos()`.
- Comenta una línea de `tabla_campos()`: la clase falla con `NoSuchFieldError` o queda con un campo que ya no está sincronizado con Rust. Ese es justo el riesgo de mantener la tabla.

## Límites de esta prueba

Los dos primeros se resolvieron en la [fase 2](../fase-2/README.md), que también le puso límites a la memoria.

- **El constructor:** el cascarón agrega un constructor `(long dir)` que solo llama al constructor vacío del padre. Sirve porque aquí el padre es `Object`. Con `LivingEntity` el padre es `Entity`, que pide argumentos y hace trabajo al construirse.
- **Un solo nivel de clases:** solo se reconocen campos accedidos con su dueño exacto. Los campos heredados (`Entity` → `LivingEntity` → `Mob`) necesitan que la tabla entienda la jerarquía.
- **Lo que llama un método con gancho corre en Java:** dentro de `tick()`, la llamada a `getCookSpeed()` también corre en Java (sobre la memoria de Rust). El diseño dice que esas llamadas deberían volver a Rust; eso falta.
- **Memoria sin límites:** `MemoriaRust` usa un segmento que cubre toda la memoria del proceso. Es rápido pero inseguro; la versión real debería usar segmentos con el tamaño exacto de cada región.
- **Un solo hilo:** todo corre en el hilo principal. No se probaron varios hilos, ni el recolector de basura bajo carga, ni excepciones de los mods en medio de un tick.

## Licencias y código de terceros

Este proyecto no incluye ni descarga código de Mojang. Mixin (licencia MIT) y ASM (licencia BSD) los descarga Maven al compilar, no van incluidos en esta carpeta.
