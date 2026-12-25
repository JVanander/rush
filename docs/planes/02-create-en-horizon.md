# Cómo llevar Create a Horizon (Minecraft en Rust)

25 dic 2026

> **Nota:** este plan propone otro camino, reescribir el mod Create en Rust, y no es el que sigue este repositorio. Mira [cómo se relacionan los tres planes](README.md).

## Resumen

La mejor manera es reescribir las reglas de Create en Rust como un mod nativo de Horizon, y no empezar de cero: ya existe [Create for Horizon](https://github.com/leanwrldd/Create-Horizon), un port en Rust con licencia MIT que declara los 243 bloques e ítems de Create y va por la beta `v0.1.0-beta7` (24 de diciembre de 2026). Lo más eficiente para ti es aprender sobre ese código y contribuir o hacer un fork, empezando por el núcleo cinético.

- **Por qué no ejecutar el .jar:** Horizon no tiene runtime de Java, y meter una JVM o traducir bytecode exigiría reimplementar NeoForge y medio Minecraft Java. Ese camino es mucho más grande que el propio Create.
- **Por qué sí se puede legalmente:** el código de Create es MIT; su arte (modelos, texturas, sonidos) tiene todos los derechos reservados, así que el port lo lee del .jar del propio jugador y no lo distribuye.
- **El mayor bloqueo:** la API de mods de Horizon todavía cambia mucho y le faltan piezas oficiales que Create necesita (estructuras que se mueven, dibujo instanciado, fluidos de mods). El port existente las suple por su cuenta y tendrá que reescribir su capa de “pegamento” cuando la API se estabilice.

## Qué se verificó

El 25 de diciembre de 2026 revisé contra la fuente original cada punto que estaba sin confirmar o inferido: el código de Horizon en GitLab (último commit de ese día), el repositorio del port y el de Create.

| Punto | Resultado | Dónde se miró |
| --- | --- | --- |
| ¿Mods nativos en WebAssembly o código nativo? | Confirmado: las dos. El mismo código Rust se compila como biblioteca nativa (el launcher la compila en tu PC, sin sandbox) o como `mod.wasm` en sandbox | Guías `how-to/native-mods.md` y `how-to/wasm-mods.md` del repositorio de Horizon |
| Formato `.hnmod` | Corregido: en la documentación actual un mod nativo es código Rust dentro de un `.hmod` | `how-to/native-mods.md` y `how-to/native-mods/09-trust.md` |
| Versión del juego | Corregido: empezó en 26.3; las compilaciones actuales y el port usan 26.4.1 | Guía oficial de migración de 26.3 a 26.4.1 y `horizon-mod.toml` del port |
| Dónde está el código de Horizon | Corregido: el repositorio principal está en GitLab; la API del fork arismoko ya se integró | Repositorio en GitLab y `MODULES.md` del port |
| Estructuras en movimiento | Confirmado: siguen siendo una propuesta de diseño sin implementar | `docs/design/mod-api/moving-structures.md` |
| Fluidos de mods | Confirmado: la declaración unificada espera aprobación antes de programarse | `docs/design/mod-api/unified-fluid-declaration.md` |
| Dibujo instanciado | Confirmado como parcial: el estado de piezas está aceptado con condiciones, no garantizado | `docs/design/mod-api/part-instance-state.md` |
| Porcentaje de hooks (cerca de 45 %) | Sin confirmar: sale de una copia guardada del issue 4953; no pude releer la página en vivo | Issue 4953 en GitLab |
| Estado del port de Create | Confirmado: beta 7, 243 de 243 bloques declarados, unas 240.000 líneas de Rust; declarar no significa que todo funcione igual | README, `docs/wiki/Status.md` y conteo de líneas del repositorio |
| Arte leído del .jar del jugador | Confirmado: Horizon tiene “capas de jar” (`[[jar]]`) que toman el arte de un .jar verificado por su hash sha512 sin copiarlo; el port las usa con Create 6.0.10 | `reference/manifest.md` de Horizon y `mod/horizon-mod.toml` del port |
| Contraptions sin hooks oficiales | Confirmado: el port guarda la estructura en la block entity del pistón o rodamiento y la dibuja desde ahí | Cabecera de `mod/src/machines/contraption.rs` del port |
| Mundos sin el mod | Corregido en parte: Horizon avisa antes de abrir el mundo; los bloques se pierden si lo guardas igual | `reference/saved-world-mod-mismatch.md` |
| Rust 1.95 o superior | Confirmado para la herramienta `cargo-horizon-mod`; para jugar, el launcher instala su propio Rust | `start/first-mod.md` y `how-to/native-mods/04-what-the-launcher-does.md` |
| Solo Windows x64 y Linux x64 | Sin confirmar fuera del port: lo dice su README, no la documentación de Horizon | README del port |
| Licencia de Create (código MIT, arte reservado) | Confirmado | `LICENSE.md` de Create, rama `mc1.21.1/dev` |

## Qué es Horizon

Horizon es una reimplementación de Minecraft: Java Edition 26.3 escrita en Rust, con cliente y servidor propios, licencia MIT y sin una JVM dentro. Es el proyecto que tú llamas “Rust edition”; no es oficial ni está asociado con Mojang o Microsoft ([PBX Science](https://pbxscience.com/horizon-a-rust-rewrite-of-minecraft-java-edition-draws-attention-within-weeks/), [Feed The Mods](https://www.feed-the-mods.com/horizon-project-sets-out-to-reimplement-minecraft-java/)).

| Aspecto | Lo que dicen las fuentes |
| --- | --- |
| Qué incluye | Cliente nativo (gráficos con wgpu), servidor dedicado y launcher |
| Versión | Empezó en Java 26.3; las compilaciones actuales son de 26.4.1; mundos de 1.8 en adelante se pueden actualizar |
| Repositorio | Principal en GitLab (horizon-rust/horizon); empezó en ludovic111/horizon en GitHub; la API de mods del fork arismoko/horizon ya se integró |
| Madurez | Apareció a inicios de octubre de 2026; desarrollo muy rápido, gran parte del código escrito por agentes de IA; la paridad se mide con 281 pruebas diferenciales contra el juego real |
| Licencia | MIT |
| Mods Java | No corren: no hay runtime de Java |

### Cómo carga contenido

Horizon tiene su propio sistema de mods, con dos formatos ([Feed The Mods](https://www.feed-the-mods.com/horizon-project-sets-out-to-reimplement-minecraft-java/)):

- **.hmod**: mods de contenido sin código (bloques, ítems, recetas, loot, modelos, texturas).
- **Mods con código (antes .hnmod)**: mods con código Rust. La documentación actual los empaqueta también como .hmod, y el mismo código se compila de dos formas: nativo, que el launcher compila en tu PC contra la versión exacta del juego y corre sin sandbox, o WebAssembly (\`mod.wasm\`), que corre en sandbox.

Un mod nativo implementa el trait `Hooks` con el atributo `#[mod_api::horizon_mod]` y se crea con `cargo horizon-mod` ([context7](https://context7.com/horizon-rust/horizon/llms.txt?tokens=10000)).

### Qué ofrece hoy la API de mods nativos

Según el tablero de cobertura de hooks (cerca de 45 % completado), ya existen ([issue 4953](https://gitlab.com/horizon-rust/horizon/-/work_items/4953)):

- Ticks de servidor y de nivel, carga de chunks, cambios de bloque y actualizaciones de vecinos.
- Block entities con tick, inventario, menús, pantallas y sincronización al cliente.
- Manejadores de energía, fluidos e ítems, conexión de cables y tuberías, y tipos de receta propios.
- Paquetes propios en ambas direcciones (`CustomPacketPayload`) y renderizado de block entities (`BlockEntityRenderer.submit`).

Lo que falta y le importa a Create: **estructuras de bloques en movimiento** (solo una propuesta de diseño), **dibujo instanciado** para ejes, engranajes y correas (parcial), **fluidos de mods** (sin empezar) y tipos de entidad propios (parcial). El roadmap pone los “mods con código (máquinas, magia, mobs)” en la columna de Más adelante ([ROADMAP](https://raw.githubusercontent.com/ludovic111/horizon/master/ROADMAP.md)).

Los documentos de diseño del repositorio confirman esos huecos al 25 de diciembre de 2026: las estructuras en movimiento son una propuesta sin implementar y los fluidos de mods esperan aprobación. El port de Create los suple guardando la estructura dentro de la block entity del pistón o rodamiento y dibujándola desde ahí.

## Qué es Create por dentro

Create 6.0.11 es un mod para Minecraft 1.21.1 sobre NeoForge, con unos 2.016 archivos Java solo en su paquete principal ([repositorio de Create](https://github.com/Creators-of-Create/Create), rama `mc1.21.1/dev`). Se instala en cliente y servidor ([Modrinth](https://modrinth.com/mod/create)).

| Pieza | Para qué sirve | Lado |
| --- | --- | --- |
| NeoForge 21.1 | Cargador de mods: eventos, registros, capacidades | Ambos |
| Registrate 1.3 | Registro declarativo de bloques, ítems y datos generados | Ambos |
| Flywheel 1.0 | Motor de render instanciado para ejes, engranajes, correas y estructuras en movimiento | Cliente |
| Ponder 1.0 | Escenas animadas que explican cada bloque | Cliente |
| Red cinética (`RotationPropagator`, `KineticNetwork`) | Propaga velocidad y cobra estrés (SU) por red | Servidor |
| Contraptions | Levanta bloques del mundo, los mueve o gira y los vuelve a poner | Ambos |
| Fluidos, logística, trenes | Tuberías, bombas, correas, embudos, vías y horarios | Ambos |
| Recetas | Tipos propios (molienda, prensado, mezcla, etc.) definidos en JSON | Servidor |

Las versiones salen del `gradle.properties` del repositorio. Lo que más pesa al portar es lo que toca el cliente (Flywheel y Ponder) y las contraptions, porque mezclan física, red y render.

### Licencia

El archivo `LICENSE.md` de Create divide el proyecto en dos:

- **Código: MIT.** Se puede copiar, modificar y portar, conservando el aviso de copyright de “The Create Team / The Creators of Create”.
- **Arte en `src/main/resources/assets/`: todos los derechos reservados.** Modelos, texturas y sonidos no se pueden redistribuir sin permiso.

Por eso un port en Rust puede traducir las reglas del juego, pero no debe incluir el arte en su repositorio ni en sus descargas.

## Estrategias comparadas

De cuatro caminos posibles, solo la reimplementación en Rust sobre la API de Horizon es viable hoy; los otros chocan con que Horizon no tiene Java y con el tamaño de NeoForge.

| Estrategia | Cómo funcionaría | Viabilidad | Esfuerzo | Licencia |
| --- | --- | --- | --- | --- |
| Reimplementar las reglas en Rust (mod nativo) | Traducir clase por clase la lógica de Create a hooks de Horizon; el arte se lee del .jar del jugador | Alta: ya lo hicieron dos proyectos | Grande, pero por partes | Bien: código MIT, arte sin redistribuir |
| Capa de compatibilidad con JVM (JNI) | Incrustar una JVM y emular las APIs de NeoForge y Minecraft que Create llama | Muy baja | Enorme: hay que reimplementar NeoForge, Registrate, Flywheel y las clases de Minecraft | Riesgo: depende de código de Mojang |
| Traducir bytecode Java a Rust o WASM | Convertir el .jar automáticamente | Muy baja | Enorme: el bytecode sigue llamando a APIs que no existen en Horizon | Igual que la anterior |
| Solo servidor con cliente vanilla | Servidor de Horizon con Create y clientes sin mods | Baja | Medio | Bien |

La opción de solo servidor falla porque Create necesita su propio render (ejes girando, correas, estructuras que se mueven) y sus pantallas; un cliente vanilla no sabe dibujarlos. Además, en Horizon un mod nativo con paquetes propios debe estar en ambos lados o la conexión falla ([issue 6452](https://gitlab.com/horizon-rust/horizon/-/work_items/6452)).

### Lo que ya existe

| Proyecto | Enfoque | Estado (leído el 25 de diciembre de 2026) |
| --- | --- | --- |
| [Create for Horizon](https://github.com/leanwrldd/Create-Horizon) (leanwrldd) | Reescritura completa en Rust sobre la API de traits de Horizon; mod `create_rs` que conserva los ids `create:` | Beta 7; declara 243 de 243 bloques e ítems; unas 240.000 líneas de Rust; pruebas en juego del 15 de noviembre de 2026 con la mayoría de máquinas funcionando; trenes y partes de logística incompletos |
| [create](https://github.com/AdLf0208/create) (AdLf0208) | Mod nativo pequeño con solver de red y prensa | Versión 0.1.2 (18 de diciembre de 2026): motor, ejes, engranajes y prensa; sin correas, contraptions ni trenes |

El primero separa bien las capas: `native/kinetics` guarda reglas puras de Rust con pruebas unitarias, y `native/api` es el pegamento con Horizon. Esa separación es justo la que conviene copiar, porque la API de Horizon cambia y las reglas no.

## Recomendación y fases

Te recomiendo trabajar sobre Create for Horizon: primero instalarlo y estudiarlo, luego escribir tu propio MVP cinético como ejercicio, y después contribuir módulos o pruebas al port. Así aprendes Rust con un proyecto real sin repetir 240.000 líneas que ya existen.

| Fase | Qué haces | Resultado | Esfuerzo relativo |
| --- | --- | --- | --- |
| 0. Preparación | Instalar Rust 1.95 o superior, el Horizon Launcher (0.2.112 o superior) y la beta 7 del port; leer `MODULES.md` y el código de Create en `content/kinetics` | El port corre en tu PC (solo Windows x64 o Linux x64 por ahora) | Bajo |
| 1. MVP cinético propio | Reescribir en un crate de Rust puro, sin Horizon, la red de rotación: eje, engranaje, engranaje grande, caja de engranajes, motor creativo; velocidad por red, estrés = impacto × velocidad, ruptura por sobrecarga | Un grafo con pruebas unitarias que reproduce `RotationPropagator` | Medio |
| 2. Conectarlo a Horizon | Crear un mod con `cargo horizon-mod`, registrar bloques con block entity, leer vecinos en el tick, guardar `Speed` y `Stress` en NBT y sincronizarlos al cliente | Ejes y engranajes que giran en el mundo | Medio |
| 3. Primera máquina | Prensa mecánica: block entity con inventario, tipo de receta propio (prensado), ciclo de golpe por ticks, render con `BlockEntityRenderer` | Lingote de hierro a lámina de hierro | Medio |
| 4. Contribuir al port | Elegir un hueco de su página de estado (trenes, válvulas, pruebas en juego sin hacer) y mandar un PR siguiendo sus reglas: cada número sale del código de Create, citando la clase | Tu código en un proyecto usado | Medio a alto |
| 5. Lo difícil | Contraptions, fluidos propios, trenes y render instanciado, cuando Horizon publique hooks oficiales | Paridad real con Create | Muy alto |

El esfuerzo es relativo entre fases; no es una estimación de calendario. Las fases 1 a 3 sirven aunque decidas no usar el port, porque son el núcleo de cualquier versión de Create.

### Cómo ordenar el código

1. **Reglas puras** (`kinetics`): números, máquinas de estado y recetas, sin tipos del juego, con pruebas que corren en segundos.
2. **Pegamento** (`api`): lee el mundo con los hooks de Horizon, llama a las reglas y aplica el resultado.
3. **Contenido**: declaraciones de bloques, ítems, recetas y loot; el arte se toma del .jar de Create del jugador, verificado por hash.

Cuando la API de Horizon cambie, solo se reescribe la capa 2.

## Habilidades de Rust necesarias

Para las fases 1 a 3 basta un Rust intermedio; las fases 4 y 5 piden además leer Java con soltura y entender render en GPU.

| Habilidad | Dónde se usa | Fase |
| --- | --- | --- |
| Ownership, préstamos, `struct`, `enum`, `match` | Todo el código | 1 |
| Traits e `impl Trait for` | El trait `Hooks` de Horizon y las reglas por máquina | 1 y 2 |
| Grafos con `HashMap` y búsqueda en anchura | Propagar rotación por la red cinética | 1 |
| Pruebas con `cargo test` | Verificar números contra Create | 1 en adelante |
| Cargo workspaces y crates | Separar reglas, pegamento y contenido | 2 |
| Serialización (NBT, `serde`) | Guardar estado en el mundo y sincronizarlo | 2 |
| `Arc`, `Box<dyn Trait>`, algo de concurrencia | Renderers y módulos de hooks | 3 |
| Leer Java | Traducir clases de Create con fidelidad | 1 en adelante |
| Matemática 3D y render (wgpu, instancing) | Contraptions y render de piezas que giran | 5 |

La trigonometría y el álgebra de tu carrera sirven directamente para las rotaciones de engranajes y estructuras.

## Riesgos, bloqueos y licencias

El mayor riesgo es que la base se mueve: Horizon cambia su API y su versión de juego más rápido de lo que un port puede seguir.

- **API inestable.** El port existente estuvo atado a un nightly exacto de Horizon hasta la beta 6 y planea reescribir su pegamento porque la API oficial cambió ([MODULES.md del port](https://github.com/leanwrldd/Create-Horizon)).
- **Hooks que faltan.** Estructuras en movimiento, dibujo instanciado y fluidos de mods no tienen soporte oficial completo ([issue 4953](https://gitlab.com/horizon-rust/horizon/-/work_items/4953)); hoy hay que suplirlos dentro del mod.
- **Versión de juego cambiante.** Las fuentes de octubre y noviembre hablan de Java 26.3, y el README del port ya habla de 26.4.1; cada salto puede romper mundos y mods.
- **Arte.** Las texturas, modelos y sonidos de Create no se pueden redistribuir; el port los saca del .jar que el jugador descarga de Modrinth.
- **Plataformas.** El port solo funciona en Windows x64 y Linux x64 por ahora, y la primera compilación tarda unos 20 a 30 minutos.
- **Mundos.** Si abres un mundo sin el mod, Horizon avisa antes; si lo guardas igual, los bloques de Create se pierden. Conviene probar en mundos desechables.
- **Proyecto no oficial.** Horizon no está asociado con Mojang ni Microsoft; necesita una copia legítima de Java Edition y puede cambiar de rumbo sin aviso.
- **Código nativo sin sandbox.** Un mod nativo corre con todos los permisos de tu PC; Horizon pide aceptar un aviso de confianza antes de compilarlo. Revisa el código de cualquier mod antes de instalarlo.

## Relación con el portador universal de mods

Un portador que convierta cualquier mod Java en mod de Horizon de forma automática no es realista: lo que cuesta de un mod es su código, y ese código llama a NeoForge, Fabric y Minecraft Java, que Horizon no tiene. El roadmap de Horizon calcula que 333 de 496 mods de un pack grande contienen código ([ROADMAP](https://raw.githubusercontent.com/ludovic111/horizon/master/ROADMAP.md)).

Lo que sí se puede generalizar desde el trabajo con Create:

- **Contenido sin código.** Bloques, ítems, recetas, loot y texturas ya se importan como `.hmod`; el launcher de Horizon lo hace con packs de Modrinth y CurseForge.
- **Un método repetible.** Separar reglas puras, pegamento y contenido, tomar cada número del código original y leer el arte del .jar del jugador funciona para cualquier mod MIT o con permiso.
- **Herramientas de apoyo.** Un generador que lea los registros Java (`AllBlocks`, `AllItems`) y cree las declaraciones de contenido y una lista de clases por traducir. El port de Create ya tiene algo así en `tools/`.
- **Traducción asistida.** Agentes de IA pueden traducir clase por clase si hay pruebas que comparen contra el original; Horizon y el port de Create se construyeron en buena parte así.

La versión realista de tu idea es un **kit para portar**: plantillas, generadores de contenido y pruebas de comparación, no un traductor automático.

## Fuentes

- [Create for Horizon (leanwrldd)](https://github.com/leanwrldd/Create-Horizon): README, `MODULES.md`, `LICENSE` y páginas de estado, leídos del repositorio el 25 de diciembre de 2026
- [create (AdLf0208)](https://github.com/AdLf0208/create): README del repositorio
- [Create (Creators of Create)](https://github.com/Creators-of-Create/Create): `LICENSE.md` y `gradle.properties`, rama `mc1.21.1/dev`
- [Create en Modrinth](https://modrinth.com/mod/create)
- [PBX Science: Horizon, a Rust rewrite of Minecraft Java Edition](https://pbxscience.com/horizon-a-rust-rewrite-of-minecraft-java-edition-draws-attention-within-weeks/)
- [Feed The Mods: Horizon project](https://www.feed-the-mods.com/horizon-project-sets-out-to-reimplement-minecraft-java/)
- [ROADMAP de Horizon](https://raw.githubusercontent.com/ludovic111/horizon/master/ROADMAP.md)
- [Native mod API: cobertura de hooks (issue 4953)](https://gitlab.com/horizon-rust/horizon/-/work_items/4953)
- [Native mod API: pendientes (issue 6452)](https://gitlab.com/horizon-rust/horizon/-/work_items/6452)
- [Documentación de mods de Horizon en context7](https://context7.com/horizon-rust/horizon/llms.txt?tokens=10000)
- [Repositorio de Horizon en GitLab](https://gitlab.com/horizon-rust/horizon): guías de mods nativos y WebAssembly, `reference/manifest.md`, documentos de diseño de la API de mods y guía de migración a 26.4.1, leídos el 25 de diciembre de 2026
