# Fase 3: qué usan de Minecraft los mods de verdad

**La pregunta:** las fases [1](../fase-1/README.md) y [2](../fase-2/README.md) funcionaron con mods pequeños escritos por nosotros. ¿Cuánto trabajo haría falta para los mods que la gente usa?

**La respuesta:** el tamaño es manejable, pero no alcanza con compartir números: casi todos los mods necesitan también objetos complejos. La [fase 4](../fase-4/README.md) empezó a resolverlos.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## Por qué hacía falta medir

Cada dato de Minecraft que un mod use hay que conectarlo a Rust, como hicimos con la vida. Si cada mod usara datos distintos, el trabajo no terminaría nunca. Si casi todos usan los mismos, conectar unos cuantos serviría para muchos mods.

No lo sabíamos. El plan original tenía porcentajes, pero eran estimaciones. Así que escribimos una herramienta, el **Medidor**, que abre los archivos de los mods y anota qué partes de Minecraft tocan. Solo lee: no ejecuta ningún mod.

## Qué cuenta el Medidor

Sigamos con el mod de la fase 2, que quita vida al principio de `LivingEntity.tick()`. El Medidor anota tres cosas:

| Qué anota | En el ejemplo | Por qué importa |
|---|---|---|
| **Métodos cambiados** | `tick()` | Son los que hay que ejecutar en Java en vez de Rust |
| **Campos que hacen falta** | Los 16 que usa el `tick()` original, más los que use el mod | Son los datos que hay que compartir entre Rust y Java |
| **Métodos que llaman** | `getHealth()`, `setHealth()` y todos los que llama el `tick()` original | Alguien tiene que ejecutarlos: Rust o Java |

Lo importante está en la segunda y la tercera fila: aunque el mod solo agregue una línea, se ejecuta **el método entero** de Mojang. Por eso cuenta todo lo que ese método necesita, y no solo lo que escribió el autor del mod.

## Qué packs medimos

Usamos cuatro packs que ya estaban instalados. Suman 653 archivos y 546 mods distintos.

| | Create+ | Society: Sunlit Valley | Cobbleverse | Un pack pequeño |
|---|---|---|---|---|
| Cargador y versión | NeoForge 1.21.1 | Forge 1.20.1 | Fabric 1.21.1 | Fabric 26.3 |
| Mods leídos | 147 | 354 | 137 | 15 |
| Mods medidos | 126 | 329 | 120 | 9 |
| …de ellos, los que cambian la lógica del juego | 74 | 157 | 74 | 6 |

El plan proponía usar ATM10. Elegimos Create+ porque usa la misma versión y el mismo cargador, y ya lo teníamos. ATM10 tiene más del triple de mods, así que sus números serán mayores.

**Qué queda fuera:**

- **Los mods de rendimiento**, como Sodium, Lithium o ModernFix. Reemplazan partes del motor, y Horizon ya tiene el suyo. La lista está en [`resumir.py`](resumir.py).
- **Lo que solo dibuja o muestra pantallas.** Es otro problema, que se verá más adelante. Aquí medimos la **lógica del juego**: daño, movimiento, recetas, generación del mundo.
- **Los archivos sin código**, que solo traen texturas o datos.

## Resultados

| | Create+ | Society | Cobbleverse | Pack pequeño |
|---|---|---|---|---|
| Métodos cambiados | 1342 | 1625 | 875 | 399 |
| …del total de la lógica del juego | 3 % | 4 % | 2 % | 1 % |
| Campos que hacen falta | 1488 | 1533 | 1412 | 840 |
| …del total | 15 % | 17 % | 14 % | 7 % |
| …que son números simples | 574 | 671 | 543 | 209 |
| Métodos que llaman | 5830 | 5733 | 5382 | 3285 |

La misma información para Create+, en gráfica:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-3-tamano-oscuro.svg">
  <img alt="Gráfica de Create+: 3 % de métodos cambiados, 13 % de métodos que llaman, 15 % de campos, y hasta 64 % de los métodos si todo queda en Java" src="../docs/graficas/fase-3-tamano-claro.svg">
