# Fase 3: qué tocan los mods de verdad

Las fases [1](../fase-1/README.md) y [2](../fase-2/README.md) probaron que el mecanismo funciona con un mod pequeño. Esta fase mide **cuánto trabajo haría falta para packs reales**, leyendo 653 jars de cuatro packs (546 mods distintos).

## La respuesta corta

**El tamaño es manejable, pero la técnica de la fase 2 no alcanza sola.**

- En los packs grandes, los Mixins cambian solo del 2 al 4 % de los métodos de la lógica del juego.
- Para eso necesitan unos 1 500 campos de Minecraft, y la cuenta crece cada vez más despacio al agregar mods.
- Más de la mitad de esos campos son **objetos** (listas, inventarios, mundos). La fase 2 solo sabe compartir números.
- Los métodos cambiados llaman a otros 5 400 a 5 800. Alguien tiene que ejecutarlos: Rust, con el mismo comportamiento, o Java.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-3-tamano-oscuro.svg">
  <img alt="Gráfica de Create+: 3 % de métodos cambiados, 13 % de métodos que llaman, 15 % de campos, y hasta 64 % de los métodos si todo queda en Java" src="../docs/graficas/fase-3-tamano-claro.svg">
</picture>

## Qué se midió

| | Create+ | Society: Sunlit Valley | Cobbleverse | Un pack pequeño |
|---|---|---|---|---|
| Versión | NeoForge 1.21.1 | Forge 1.20.1 | Fabric 1.21.1 | Fabric 26.3 |
| Mods leídos | 147 | 354 | 137 | 15 |
| Mods con código, sin los de rendimiento | 126 | 329 | 120 | 9 |
| …cuyos Mixins tocan la lógica del juego | 74 | 157 | 74 | 6 |
| Métodos cambiados | 1342 | 1625 | 875 | 399 |
| Campos que hacen falta | 1488 | 1533 | 1412 | 840 |
| …de ellos, números | 574 | 671 | 543 | 209 |
| Métodos que llaman | 5830 | 5733 | 5382 | 3285 |

El plan proponía ATM10. Usé Create+ porque tiene la misma versión y el mismo cargador, y ya estaba instalado. ATM10 tiene más del triple de mods, así que sus números serán mayores.

"Lógica del juego" deja fuera las clases que solo dibujan o manejan la pantalla. Los mods de rendimiento (Sodium, Lithium, ModernFix...) también quedan fuera, porque Horizon ya hace ese trabajo en Rust; la lista está en [`resumir.py`](resumir.py).

## ¿Escala?

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-3-crecimiento-oscuro.svg">
  <img alt="Gráfica: los campos necesarios crecen cada vez más despacio al agregar mods en los tres packs" src="../docs/graficas/fase-3-crecimiento-claro.svg">
</picture>

**A favor:** muchos mods usan lo mismo. En Create+, los primeros 63 mods piden 1037 campos y los otros 63 solo agregan 451. Además, el 82 % de los campos de Create+ también aparece en alguno de los otros dos packs grandes (68 % en Society, 76 % en Cobbleverse). Lo que se conecte para un pack sirve para otros.

**En contra:** los *métodos* cambiados casi no se repiten. En Create+, el 81 % lo cambia un solo mod, así que esa cuenta sigue subiendo casi en línea recta. Por eso los ganchos deben generarse solos, como en la fase 2, y nunca escribirse a mano.

Tampoco hay atajo con los campos. Un mod necesita **todos** los suyos, y casi siempre usa alguno poco común:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-3-cobertura-oscuro.svg">
  <img alt="Gráfica: con los 400 campos más usados quedan completos 16 mods de 74; hacen falta 1488 para completarlos todos" src="../docs/graficas/fase-3-cobertura-claro.svg">
</picture>

Con los 400 campos más usados solo quedarían completos 16 de 74 mods.

## Qué significa para el diseño

