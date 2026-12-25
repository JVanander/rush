# Fase 2: la vida de una entidad real, guardada en Rust

**La pregunta:** lo que funcionó con un horno de imitación, ¿funciona con el código verdadero de Minecraft?

**La respuesta:** sí, con una entidad y cinco datos. Un mod cambió la vida de una entidad real de Minecraft 26.3 y Rust lo vio en su propia memoria.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md): explica esta misma prueba paso a paso. Las palabras técnicas están en el [glosario](../docs/glosario.md).

## Por qué no bastaba con la fase 1

El horno de imitación era fácil: una sola clase, cuatro números, y todo escrito por nosotros. Una entidad de Minecraft es otra cosa:

- **Hereda de otras clases.** Unos datos los define `LivingEntity` y otros `Entity`, la clase en la que se basa.
- **Hace mucho trabajo al crearse.** Su constructor prepara decenas de cosas y necesita que exista un mundo.
- **Necesita el juego arrancado.** No se puede crear una entidad si Minecraft no ha cargado sus registros de bloques, objetos, biomas y demás.

## Qué hace la prueba

```mermaid
flowchart TD
  A["1. Rust crea 100 entidades<br/>en su memoria, con su vida"] --> B["2. Arranca Java y carga<br/>Minecraft con el mod"]
  B --> C["3. Crea 100 entidades reales<br/>y conecta cada una con sus datos"]
  C --> D["4. Las actualiza 8 veces<br/>con el código de Mojang"]
  D --> E["5. Rust revisa su memoria<br/>y comprueba los valores"]
```

1. **Rust crea los datos.** Cada entidad empieza con 6, 7, 8, 9 o 10 de vida.
2. **Java carga Minecraft**, sin ventana ni servidor. En ese momento se aplican el mod y nuestros cambios.
3. **Se crean las entidades de Java.** Son soportes para armadura: tienen vida y caen, pero no piensan. Los animales y monstruos necesitan un servidor completo para su inteligencia.
4. **Se ejecuta `tick()` completo**, sin recortarle nada. Al principio, [el mod](java/mod-vida/mod/vida/mixin/LivingEntityMixin.java) resta medio punto de vida.
5. **Rust comprueba** que cada valor sea exactamente el esperado. Si uno falla, la prueba termina con error.

Las entidades están en un mundo vacío a 200 bloques de altura, así que además van cayendo. Eso permite comprobar que el resto del código de Mojang también corre.

## Cómo correrlo

Necesitas:

- Linux
- JDK 25 o más nuevo
- Rust
- Minecraft 26.3 con una instancia de Fabric, instalado desde un launcher. De Fabric salen Mixin y ASM, las librerías que usamos

No se descarga nada de Minecraft: se usa tu copia, sin modificarla.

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

La línea azul es la vida de la primera entidad, **leída por Rust en su propia memoria**. Baja medio punto por tick, justo lo que resta el mod. La gris es la misma prueba sin el mod.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-2-vida-oscuro.svg">
  <img alt="Gráfica: con el mod, la vida baja de 6 a 2 en 8 ticks; sin el mod se queda en 6" src="../docs/graficas/fase-2-vida-claro.svg">
</picture>

Esto imprime el programa para las dos primeras entidades:

```
  nº    | vida al inicio | vida ahora, leída en Rust | hurtTime | tickCount
  #0    | 6              | 2                         | 2        | 8
  #1    | 7              | 3                         | 2        | 8
```

La vida bajó 4 puntos (8 ticks × 0,5). `hurtTime` empezó en 10 y el código de Mojang le resta 1 por tick. `tickCount` es la edad, 8 ticks: la suma nuestro mundo de prueba antes de cada `tick()`, igual que hace el servidor en el juego normal.

### Qué se comprueba

| Comprobación | Por qué importa |
|---|---|
| Rust ve la vida que cambió el mod | Es el objetivo de la fase |
| Sin el mod, la vida no cambia | Demuestra que el cambio viene del mod y no de un error nuestro |
| Rust ve los datos que cambia el código de Mojang | No solo funciona con lo que toca el mod |
| `tick()` llega hasta el final las 8 veces | El método de Mojang corre completo, sin interrumpirse |
| Rust cambia la vida y Java la ve | La memoria compartida funciona en las dos direcciones |
| Al pedir 999 de vida, queda en 20 | Se siguen respetando las reglas de Mojang: 20 es el máximo de esta entidad |
| Minecraft enviaría a los jugadores la vida que está en Rust | El aviso a los clientes sigue funcionando |
| La caída es idéntica a la de Minecraft sin nuestros cambios | Nuestra capa no altera el comportamiento: 2.109552502632141 en los dos casos |

