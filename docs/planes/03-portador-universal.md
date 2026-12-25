# Portador universal de mods: de Java Edition a Horizon (Rust)

*Documentación del proyecto · versión 0.1 (borrador de diseño) · 20 de noviembre de 2026*

> **Nota:** este plan propone otro camino, traducir mods de Java a Rust, y no es el que sigue este repositorio. Mira [cómo se relacionan los tres planes](README.md).

**Cómo leer este documento.** Cada afirmación va marcada con su origen: **\[Fuente\]** es un dato tomado de documentación o repositorios públicos de Horizon (lista completa en la sección 21); **\[Propuesta\]** es un diseño nuevo de este proyecto que todavía no existe. La documentación de Horizon cambia muy rápido, así que antes de implementar cualquier cosa hay que releer la fuente original.

## 1. Resumen ejecutivo

Horizon es una reescritura de Minecraft: Java Edition 26.3 en Rust, sin Java. Como no tiene máquina virtual de Java, **los mods de Fabric, Forge y NeoForge (archivos .jar) no se ejecutan en Horizon**. Este proyecto busca construir una cadena de herramientas que tome un mod de Java y produzca su equivalente nativo para Horizon, con la mayor automatización posible y con verificación contra el mod original.

La idea central es **portar, no emular**: los datos y los assets del mod se transportan de forma mecánica; el código se traduce a Rust y se engancha al juego mediante los *hook points* de Horizon; y cada resultado se compara contra el mod original antes de darlo por bueno.

El objetivo final ("cualquier mod portable") es una meta de largo plazo. Este documento la descompone en etapas medibles, define qué significa "portable", reúne las piezas que ya existen, identifica las brechas y propone un plan por fases.

## 2. Contexto: qué es Horizon

- **\[Fuente\]** Horizon (organización horizon-rust en GitHub, licencia MIT) reimplementa el cliente y la lógica de Minecraft: Java Edition 26.3 en Rust, y lo compara con el juego original mediante 281 harnesses diferenciales. No contiene código, assets ni datos de Minecraft: el launcher construye los recursos a partir de la copia legal del jugador.
- **\[Fuente\]** Lee los mismos mundos que Java Edition y se ejecuta como un programa nativo, sin JVM.
- **\[Fuente\]** No es un producto oficial ni está asociado con Mojang o Microsoft.
- **\[Fuente\]** El launcher importa modpacks de Modrinth (.mrpack), CurseForge (zip) e instancias de Prism, y reproduce los mods que Horizon puede llevar.
- **\[Fuente\]** Para compilar desde fuente se necesita Rust 1.90 o superior, Python 3.10 o superior y JDK 25 (este último solo para preparar los recursos del juego).

### 2.1 Los dos tipos de mod de Horizon

| Tipo | Extensión | Contenido | Lenguaje |
| --- | --- | --- | --- |
| Mod de contenido | .hmod | Bloques, items, recetas, loot, modelos y texturas, solo datos | Ninguno |
| Mod nativo | .hnmod | Lógica de juego, interfaz, rendering | Rust |

**\[Fuente\]** Los mods de código en WebAssembly fueron retirados: ya no se cargan, y los mods oficiales ahora son nativos. Parte de la documentación antigua todavía menciona "Rust → WASM"; hay que ignorarla.

### 2.2 Cómo funciona un mod nativo

**\[Fuente\]** Un mod nativo es un *bundle* de horizon-mixins: un conjunto de inyecciones sobre los **hook points** estables de Horizon (archivo native\_hooks.rs del repositorio principal). El launcher compila ese bundle dentro de una copia aislada del juego con el comando `horizon-launcher native-build <ruta> --trust-native-code`. Los hook points solo se añaden, nunca se quitan, de modo que un mod hecho sobre la versión 1 compila en cualquier Horizon posterior. Un .hnmod puede declarar la versión de hooks que usa (por ejemplo `"hooks": 1` en horizon-native.json) en lugar de fijar un commit.

## 3. El problema

