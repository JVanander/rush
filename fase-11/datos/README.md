# Los datos de un mod de Java en Horizon

Un mod no es solo código. Trae cientos de archivos JSON: recetas, qué suelta cada bloque, etiquetas,
plantas silvestres, logros, comercios. Horizon los lee del jar original sin que nadie los copie,
**pero no todos**. Esta carpeta busca los que no entendería y escribe solo esos, ya adaptados.

```bash
PAQUETE=paquete bash preparar.sh fabric-api.jar mod.jar [otro.jar]
```

`paquete` es el que hace [`../convertir`](../convertir) con los bloques y objetos. Al terminar queda un
`informe.md` que dice, archivo por archivo, qué pasó con cada uno.

## Qué hay que arreglar y por qué

| Qué trae el mod | Qué hace Horizon solo | Qué hacemos |
|---|---|---|
| Recetas de mesa, horno, fogata, herrería | Las lee igual | Nada |
| Nombres cortos (`stick` en vez de `minecraft:stick`) | En recetas y etiquetas, no los encuentra | Se completa el nombre |
| Variantes para varias versiones (`overlays`) | No las mira | Se toma la que corresponde a esta versión |
| Funciones que preguntan qué lleva puesto el jugador | En las que corren solas, contesta que nada | La pregunta se cambia por otra que sí contesta |
| Etiquetas comunes `c:` (`#c:foods/bread`) | Trae las más usadas de objetos y bloques; casi ninguna de biomas | Se agregan las que el mod usa, tomadas de Fabric API |
| Condiciones de carga de Fabric | Las contesta | Nada |
| Condiciones de carga inventadas por el mod | Descarta el archivo | Las contesta el propio mod, corriendo en Java |
| Ingredientes con `fabric:type` | Descarta la receta | Se escriben con el nombre que Horizon conoce |
| Recetas de un tipo propio (la olla) | Las descarta | Un mod nativo registra el tipo: [`nativo/datos.rs`](nativo/datos.rs) |
| Botines con piezas propias del mod | Descarta la tabla entera | Se cambian por su equivalente, o se quita solo esa pieza |
| Logros que cuenta el código del mod | Descarta el logro | El logro queda, y lo entrega el mod nativo |
| Plantas con código propio | No las genera | Se escriben con piezas de Minecraft |

Y lo que no está en ningún archivo, porque el mod lo hace **con código** al arrancar: agregar plantas a
los biomas, casas a las aldeas y premios a los cofres. Horizon nunca se enteraría. Para saberlo,
[`cosechar.sh`](cosechar.sh) deja que Minecraft cargue todo con el mod puesto y compara lo que dicen los
archivos con lo que quedó en memoria. La diferencia es lo que hizo el código, y sale como archivos nuevos.

```mermaid
flowchart LR
  jar[Jar del mod] --> cosechar[cosechar.sh<br>corre el mod en Java]
  cosechar --> dif[Lo que cambió<br>con código]
  jar --> preparar[preparar.py]
  dif --> preparar
  preparar --> archivos[Archivos que faltaban<br>o había que adaptar]
  preparar --> nativo[nativo.rs<br>lo que registra Rust]
  preparar --> informe[informe.md]
  jar --> horizon[Horizon]
  archivos --> horizon
  nativo --> horizon
```

## Probarlo

```bash
bash probar.sh farmersdelight.jar fabric-api.jar paquete
```

Abre Horizon sin ventana y fabrica, rompe, caza y comercia con cosas de Farmer's Delight. Después revisa
lo que Horizon escribió al cargar: si se quejó de un solo archivo, la prueba falla.

## Lo que falta

- **Lo que un mod decide mientras se juega** no cabe en archivos, y no se resuelve aquí sino en
  [`Toques.java`](../../capa/java-juego/horizon/juego/Toques.java). Farmer's Delight, por ejemplo, revisa
  cada botín ya sorteado para asegurar cuero a quien usa cuchillo.
- **Las plantas con código propio** hay que leerlas una vez y escribir su traducción a mano. Las dos de
  Farmer's Delight, y un filtro de biomas, son lo único en `preparar.py` que nombra a un mod. Si otro mod trae una que no
  está, el informe la marca como rechazada.
- **Las recetas de mesa con código propio** se registran aquí, y quien dice si coinciden es Java. Farmer's
  Delight tiene dos: la masa con un balde de agua y servir comida en un tazón. En la prueba de esta carpeta
  no hay Java, así que ahí nunca coinciden.
