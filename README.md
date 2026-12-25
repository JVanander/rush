# rush

**Mods de Java para Minecraft, corriendo sobre un juego escrito en Rust.**

[Horizon](https://github.com/horizon-rust/horizon) es una reimplementación de Minecraft Java Edition en Rust. Los mods de siempre (Fabric, Quilt, NeoForge) están hechos para el Minecraft de Java, así que ahí no funcionan. `rush` investiga cómo hacer que funcionen, sin reescribirlos uno por uno.

> **Estado: experimento.** El mecanismo ya funciona con clases reales de Minecraft 26.3, pero **todavía no está conectado a Horizon** y no sirve para jugar con mods. Es un proyecto independiente, no oficial de Horizon ni de Mojang.

## Lo que ya funciona

Un mod de prueba le quita vida a una entidad real de Minecraft, y Rust ve el cambio en su propia memoria, sin copiar nada:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/graficas/fase-2-vida-oscuro.svg">
  <img alt="Gráfica: con el mod, la vida baja de 6 a 2 en 8 ticks; sin el mod se queda en 6" src="docs/graficas/fase-2-vida-claro.svg">
</picture>

Y ya sabemos qué tan grande es el trabajo, porque medimos 546 mods distintos de cuatro packs reales:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/graficas/fase-3-crecimiento-oscuro.svg">
  <img alt="Gráfica: los campos de Minecraft que usan los mods crecen cada vez más despacio al agregar mods" src="docs/graficas/fase-3-crecimiento-claro.svg">
</picture>

## La idea

```mermaid
flowchart TB
  subgraph R["Rust"]
    T{"¿Algún mod<br/>cambió este método?"}
    N["Código rápido<br/>de Rust"]
    M[("Datos del juego<br/>vida, ticks, caída")]
  end
  subgraph J["Java, dentro del mismo programa"]
    C["Método de Minecraft<br/>+ cambios del mod"]
  end
  T -- "no" --> N
  T -- "sí" --> C
  N <--> M
  C <-- "misma memoria" --> M
```

- **Los datos viven en Rust.** Java los lee y escribe directamente, como si fueran suyos.
- **Java solo corre donde hace falta.** Si ningún mod toca un método, corre la versión de Rust.
- **Los mods no se enteran.** Se aplican con Mixin, igual que en Fabric, sobre las clases del Minecraft que ya tienes instalado.

La explicación completa, con más diagramas y un glosario, está en **[Cómo funciona](docs/como-funciona.md)**.

## Camino

| Fase | Pregunta que responde | Resultado |
|---|---|---|
| ✅ [Fase 1](fase-1/README.md) | ¿Puede Rust correr un Mixin de Java a buen costo? | Sí. [Mediciones](fase-1/RESULTADOS.md) |
| ✅ [Fase 2](fase-2/README.md) | ¿Funciona con las clases reales de Minecraft? | Sí, con una entidad y cinco datos |
| ✅ [Fase 3](fase-3/README.md) | ¿Cuánto de Minecraft tocan los mods de packs reales? | Una parte manejable, pero falta resolver cómo compartir objetos |
| ⏳ Fase 4 (propuesta) | ¿Se pueden compartir objetos, como inventarios y listas, y no solo números? | Pendiente |
| Después | ¿Encaja con la forma en que Horizon guarda sus datos? | Pendiente |

## Pruébalo

Necesitas Linux, JDK 25 o más nuevo, Rust, y Minecraft 26.3 con una instancia de Fabric ya instalada.

```bash
cd fase-2
bash build.sh
bash run.sh
```

El script busca Minecraft en la carpeta de Horizon Launcher. Si lo tienes en otra parte, mira la [guía de la fase 2](fase-2/README.md#cómo-correrlo). La fase 1 no necesita Minecraft.

## Qué hay en cada carpeta

| Carpeta | Contenido |
|---|---|
| [`fase-1/`](fase-1/) | Primera prueba, con un horno de imitación |
| [`fase-2/`](fase-2/) | Prueba con `LivingEntity` de Minecraft 26.3 |
| [`fase-3/`](fase-3/) | La herramienta que mide qué tocan los mods, y sus resultados |
| [`docs/como-funciona.md`](docs/como-funciona.md) | La explicación con diagramas |
| [`docs/planes/`](docs/planes/) | Los planes originales y sus dudas |
| [`docs/graficas/`](docs/graficas/) | Las gráficas y el script que las dibuja |

## Los planes

- [Capa de traducción (JVM)](docs/planes/01-capa-de-traduccion-jvm.md): **el plan principal**, el que sigue este repositorio.
- [Create en Horizon](docs/planes/02-create-en-horizon.md): portar el mod Create a Rust.
- [Portador universal](docs/planes/03-portador-universal.md): traducir mods a Rust, sin Java.

Los planes no coinciden en todo: los dos últimos ven poco viable usar Java dentro de Horizon. Las fases 1 a 3 existen para comprobarlo con pruebas. Muchos números de los planes son estimaciones; los medidos están en las carpetas de cada fase.

## Contribuir

Las ideas, errores y resultados en otras computadoras son bienvenidos en los *issues*. Una regla no se negocia: **nunca subas jars de Minecraft o de mods, código descompilado ni clases transformadas.** Todo eso se genera en tu computadora, y `.gitignore` ya lo excluye.

## Licencia

[MIT](LICENSE). Minecraft es de Mojang y este repositorio no incluye nada suyo. Mixin (MIT) y ASM (BSD) se usan como librerías y tampoco van incluidas.