Por qué un mod de Java no se puede ejecutar ni traducir tal cual:

1. **No hay JVM.** Horizon no ejecuta bytecode de Java. **\[Fuente\]**
2. **Los Mixins apuntan a clases que no existen.** Casi todos los mods de Fabric y NeoForge modifican Minecraft con parches de bytecode sobre sus clases Java (por ejemplo, InGameHud.render o LivingEntity.tick). En Horizon esas clases no existen; hay funciones Rust con otros nombres y otras formas. **\[Fuente\]**
3. **Las API de los cargadores no existen.** Eventos de Forge/NeoForge, registros, networking y configuración deben tener un equivalente en Horizon. **\[Análisis\]**
4. **La biblioteca estándar de Java es enorme.** Colecciones, streams, expresiones regulares, JSON, archivos, hilos: cada pieza que un mod use hay que traducirla o reemplazarla. **\[Análisis\]**
5. **Reflexión, carga dinámica de clases y manipulación de bytecode** no tienen equivalente directo en Rust. **\[Análisis\]**
6. **Dependencias entre mods.** Los add-ons de Create dependen de Create; casi todos dependen de librerías compartidas. **\[Análisis\]**
7. **Licencias.** Muchos mods no permiten derivados ni descompilación. **\[Fuente/Análisis\]**
8. **Escala.** En un modpack grande (All the Mods 10) 333 de 496 mods contienen código. **\[Fuente\]**

## 4. Objetivo, alcance y no objetivos

### 4.1 Definición operativa de "portable" \[Propuesta\]

Un mod es **portable** a Horizon cuando se cumplen las cuatro condiciones a la vez:

1. **Licencia:** permite hacer una obra derivada, o el autor da permiso.
2. **Hooks:** todos los hook points que el mod necesita existen en Horizon.
3. **Traducción:** todo el código del mod se traduce a Rust (ningún método omitido, ningún TODO).
4. **Verificación:** el harness contra el mod original da resultado verde.

Si falla una sola condición, el mod no está portado: queda como **parcial** o **no portable todavía**, con un informe de qué falta.

### 4.2 Alcance

- Importar y clasificar mods y modpacks.
- Portar datos y assets (ya existe en gran parte).
- Traducir código a mods nativos de Horizon.
- Verificar fidelidad contra el original.
- Generar informes de cobertura por mod y por modpack.

### 4.3 No objetivos

- Ejecutar jars de Java dentro de Horizon (emulación). El proyecto de Horizon ya descartó ese camino.
- Redistribuir mods o assets sin permiso de licencia.
- Garantizar que absolutamente todo mod sea portable. Algunos nunca lo serán (ver sección 11.4).

## 5. Principios de diseño \[Propuesta\]

1. **Portar, no emular.** Se traduce el comportamiento observado, los datos y la documentación pública; no se simula Java.
2. **Completo o nada.** Un método que no se traduce entero se deja fuera y se documenta; nada queda a medias. (Es la regla del traductor comunitario existente.)
3. **Seguro por defecto.** Las inyecciones nuevas empiezan sin cambiar el comportamiento y cada pieza traducida añade el del mod. Así el bundle siempre compila y se puede jugar.
4. **Verificable.** Ningún mod se declara "portado" sin un harness verde.
5. **Licencia antes que código.** Nada se descompila antes de pasar la verificación de licencia.
6. **Reutilizar antes de construir.** Cada brecha se cierra, siempre que se pueda, con un aporte upstream a Horizon (hook points) para que sirva a todos los mods.
7. **Informes honestos.** Cada ejecución produce un informe de qué se hizo, qué no y por qué.

## 6. Arquitectura: el pipeline de 10 etapas \[Propuesta\]

Las etapas combinan piezas que ya existen (columna "Estado") con otras por construir.

