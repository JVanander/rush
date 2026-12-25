# Cómo funciona

Esta página explica la idea sin dar por hecho que sabes Rust o Java por dentro. Al final hay un [glosario](#glosario).

## El problema

Un mod de Java casi nunca trae todo su código aparte. Muchos **cambian métodos de Minecraft**: "cuando una entidad haga su `tick()`, haz también esto". Para eso necesitan que las clases de Minecraft existan. En un juego escrito en Rust no existen.

Reescribir Minecraft entero en Java otra vez no tendría sentido. La salida que probamos: usar las clases reales de Minecraft como **cascarón**. Conservan su código, pero sus datos viven en Rust.

## 1. Preparar una clase

Pasa una vez por clase, al cargarla. Todo ocurre en la memoria de tu computadora, con tu copia de Minecraft.

```mermaid
flowchart TD
  A["Clase original<br/>de tu Minecraft"] --> B["Mixin mete<br/>los cambios del mod"]
  B --> C["Se compara<br/>antes y después"]
  C --> D["Tabla de ganchos:<br/>métodos que cambiaron"]
  B --> E["Los campos se cambian<br/>por accesos a Rust"]
  E --> F["Cascarón listo"]
  D --> G["Rust sabe cuándo<br/>debe llamar a Java"]
```

El orden importa: Mixin va primero porque los mods esperan encontrar el código original de Mojang.

## 2. Dónde vive cada dato

Cada objeto de Java guarda una sola cosa nueva: **la posición de sus datos** en el bloque de Rust. Algunos datos se quedan en Java, porque Rust no los necesita todavía.

```mermaid
flowchart LR
  subgraph J["Objeto en Java"]
    P["dónde están<br/>sus datos"]
    C["celda de la vida"]
    U["datos propios del mod<br/>y todo lo demás"]
  end
  subgraph R["Memoria de Rust, 24 bytes por entidad"]
    V["vida"]
    H["hurtTime, deathTime"]
    K["tickCount, fallDistance"]
  end
  C --> V
  P --> H
  P --> K
```

La vida va por un camino distinto porque en Minecraft 26.3 **no es un campo normal**. Está en una lista de celdas que el juego usa para avisar a los clientes de cada cambio. Por eso conectamos la celda.

## 3. Un tick con un mod

```mermaid
sequenceDiagram
  participant R as Rust
  participant J as Java
  participant M as Memoria de Rust
  R->>J: tick() de todas las entidades
  loop Cada entidad
    J->>M: leer vida (6)
    Note over J: El mod resta 0,5
    J->>M: escribir vida (5,5)
    Note over J: Sigue el tick() de Mojang
    J->>M: caída, contadores...
  end
  J-->>R: listo
  R->>M: leer vida (5,5)
```

En la prueba de la fase 2 Rust siempre llama a Java. Elegir entre Rust y Java según la tabla de ganchos se probó en la fase 1, donde el horno tiene las dos versiones.

## 4. Por qué no es lento

Cruzar de Rust a Java cuesta. Dos decisiones lo mantienen bajo.

**Compartir memoria** en vez de hacer una llamada por cada dato:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="graficas/fase-1-memoria-oscuro.svg">
  <img alt="Gráfica: leer 200 campos tarda 1469 ns con una llamada por campo y 127 ns con memoria compartida" src="graficas/fase-1-memoria-claro.svg">
</picture>

**Llamar una vez para todos** en vez de una vez por entidad:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="graficas/fase-1-lote-oscuro.svg">
  <img alt="Gráfica: un tick con Mixin tarda 93 ns con una llamada por horno y 9,5 ns con una llamada para todos" src="graficas/fase-1-lote-claro.svg">
</picture>

Son mediciones de la [fase 1](../fase-1/RESULTADOS.md) en una laptop. Falta ver qué pasa con cientos de mods a la vez.

## Lo que aún no sabemos

- Cómo compartir objetos (listas, inventarios) y no solo números. La [fase 3](../fase-3/README.md) midió que son más de la mitad de los campos que usan los mods.
- Qué llamadas debe ejecutar Rust y cuáles deben quedarse en Java.
- Cómo guarda Horizon sus entidades y si este diseño encaja ahí.
- Cómo se comporta con varios hilos, con la inteligencia de los animales y con entidades creadas por mods.

## Glosario

| Palabra | Qué significa |
|---|---|
| **Tick** | Un paso del juego. Minecraft hace 20 por segundo, así que cada uno tiene 50 milisegundos |
| **JVM** | El programa que ejecuta Java. Aquí corre dentro del programa de Rust |
| **Mixin** | La herramienta con la que los mods de Fabric meten código en métodos de Minecraft |
| **Cascarón** | Una clase real de Minecraft cuyos datos viven en Rust |
| **Gancho** | Un método que algún mod cambió |
| **Campo** | Un dato con nombre dentro de un objeto, como `tickCount` |
| **Dato sincronizado** | Un valor que el servidor manda a los jugadores cuando cambia, como la vida |
| **Nanosegundo (ns)** | Una milmillonésima de segundo. En un tick caben 50 millones |
