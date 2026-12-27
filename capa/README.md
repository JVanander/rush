# El lado de Java

El código de Java que rush pone dentro del juego. Lo usan varias fases y el [mod nativo](../mod/README.md), así que vive aparte.

Nada de esto es de Minecraft ni de ningún mod. Trabaja sobre el Minecraft que tú ya tienes instalado.

| Carpeta | Qué hace | Desde |
|---|---|---|
| [`java/`](java/horizon/capa/) | Prepara las clases de Minecraft: les aplica los mods y cambia el lugar donde guardan sus datos. Está explicado en [Cómo funciona](../docs/como-funciona.md) | [Fase 2](../fase-2/README.md) |
| [`java-juego/`](java-juego/horizon/juego/) | El mundo que ven los mods: bloques, criaturas, jugadores e inventarios que en realidad están en Rust. | [Fase 4](../fase-4/README.md) |
| [`java-juego-26.3/`](java-juego-26.3/horizon/juego/) y [`java-juego-26.4.1/`](java-juego-26.4.1/horizon/juego/) | Lo único que cambia entre esas dos versiones de Minecraft: cómo se crea el mundo, cómo suena un bloque al romperse y cómo actúa un dispensador | [Fase 8](../fase-8/README.md) |
| [`java-fabric/`](java-fabric/horizon/capa/) | Arranca Fabric, el cargador de mods, sin abrir Minecraft | [Fase 11](../fase-11/README.md) |
| [`java-pantalla/`](java-pantalla/horizon/pantalla/) | Todo lo que un mod dibuja con código: anota el pedido, para que lo pinte Horizon | [Fase 11](../fase-11/README.md#lo-que-dibuja-el-mod) |
| [`java-cliente/`](java-cliente/horizon/juego/) | El otro mundo: el del lado de quien juega, para los mods que preguntan en cuál están | [Fase 12](../fase-12/README.md#3-dos-mundos-para-un-mismo-mod) |
| [`java-mixins/`](java-mixins/horizon/juego/mixin/) | Los pocos Mixins nuestros: anotan el daño a una criatura prestada, cortan una función de Minecraft después de que hablaron los mods, y contestan por el teclado y el ratón, que los tiene Horizon | [Fase 11](../fase-11/README.md) |
| [`java-arbitro/`](java-arbitro/horizon/juego/) | El [árbitro](../docs/glosario.md#de-este-proyecto) de los bloques: repite en Minecraft puro lo que se grabó jugando, y compara | [Fase 11](../fase-11/README.md#cómo-sabemos-que-está-bien) |

## Por dónde empezar a leer

| Quieres saber… | Archivo |
|---|---|
| Qué pasa al tocar un bloque de un mod | [`Bloques.java`](java-juego/horizon/juego/Bloques.java) |
| Qué pasa con criaturas, caídas, efectos y dispensadores | [`Toques.java`](java-juego/horizon/juego/Toques.java) |
| Cómo mueve Java a una criatura, y a cuáles | [`Turnos.java`](java-juego/horizon/juego/Turnos.java) |
| Cómo se le presta una criatura a un mod | [`Huespedes.java`](java-juego/horizon/juego/Huespedes.java) |
| Cómo se dispara un aviso de Fabric API, como "alguien hizo clic" | [`Eventos.java`](java-juego/horizon/juego/Eventos.java) |
| Cómo corre solo lo que un mod metió en una función que Horizon ya no usa | [`Injertos.java`](java/horizon/capa/Injertos.java) |
| Cómo viaja un mensaje entre las dos mitades de un mod | [`Correo.java`](java-juego/horizon/juego/Correo.java) |
| Los comandos de los mods | [`Comandos.java`](java-juego/horizon/juego/Comandos.java) |
| Lo que se dibuja sobre las barras y la mira | [`Tablero.java`](java-pantalla/horizon/pantalla/Tablero.java) |
| Cómo hablan los mods que se enganchan al comienzo de una función | [`Comienzo.java`](java-juego/horizon/juego/Comienzo.java) |
| El mundo del lado de quien juega | [`NivelCliente.java`](java-cliente/horizon/juego/NivelCliente.java) y [`JugadorCliente.java`](java-cliente/horizon/juego/JugadorCliente.java) |
| El vapor, los sonidos y otros adornos de un bloque | [`Vista.java`](java-cliente/horizon/juego/Vista.java) |
| Una pantalla entera | [`Pantalla.java`](java-pantalla/horizon/pantalla/Pantalla.java) y su lápiz, [`Apuntador.java`](java-pantalla/horizon/pantalla/Apuntador.java) |
| La comida que se ve sobre la sartén | [`Dibujante.java`](java-pantalla/horizon/pantalla/Dibujante.java) y [`Lienzo.java`](java-pantalla/horizon/pantalla/Lienzo.java) |
| Un objeto que cambia por dentro, como la sartén en la mano | [`ModeloDeObjeto.java`](java-pantalla/horizon/pantalla/ModeloDeObjeto.java) |
| El globo de ayuda de un objeto | [`Globos.java`](java-pantalla/horizon/pantalla/Globos.java) e [`Idioma.java`](java-pantalla/horizon/pantalla/Idioma.java) |
| Cómo se graba una partida y se compara con Minecraft puro | [`Testigo.java`](java-juego/horizon/juego/Testigo.java) y [`Repetidor.java`](java-arbitro/horizon/juego/Repetidor.java) |

Las palabras técnicas están en el [glosario](../docs/glosario.md).