</picture>

Las tres primeras barras son las filas de la tabla. La última responde a "¿y si todo lo que llaman esos métodos también se ejecuta en Java, y lo que llaman esos otros, y así hasta el final?". Se llega hasta el 64 % de la lógica del juego. Es el caso extremo, pero muestra que hay que poner un límite.

## ¿Se vuelve inmanejable al agregar mods?

**Con los datos, no.** Esta gráfica muestra cuántos campos distintos se necesitan según cuántos mods tenga el pack:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-3-crecimiento-oscuro.svg">
  <img alt="Gráfica: los campos necesarios crecen cada vez más despacio al agregar mods en los tres packs" src="../docs/graficas/fase-3-crecimiento-claro.svg">
</picture>

Las líneas se aplanan porque los mods comparten necesidades. En Create+, los primeros 63 mods piden 1037 campos; los otros 63 solo agregan 451. (El orden de los mods cambia el resultado, así que cada punto es el promedio de 200 órdenes al azar.)

Además, lo que sirve para un pack sirve para otros: el 82 % de los campos de Create+ también aparece en alguno de los otros dos packs grandes. En Cobbleverse es el 76 % y en Society el 68 %.

**Con los métodos cambiados es distinto.** Cada mod suele cambiar los suyos: en Create+, el 81 % de los métodos lo cambia un solo mod. La cuenta crece casi en línea recta. No es grave, porque detectarlos es automático desde la fase 1, pero descarta la idea de prepararlos uno por uno a mano.

## ¿Se puede empezar por los datos más usados?

Sería lo natural: conectar los más populares y hacer funcionar muchos mods con poco trabajo. No resulta así.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-3-cobertura-oscuro.svg">
  <img alt="Gráfica: con los 400 campos más usados quedan completos 16 mods de 74; hacen falta 1488 para completarlos todos" src="../docs/graficas/fase-3-cobertura-claro.svg">
</picture>

Un mod necesita **todos** sus datos, y casi siempre usa alguno poco común. Con los 400 campos más usados solo 16 de 74 mods tendrían todo lo que piden. Conviene conectar partes completas del juego (por ejemplo, todo lo de las entidades) en vez de los datos sueltos más populares.

## El problema principal: los objetos

En la fase 2 compartimos números. Un número ocupa siempre lo mismo y basta con saber dónde está. Pero más de la mitad de los campos que usan los mods son **objetos**:

- **Listas y mapas**, como los jugadores conectados o los efectos de una poción. Cambian de tamaño.
- **Otras partes del juego**, como el mundo en el que está una entidad.
- **Objetos con sus propios datos**, como los que lleva un inventario.

Los necesitan 68 de los 74 mods de Create+ que cambian la lógica del juego, 136 de 157 en Society y 66 de 74 en Cobbleverse: **unos 9 de cada 10**. Sin esto, casi ninguno funcionaría completo.

## Qué significa para el diseño

```mermaid
flowchart TD
  A["Un mod cambia un método"] --> B["El método usa datos"]
  A --> C["El método llama a otros"]
  B --> D["Números:<br/>✅ resuelto en la fase 2"]
  B --> E["Objetos:<br/>🟡 inventarios resueltos<br/>en la fase 4"]
  C --> F["Opción 1: los ejecuta Rust"]
  C --> G["Opción 2: se quedan en Java"]
```

**Primero hay que resolver los objetos.** La [fase 4](../fase-4/README.md) empezó por los inventarios y funcionó. Faltan los demás, como los mapas y las listas que crecen.

**Después, decidir quién ejecuta las llamadas.** Las dos opciones tienen un costo:

| Opción | Ventaja | Problema |
|---|---|---|
| Vuelven a Rust | Casi todo el juego sigue en Rust | Horizon necesitaría más de 5000 métodos que se comporten igual que los de Minecraft |
| Se quedan en Java | Se comportan igual, porque son los originales | Hasta el 64 % de la lógica terminaría en Java |