Todas pasan. La última compara dos programas distintos, `run.sh --sin-mods` y `run.sh --minecraft-puro`, y hay que mirarla a mano.

### Cuánto cuesta

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-2-costo-oscuro.svg">
  <img alt="Gráfica: getHealth() tarda 3,2 ns en Minecraft puro y 10,4 ns con la vida en Rust" src="../docs/graficas/fase-2-costo-claro.svg">
</picture>

`getHealth()` tardó de 9,8 a 10,5 ns con la vida en Rust (seis corridas) y de 3,1 a 3,4 ns en Minecraft puro (tres corridas), en un Ryzen 7 4700U con OpenJDK 25. Es orden de magnitud, no un banco de pruebas formal.

¿Es mucho? Leer la vida de 1000 entidades una vez tarda unos 0,01 milisegundos, y un tick tiene 50. Parte del costo extra es que cada lectura revisa si ese dato está conectado a Rust.

## Lo que aprendimos

Cuatro cosas no salieron como esperábamos.

### La vida no es un campo

El plan decía "conectar el campo `health`", pero ese campo no existe en Minecraft 26.3. La vida está en una lista llamada `SynchedEntityData`, donde el juego guarda los datos que debe enviar a los jugadores cuando cambian. Cada dato ocupa una casilla.

Podíamos cambiar los métodos `getHealth()` y `setHealth()`, pero otros mods también los cambian y habría conflictos. Conectamos **la casilla**. Los métodos quedan como los escribió Mojang.

### Un dato puede aparecer con otro dueño

La edad (`tickCount`) la define `Entity`, pero en el código ya compilado aparece a menudo como `LivingEntity.tickCount`. Si buscáramos solo el nombre exacto, se nos escaparían accesos y habría dos edades distintas: una en Java y otra en Rust. Por eso el programa sube por las clases de las que hereda hasta encontrar al verdadero dueño.

### Crear una entidad borraba los datos de Rust

El constructor de Mojang pone todos los datos en su valor inicial. Si la entidad ya estuviera conectada, borraría la vida que Rust le había dado. La solución es un **borrador**: mientras se construye, la entidad escribe en un espacio que no es de nadie, y al terminar se conecta a sus datos reales.

### Parecía que el mod cambiaba más de lo que cambiaba

Para saber qué métodos cambió un mod, comparamos cada uno antes y después. La primera vez salieron muchos, cuando el mod solo toca `tick()`. Mixin había recalculado información interna que no afecta lo que hace el código. Ahora la comparación la ignora.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `rust-host/src/estado.rs` | Los datos de cada entidad y la tabla que le dice a Java dónde están |
| `rust-host/src/main.rs` | La prueba completa y sus comprobaciones |
| `../capa/java/.../GeneradorCascaron.java` | Reescribe las clases para que sus campos vivan en Rust |
| `../capa/java/.../DatosSincronizados.java` | Conecta datos como la vida |
| `../capa/java/.../MemoriaRust.java` | Lee y escribe la memoria de Rust, sin poder salirse del bloque de entidades |
| `../capa/java/.../Puente.java` | Lo que Rust llama en Java |
| `java/mundo/` | Un mundo vacío, lo mínimo para que `tick()` pueda correr |
| `java/mod-vida/` | El mod de prueba |

## Lo que todavía no cubre

- **Horizon.** El programa de Rust es nuestro y hace su papel. Falta ver cómo guarda Horizon sus entidades y si esto encaja.
- **Animales y monstruos.** Su inteligencia necesita un servidor completo, y nuestro mundo vacío no lo es.
- **Datos que no sean números.** La posición, por ejemplo, es un objeto con tres coordenadas, y sigue en Java. La [fase 3](../fase-3/README.md) midió que más de la mitad de los datos que usan los mods son así, y la [fase 4](../fase-4/README.md) resolvió los inventarios.
- **Entidades creadas por un mod.** Si un mod hace aparecer una entidad, nadie le asigna espacio en Rust. Se quedaría en el borrador, mezclando sus datos con los de otras.
- **Varios hilos o varios mundos** a la vez.
- **El tiempo de arranque.** Cargar Minecraft tarda de 6 a 8 segundos aquí. Casi todo es del propio juego: sin nuestra capa tarda 7,4.

Los archivos de `build/clases-transformadas/` contienen código de Mojang modificado. Se generan solo en tu computadora y git los ignora: **no los compartas**.
