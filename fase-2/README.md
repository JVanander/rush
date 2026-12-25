# Fase 2: la vida de una entidad real, guardada en Rust

La [fase 1](../fase-1/README.md) probó la idea con un horno de imitación. Esta fase la prueba con **Minecraft 26.3 de verdad**: carga la clase `LivingEntity` del jar que ya tienes instalado, guarda su vida en un struct de Rust y le aplica un Mixin escrito como el de cualquier mod de Fabric.

## Qué pasa, en pocas palabras

1. Rust crea 100 entidades en su memoria. Cada una tiene su vida.
2. Arranca Java dentro del mismo programa y carga Minecraft, sin ventana ni servidor.
3. Por cada entidad de Rust crea un soporte para armadura real y lo conecta a sus datos.
4. Corre 8 veces el `tick()` completo de Mojang. El mod le quita medio punto de vida cada vez.
5. Rust mira su propia memoria: la vida bajó de 6 a 2. Nadie copió nada.

```mermaid
flowchart LR
  A["Rust crea<br/>100 entidades"] --> B["Java carga<br/>Minecraft y el mod"] --> C["Cada objeto de Java<br/>se conecta a sus datos"] --> D["8 ticks<br/>completos"] --> E["Rust revisa<br/>su memoria"]
```

¿Palabras nuevas? Hay una explicación desde cero en [Cómo funciona](../docs/como-funciona.md).

## Cómo correrlo

Necesitas Linux, JDK 25 o más nuevo, Rust, y Minecraft 26.3 con una instancia de Fabric instalada (de ahí salen Mixin y ASM). No se descarga nada de Minecraft: se usa tu copia.

```bash
bash build.sh
bash run.sh                    # con el mod
bash run.sh --sin-mods         # sin el mod: la vida no debe cambiar
bash run.sh --minecraft-puro   # el mismo escenario sin la capa, para comparar
```

Por defecto busca Minecraft en la carpeta de Horizon Launcher. Para usar otra:

```bash
MINECRAFT_DIR=~/.minecraft bash build.sh
```

Usa el mismo `MINECRAFT_DIR` también con `run.sh`.

## Resultado

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-2-vida-oscuro.svg">
  <img alt="Gráfica: con el mod, la vida baja de 6 a 2 en 8 ticks; sin el mod se queda en 6" src="../docs/graficas/fase-2-vida-claro.svg">
</picture>

```
  nº    | vida al inicio | vida ahora, leída en Rust | hurtTime | tickCount
  #0    | 6              | 2                         | 2        | 8
  #1    | 7              | 3                         | 2        | 8
```

| Comprobación | Resultado |
|---|---|
| Rust ve la vida que cambió el Mixin | ✔ |
| Sin el mod, la vida no cambia | ✔ |
| Rust ve los campos que cambia el código de Mojang, también los heredados de `Entity` | ✔ |
| `tick()` corre entero, de principio a fin | ✔ |
| Rust cambia la vida y Java la ve sin que nadie le avise | ✔ |
| `setHealth(999)` respeta la vida máxima | ✔ |
| Minecraft mandaría a los clientes el valor que está en Rust | ✔ |
| `fallDistance` igual a Minecraft puro (2.109552502632141) | ✔ |

### Cuánto cuesta

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-2-costo-oscuro.svg">
  <img alt="Gráfica: getHealth() tarda 3,2 ns en Minecraft puro y 10,4 ns con la vida en Rust" src="../docs/graficas/fase-2-costo-claro.svg">
</picture>

`getHealth()` tardó de 9,8 a 10,5 ns con la vida en Rust (seis corridas) y de 3,1 a 3,4 ns en Minecraft puro (tres corridas), en un Ryzen 7 4700U con OpenJDK 25. Es orden de magnitud, no un banco de pruebas formal.

## Lo que aprendimos

**`LivingEntity.health` no existe.** El plan original suponía un campo normal. En la 26.3 la vida está en `SynchedEntityData`, una lista de celdas que Minecraft usa para avisar a los clientes de cada cambio. Conectamos la celda, no los métodos `getHealth` y `setHealth`; así esos métodos conservan su código original y un mod puede seguir parcheándolos.

**Los campos heredados engañan.** Java escribe `LivingEntity.tickCount` aunque el campo sea de `Entity`. El cascarón sube por las clases padre hasta encontrar al dueño.

**El constructor de Mojang puede correr.** Mientras lo hace, sus escrituras van a un struct "borrador" que no es de nadie. Después el objeto se conecta a sus datos de verdad, y así no pisa los de Rust.

**Los ganchos falsos.** Mixin recalcula datos internos de toda la clase, y nuestra comparación marcaba como parcheados métodos que ningún mod tocó. Con la clase pequeña de la fase 1 no se notaba. Ahora solo sale `tick()`.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `rust-host/src/estado.rs` | Los datos de cada entidad y la tabla que le dice a Java dónde están |
| `rust-host/src/main.rs` | La prueba completa y sus comprobaciones |
| `java/runtime/.../GeneradorCascaron.java` | Reescribe las clases para que sus campos vivan en Rust |
| `java/runtime/.../DatosSincronizados.java` | Conecta datos como la vida |
| `java/runtime/.../MemoriaRust.java` | Lee y escribe la memoria de Rust, sin poder salirse del bloque de entidades |
| `java/runtime/.../Puente.java` | Lo que Rust llama en Java |
| `java/mundo/` | Un mundo vacío, lo mínimo para que `tick()` pueda correr |
| `java/mod-vida/` | El mod de prueba |

## Lo que todavía no cubre

- **No está conectado a Horizon.** El struct de Rust es nuestro; falta ver cómo guarda Horizon sus entidades.
- **Sin inteligencia artificial.** Los animales y monstruos necesitan un servidor completo (`ServerLevel`). Por eso la prueba usa soportes para armadura.
- **Solo cinco datos por entidad**, de tipo `int`, `float` o `double`. La posición, por ejemplo, es un objeto (`Vec3`) y sigue en Java.
- **Entidades que cree un mod por su cuenta:** quedarían en el borrador, compartiendo datos. Falta que Rust les dé su propio espacio.
- **Un solo hilo y un solo mundo.**
- **Arranque lento:** cargar los registros de Minecraft tarda de 6 a 8 segundos aquí, casi todo del propio Minecraft (7,4 s sin la capa).

Los archivos de `build/clases-transformadas/` contienen código de Mojang modificado. Se generan solo en tu computadora y git los ignora: **no los compartas**.