| N.º | Etapa | Entrada → Salida | Estado |
| --- | --- | --- | --- |
| 0 | Licencia | .jar → permitido o rechazado | Existe (Horizon-Translator) |
| 1 | Importación | .mrpack, zip CurseForge, instancia Prism o jars → pack.json | Existe (horizon-port-pack) |
| 2 | Inventario y clasificación | pack.json → inventory.json con clase, nivel de API y capa de dependencia | Existe (horizon-port-pack) |
| 3 | Carry de datos y assets | jar → content mod (.hmod) | Existe (horizon-port-pack) |
| 4 | Análisis de código | jar → lista de Mixins, objetivos, llamadas a API del juego y del cargador | Existe para Fabric; falta NeoForge/Forge |
| 5 | Mapeo a hook points | Mixins → inyecciones de horizon-mixins | Existe en parte (tabla de mapeo más coincidencia por fuente) |
| 6 | Traducción Java → Rust | fuente decompilada → Rust | Existe en parte |
| 7 | Generación del bundle | todo lo anterior → horizon-mixin.toml, runtime.rs, PORTING.md | Existe |
| 8 | Compilación | bundle → juego con el mod, mediante native-build | Existe (launcher) |
| 9 | Verificación | mod portado vs. original → resultado por mod | Existe como herramienta de desarrollo (oráculo NeoForge) |
| 10 | Informe y publicación | resultados → cobertura, .hnmod, registro | Existe en parte |

### 6.1 Etapa 0 — Licencia

**\[Fuente\]** El traductor comunitario lee el campo license de fabric.mod.json y los archivos LICENSE o COPYING del jar. Clasifica en abierta (MIT, Apache, BSD, ISC, Zlib, GPL, LGPL, AGPL, MPL, EUPL, CC-BY, CC0, Unlicense, etc.), que se permite copiando las condiciones al informe, y cerrada o desconocida (All Rights Reserved, sin derivados, términos propios), que se rechaza salvo que quien convierte sea el autor y su nombre figure en el jar. **\[Propuesta\]** Ampliar la lectura a neoforge.mods.toml y mods.toml, y registrar el resultado en el informe.

### 6.2 Etapas 1 y 2 — Importar y clasificar

**\[Fuente\]** `horizon-port-pack import` lee un .mrpack, un zip de CurseForge, una instancia de Prism o MultiMC, o una carpeta de jars, y genera pack.json con las versiones de Minecraft y del cargador y cada archivo con su hash y sus lados (cliente o servidor). La clasificación asigna a cada mod una clase y un nivel de API usando primero una tabla revisada a mano (la de ATM10) y después reglas sobre categorías, lados y el contenido del jar. Cada mod recibe además una capa de dependencia: las librerías se portan primero. La salida es inventory.json e inventory.csv. Solo descarga metadatos, nunca jars.

### 6.3 Etapa 3 — Datos y assets

**\[Fuente\]** `horizon-port-pack` lleva a Horizon bloques, items, recetas, loot tables, tags, worldgen, texturas y nombres, y actualiza la estructura de la versión de Minecraft del mod a la 26.3. Existen reglas para casos concretos (por ejemplo, convertir modificadores de bioma de Lithostitched, las comidas como food/consumable, o la carpeta de datos de jars de 1.20 a la estructura de 1.21). Antes de instalar, el launcher informa qué partes del mod quedan fuera.

### 6.4 Etapa 4 — Análisis de código

**\[Fuente\]** El traductor comunitario incluye un lector de archivos de clase propio y un analizador que lista: id, nombre, versión y puntos de entrada del mod; cada clase Mixin con sus clases objetivo; cada anotación de inyección con su método objetivo, punto de inserción, si es cancelable y el orden; accessors e invokers; y toda llamada a métodos de Minecraft y de la API de Fabric que haga el código. **\[Propuesta\]** Extender este análisis a las anotaciones y APIs de NeoForge y Forge (eventos, registros, capabilities, networking).

### 6.5 Etapa 5 — Mapeo a hook points

**\[Fuente\]** Horizon es Minecraft reescrito, así que sus funciones tienen otros nombres. El traductor comunitario usa dos fuentes de verdad:

- Una tabla revisada a mano de métodos de Minecraft (nombres Mojang) a funciones de Horizon.
- El código fuente de Horizon: Horizon documenta cada función con un comentario del tipo "doc is LocalPlayer.aiStep", y cuando el comentario y el nombre o la implementación coinciden, la coincidencia se acepta con confianza alta.

Lo que no tiene coincidencia segura se escribe comentado en horizon-mixin.toml con una nota explicando qué falta.

### 6.6 Etapa 6 — Traducción de Java a Rust

**\[Fuente\]** El traductor comunitario decompila con Vineflower (Apache-2.0), analiza el Java y lo traduce a Rust método por método. La fuente decompilada se usa solo para traducir y se borra al terminar. Cubre clases con campos y constructores, estado estático, records, enums, switch, bucles e iteradores, lambdas, referencias a métodos, streams y comparadores, colecciones, cadenas, matemáticas, Random, atomics, vectores y matrices JOML, expresiones regulares, Gson, Properties, archivos de configuración, try/catch y metadatos de Fabric. Las llamadas al juego (chat, teclas, ticks, HUD, poses de renderizado, pantallas de configuración) se mapean a funciones auxiliares de Horizon.

### 6.7 Etapas 7 y 8 — Bundle y compilación

**\[Fuente\]** El generador escribe un bundle de horizon-mixins con horizon-mixin.toml, runtime.rs, game\_side.rs y un PORTING.md que lista lo activado, lo desactivado, el motivo y el resultado de la licencia. Compilar un bundle ejecuta código nativo, por eso el paso lo hace siempre la persona usuaria con `--trust-native-code`. Solo si el port es completo (ningún mixin comentado, ningún TODO, todos los métodos traducidos) se empaqueta el .hnmod.

### 6.8 Etapa 9 — Verificación

Ver la sección 13.

### 6.9 Etapa 10 — Informe y publicación

**\[Fuente\]** `horizon-port-pack report` lee el inventario, el informe de carry de cada mod y su resultado de harness, y escribe coverage.json y coverage.md. Un mod está **portado** solo con un harness verde y nada excluido. Para publicar, Horizon tiene un registro de mods (repositorio horizon-mods, con índice index.json) y las herramientas `cargo horizon-mod check` y `cargo horizon-mod registry`.

## 7. Piezas existentes que se reutilizan

| Pieza | Qué hace | Dónde |
| --- | --- | --- |
| Horizon (juego y server) | Base de todo; define los hook points | github.com/horizon-rust/horizon |
| native\_hooks.rs | Lista de hook points estables, con versión | Repositorio de Horizon |
| horizon-mixins | Herramienta que aplica las inyecciones de un bundle sobre el juego | github.com/horizon-rust/horizon-mixins |
| horizon-launcher | Importa packs, compila mods nativos (native-build) | Releases del launcher |
| horizon-port-pack | Importa, clasifica, lleva datos y assets, genera informes | crates/horizon-port-pack |
| horizon-native-mod-template | Plantilla para empezar un mod nativo | Repositorio horizon-mods |
| native.py (horizon-mods) | check, package y proof de mods nativos | native/tools/native.py |
| neoforge\_oracle.py y mod\_port\_harness.py | Oráculo NeoForge de desarrollo y comparación por mod | Repositorio de Horizon (herramientas de desarrollo) |
| Horizon-Translator | Traductor comunitario Fabric → bundle nativo; no oficial | github.com/merenotnoonereal/Horizon-Translator |
| horizon-ctl | Control del juego por línea de comandos en JSON; útil para pruebas automáticas | Carpeta de cada release |

## 8. Formatos y artefactos

- **.hnmod \[Fuente\]:** zip con horizon-native.json y la carpeta mixins/\<id>/.
- **horizon-mixin.toml \[Fuente\]:** describe el mod por partes: inyecciones, helpers y bindings (puentes a campos y métodos del juego).
- **compatibility.json \[Fuente\]:** indica la versión mínima de hook points que el mod necesita.
- **PORTING.md \[Fuente\]:** informe humano de lo activado, lo desactivado y la licencia.
- **inventory.json e inventory.csv \[Fuente\]:** salida de la clasificación de un pack.
- **coverage.json y coverage.md \[Fuente\]:** cobertura por mod: portado, parcial, aún no, no necesario.
- **Instalación local \[Fuente\]:** los mods nativos viven en la carpeta horizon-native-mods y se activan en horizon-mods.txt.

