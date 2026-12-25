# Fase 4: un inventario real, guardado en Rust

**La pregunta:** en la [fase 2](../fase-2/README.md) compartimos números, como la vida. ¿Se puede compartir algo más complejo, como los ítems de un inventario?

**La respuesta:** sí, con los inventarios. Una tolva real de Minecraft 26.3 movió ítems entre dos barriles, un mod los transformó por el camino, y todo quedó guardado en la memoria de Rust. Otros objetos, como los mapas o las listas que crecen, siguen pendientes.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## Por qué un ítem es más difícil que un número

La vida de una criatura ocupa 4 bytes y nunca cambia de lugar. Un montón de ítems (en el código, un `ItemStack`; aquí lo llamamos **pila**) da más problemas:

- **Se mueve.** Nace suelto, entra en un barril, pasa a una tolva, lo recoge un jugador. Su dato cambia de sitio todo el tiempo.
- **Tiene partes que Rust no entiende.** Una espada puede tener nombre, encantamientos o datos que inventó un mod.
- **Se puede guardar una referencia.** Un mod puede recordar "esa espada" y volver a usarla después, cuando Rust ya la movió. Si se hace mal, el ítem se duplica o se pierde.

## Cómo lo resolvimos

Cada espacio del inventario es una **casilla** en la memoria de Rust, con cinco números:

| Número | Qué guarda | Ejemplo |
|---|---|---|
| `objeto` | Qué ítem es, según la lista de Minecraft. 0 es vacío | el de la espada de diamante |
| `cantidad` | Cuántos hay | 1 |
| `ficha` | Un número que representa los detalles que Rust no entiende. 0 es "sin detalles" | 3 |
| `version` | Sube cada vez que Rust cambia el contenido por otro | 7 |
| `repetida` | Marca un caso raro: la misma pila puesta en dos casillas | 0 |

```mermaid
flowchart TD
  subgraph J["Java"]
    B["Barril de Minecraft"] --> L["Nuestra lista,<br/>en lugar de la original"]
    F["Ficha 3:<br/>nombre Excalibur"]
  end
  subgraph R["Memoria de Rust"]
    C["casilla 1<br/>espada · 1 · ficha 3"]
  end
  L --> C
  C -. "representa" .-> F
```

Tres ideas hacen que funcione:

**1. Cambiamos la lista de adentro, no el barril.** Todos los inventarios que probamos guardan sus ítems en una lista. Ponemos la nuestra en su lugar. El código del barril y el de los mods no cambia.

**2. La ficha funciona como la de un guardarropa.** Entregas el abrigo y te dan un número. Rust no sabe qué es "Excalibur", pero lleva el número junto con la espada. Cuando Java la necesita, cambia el número por el nombre. Rust mueve la ficha y nunca la copia, para que dos ítems no compartan los mismos detalles.

**3. La versión detecta las referencias viejas.** Si un mod recordaba la espada y Rust ya la movió, la versión no coincide. Para ese mod la pila pasa a estar vacía, y lo que escriba no afecta al ítem verdadero.

## Qué hace la prueba

```mermaid
flowchart TD
  A["Barril de arriba<br/>5 de hierro crudo · Excalibur · 3 de tierra"] --> T["Tolva<br/>con el mod: funde el hierro crudo"]
  T --> B["Barril de abajo<br/>5 lingotes · Excalibur · 3 de tierra"]
```

La tolva y los barriles son los de Minecraft. El [mod de prueba](java/mod-fundidor/mod/fundidor/mixin/HopperMixin.java) está escrito como cualquier mod de Fabric: no sabe que existe Rust. Después de 120 ticks, esto es lo que **Rust lee en su propia memoria**:

```
  barril arriba  vacío
  tolva          vacío
  barril abajo   5 iron_ingot, 1 diamond_sword (ficha 3), 3 dirt
```

La ficha no conserva siempre el mismo número: al pasar de un inventario a otro, Java entrega una nueva con los mismos detalles.

### Qué se comprueba

| Comprobación | Por qué importa |
|---|---|
| Rust ve los lingotes que fundió el mod | Es el objetivo de la fase |
| Los 120 ticks son iguales a los de otra tolva que está toda en Java | Guardar los ítems en Rust no altera el juego |
| Sin el mod, el resultado es igual al de Minecraft sin nada de este proyecto | Nuestros cambios al código tampoco lo alteran |
| La espada conserva su nombre | Los detalles que Rust no entiende no se pierden |
| Rust mueve la espada y pone diamantes, y la tolva los baja | Funciona en las dos direcciones |
| Al guardar el barril y volver a cargarlo, sigue en Rust y con lo mismo | Es lo que pasa al cerrar y abrir un mundo |
| Una referencia vieja a la espada ya no puede cambiarla | Evita ítems duplicados o estropeados |
| No queda ninguna ficha sin dueño | No se acumula basura en memoria |

### La prueba al azar

Los errores con ítems suelen aparecer en combinaciones que a nadie se le ocurre probar. Por eso hay dos inventarios, uno normal y otro en Rust, que reciben **las mismas 200 000 operaciones al azar**: meter, sacar, partir, intercambiar, renombrar, desgastar, cambiar una pila ya sacada, meterla dos veces o reemplazar la lista entera. Cada 25, Rust también intenta un cambio.

Después de cada operación, los dos deben verse iguales desde Java. Después de cada grupo de 25, la memoria de Rust también debe coincidir. Pasa con las tres semillas que usa `probar.sh`.

