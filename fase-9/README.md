# Fase 9: la capa como un mod, sin modificar Horizon

**La pregunta:** en la [fase 8](../fase-8/README.md) una vaca de Horizon ejecutó el código de Minecraft, pero tuvimos que cambiar el código de Horizon. ¿Se puede sin tocarlo?

**La respuesta:** sí. Usamos el Horizon oficial, y nuestra capa va como un *mod nativo*, el tipo de mod que Horizon ya admite. Los movimientos de la vaca siguen siendo **idénticos a los de Minecraft puro**.

**Por qué importa:** una copia modificada de Horizon hay que rehacerla cada vez que sale una versión, y nadie más podría usarla con facilidad. Un mod se instala encima del juego.

**Todavía no es algo para jugar.** Sigue funcionando solo con vacas, y la [lista de lo que falta](#lo-que-todavía-no-cubre) es casi la de la fase 8.

> **Después de esta fase:** la vaca ya ve al jugador, siente los golpes y suena. Está en la [fase 10](../fase-10/README.md). El código vive ahora en [`mod/`](../mod/), donde sigue creciendo.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## Hay dos mods, y no son lo mismo

| | El mod nativo | El mod de Java |
|---|---|---|
| **Qué es** | rush, esta capa | El mod que alguien quiere usar. Aquí, uno de prueba: las vacas huyen de los zombis |
| **En qué está escrito** | Rust | Java, para Minecraft |
| **Qué hace** | Pone a Java dentro de Horizon | Cambia el comportamiento de la vaca |
| **Sabe que existe Horizon** | Sí | No. Cree que está en Minecraft |

## Cómo se conecta

```mermaid
sequenceDiagram
  participant H as Horizon
  participant R as Nuestro mod nativo
  participant J as Java
  H->>R: voy a mover esta vaca
  Note over R: ¿es una vaca normal?<br/>¿Java ya está listo?
  R->>J: aquí están sus datos
  Note over J: código de Minecraft<br/>+ el mod de Java
  J-->>R: así quedó
  R-->>H: ya está hecho, no la muevas tú
```

**Horizon avisa antes de mover una criatura**, y un mod puede contestar que no la mueva. Es una función pensada para mods. El problema es que el aviso normal solo dice qué criatura es, y no deja ver el resto del juego.

**Ahí entra un cambio pequeño.** Los mods nativos pueden agregar código al principio de muchas funciones de Horizon. Lo hacemos en la función del aviso, donde sí está a mano el juego entero. Es la única función que cambia, y ocurre al compilar el mod: el código de Horizon queda como estaba.

**Si algo falla, la vaca la mueve Horizon.** También mientras Java arranca, o si la vaca tiene algo que Java aún no sabría hacer, como una correa o un jinete.

### Lo que intentamos antes

El aviso fue nuestro tercer intento. Los dos primeros enseñan dónde están los límites:

| Intento | Qué pasó |
|---|---|
| Cambiar la función que mueve a la criatura, como en la fase 8 | No está entre las funciones que Horizon deja cambiar |
| Cambiar el bucle que llama a esa función | La herramienta lo rechaza, porque tiene un tipo declarado adentro |
| Usar el aviso previo | ✅ Funciona |

## Cómo sabemos que está bien

Igual que en la fase 8: se anota todo lo que Java recibió, y después un proceso con Minecraft puro repite la historia y compara 24 números por turno.

| Prueba | Turnos en cada mundo | Resultado |
|---|---|---|
| Una vaca sola | 2010 y 2003 | Idéntica |
| Con un zombi, sin el mod de Java | 2010 y 2009 | Idéntica |
| Con un zombi y el mod de Java | 2013 y 2010 | Idéntica |

En el segundo mundo se nota el mod de Java. Sin él, la vaca pasó el 30 % de los turnos a menos de 6 bloques del zombi. Con él, ninguno, salvo los primeros 100, en los que se está alejando.

### Errores a propósito

Una prueba que nunca falla no demuestra nada, así que rompimos la capa para ver si nos enterábamos:

| Lo que rompimos | Qué pasó |
|---|---|
| Java ve el terreno un bloque más abajo de lo que está | El árbitro lo detecta en el turno 190 |
| Al devolver la vaca, se pierde su velocidad | El árbitro no lo ve, pero otra cuenta sí: Horizon "cambió" a la vaca antes de 516 de 517 turnos. Lo normal con la vaca sola es 0 |
| Java no puede arrancar | Sale un aviso, el juego sigue, y las vacas las mueve Horizon |

El segundo caso enseña algo: **el árbitro solo comprueba lo que hace Java**. Para saber si Horizon recibe bien el resultado hay que mirar también cuántas veces la vaca llega distinta de como se fue.

## Cuánto cuesta

Esta vez medimos el tick completo, que es lo que se nota al jugar. El límite es 50 milisegundos: si se pasa, el juego va lento.

| Situación | 50 vacas | 200 vacas |
|---|---|---|
| Horizon normal, con nuestro mod dormido | 5,8 ms | 7,0 ms |
| Horizon avisa por cada vaca, pero la mueve él | 8,6 ms | 32,4 ms |
| Horizon avisa por cada vaca y la mueve Java | 12,3 ms | 39,5 ms |
| Horizon avisa por todas juntas y las mueve Java | 11,2 ms | 21,7 ms |

**Lo más caro no es Java, es el aviso.** Mira la segunda fila: ahí Java ni siquiera está, y con 200 vacas el tick ya cuesta más de cuatro veces lo normal. Después de cada aviso, Horizon rehace su lista de criaturas por si el mod cambió algo. Con el doble de vacas hay el doble de avisos, y cada uno revisa el doble.

**Se puede evitar, pero cambia el orden.** Horizon también sabe avisar por todas juntas antes de empezar. Es mucho más barato, pero entonces las vacas se mueven antes que las demás criaturas, y en Minecraft van mezcladas. Por ahora dejamos el orden exacto, y la otra forma se activa con `RUSH_JUNTAS=1`. También pasa la comparación.

**El turno de Java cuesta lo mismo que en la fase 8:** unos 30 µs con 50 vacas y ya caliente.

Cada caso se midió una vez, a la velocidad normal del juego, en un Ryzen 7 4700U. Sirven como orden de magnitud.

## Lo que mejoró

**La partida ya no se congela.** En la fase 8, arrancar Java detenía el juego entre 10 y 20 segundos. Ahora arranca aparte, mientras carga el juego. Sigue tardando unos 15 segundos, pero mientras tanto se puede jugar. Queda una pausa única de unos 0,2 segundos, cuando la primera vaca pasa a Java.

**Ya no hay que compilar Horizon para usar la capa.** El mod se compila en menos de un minuto, contra el Horizon que publican ya hecho. Las pruebas sí necesitan todavía la fase 8, porque de ahí sacan los datos del juego y el programa que lo maneja sin pantalla.

**La capa ya no depende de los tipos de Horizon.** Antes estaban mezclados. Ahora `capa.rs` solo conoce números y textos, y `enlace.rs`, de unas 90 líneas, es lo único que habla el idioma interno de Horizon. Si Horizon cambia, el arreglo debería quedar ahí.

## Cómo correrlo

Necesitas lo mismo que en la [fase 8](../fase-8/README.md#cómo-correrlo), y haber corrido antes su `build.sh`.

```bash
cd mod
export MINECRAFT_DIR=/ruta/a/.minecraft
bash build.sh        # la primera vez descarga unos 350 MB, más un compilador de Rust
bash run.sh --mod    # con el zombi y el mod de Java
```

Otras opciones:

| Opción | Qué hace |
|---|---|
| (ninguna) | La vaca sola |
| `--zombi` | Con el zombi, sin el mod de Java |
| `--criatura spider` | Otra especie, con los mods puestos o sin ninguno. Desde la [fase 15](../fase-15/README.md) |
| `--medir` | Cuánto tarda el tick con 50 vacas en Java |
| `--rust` | Lo mismo, con el aviso pero sin Java |
| `--sin` | Lo mismo, con nuestro mod dormido |
| `--vacas 200` | Cambia cuántas vacas se miden |

Todo queda en `local/`, una carpeta que nunca se sube aquí. Si ya usas Horizon, tu instalación y tus mundos no se tocan.

## Lo que todavía no cubre

De la [lista de la fase 8](../fase-8/README.md#lo-que-todavía-no-cubre) seguía faltando todo: las demás especies, el jugador, los golpes, los sonidos y los cambios de bloques. La [fase 10](../fase-10/README.md) resolvió el jugador, los golpes y los sonidos. Además:

- **Una sola versión de Horizon.** Un mod nativo se compila para una versión exacta. Para otra hay que cambiar tres líneas de `horizon-mod.toml` y volver a compilar, si la función del aviso sigue igual.
- **Un solo mundo por partida.** Si cierras un mundo y abres otro, la capa se apaga y las vacas vuelven a Horizon.
- **Instalarlo con facilidad.** Hoy la capa encuentra Java, Minecraft y el mod con variables de entorno que pone `run.sh`.
- **Jugar en ventana.** Todas las pruebas corrieron sin pantalla.

## Qué hace cada archivo

Todos están en la carpeta [`mod/`](../mod/):

| Archivo | Papel |
|---|---|
| `rush/horizon-mod.toml` | La ficha del mod: para qué versión es y qué función cambia |
| `rush/src/lib.rs` | Pide los avisos y manda arrancar Java |
| `rush/src/mixins/turno.rs` | Lo que se agrega a la función del aviso |
| `rush/src/enlace.rs` | Traduce entre los tipos de Horizon y datos sencillos |
| `rush/src/capa.rs` | El turno de la vaca en Java. **Es la pieza principal** |
| `build.sh` | Descarga el lanzador de Horizon, reúne el mod y lo compila |
| `lanzador.sh` | Ejecuta ese lanzador con sus datos aparte |
| `run.sh` | Abre un mundo, pone la vaca y llama al árbitro |

`build.sh` copia además tres archivos de las fases 2, 6 y 7, porque Horizon exige que un mod nativo tenga todo su código en su carpeta. Aquí no se incluye código de Horizon.