## 9. Tabla de mapeo de Mixins

**\[Fuente\]** Así convierte hoy el traductor comunitario cada inyección de Mixin a un tipo de horizon-mixins:

| Mixin (Fabric/Sponge) | Horizon |
| --- | --- |
| @Inject en HEAD (con cancelación) | HEAD con retorno anticipado |
| @Inject en RETURN | RETURN |
| @Inject en INVOKE y @Redirect | BEFORE\_CALL, AFTER\_CALL o WRAP\_OPERATION |
| @ModifyArg, @ModifyArgs, @ModifyVariable, @ModifyConstant | MODIFY\_ARG, MODIFY\_ARGS, MODIFY\_VARIABLE, MODIFY\_CONSTANT |
| @WrapOperation | WRAP\_OPERATION |
| @Overwrite | OVERWRITE (se genera comentado para revisión humana) |
| @Accessor y @Invoker | puentes GET, SET e INVOKE |

**\[Propuesta\]** Para NeoForge y Forge hay que añadir una segunda tabla: eventos del bus (por ejemplo, eventos de tick, de renderizado, de interacción), registros diferidos, capabilities, y el sistema de red de cada cargador. La documentación de Horizon menciona que sus hook points están inspirados en convenciones de NeoForge y Fabric, lo cual sirve de punto de partida.

## 10. Clasificación de mods por dificultad \[Propuesta\]

Horizon ya clasifica cada mod con una clase y un nivel de API, pero los niveles exactos están en su propia tabla. Esta es una escala propia, pensada para planificar:

| Nivel | Descripción | Ejemplos de contenido | Qué se necesita |
| --- | --- | --- | --- |
| 0 | Solo datos y assets | Packs de bloques decorativos, texturas, ores, worldgen declarativo | Carry de datos |
| 1 | Lógica ligera del cliente | HUD, minimapa, zoom, atajos, ajustes | Hooks de cliente, interfaz de configuración |
| 2 | Lógica de juego sencilla | Items y mobs con comportamiento propio, comandos | Hooks de entidades, items, comandos |
| 3 | Estado persistente | Máquinas con inventario, block entities con tick, menús | Block entities, inventarios, menús |
| 4 | Sistemas complejos | Redes, rendering personalizado, física, multijugador | Networking, rendering, sincronización cliente y servidor |
| 5 | Mods ancla | Create, Mekanism, AE2 | Todo lo anterior, a escala |

**\[Fuente\]** Para los huecos de la API, el issue 1854 del proyecto Horizon los enumera así: block entities con tick, networking, rendering, menús e inventarios. Ese mismo issue compara opciones para el maintainer; una de ellas es una "vertical insignia" que construye todo lo que necesita Create y después Create, con un costo estimado de 35 a 55 días de agente para los huecos y semanas más para el port. Desbloquearía Create y unos 12 add-ons.

## 11. Brechas conocidas y cómo cerrarlas

### 11.1 Soporte de NeoForge y Forge \[Propuesta\]

El traductor comunitario está pensado para jars de Fabric. Create y muchos mods grandes usan NeoForge o Forge. Trabajo: leer neoforge.mods.toml o mods.toml; analizar anotaciones y eventos de NeoForge; extender la tabla de mapeo; adaptar la fase de traducción a los patrones propios de NeoForge (registros diferidos, el bus de eventos). Es la mejora de mayor impacto individual.

### 11.2 Hook points ausentes

Cada hook que un mod necesite y Horizon no tenga se cierra con un aporte upstream. Como los hook points solo se añaden, un aporte beneficia a todos. Guía de contribución de Horizon: "vanilla primero", pull requests pequeños.

