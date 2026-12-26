# Fase 10: la vaca ya sabe que estás ahí

**La pregunta:** en la [fase 9](../fase-9/README.md) la vaca se movía con código de Minecraft, pero no veía al jugador, no reaccionaba a los golpes y era muda. ¿Se puede completar?

**La respuesta:** sí. Ahora te sigue si le muestras trigo, huye si la golpeas y se oyen sus sonidos. Un mod de Java puede cambiar lo que sigue y cómo suena, y todo es **idéntico a Minecraft puro**.

![Una vaca de Horizon frente al jugador, que lleva una amapola. Abajo a la derecha, el subtítulo del juego dice "Goat bleats"](vaca.jpg)

*Horizon, con un mod de Java puesto. En Minecraft las vacas no siguen las amapolas ni balan como cabras. El subtítulo "Goat bleats" ("una cabra bala") lo escribe Horizon cuando reproduce ese sonido. La foto se sacó con el juego corriendo sin ventana.*

**Todavía no es algo para jugar.** Solo hay vacas, y el mod lo escribimos nosotros para probar.

> **Después de esta fase:** corrimos un mod que la gente usa, Farmer's Delight. Está en la [fase 11](../fase-11/README.md). De la [lista de lo que falta](#lo-que-todavía-no-cubre), eso resolvió que Java pueda cambiar los bloques y el inventario del jugador, pero solo desde los bloques y objetos de un mod.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## Qué viaja ahora entre Horizon y Java

```mermaid
flowchart LR
  subgraph H["Horizon (Rust)"]
    P["El jugador"]
    G["El golpe"]
    A["Los parlantes"]
  end
  subgraph J["Java"]
    V["La vaca:<br/>código de Minecraft<br/>+ el mod"]
  end
  P -- "dónde está y qué lleva" --> V
  G -- "con qué y quién" --> V
  V -- "qué sonó y dónde" --> A
```

### El jugador

**Es un jugador de Minecraft de verdad, pero sin nadie detrás.** Las vacas y los mods preguntan cosas como "¿quién está cerca?" o "¿qué lleva en la mano?", y esperan que conteste un jugador auténtico. Así que creamos uno en Java y Horizon lo maneja como a un títere: le dice dónde está, hacia dónde mira, si se agacha, en qué modo juega y qué seis cosas se le ven puestas.

**Lo difícil era la conexión.** Minecraft da por hecho que todo jugador está conectado por red. El nuestro tiene una conexión que no lleva a ningún lado: lo que se le envía, se descarta.

### Los golpes

**Horizon calcula el daño y Java se entera.** Cuando golpeas a la vaca, Horizon le quita vida y la empuja, como siempre. Antes de su siguiente turno le cuenta a Java con qué fue, quién lo hizo y desde dónde. Con eso Minecraft decide que hay que huir.

**También funciona al revés.** Si la vaca cae de muy alto, el daño lo calcula Java, y Horizon se entera de que fue una caída. Si muere, Horizon suelta la carne y el cuero.

### Los sonidos

**Los tomamos en el último paso.** En Minecraft, todo sonido de una criatura termina en un mensaje para los jugadores cercanos. Ahí lo recogemos y se lo damos a Horizon para que lo reproduzca. Como es el final del camino, ya trae lo que los mods le hayan cambiado.

## Cómo se ve en una partida

Es la prueba que hace `run.sh --jugador`, en Horizon y a velocidad normal:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-10-trigo-oscuro.svg">
  <img alt="Gráfica: con el trigo en la mano, la vaca se acerca hasta quedar a unos 2 bloques, dos veces. Sin el trigo se queda a 6,4. Tras el golpe se aleja" src="../docs/graficas/fase-10-trigo-claro.svg">
</picture>

*Cómo leerla: la línea es la distancia entre la vaca y el jugador. Cuando baja, se acercan. Mientras hay trigo, la vaca siempre vuelve a quedar a unos 2 bloques. Cuando el jugador lo guarda y se va, ella ya no lo sigue. Justo antes del golpe la línea baja porque es él quien se acerca.*

## Cómo sabemos que está bien

Se anota todo lo que Java recibió, y después un proceso con Minecraft puro repite la historia y compara los números de la vaca en cada turno. Ahora compara también cada sonido (cuál, dónde, con qué volumen y tono) y cada herida.

| Prueba | Turnos en cada mundo | Resultado |
|---|---|---|
| El trigo, el golpe y una caída | 606 y 626 | Idéntica |
| Lo mismo, con el mod de las amapolas | 485 y 628 | Idéntica |
| Una vaca sola, sin acercarse al jugador | 2021 y 1469 | Idéntica |
| Con un zombi, sin mod | 2014 y 1725 | Idéntica |
| Con un zombi y el mod de la fase 9 | 2012 y 1443 | Idéntica |

En total son 313 066 números y sonidos.

### Lo que esa comparación no ve

El árbitro repite lo que Horizon *dijo* que pasó. Si Horizon cuenta mal algo, los dos lados se equivocan igual y la comparación pasa. Por eso hay que mirar también la partida.