Lo más razonable parece repartir por partes del juego. Por ejemplo, las entidades que un mod toca en Java, y los bloques, la luz y la generación del mundo en Rust. Es una propuesta: falta probarla.

## Lo que esta fase no dice

**No dice cuántos mods funcionarían.** Mide el tamaño del trabajo. Los porcentajes de compatibilidad del [plan original](../docs/planes/01-capa-de-traduccion-jvm.md) siguen siendo estimaciones.

## ¿Se puede confiar en los números?

Los comprobamos por dos caminos independientes:

- **Con Mixin de verdad.** Aplicamos los cambios de Fabric API a Minecraft 26.3 y miramos qué métodos cambiaron realmente. El Medidor acertó 619. Marcó 8 de más (6 solo se aplican en un servidor dedicado) y le faltaron 2.
- **Con `javap`**, la herramienta oficial de Java para inspeccionar clases. Los 16 campos que usa `LivingEntity.tick()` coinciden exactamente.

Aun así, ten en cuenta que:

- **Algunos cambios no se encontraron**: del 2 al 5 % en los packs grandes. Muchos son para otra versión del juego o para otros mods.
- **Se cuentan todos los cambios que un mod declara**, aunque decida no aplicar alguno al arrancar. Los números reales pueden ser algo menores.
- **El 64 % es un techo.** Supone que cada llamada puede llegar a cualquier versión de un método, e incluye los mods de rendimiento.
- **Solo contamos los cambios hechos con Mixin.** El resto del código de los mods también usa Minecraft. Con él, Create+ sube a 1685 campos y 10 068 métodos.
- **Hay cosas que no se ven sin ejecutar el mod**, como un dato que se busca por su nombre mientras el juego corre.

## Lo más usado

En Create+, los datos y métodos que más mods comparten:

| Dato | Qué es | Mods |
|---|---|---|
| `Level.isClientSide` | Si el código corre en el juego del jugador o en el servidor | 36 |
| `Vec3.x`, `.y`, `.z` | Una posición o dirección en el mundo | 24 |
| `Level.random` | El generador de números al azar del mundo | 19 |
| `Entity.tickCount` | La edad de una entidad | 18 |

| Método | Qué hace | Mods que lo cambian |
|---|---|---|
| `Player.tick` | Actualiza a un jugador | 7 |
| `LivingEntity.travel` | Mueve a una criatura | 5 |
| `FallingBlockEntity.tick` | Actualiza un bloque que cae, como la arena | 5 |
| `LivingEntity.hurt` | Aplica daño | 4 |

El resto está en [`resultados.json`](resultados.json).

## Mide tus packs

Necesitas JDK 25 o más nuevo, Python 3 y la [fase 2](../fase-2/README.md) compilada, porque de ahí salen algunas librerías. Tus mods no se ejecutan, no se modifican y no se suben a ningún lado.

1. Copia la plantilla y escribe las rutas de tus packs. El propio archivo explica cada parte:

   ```bash
   cp packs.ejemplo packs.local
   ```

2. Mide. Con cuatro packs tarda menos de un minuto:

   ```bash
   bash medir.sh
   ```

Esto reemplaza `resultados.json`. Las gráficas esperan los tres packs grandes de esta página; con otros, cambia los nombres en `docs/graficas/generar.py`.

Para repetir la comparación con Mixin:

```bash
bash verificar.sh /ruta/a/fabric-api-0.167.0+26.3.jar
```

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `medir.sh` | Mide todos los packs y resume |
| `java/.../Medidor.java` | El centro de todo: busca qué toca cada mod |
| `java/.../Mods.java` | Abre los archivos de los mods, también los que van dentro de otros |
| `java/.../Clases.java` | Lee las clases de Minecraft y sigue sus herencias y llamadas |
| `java/.../Nombres.java` | Traduce nombres. Forge y Fabric llaman distinto a las mismas cosas, y así se pueden comparar |
| `java/.../VerificarConMixin.java` y `verificar.sh` | Comparan el Medidor con Mixin de verdad |
| `resumir.py` | Calcula los totales y escribe `resultados.json` |
