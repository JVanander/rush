# Fase 8: una vaca dentro del Horizon verdadero

**La pregunta:** hasta ahora, un programa nuestro hacía de Horizon. ¿Funciona la idea en el juego de verdad?

**La respuesta:** sí, con una vaca. Abrimos un mundo normal en Horizon, y el turno de la vaca lo hace el código de Minecraft en Java, con un mod puesto. Sus movimientos son **idénticos a los de Minecraft puro**, hasta la última cifra. Lo comprobamos en Minecraft 26.4.1, la versión que usa Horizon hoy.

**Todavía no es algo para jugar.** Solo funciona con vacas, y la [lista de lo que falta](#lo-que-todavía-no-cubre) es larga.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

## Qué se ve

Ponemos una vaca y un zombi en el mismo sitio de un mundo generado por Horizon. El zombi lo mueve Horizon, en Rust. La vaca la mueve Java, con el mod de la [fase 7](../fase-7/README.md) que hace que las vacas les tengan miedo a los zombis:

| Turno | Distancia al zombi, con el mod | Sin el mod |
|---|---|---|
| 1 | 0,1 bloques | 0,1 bloques |
| 201 | 9,5 | 4,4 |
| 401 | 11,3 | 5,6 |
| 601 | 17,8 | 4,2 |
| 801 | 13,7 | 4,2 |

Es decir: **un mod de Java, sin traducir, cambió cómo se comporta una criatura de Horizon.** Las dos corridas no son iguales en lo demás, porque Horizon mueve al zombi al azar.

## Cómo se conecta

```mermaid
flowchart TD
  H["Horizon va a mover<br/>una criatura"] --> G{"Nuestro gancho:<br/>¿es una vaca normal?"}
  G -- "No" --> R["La mueve Horizon,<br/>como siempre"]
  G -- "Sí" --> P["Se le prestan a Java la vaca<br/>y las criaturas cercanas"]
  P --> J["Java ejecuta el turno:<br/>código de Minecraft + el mod"]
  J -- "¿Qué bloque hay aquí?" --> W[("El mundo<br/>de Horizon")]
  W --> J
  J --> C["Horizon recibe la vaca movida<br/>y a quién empujó"]
```

**El gancho son diez líneas.** Horizon tiene una función que hace el turno de una criatura. Al principio le agregamos una pregunta: "¿alguien quiere hacerlo por ti?". Si nadie responde, todo sigue igual. Es el único cambio en su código.

Horizon permite que un mod nativo haga eso mismo [sin tocar su código](https://github.com/horizon-rust/horizon/blob/7e84340fbd62e40d68b1c541e8a94ff15d5a1719/docs/modding/src/concepts/native-route/2-mixins.md). Lo probamos después, en la [fase 9](../fase-9/README.md), y funciona.

**Lo demás ya estaba hecho.** El lado de Java es el de la fase 7. Lo nuevo es un traductor entre los tipos de Horizon y nuestro mostrador, en [`capa.rs`](anfitrion/src/capa.rs).

**Si algo falla, la vaca vuelve a Rust.** También se quedan en Rust las que tienen algo que Java aún no sabría hacer: montadas, con correa, con efectos o a punto de criar.

## Cómo sabemos que está bien

Mientras la vaca camina, se anota todo lo que Java recibió de Horizon: el terreno, las criaturas cercanas y los bloques que cambian. Después, un proceso con Minecraft puro repite la historia y compara 24 números por turno.

| Prueba | Turnos | Resultado |
|---|---|---|
| Una vaca sola | 2007 y 1185 | Idéntica |
| Con un zombi, sin el mod | 2006 y 686 | Idéntica |
| Con un zombi y el mod | 2009 y 3008 | Idéntica |
| Dos errores puestos a propósito | | Detectados |

Cada caso se corrió en dos mundos distintos. Las corridas de menos de 2000 turnos terminaron antes porque la vaca salió del terreno copiado.

**La vaca no hace trampa.** Horizon solo cambió algo de ella, como un empujón, antes de menos del 1 % de los turnos. El resto del camino es cosa de Java, turno tras turno.

El resultado compara el turno de la vaca, no a Horizon entero. Lo que hace Horizon por su lado entra como un dato más.

## Cuánto cuesta

| Quién hace el turno de la vaca | Tiempo |
|---|---|
| Horizon, en Rust | unos 8 µs |
| Java, con el código de Minecraft, ya caliente | unos 30 µs |

**Es cerca de cuatro veces más caro.** Un tick tiene 50 000 µs, así que cien vacas en Java gastarían unos 3000, un 6 %. Esto confirma la regla del proyecto: usar Java solo para lo que un mod cambió.

**Al principio cuesta mucho más.** Java empieza lento y mejora el código que más se repite:

| Turnos hechos | Tiempo de cada uno |
|---|---|
| Los primeros 200 | 664 µs |
| 1000 | 175 µs |
| 4000 | 81 µs |
| 16 000 | 29 µs |

Con 50 vacas, llegar a 16 000 turnos toma unos 16 segundos. Con una sola, más de 13 minutos.

Son mediciones con 50 vacas a la velocidad normal del juego, en un Ryzen 7 4700U. Los dos casos no son idénticos, porque cada uno tira sus propios dados. Sirven como orden de magnitud.

## Lo que aprendimos

**Pasar a la 26.4.1 fue barato.** De toda la capa, cambió un solo constructor. Esa parte vive ahora en una [carpeta por versión](../capa/), y todo lo demás sirve para las dos.

**Horizon numera los bloques igual que Minecraft.** Los 37 840 coinciden uno a uno. No hay nada que traducir.

**La vaca se quedaba quieta, y no era un error.** En Minecraft, un animal deja de pasear si no tiene un jugador cerca. En Horizon había uno, pero Java no lo sabía. La comparación no podía avisarnos, porque en el Minecraft puro tampoco había nadie: lo notamos mirando la tabla. Ahora Horizon le avisa.

**Arrancar Java congela la partida** entre 10 y 20 segundos. Aquí ocurre con la primera vaca. La [fase 9](../fase-9/README.md) lo resolvió: lo hace mientras carga el juego.

## Cómo correrlo

Necesitas Linux, JDK 25, Rust, git y tu copia de Minecraft 26.4.1 con una instancia de Fabric. Horizon exige además el `server.jar` oficial de esa versión.

```bash
export MINECRAFT_DIR=/ruta/a/.minecraft
export SERVER_JAR=/ruta/al/server.jar
bash build.sh        # compila Horizon entero: la primera vez, más de media hora
bash run.sh --mod    # con el zombi y el mod
```

Otras opciones: sin nada (la vaca sola), `--zombi` (sin el mod), `--medir` y `--rust` (los costos).

`build.sh` descarga el código de Horizon en `local/`, una carpeta que nunca se sube aquí. También vuelve a compilar la fase 7 para la 26.4.1: si después quieres correrla en la 26.3, repite su `build.sh`.

El juego corre sin pantalla y con sus datos en una carpeta temporal, así que no toca tus mundos.

## Lo que todavía no cubre

- **Las demás especies.** Solo hay vacas. La fase 7 probó las 92, pero cada una tiene datos propios que hay que pasar entre Horizon y Java.
- **El jugador.** Java solo sabe si hay uno cerca. La vaca no lo mira ni lo sigue si lleva trigo. *(Resuelto en la [fase 10](../fase-10/README.md).)*
- **Los golpes.** Si la golpeas, Horizon le quita vida y la empuja, pero Java no sabe quién fue y la vaca no huye. *(Resuelto en la fase 10.)*
- **Lo que hace la vaca hacia afuera:** sus sonidos se pierden *(resuelto en la fase 10)*, y si Java cambia un bloque, no se aplica.
- **De las otras criaturas**, Java solo recibe lo básico: qué son, dónde están, su vida y su velocidad.
- **La luz**, que en Java sigue siendo siempre la de pleno día.
- **Los bloques lejanos.** Java se entera de los cambios a menos de 40 bloques de donde estaba la primera vaca. Más lejos puede recordar un camino que ya no existe.
- **Guardar y volver a cargar**, jugar en red, y un mod real completo.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| `preparar.sh` | Descarga Horizon y le pone el gancho |
| `anfitrion/src/capa.rs` | El turno de la vaca, entre Horizon y Java. **Es la pieza principal de esta fase** |
| `anfitrion/src/main.rs` | Registra el gancho y arranca Horizon |
| `run.sh` | Abre un mundo, pone la vaca y llama al árbitro |
| `resumen.py` | Cuenta por dónde anduvo la vaca |
| `../capa/java-juego-26.3/` y `../capa/java-juego-26.4.1/` | Lo único que cambia entre versiones de Minecraft |

Horizon tiene licencia LGPL-3.0. Aquí no se incluye su código: el script lo descarga de su repositorio y lo modifica en tu computadora.
