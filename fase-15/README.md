# Fase 15: las criaturas que un mod cambia

**La pregunta:** hasta aquí, Java solo movía a las vacas. Un mod que le enseñara algo a una araña o a un gólem cargaba sin errores y no hacía nada, porque a esos los mueve Horizon. ¿Puede Java mover a cualquier criatura que un mod haya cambiado?

**La respuesta:** sí. Al armar el juego, rush averigua solo a qué especies cambiaron tus mods, y a esas las mueve Java. Lo probamos con siete mods de un modpack real, tal como se descargan, y ninguno necesitó código hecho para él.

![Un gólem de hierro en Horizon ve a un creeper, camina hasta él y lo mata de un golpe. El creeper suelta pólvora](golem.gif)

*GolemsKillCreepers dentro de Horizon. En Minecraft, un gólem de hierro nunca ataca a un creeper: el mod cambia una línea de su código, y aquí ese código corre.*

**Sigue siendo una prueba.** Hay que compilarlo, y [faltan cosas](#lo-que-todavía-no-cubre). No lo uses en un mundo que te importe.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué mods hay](#qué-mods-hay) · [quién mueve a cada una](#quién-mueve-a-cada-una) · [qué hubo que resolver](#qué-hubo-que-resolver) · [pruebas](#cómo-sabemos-que-está-bien) · [cuánto avanzamos](#cuánto-avanzamos) · [cuánto cuesta](#cuánto-cuesta) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué mods hay

La versión exacta y el enlace oficial de cada uno están en [`mods.md`](mods.md).

| Mod | En Minecraft | Con el mod, ahora también en Horizon |
|---|---|---|
| **Stormie's Spiders** | Una araña trepa paredes, pero en el borde de un techo se queda pegada | Camina por debajo del techo y da la vuelta para alcanzarte |
| **GolemsKillCreepers** | El gólem de hierro ignora a los creepers | Los ataca |
| **SquidNoGlitch** | Un calamar fuera del agua cae como una piedra, aunque tenga caída lenta | Baja despacio |
| **Rabbit Pathfinding Fixed** | El conejo casi nunca logra llegar a las zanahorias | Llega y se las come |
| **Herd Mentality** | Si golpeas a una vaca, las demás ni se enteran | Huye toda la manada |
| **Droppable Villager Trades** | Un aldeano muere y no deja nada | A veces suelta lo que vendía |
| **Shifting Wares** | Un aldeano vende lo mismo para siempre | Cada día trae otra mercancía |

## Quién mueve a cada una

```mermaid
flowchart TB
  A["Al armar el juego:<br/>¿qué funciones de Minecraft<br/>cambiaron los mods?"] --> B["¿Qué especies<br/>usan esas funciones?"]
  B --> L["Una lista:<br/>araña, gólem, conejo…"]
  L --> T{"Le toca a una criatura.<br/>¿Está en la lista?"}
  T -- "no" --> H["La mueve Horizon,<br/>en Rust"]
  T -- "sí" --> J["La mueve Java:<br/>Minecraft + los mods"]
  J --> K["Horizon guarda<br/>cómo quedó"]
```

Nadie escribe esa lista a mano. Cuando un [Mixin](../docs/glosario.md#de-los-mods) entra en una clase de Minecraft, vemos en qué función entró y qué especies pasan por ahí. Con un mod nuevo se hace sola.

**Lo que ningún mod toca se queda en Rust.** Es más rápido, y Horizon ya lo hace bien. Por eso no mandamos todas a Java, aunque se podría.

A veces un mod cambia algo tan general que lo usan casi todas. Si es un cambio en el código común de los seres vivos, no contamos a todas las especies como cambiadas: sería mover el juego entero a Java por un detalle.

## Qué hubo que resolver

### 1. Un turno que sirva para cualquiera

El de la vaca estaba escrito para vacas. Las demás hacen cosas que una vaca no hace: el gólem levanta los brazos para pegar, el conejo se come un cultivo, la gallina pone huevos, la araña camina por las paredes.

Ahora hay un solo turno para todas, y los cambios de una criatura en el mundo siguen el mismo camino que los de los bloques de los mods. Así, lo que ya funcionaba para una olla de Farmer's Delight, como soltar un objeto o hacer nacer algo, le sirve también a un conejo.

### 2. Lo que se guarda y lo que se ve

Horizon y Minecraft guardan cada criatura con el mismo formato en el disco. Lo usamos para pasarle a Java todo lo que no son números: de qué color es, con quién está enojada, cuántas zanahorias comió. Solo viaja cuando cambia, porque casi nunca cambia.

Lo que ves, como la araña que trepa o el gólem que ataca, Minecraft lo avisa aparte. Recogemos ese aviso y se lo damos a Horizon para que lo dibuje.

### 3. Los momentos que no son un turno

Hay cosas que le pasan a una criatura fuera de su turno: que muera, que la golpeen, que un aldeano reponga su mercancía. Eso lo decide Horizon, y el mod quiere enterarse.

En esos casos, Horizon hace lo suyo y Java agrega solo **lo que puso el mod**. No corremos la función entera, porque la criatura moriría dos veces.

### 4. Si un mod falla, que no arrastre a los demás

Si una especie da un error en Java, esa vuelve a moverla Horizon y las demás siguen como estaban. Antes se apagaban todas.

## Cómo sabemos que está bien

- **Cada mod hace lo suyo.** Un programa juega cada caso de la tabla de arriba y mira el resultado. Son 15 comprobaciones.
- **La prueba sí mira.** Si dejamos a todas en manos de Horizon, los mismos casos fallan, como tiene que ser.
- **Cada turno es el de Minecraft.** El [árbitro](../docs/glosario.md#de-este-proyecto) repite la partida en Minecraft puro con los mismos mods y compara, número por número, cómo quedó cada criatura después de cada turno: dónde está, hacia dónde mira, cuánta vida tiene. En las escenas comparó 22 724 números, y con las 35 especies que cambian estos mods, 250 667. **Todos iguales.**
- **Lo que hacen en el mundo, también.** Lo que sueltan al morir, lo que rompen, lo que suena: 131 037 cosas comparadas, sin diferencias.

El árbitro encontró errores que a simple vista no se notaban. El mejor: cuando un cubo de magma moría, Horizon lo partía en otros más chicos, y Java también, sin que nadie se lo pidiera. Los de Java no se veían, pero había un gólem que los miraba.

## Cuánto avanzamos

La [prueba automática](../fase-14/README.md) de la fase anterior juega la misma partida en Minecraft y en Horizon, y cuenta qué cambios de cada mod corren en los dos. La repetimos con los mismos 83 mods:

| | Antes | Ahora |
|---|---|---|
| **Cambios en criaturas que corren en Horizon** | 65 de 177 | **96 de 177** |
| Todos los cambios que los mods le hacen a Minecraft | 182 de 575 | **213 de 578** |
| Mods que corren completos | 9 | **13** |
| Mods sin ninguno de sus cambios | 14 | **12** |

Ninguno perdió algo que ya corría. El total cambia un poco de una partida a otra, porque hay cosas al azar.

De los siete de esta página:

| Mod | Antes | Ahora | Qué falta en esa partida |
|---|---|---|---|
| Droppable Villager Trades | 0 de 1 | ✅ 1 de 1 | |
| GolemsKillCreepers | 0 de 4 | ✅ 3 de 3 | |
| Rabbit Pathfinding Fixed | 3 de 6 | ✅ 6 de 6 | |
| Shifting Wares | 2 de 6 | ✅ 6 de 6 | |
| SquidNoGlitch | 0 de 3 | 🟡 2 de 3 | Sacar al calamar del agua. Nuestra escena sí lo hace, y ahí corre |
| Herd Mentality | 1 de 2 | 🟡 1 de 2 | Golpear a un animal que mueva Java. En nuestra escena se golpea a una vaca, y corre |
| Stormie's Spiders | 20 de 28 | 🟡 24 de 28 | Sobre todo, cómo se dibuja la araña |

**Lo que falta en criaturas ya no es su turno.** Casi todo es de otro tipo: cuánto daño hace un golpe, dormir, montar, los orbes de experiencia, los objetos en el suelo.

## Cuánto cuesta

Medido con los 83 mods puestos y otros programas abiertos. Un tick tiene 50 000 millonésimas de segundo, y Horizon gasta unas 6 000 sin nada nuestro.

| Criatura | Un turno en Java |
|---|---|
| Vaca | 40 millonésimas de segundo |
| Gólem | 69 |
| Araña, con Stormie's Spiders | 170 |

Después vimos que esta tabla no lo cuenta todo: cada turno en Java también hacía trabajar de más a Horizon. Eso se arregló en la [fase 17](../fase-17/README.md).

Veinte arañas a la vez son unas 3 400 por tick. Las primeras veces tarda bastante más, porque Java todavía está aprendiendo qué código se repite.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo). Los mods se bajan de su página oficial. Este script lo hace por ti y comprueba que sean los que probamos (7 MB):

```bash
export MINECRAFT_DIR=/ruta/a/.minecraft
bash fase-15/descargar.sh mis-mods
xargs -a mis-mods/lista.txt bash mod/build.sh     # unos dos minutos
bash mod/jugar.sh                                 # abre el juego
```

Para ver a la araña, juega de noche en supervivencia y súbete a un árbol.

| Orden, desde `fase-15/` | Qué hace |
|---|---|
| `bash probar.sh` | Juega las siete escenas y llama a los dos árbitros. Entre tres y nueve minutos, según la memoria libre y lo ocupado que esté el equipo |
| `bash probar.sh arana` | Solo esa escena, en poco más de un minuto |
| `RUSH_CRIATURAS=minecraft:axolotl bash probar.sh` | Lo mismo, pero sin que Java mueva a nadie de la lista. Tiene que fallar |
| `bash ../mod/run.sh --criatura spider` | Una sola criatura, y cada uno de sus turnos contra Minecraft |

## Lo que todavía no cubre

- **El turno de cuatro especies:** aldeano, abeja, dragón y Wither. Dependen de cosas que solo Horizon sabe, como dónde duerme cada aldeano. A los aldeanos sí les llegan los cambios de los mods cuando mueren y cuando reponen.
- **Las que llevan jinete, correa o están por tener cría.** Mientras dure, las mueve Horizon.
- **Otras dimensiones.** Por ahora, solo la superficie.
- **Impedir un golpe.** El mod se entera cuando el golpe ya ocurrió, y no puede anularlo. Y solo si a esa especie la mueve Java.
- **Lo que un mod dibuja sobre una criatura.** Stormie's Spiders camina por el techo, pero Horizon la dibuja derecha. En Minecraft se vería cabeza abajo.
- **Criaturas nuevas.** Los mods que agregan especies son [otro grupo](../docs/ruta.md#la-ruta).

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`probar.sh`](probar.sh) y [`escenas/`](escenas/) | Las pruebas, una escena por mod y otra con todas las especies |
| [`mods.md`](mods.md), [`mods.txt`](mods.txt) y [`descargar.sh`](descargar.sh) | Qué mods son, y cómo bajarlos |
| [`fotos.sh`](fotos.sh) y [`animar.py`](animar.py) | Sacan la animación de esta página |
| [`Turnos.java`](../capa/java-juego/horizon/juego/Turnos.java) | El turno de cualquier criatura, y cómo se averigua a cuáles cambió un mod |
| [`capa.rs`](../mod/rush/src/capa.rs) y [`enlace.rs`](../mod/rush/src/enlace.rs) | El lado de Rust: qué se le presta a Java y qué se recoge |
| [`toques.rs`](../mod/rush/src/toques.rs) | Los avisos de muertes y de mercancía |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código, ni imágenes.