### 11.3 Cobertura de la biblioteca estándar de Java

Cada clase de Java que aparezca en un mod y no esté cubierta por el traductor bloquea los métodos que la usan. Estrategia: medir con muchos mods qué clases aparecen más, y cubrirlas por orden de frecuencia. \[Propuesta\]

### 11.4 Casos que probablemente nunca serán portables \[Análisis\]

- Mods con licencia cerrada sin permiso del autor.
- Mods que dependen de manipulación de bytecode en tiempo de ejecución, reflexión intensiva o lenguajes de scripting embebidos.
- Mods cuyo comportamiento depende de detalles internos de la JVM.
- Mods que dependen de otros mods no portables.

### 11.5 Rendering y fidelidad visual

**\[Fuente\]** El issue 1854 indica que los agentes automáticos no pueden juzgar por sí solos la paridad visual de los renderers. Hay que prever revisión humana (capturas comparadas) en mods con rendering propio.

### 11.6 Mantenimiento y actualización

**\[Fuente\]** Un mod debe seguir las versiones del juego y de los mods; el issue 1854 señala que los agentes tampoco pueden seguir las actualizaciones de cada mod. **\[Propuesta\]** Guardar en el informe de cada port la versión del mod, la del hook API y el commit de Horizon, y volver a ejecutar el pipeline en CI cuando cambie alguna.

## 12. Plan por fases \[Propuesta\]

Los tiempos son orientativos y dependen de la dedicación. La fuente de referencia: un mod pequeño completo cuesta entre 1 y 2 días de agente cuando la API ya existe, y los mods ancla son campañas de semanas.

### Fase 0 — Preparación

- Instalar Rust, Python y JDK 25; compilar Horizon desde fuente.
- Instalar el launcher; jugar 26.3 una vez en Java Edition para preparar los recursos.
- Leer docs/README.md, native-mods.md, mods.md y modpacks.md, y el libro de modding (docs/modding).
- **Criterio de salida:** compilar y ejecutar uno de los mods nativos oficiales.

### Fase 1 — Dominar el flujo con un mod propio

- Crear un mod nativo mínimo desde la plantilla; pasar native.py check; compilar con native-build.
- **Criterio de salida:** un .hnmod propio funcionando en el juego.

### Fase 2 — Fork del traductor y soporte de NeoForge

- Fork de Horizon-Translator; lectura de neoforge.mods.toml; análisis de anotaciones de NeoForge.
- **Criterio de salida:** el análisis de un mod de NeoForge produce un inventario correcto de sus hooks necesarios.

### Fase 3 — Mods piloto

- Portar tres mods pequeños de niveles 0, 1 y 2 con licencia abierta.
- **Criterio de salida:** tres mods con informe completo y harness en verde.

### Fase 4 — Harness y oráculo propio

- Montar el oráculo NeoForge de desarrollo; automatizar la comparación por mod.
- **Criterio de salida:** el pipeline reporta portado, parcial o no portado sin intervención humana.

### Fase 5 — Agente que cierra los TODO

- Un agente de código lee PORTING.md, completa los TODO, ejecuta el harness y repite.
- **Criterio de salida:** al menos el 70 % de los TODO de mods de nivel 2 se cierran sin ayuda humana (meta propuesta, a recalibrar).

### Fase 6 — Aportes upstream

- Proponer a Horizon los hook points que bloqueen más mods (según estadística de las fases 3 a 5).
- **Criterio de salida:** al menos un hook propio aceptado en Horizon.

### Fase 7 — Nivel 3 y nivel 4

- Máquinas con inventarios y menús, networking, rendering.

### Fase 8 — Mod ancla (Create)

- Solo con los hooks de la fase 7 cerrados y la licencia verificada.

## 13. Estrategia de pruebas y verificación