Nos pasó con la primera versión de esta prueba. Los 14 724 números salieron idénticos, pero la tabla mostraba que la vaca no seguía el trigo. El jugador había quedado arrinconado en una montaña. Ahora la prueba usa una plataforma plana, donde se ve claro quién sigue a quién.

También rompimos la capa a propósito:

| Lo que rompimos | Qué pasó |
|---|---|
| Java no se entera del golpe | El árbitro lo detecta 13 turnos después: la vaca no huye |
| Java no se entera de que guardaste el trigo | El árbitro lo detecta en el turno siguiente |
| Java ve al jugador un bloque al lado de donde está | El árbitro lo detecta en el turno 88 |
| Horizon dice que el golpe fue una caída | **El árbitro no lo ve.** Se nota en la partida: la vaca camina a 0,09 bloques por turno, cuando huyendo llega a 0,35 |

## Cuánto cuesta

**Casi lo mismo que en la fase 9.** Es la duración del tick completo, que no debe pasar de 50 milisegundos:

| Situación | 50 vacas | 200 vacas |
|---|---|---|
| Horizon normal, con nuestro mod dormido | 5,1 ms | 8,1 ms |
| Las vacas las mueve Java | 12,3 ms | 37,1 ms |

En la fase 9, la segunda fila daba 12,3 y 39,5. Los datos del jugador se sacan de Horizon una vez por tick, aunque haya cientos de vacas. Lo caro sigue siendo el [aviso que da Horizon por cada una](../fase-9/README.md#cuánto-cuesta).

Cada caso se midió una vez, en un Ryzen 7 4700U. Sirven como orden de magnitud.

## El mod ahora tiene su propia carpeta

Hasta la fase 9, cada fase tenía su copia del código. Esto ya no es un experimento distinto cada vez, sino un mismo mod que crece, así que vive en [`mod/`](../mod/). Las páginas de cada fase quedan como historia de lo que se aprendió.

## Un error viejo que apareció de paso

Como cambiamos código que comparten varias fases, repetimos las pruebas de las fases 4 a 8. Todas pasaron menos una: la fase 7, corrida en Minecraft 26.4.1, se detenía con "no nació nada". También fallaba con el código anterior, pero solo la habíamos corrido completa en la 26.3.

La causa estaba en la prueba, no en la capa. Cada criatura tiene un número único que sale al azar, y a un calamar le tocó el de un slime. Minecraft rechaza los repetidos, y nuestro programa lo tomaba por un error. Ahora sigue sin esa criatura, igual que Minecraft.

## Cómo correrlo

Necesitas lo mismo que en la [fase 8](../fase-8/README.md#cómo-correrlo), y haber corrido antes su `build.sh`.

```bash
cd mod
export MINECRAFT_DIR=/ruta/a/.minecraft
bash build.sh             # la primera vez descarga unos 350 MB, más un compilador de Rust
bash run.sh --jugador     # el trigo, el golpe y la caída
bash run.sh --campo       # lo mismo, con el mod de las amapolas
```

`run.sh` corre sin imagen ni sonido, y al final muestra una tabla con lo que pasó. Las demás opciones están en la [fase 9](../fase-9/README.md#cómo-correrlo).

## Lo que todavía no cubre

- **Las demás especies.** Es lo que sigue. Cada una tiene datos propios que hay que pasar.
- **Mods que cambian el cálculo del daño.** Lo hace Horizon, así que un mod que diga "las vacas reciben la mitad" no tendría efecto en los golpes. En las caídas debería funcionar, porque ese daño lo calcula Java, pero no lo hemos probado.
- **Varios jugadores.** El código ya cuenta con los invitados de una partida en red, pero no lo hemos probado.
- **Al jugador, Java solo lo mira.** Si un mod le quita vida o le cambia el inventario, Horizon no se entera. Los empujones sí llegan.
- **Los detalles de sus cosas.** Java sabe que llevas una espada, pero no si está encantada.
- **Los bloques que cambie Java** todavía no se aplican en Horizon.
- **De la fase 9:** una sola versión de Horizon, un solo mundo por partida, y falta poder instalarlo con facilidad.

## Qué hace cada archivo

Los que son nuevos o cambiaron:

| Archivo | Papel |
|---|---|
| [`JugadorRust.java`](../capa/java-juego/horizon/juego/JugadorRust.java) | El jugador que maneja Horizon |
| [`ListaJugadores.java`](../capa/java-juego/horizon/juego/ListaJugadores.java) | Recoge los sonidos |
| [`NivelServidor.java`](../capa/java-juego/horizon/juego/NivelServidor.java) | `golpe()` le cuenta a Minecraft un golpe que ya ocurrió |
| [`enlace.rs`](../mod/rush/src/enlace.rs) | Saca de Horizon al jugador y los golpes, y hace sonar lo que diga Java |
| [`capa.rs`](../mod/rush/src/capa.rs) | Lleva y trae todo eso |
| [`mod-campo/`](../mod/mod-campo/) | El mod de prueba de las amapolas |
| [`run.sh`](../mod/run.sh) | Maneja al jugador durante la prueba |
