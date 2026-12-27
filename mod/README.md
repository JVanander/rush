# El mod nativo

Aquí vive **rush como mod de Horizon**: la pieza que mete Java dentro del juego. Es lo más avanzado del proyecto y crece desde la [fase 9](../fase-9/README.md).

Lo que sabe hacer hoy:

- que una criatura de Horizon se mueva con el código de Minecraft y los cambios de los mods: la vaca desde la [fase 10](../fase-10/README.md), y desde la [15](../fase-15/README.md) cualquiera que un mod haya cambiado
- que un mod de Fabric agregue bloques, objetos, recetas, efectos y pantallas, y que dibuje y suene ([fase 11](../fase-11/README.md))
- que muchos mods corran juntos, y se enteren cuando alguien usa, rompe o golpea algo ([fase 12](../fase-12/README.md))
- que se manden mensajes, agreguen comandos y dibujen sobre las barras del juego ([fase 13](../fase-13/README.md))
- que un mod cambie los bloques que ya trae Minecraft, como el trigo o los faroles ([fase 16](../fase-16/README.md))

## Cómo se usa

La primera vez `build.sh` descarga de Horizon lo que necesita y saca los datos de tu Minecraft. No hay que compilar Horizon.

```bash
export MINECRAFT_DIR=/ruta/a/.minecraft
bash build.sh fabric-api.jar farmersdelight.jar     # uno o varios mods, con las librerías que pidan
bash jugar.sh
```

| Orden | Qué hace |
|---|---|
| `bash build.sh` | Arma el mod sin ningún mod de Fabric: solo la vaca y sus pruebas |
| `bash build.sh fabric-api.jar mod.jar [otros]` | Lo arma con esos mods adentro. Todos van en un solo programa, así que para agregar o quitar uno hay que repetirlo. El orden solo importa si dos traen el mismo archivo: gana el último |
| `REPETIR=1 bash build.sh …` | Lo mismo, pero sin aprovechar nada de la vez anterior |
| `bash jugar.sh` | Abre el juego con ventana. Tus mundos quedan en `local/partida`, y los ajustes de los mods en `local/partida/juego/config` |
| `bash run.sh --jugador` | La prueba de la vaca, sin ventana. [Todas sus opciones](../fase-9/README.md#cómo-correrlo) |
| `bash run.sh --criatura spider` | Lo mismo con otra especie, y con los mods que tenga puestos |

## Cómo está armado

```mermaid
flowchart LR
  subgraph R["Rust, dentro de Horizon"]
    L["lib.rs<br/>pide los avisos"]
    C["capa.rs<br/>las criaturas"]
    B["bloques.rs<br/>bloques y objetos"]
    T["toques.rs<br/>criaturas, efectos<br/>y globos de ayuda"]
    P["pantalla.rs<br/>pantallas"]
    V["vista.rs<br/>dibujos, vapor<br/>y sonidos"]
    O["comandos.rs<br/>comandos"]
    H["tablero.rs<br/>barras, mira<br/>y avisos"]
  end
  subgraph J["Java, en capa/"]
    N["Minecraft<br/>+ los mods"]
  end
  L --> C & B & T & P & V & O & H
  C <--> N
  B <--> N
  T <--> N
  P <--> N
  V <--> N
  O <--> N
  H <--> N
```

| Archivo | Papel |
|---|---|
| `rush/horizon-mod.toml` | La ficha del mod: para qué versión de Horizon es y qué funciones cambia |
| `rush/src/lib.rs` | La entrada. Le pide a Horizon que avise y manda arrancar Java |
| `rush/src/capa.rs` | El turno de una criatura en Java |
| `rush/src/bloques.rs` | Lo que pasa al tocar, romper o hacer crecer un bloque de un mod |
| `rush/src/toques.rs` | Lo que un mod hace fuera de sus bloques: animales, caídas, efectos, dispensadores, comparadores, globos de ayuda, y los avisos de clics, golpes, llegadas y ticks |
| `rush/src/vista.rs` | Lo que un mod dibuja con código, y los adornos de sus bloques |
| `rush/src/pantalla.rs` | Las pantallas: Java dice qué dibujar y Horizon lo dibuja |
| `rush/src/comandos.rs` | Los comandos de los mods: los registra, los completa y los manda a correr |
| `rush/src/tablero.rs` | Lo que los mods dibujan sobre las barras, la mira y los avisos |
| `rush/src/enlace.rs` | Traduce entre los tipos internos de Horizon y datos sencillos |
| `rush/src/mixins/` | Las funciones de Horizon que cambiamos |
| `guardado.sh` | Guarda lo que hizo cada paso de `build.sh`, para no repetirlo si nada de lo que usa cambió |
| `java.sh` | Compila el lado de Java, que está en [`capa/`](../capa/) |
| `unir.py` | Junta la ficha del mod nativo con las de los mods de Fabric |
| `lanzador.sh` | Ejecuta el lanzador oficial de Horizon con sus datos aparte |
| `mod-campo/` | Un mod de prueba: las vacas siguen amapolas |

Aquí no se incluye código de Horizon, de Minecraft ni de ningún mod.