1. **Pruebas de compilación:** el bundle compila (cargo check mediante native.py check).
2. **Harness por mod \[Fuente\]:** un oráculo NeoForge de desarrollo (nunca distribuido) instala un servidor NeoForge con el mod, volca bloques, items, estados, dureza, luz, necesidad de herramienta, color de mapa y sonidos, y los compara con lo que los cargadores de Horizon producen a partir de lo mismo. El resultado queda en un result.json por mod.
3. **Escenarios tick a tick \[Fuente, en el plan de Horizon\]:** para mods con lógica (máquinas), el plan de Horizon prevé comparar la evolución tick a tick contra el original.
4. **Pruebas automáticas de juego:** horizon-ctl permite lanzar acciones del jugador y leer el estado del juego en JSON. \[Propuesta de uso\]
5. **Paridad visual:** revisión humana con capturas comparadas.
6. **Estados de resultado \[Fuente\]:** portado (harness verde y nada excluido), parcial, aún no, no necesario.

## 14. Licencias y ética

1. Verificar la licencia antes de cualquier descompilación.
2. Respetar las condiciones de cada licencia en el informe (atribución, copyleft).
3. Los assets pueden tener una licencia distinta a la del código; hay que revisarlas por separado. En particular, hay que comprobar las licencias de Create (código y assets) antes de redistribuir cualquier port.
4. No publicar ports de mods con licencia cerrada sin permiso explícito del autor.
5. Contactar a los autores cuando sea posible: es una decisión humana, no automática.
6. No redistribuir recursos de Minecraft: Horizon los construye a partir de la copia legal de cada jugador.

## 15. Seguridad

- **\[Fuente\]** Los mods nativos corren con los permisos de la cuenta del jugador y se revisan en lugar de ejecutarse en un sandbox.
- **\[Fuente\]** Compilar un bundle ejecuta código nativo, por eso exige la bandera `--trust-native-code`.
- **\[Propuesta\]** Nunca instalar un .hnmod generado por el pipeline sin leer su código; incluir en el informe un resumen de las llamadas a red, archivos y procesos que use el mod.
- **\[Fuente\]** La compilación de mods nativos no está soportada en Android (según las notas de la versión de Android).

## 16. Diseño del CLI y estructura del repositorio \[Propuesta\]

### 16.1 Comandos

- `portmod import <pack>`: importa y clasifica.
- `portmod license <jar>`: verificación de licencia.
- `portmod carry <jar>`: datos y assets.
- `portmod analyze <jar>`: análisis de código y de Mixins/eventos.
- `portmod map <jar>`: mapeo a hook points.
- `portmod translate <jar>`: traducción a Rust.
- `portmod bundle <jar>`: genera el bundle y PORTING.md.
- `portmod build <bundle>`: llama a native-build.
- `portmod verify <mod>`: ejecuta el harness.
- `portmod report <work>`: cobertura.

### 16.2 Estructura