### Cuánto cuesta

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-4-costo-oscuro.svg">
  <img alt="Gráfica: leer un ítem y su cantidad tarda 2,2 ns en Minecraft puro, 2,8 ns con la capa en un inventario de Java y 5,7 ns en uno de Rust" src="../docs/graficas/fase-4-costo-claro.svg">
</picture>

*Cómo leerla: es lo que tarda en mirar una casilla y preguntar cuántos ítems hay. La barra del medio es un inventario que **no** está en Rust, en un juego donde otros sí lo están.*

- **En Rust tarda de 5,1 a 5,8 ns**, entre 2 y 3 veces más que Minecraft puro (1,9 a 2,3 ns). Recorrer los 27 espacios de un barril toma unas 0,15 millonésimas de segundo.
- **Los inventarios normales casi no lo notan:** 2,7 a 2,9 ns. Si ningún inventario está en Rust, tardan lo mismo que en Minecraft puro.

Son cinco corridas en un Ryzen 7 4700U con OpenJDK 25: sirven como orden de magnitud. En la medición los dos tipos de inventario se usan por turnos. Java se optimiza para lo que más ve, así que si los de Rust se usaran muy poco, cada lectura podría costar más: en algunas pruebas llegó a 9 ns, y hasta a 18 con variantes del código que descartamos.

> **Corrección:** antes publicamos aquí 11,1 ns para Rust y 7,2 ns para los inventarios normales. La medición estaba mal hecha: medía primero un tipo y después el otro, y eso castigaba a los dos. El código que se mide no cambió.

## Cómo correrlo

Necesitas lo mismo que en la [fase 2](../fase-2/README.md#cómo-correrlo): Linux, JDK 25, Rust y Minecraft 26.3 con Fabric.

```bash
bash build.sh
bash run.sh       # la prueba, unos 10 segundos
bash probar.sh    # todas las comprobaciones a la vez, menos de un minuto
```

Otras opciones de `run.sh`: `--sin-mods`, `--minecraft-puro`, `--medir`, `--medir-sin-rust`, `--operaciones N` y `--semilla N` (otra serie de operaciones al azar).

## Lo que aprendimos

**Minecraft cambia la lista entera al cargar.** Cuando abre un mundo guardado, un barril no llena su lista: crea otra y tira la anterior, que era la nuestra. Por eso avisamos cada vez que un objeto cambia una lista de este tipo, en cualquier clase, también las de los mods. Si ese inventario estaba en Rust, la lista nueva se conecta a las mismas casillas.

La prueba al azar y una comprobación agregada después encontraron también dos errores que la escena de la tolva no mostraba.

**La misma pila en dos casillas.** Pasa un instante en código normal: se pone en el destino y después se borra del origen. Si un mod olvida borrarla, queda en las dos. Entonces, si Rust quitaba ítems de una casilla, Java seguía viendo la cantidad de la otra. Ahora esas casillas llevan la marca `repetida` y Rust las separa al cambiarlas.

**Un nombre que se podía borrar desde lejos.** Una referencia vieja ya no podía cambiar la cantidad, pero sí quitarle el nombre a la espada que Rust había movido. Ahora cada ficha guarda su propia copia de los detalles.

## Lo que todavía no cubre

- **Solo inventarios de tamaño fijo.** Las listas que crecen, los mapas y los demás objetos que midió la [fase 3](../fase-3/README.md#el-problema-principal-los-objetos) necesitan su propia solución. La ficha y la versión podrían servir para parte de ellos, pero no lo probamos.
- **Inventarios que cambian de tamaño.** Si la lista nueva no mide lo mismo que la anterior, el programa se detiene con un error claro.
- **Conectar inventarios por sí solo.** Hoy la prueba dice qué barriles van a Rust y cuándo se quitan. En un juego real habría que hacerlo al poner y al romper cada bloque.
- **Partir una pila con detalles desde Rust.** Rust puede moverla o quitarle ítems. Dividirla en dos lo tiene que hacer Java. La [fase 5](../fase-5/README.md) lo resuelve.
- **Guardar la partida.** Rust no puede escribir los detalles en el disco por su cuenta: solo tiene el número de ficha. La fase 5 los traduce a texto.
- **Horizon.** El programa de Rust sigue siendo nuestro. Horizon guarda sus inventarios [de otra manera](../docs/horizon.md), y la fase 5 se ocupa de eso.
- **Varios hilos** a la vez, y un mod real completo.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `rust-host/src/inventario.rs` | Las casillas y lo que Rust puede hacer con ellas |
| `rust-host/src/main.rs` | La prueba completa y sus comprobaciones |
| `../capa/java-juego/.../InventarioRust.java` | La lista que ponemos dentro de cada inventario, y las fichas |
| `../capa/java/.../Ligados.java` | Decide si la cantidad de una pila se lee de Java o de Rust, y avisa cuando cambia una lista |
| `../capa/java/.../GeneradorCascaron.java` | Reescribe `ItemStack` para que pregunte a `Ligados` |
| `java/escena/.../Escena.java` | Los barriles y la tolva |
| `java/escena/.../Azar.java` | La prueba al azar |
| `java/mod-fundidor/` | El mod de prueba |

La carpeta [`capa/`](../capa/) tiene el código común a las fases 2, 4, 5 y 6. Los archivos de `build/clases-transformadas/` contienen código de Mojang modificado: se generan solo en tu computadora y git los ignora. **No los compartas.**
