# Los planes

Estos tres documentos se escribieron **antes** de programar. Explican de dónde salió la idea, qué alternativas hay y qué riesgos se veían. Se conservan como estaban, así que algunas partes ya quedaron superadas por lo que medimos.

Son más técnicos que el resto del repositorio. Para entender el proyecto basta con [Cómo funciona](../como-funciona.md).

| Plan | Qué propone | ¿Se sigue aquí? |
|---|---|---|
| [1. Capa de traducción](01-capa-de-traduccion-jvm.md) | Meter Java dentro de Horizon y usar los mods tal como vienen | **Sí.** Es el plan de este repositorio |
| [2. Create en Horizon](02-create-en-horizon.md) | Reescribir en Rust un solo mod muy popular, Create | No. Sirve de comparación |
| [3. Portador universal](03-portador-universal.md) | Construir herramientas que traduzcan mods de Java a Rust | No. Es el camino alternativo |

## Por qué los planes se contradicen

Los planes 2 y 3 descartan usar Java dentro de Horizon. Su argumento: los mods modifican clases de Minecraft que en Horizon no existen, y habría que volver a escribirlas.

El plan 1 responde que no hace falta escribirlas, porque se pueden sacar del Minecraft que el usuario ya tiene. Las fases 1 y 2 mostraron que eso funciona en pequeño. La fase 3 mostró que en grande quedan problemas serios. **Todavía no sabemos quién tiene razón**, y ese es el motivo de este proyecto.

## Qué ha cambiado desde el plan 1

| El plan decía | Lo que encontramos |
|---|---|
| La vida es un campo llamado `health` | No existe en Minecraft 26.3. Está en la lista de datos que se envían a los jugadores ([fase 2](../../fase-2/README.md#lo-que-aprendimos)) |
| Pasar de Rust a Java cuesta de 50 a 200 ns | De 24 a 94 ns, según el método y la computadora ([mediciones](../../fase-1/RESULTADOS.md)) |
| Leer 1000 entidades con 200 datos cada una toma 0,2 ms | De 0,016 a 0,13 ms |
| La fase 3 daría el porcentaje de mods compatibles | Dio el tamaño del trabajo, no la compatibilidad. Los porcentajes del plan siguen siendo estimaciones |
| La fase 3 usaría el pack ATM10 | Usamos otros cuatro; el más parecido es Create+ ([por qué](../../fase-3/README.md#qué-packs-medimos)) |
| Después de medir, correr un mod real de Fabric | Resolvimos antes cómo compartir inventarios ([fase 4](../../fase-4/README.md)), porque unos 9 de cada 10 mods que cambian la lógica del juego necesitan objetos |
| Rust y Java comparten la misma memoria | Funciona en nuestras pruebas, pero no con la forma en que Horizon guarda sus datos ([detalle](../horizon.md)). Prestar copias sí funciona ([fase 5](../../fase-5/README.md)) |
| La capa se haría para una versión de Minecraft | Pasar de la 26.3 a la 26.4.1 costó cambiar un constructor ([fase 8](../../fase-8/README.md#lo-que-aprendimos)) |
| Habría que modificar Horizon para conectar Java | No hace falta: basta un mod nativo ([fase 9](../../fase-9/README.md)) |
| El primer mod real sería pequeño, con un solo bloque especial | Fue Farmer's Delight, con 135 bloques ([fase 11](../../fase-11/README.md)) |
| Los mods se probarían uno por uno | Desde la [fase 12](../../fase-12/README.md) entran por grupos, de un modpack que la gente usa |
| Las pantallas se podrían capturar como una lista de órdenes de dibujo | Así funciona la olla de Farmer's Delight ([fase 11](../../fase-11/README.md#la-pantalla-de-la-olla)) |
| Horizon es MIT y reproduce Minecraft 26.3 (plan 2) | Ahora es LGPL-3.0 y va por la 26.4.1 |
