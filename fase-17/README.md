# Fase 17: que los animales no frenen el juego

**La pregunta:** desde la [fase 15](../fase-15/README.md), a los animales que cambia un mod los mueve Java. Funciona, pero salía caro: en un mundo normal con muchos mods, los animales gastaban más de la cuarta parte del tiempo que el juego tiene para todo. ¿Se puede hacer lo mismo con menos?

**La respuesta:** sí, con la mitad. Y lo más caro no era Java ni los mods, sino lo que pasaba **entre** un animal y el siguiente.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-17-tick-oscuro.svg">
  <img alt="Gráfica: un tick tardaba 29,7 ms, ahora tarda 22,7, y con los animales en manos de Horizon tarda 15,4" src="../docs/graficas/fase-17-tick-claro.svg">
</picture>

*Cómo leerla: es lo que tarda un [tick](../docs/glosario.md) en un mundo recién creado, con unos 110 animales y los mismos 97 mods. Lo que sobresale de la última barra es lo que cuesta que los mods puedan cambiar a los animales: antes 14 ms, ahora 7.*

**Sigue siendo una prueba.** Los mods hacen lo mismo que antes. Aquí no hay nada nuevo que ver en el juego: solo va más ligero.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué era lo caro](#qué-era-lo-caro) · [qué cambiamos](#qué-cambiamos) · [pruebas](#cómo-sabemos-que-está-bien) · [cómo lo medimos](#cómo-lo-medimos) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-cuesta)

## Qué era lo caro

Creíamos que era Java. Al mirar en qué trabajaba el juego, resultó que no.

Horizon le da un turno a cada animal, uno tras otro. Cuando un mod pide hacer él un turno, Horizon se detiene, le avisa y espera. Al volver no sabe qué cambió mientras tanto, así que **vuelve a mirar a todos los animales del mundo**. Es lo prudente. Pero con 110 turnos en Java eran 110 repasos de todos los animales, en cada tick.

```mermaid
flowchart LR
  subgraph A["Antes: un aviso por animal"]
    direction LR
    a1["vaca"] --> r1["mirar a<br/>todos"] --> a2["oveja"] --> r2["mirar a<br/>todos"] --> a3["cerdo"] --> r3["mirar a<br/>todos"]
  end
  subgraph B["Ahora: un aviso por grupo"]
    direction LR
    b1["vaca"] --> b2["oveja"] --> b3["cerdo"] --> r4["mirar a<br/>todos"]
  end
  A ~~~ B
```

## Qué cambiamos

### 1. Los turnos seguidos van en un solo aviso

Si después de una vaca le toca a otro animal que también mueve Java, su turno pasa ahí mismo, sin volver a Horizon. El orden es el de siempre, y los demás mods reciben los mismos avisos. En el mundo de la prueba, los repasos bajaron de unos 110 por tick a 24.

El grupo termina en cuanto aparece algo distinto: un zombi que mueve Horizon, un animal con correa, uno demasiado lejos para moverse, uno que acaba de nacer. Ese sigue el camino de antes. Si hay una nube de poción en el aire no se agrupa a nadie, porque la nube actúa en medio de los turnos.

### 2. No copiar lo que no cambió

Antes de cada turno, rush le contaba a Java dónde estaban todos los demás. Casi ninguno se había movido desde el turno anterior. Ahora los compara, y solo cuenta los que cambiaron.

### 3. No buscar dos veces lo mismo

En cada turno buscábamos por su nombre las dos funciones de Java que siempre usamos. Ahora se buscan una sola vez. Y si en un turno no pasó nada especial, Java ya no arma un texto para decirlo.

### 4. No mirar el reloj si nadie mide

Rush anotaba la hora cinco veces por turno para sus estadísticas. En algunos equipos, preguntar la hora es lento. Ahora solo lo hace cuando pides medir.

### Y un objeto que se perdía

Repitiendo las pruebas apareció otra cosa. Un aldeano, con el mod Droppable Villager Trades, soltó varios cubos con pez globo juntos. Minecraft acepta en el suelo un montón más grande de lo que cabe en una casilla. Horizon no, y **desaparecían**. Ahora caen en varios montones.

## Cómo sabemos que está bien

- **Nadie pierde su turno ni tiene dos.** [`turnos.py`](turnos.py) lo revisa en lo que grabaron las pruebas: de 11 625 turnos, ninguno se repitió.
- **Cada turno sigue siendo el de Minecraft.** El [árbitro](../docs/glosario.md#de-este-proyecto) repitió las partidas en Minecraft puro, con los mismos mods: 281 711 números de criaturas, todos iguales.
- **Lo de antes sigue funcionando.** Volvimos a correr las pruebas de las fases 7, 11, 12, 13, 15 y 16.

## Cómo lo medimos

El mismo mundo, los mismos 97 mods y la misma computadora, tres partidas con cada versión y alternándolas. Cada número es un promedio, y de una partida a otra varía hasta 3 ms.

| | Partida 1 | Partida 2 | Partida 3 | Promedio |
|---|---|---|---|---|
| Antes | 28,4 ms | 31,1 ms | 29,7 ms | **29,7 ms** |
| Ahora | 23,1 ms | 21,5 ms | 23,6 ms | **22,7 ms** |
| Los animales en Horizon | 15,4 ms | | | **15,4 ms** |

La última fila es una sola partida, así que tómala como una idea. El juego va fluido mientras un tick tarde menos de 50 ms.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo), y los mods que quieras medir. Para probar con los de la fase 15:

```bash
export MINECRAFT_DIR=/ruta/a/.minecraft
bash fase-15/descargar.sh mis-mods
xargs -a mis-mods/lista.txt bash mod/build.sh     # unos dos minutos
bash fase-17/medir.sh
```

| Orden, desde `fase-17/` | Qué hace |
|---|---|
| `bash medir.sh` | Mide el tick con los animales en Java y después en Horizon. Unos dos minutos y medio |
| `bash medir.sh java` | Solo lo primero, y además dice en qué se va cada turno |
| `python3 turnos.py ../fase-15/build/pruebas/*/*.turnos` | Revisa los turnos, después de correr las pruebas de la fase 15 |

## Lo que todavía cuesta

- **Mover a un animal con el código de Minecraft.** Es la mitad de lo que queda de cada turno, y es justo lo que queremos que corra.
- **Los grupos se cortan.** Un zombi entre dos vacas obliga a parar. Mientras más especies cambien tus mods, menos se nota.
- **Los comandos de los mods.** En el mundo de la prueba, la sexta parte del tick se va en los comandos que algunos mods repiten todo el tiempo. Los corre Horizon, no rush.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`medir.sh`](medir.sh) | Mide el tick en un mundo recién creado |
| [`turnos.py`](turnos.py) | Revisa que cada criatura tenga un turno por tick |
| [`enlace.rs`](../mod/rush/src/enlace.rs) | Los grupos: la función `tanda` |
| [`pasada.rs`](../mod/rush/src/mixins/pasada.rs), [`hecha.rs`](../mod/rush/src/mixins/hecha.rs) y [`terminan.rs`](../mod/rush/src/mixins/terminan.rs) | Le dicen a Horizon a quiénes ya les tocó |
| [`capa.rs`](../mod/rush/src/capa.rs) | Qué se le cuenta a Java antes de cada turno |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código.