- **frontends/**: lectores de metadatos por cargador (fabric, neoforge, forge, quilt).
- **analysis/**: lector de clases, mixins, llamadas a API.
- **mappings/**: tablas de mapeo versionadas por versión de Minecraft y de Horizon.
- **translate/**: traductor de Java a Rust y bibliotecas de apoyo.
- **bundle/**: generador de bundles y de informes.
- **harness/**: oráculo y comparadores.
- **corpus/**: mods de prueba con licencia abierta y resultados esperados.
- **docs/**: esta documentación.

## 17. Contenido de un informe de port \[Propuesta\]

Cada mod portado genera un PORTING.md con: identificación (id, versión, cargador, versión de Minecraft); licencia y su resultado; versión de hooks y commit de Horizon; estado (portado, parcial, no portable); tabla de inyecciones (activas, comentadas y el motivo); lista de métodos omitidos con la causa; datos y assets llevados y excluidos; resultado del harness; y lista de verificación manual (visual, rendimiento).

## 18. Cómo contribuir a Horizon

**\[Fuente\]** Los issues y los pull requests son bienvenidos. La guía de contribución (CONTRIBUTING.md) pide "vanilla primero" y pull requests pequeños; el trabajo en curso está en el ROADMAP.md y en la página hub de playhorizon.dev. Antes de proponer un hook nuevo, comprobar si ya existe en native\_hooks.rs, abrir un issue describiendo qué mods lo necesitan y proponer un cambio pequeño y probado.

## 19. Riesgos y preguntas abiertas

| Riesgo o pregunta | Efecto | Mitigación |
| --- | --- | --- |
| La documentación de Horizon cambia con rapidez (por ejemplo, la retirada de los mods WASM) | Partes de este documento quedan obsoletas | Fijar un commit de Horizon por versión del proyecto y revisar los cambios |
| Horizon sigue la versión 26.3 de Minecraft; los mods cambian por versión | Mods de otras versiones requieren actualización previa | Reutilizar las reglas de upgrade de port-pack |
| Los hooks que existan podrían no bastar para mods grandes | El nivel 5 queda bloqueado | Aportes upstream por fases (sección 12) |
| La estimación de costo viene de un solo issue de Horizon | Los plazos pueden diferir | Recalibrar con los mods piloto |
| Dependencia de un traductor comunitario no oficial | Podría dejar de mantenerse | Fork propio y pruebas propias |
| Licencias ambiguas | Riesgo legal | Rechazo por defecto y verificación humana |
| Qué parte de un mod grande se puede automatizar de verdad | Tiempos | Medir en la fase 3 |

## 20. Glosario

- **Horizon:** reescritura de Minecraft Java Edition 26.3 en Rust.
- **Mod de contenido (.hmod):** mod solo de datos.
- **Mod nativo (.hnmod):** mod con código Rust compilado dentro del juego.
- **Mixin:** técnica de modding de Java que inyecta código en clases del juego.
- **Hook point:** punto estable de Horizon donde un mod nativo puede enganchar su lógica.
- **horizon-mixins:** herramienta que aplica un bundle sobre el juego.
- **Bundle:** carpeta con horizon-mixin.toml y código Rust de un mod.
- **Oráculo:** instalación de referencia (NeoForge) contra la cual se compara un port.
- **Harness:** prueba automática que compara un port con el original.
- **Carry:** transporte mecánico de datos y assets.
- **Port pack:** herramienta de Horizon que importa y lleva packs.

## 21. Fuentes consultadas (20 de noviembre de 2026)

- Repositorio principal de Horizon: github.com/horizon-rust/horizon (README, ROADMAP.md, docs/README.md, docs/mod-browser.md, docs/native-mods.md)
- Sitio y documentación: playhorizon.dev y playhorizon.dev/docs
- Issue 527, "Rustized-Fabric (mod support)?": explica por qué se porta en lugar de emular
- Issue 1854, "Code mods: the gap ranking, a proven first port, and which path to take"
- Pull request 3371: retirada de los mods WebAssembly; pull request 3323: hook points nativos
- Pull requests 518, 532, 633 y 663: diseño de modpacks, port-pack, informes de cobertura y página de Modpacks del launcher
- Horizon-Translator (comunitario, no oficial): github.com/merenotnoonereal/Horizon-Translator, documento docs/HOW-IT-WORKS.md
- Repositorio de mods de Horizon: github.com/horizon-rust/horizon-mods (índice: horizon-rust.github.io/horizon-mods/index.json)
- Cobertura de prensa: feed-the-mods.com, artículo "Horizon Project Reimplements Minecraft Java Edition in Rust" (16 de noviembre de 2026)

## 22. Limitaciones de este documento

- No se pudo abrir el archivo completo docs/native-mods.md (unos 529 KB; el acceso directo estaba bloqueado). Los nombres exactos de los hook points, los campos de horizon-mixin.toml y las firmas de las funciones hay que leerlos allí.
- Las secciones marcadas \[Propuesta\] y \[Análisis\] son diseño y razonamiento de este proyecto, no documentación oficial de Horizon.
- Los tiempos y los umbrales de las fases son orientativos y deben recalibrarse con los primeros mods portados.
- La licencia de Create (código y assets) no fue verificada aquí.