```mermaid
flowchart TD
  A["Un mod cambia<br/>un método"] --> B["Usa campos"]
  A --> C["Llama a otros métodos"]
  B --> D["✅ Números<br/>resuelto en la fase 2"]
  B --> E["❌ Objetos<br/>falta resolver"]
  C --> F["¿Los ejecuta Rust?<br/>Unos 5 800 con el mismo<br/>comportamiento"]
  C --> G["¿Se quedan en Java?<br/>Hasta 64 % de la lógica<br/>corre en Java"]
```

1. **Falta compartir objetos.** Es el hueco más grande: 914 de los 1488 campos de Create+ no son números simples.
2. **Hay que decidir quién ejecuta las llamadas.** Devolver todo a Rust exige que Horizon tenga miles de métodos equivalentes. Dejarlo todo en Java convierte a Rust en poco más que un almacén de datos. Lo razonable parece un punto medio, por partes del juego: por ejemplo, entidades en Java cuando un mod las toca, y bloques, luz y generación en Rust.
3. **La tabla de campos se puede generar sola.** Son unas 300 clases por pack grande, demasiadas para escribirlas a mano.

Esta fase **no** dice qué porcentaje de mods funcionaría. Los porcentajes de compatibilidad del [plan principal](../docs/planes/01-capa-de-traduccion-jvm.md) siguen siendo estimaciones.

## ¿Se puede confiar en los números?

- **Contra Mixin de verdad:** apliqué los Mixins de Fabric API a Minecraft 26.3 y comparé qué métodos cambiaron. Coinciden 619. El Medidor marca 8 de más (6 solo se aplican en un servidor dedicado) y le faltan 2.
- **Contra `javap`:** los 16 campos que usa `LivingEntity.tick()` coinciden exactamente.
- **Métodos no encontrados:** del 0,3 al 4,6 % de los que piden los Mixins, según el pack. Muchos son para otra versión del juego o para otros mods.

Hay que leerlos con estas salvedades:

- Se cuentan todos los Mixins declarados, aunque un mod decida no aplicar alguno al arrancar.
- El 64 % de "si todo queda en Java" es un **techo**: supone que cada llamada puede llegar a todas las versiones de un método, e incluye los mods de rendimiento.
- No se ve lo que un mod busca por nombre mientras corre (reflexión).
- Aparte de los Mixins, el código normal de los mods también usa Minecraft. Con él, Create+ sube a 1685 campos y 10 068 métodos.

## Lo más tocado

| Campo más usado en Create+ | Mods | | Método más cambiado en Create+ | Mods |
|---|---|---|---|---|
| `Level.isClientSide` | 36 | | `Player.tick` | 7 |
| `Vec3.x`, `.y`, `.z` | 24 | | `LivingEntity.travel` | 5 |
| `Level.random` | 19 | | `FallingBlockEntity.tick` | 5 |
| `Entity.tickCount` | 18 | | `LivingEntity.hurt` | 4 |

Los conteos completos están en [`resultados.json`](resultados.json).

## Mide tus packs

Necesitas JDK 25 o más nuevo, Python 3 y la [fase 2](../fase-2/README.md) compilada. Los jars solo se leen: no se ejecutan, no se cambian y no se suben a ningún lado.

```bash
cp packs.ejemplo packs.local   # y pon tus rutas
bash medir.sh
```

`medir.sh` reemplaza `resultados.json`. Las gráficas esperan los tres packs grandes de aquí; con otros, ajusta los nombres en `docs/graficas/generar.py`.

Para repetir la comparación con Mixin:

```bash
bash verificar.sh /ruta/a/fabric-api-0.167.0+26.3.jar
```

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `java/.../Medidor.java` | Busca qué toca cada Mixin y cada mod |
| `java/.../Clases.java` | Lee las clases de Minecraft y sigue herencia y llamadas |
| `java/.../Mods.java` | Abre los jars, también los que van dentro de otros |
| `java/.../Nombres.java` | Traduce los nombres de Forge y Fabric a los de Mojang |
| `java/.../VerificarConMixin.java` | Compara el Medidor con Mixin real |
| `resumir.py` | Calcula los resultados y escribe `resultados.json` |
