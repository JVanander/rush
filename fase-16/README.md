# Fase 16: los bloques de siempre, cambiados por un mod

**La pregunta:** los bloques que un mod agrega ya funcionan desde la [fase 11](../fase-11/README.md). Pero muchos mods no agregan nada: cambian el trigo, los arbustos o el farol que ya trae Minecraft. A esos los maneja Horizon, en Rust, y ahí el cambio no llegaba. ¿Puede llegar?

**La respuesta:** sí. Al armar el juego, rush averigua solo qué bloques de Minecraft cambiaron tus mods y en qué parte. Esa parte la hace Java. El resto sigue en Horizon.

![Dos campos de trigo iguales bajo la lluvia. El de la izquierda está al aire libre y se pone amarillo mucho antes que el de la derecha, que tiene un techo de vidrio](lluvia.gif)

*Crops Love Rain dentro de Horizon. Los dos campos se plantaron a la vez. El de la derecha tiene un techo de vidrio y no se moja. El tiempo de las plantas está acelerado.*

**Sigue siendo una prueba.** Hay que compilarlo, y [faltan cosas](#lo-que-todavía-no-cubre). No lo uses en un mundo que te importe.

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué mods hay](#qué-mods-hay) · [quién hace qué](#quién-hace-qué) · [qué hubo que resolver](#qué-hubo-que-resolver) · [pruebas](#cómo-sabemos-que-está-bien) · [cuánto avanzamos](#cuánto-avanzamos) · [cuánto cuesta](#cuánto-cuesta) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué mods hay

La versión exacta y el enlace oficial de cada uno están en [`mods.md`](mods.md).

| Mod | En Minecraft | Con el mod, ahora también en Horizon |
|---|---|---|
| **Crops Love Rain** | A los cultivos les da igual que llueva | Crecen más rápido si se mojan |
| **Thorny Bush Protection** | Un arbusto de bayas te pincha siempre | Con pantalones puestos, no |
| **Lanterns Belong on Walls** | Un farol solo va en el piso o en el techo | También cuelga de una pared |
| **Farmer's Delight** | Una cerca de madera se une a cualquier otra de madera | No estira el brazo hacia la cerca de cuerda del mod |

![Dos faroles encendidos, colgados de un muro de ladrillos de piedra al anochecer](farol.png)

*Un farol común de Minecraft, puesto contra una pared. Sin el mod no se puede.*

## Quién hace qué

```mermaid
flowchart TB
  A["Al armar el juego:<br/>¿qué partes de los bloques<br/>de Minecraft cambiaron los mods?"] --> L["Una lista:<br/>trigo → crecer<br/>cerca → unirse<br/>arbusto → pinchar"]
  L --> T{"A un bloque le pasa algo.<br/>¿Está en la lista?"}
  T -- "no" --> H["Lo hace Horizon,<br/>en Rust"]
  T -- "sí" --> J["Lo hace Java:<br/>Minecraft + los mods"]
  J --> K["Horizon guarda<br/>cómo quedó"]
```

Es la misma idea que con [las criaturas](../fase-15/README.md), pero más fina. Una criatura pasa entera a Java; de un bloque pasa solo la parte cambiada. Si un mod toca cómo crece el trigo, romperlo o cosecharlo sigue siendo trabajo de Horizon.

Nadie escribe la lista a mano. Con los 83 mods del modpack que cargamos juntos, salen solos los cultivos, los árboles jóvenes, la caña, el bambú, los cactus, las cercas y los portones, entre otros.

## Qué hubo que resolver

### 1. Encontrar el cambio aunque esté escondido

Un mod casi nunca cambia la función que Horizon llama. Cambia otra más adentro. Farmer's Delight, por ejemplo, cambia la que responde "¿me uno a este vecino?", y Horizon pregunta "¿qué forma tengo?".

Por eso seguimos el hilo: desde cada cosa que le puede pasar a un bloque, miramos a qué funciones llama, y a cuáles llaman esas. Si en el camino hay una cambiada, esa parte va a Java.

### 2. El arbusto que no debía pinchar

Horizon te pincha y te frena mientras te mueve, y en ese momento no se puede parar a preguntarle a Java. Así que preguntamos antes: al empezar cada tick, Java mira los bloques que el jugador toca o podría tocar, y hace la prueba con un jugador de mentira. ¿Lo hirió? ¿Lo frenó?

- **Si no hace ninguna de las dos,** Horizon deja de contar ese bloque entre los que atraviesas.
- **Si solo no hiere,** como aquí, te frena igual y el golpe se cancela.

La primera versión se equivocaba: con pantalones, el arbusto tampoco frenaba. En el juego parecía bien. Fue el [árbitro](../docs/glosario.md#de-este-proyecto) el que avisó que en Minecraft, con este mismo mod, sí frena.

### 3. Poner un bloque y que salga otro

Al usar un farol contra una pared, el mod responde con otro bloque: su farol de pared. Antes de colocar cualquier cosa, le preguntamos a los mods si quieren cambiarla. Si ninguno contesta, la coloca Horizon como siempre.

## Cómo sabemos que está bien

- **Cada mod hace lo suyo.** Un programa juega cada caso y mira el resultado. Son 19 comprobaciones, y ocho de ellas son de plantas que varios mods tocan a la vez: caña, cactus, bambú, calabazas, verruga del Nether, bayas, cacao y árboles.
- **La lluvia se nota.** En el mismo tiempo, el trigo mojado creció 3,3 etapas en promedio, y el que tenía techo, 1,8.
- **La prueba sí mira.** Si dejamos estos bloques en manos de Horizon, fallan la lluvia, el arbusto y el farol, como tiene que ser. La de la cerca pasa igual: esa pregunta ya la contestaba Java en parte. La prueba automática sí confirma que ahora corre el cambio del mod.
- **Es lo mismo que Minecraft.** El árbitro repite la partida en Minecraft puro con los mismos mods. Comparó 19 820 632 cosas en 27 108 momentos. **Todas iguales.**
- **No se rompió lo anterior.** Siguen pasando las comprobaciones de las fases 7, 11, 12, 13 y 15.

## Cuánto avanzamos

La [prueba automática](../fase-14/README.md) juega la misma partida en Minecraft y en Horizon, y cuenta qué cambios de cada mod corren en los dos:

| | Antes | Ahora |
|---|---|---|
| **Cambios en bloques y objetos que corren en Horizon** | 20 de 77 | **43 de 75** |
| Todos los cambios que los mods le hacen a Minecraft | 213 de 578 | **236 de 575** |
| Mods que corren completos | 13 | **14** |
| Mods sin ninguno de sus cambios | 12 | **8** |

Son 23 cambios nuevos, y ninguno que corriera antes dejó de correr. El total varía un poco de una partida a otra, porque hay cosas al azar.

| Mod | Antes | Ahora |
|---|---|---|
| Crops Love Rain | 0 de 9 | 🟡 7 de 8 |
| Thorny Bush Protection | 0 de 1 | ✅ 1 de 1 |
| Lanterns Belong on Walls | 0 de 1 | ✅ 1 de 1 |
| Farmer's Delight | 10 de 27 | 🟡 13 de 27 |
| Balm, una librería que usan otros | 20 de 59 | 🟡 27 de 59 |
| Collective, otra librería | 28 de 78 | 🟡 32 de 76 |

A Crops Love Rain le falta el bambú crecido. En esa partida, a ninguno le tocó crecer en Horizon. En nuestra escena sí creció, y su turno fue igual al de Minecraft.

## Cuánto cuesta

Medido con otros programas abiertos, después de que Java se acostumbra al código. Un tick tiene 50 000 millonésimas de segundo.

| Qué | Cuánto tarda en Java |
|---|---|
| Que a un trigo le toque crecer | 24 millonésimas de segundo |
| Un campo de 2 401 trigos, a velocidad normal | Unas 100 por tick, porque solo les toca a cuatro |
| Un jugador parado entre arbustos | Unas 135 por tick |

O sea, menos de tres milésimas partes del tick en cada caso. Lo que ningún mod cambió no cuesta nada, porque ni se le pregunta a Java.

**Lo caro son los animales, no los bloques.** Midiendo esto vimos algo que viene de la fase 15: con los 83 mods puestos, los cerca de 95 animales que nacen con el mundo gastan unas 10 000 millonésimas por tick, la quinta parte. Alcanza para jugar, pero habrá que bajarlo antes de publicar algo.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo). Los mods se bajan de su página oficial. Este script lo hace por ti y comprueba que sean los que probamos (8 MB):

```bash
export MINECRAFT_DIR=/ruta/a/.minecraft
bash fase-16/descargar.sh mis-mods
xargs -a mis-mods/lista.txt bash mod/build.sh     # unos dos minutos
bash mod/jugar.sh                                 # abre el juego
```

Lo más rápido de ver es el farol: tómalo del inventario creativo y ponlo contra una pared.

| Orden, desde `fase-16/` | Qué hace |
|---|---|
| `bash probar.sh` | Juega las cinco escenas y llama al árbitro. Unos dos minutos |
| `bash probar.sh lluvia` | Solo esa escena, en un minuto |
| `bash medir.sh` | Mide el costo, en poco más de un minuto |
| `RUSH_SIN_BLOQUES=1 bash probar.sh` | Lo mismo, pero con los bloques de Minecraft en manos de Horizon. Tiene que fallar |

## Lo que todavía no cubre

- **Portales, pistones y camas.** Un portal pide el Nether, y por ahora solo atendemos la superficie. A los pistones y a las camas los mueve Horizon entero.
- **Caminar sobre nieve en polvo.** Lo cambia Better Frost Walker, y Horizon lo decide mientras mueve al jugador.
- **Mapas, arcos, pociones y barcos.** Son objetos, no bloques. Los mapas son lo próximo.
- **Un bloque que hiera menos.** Se puede cancelar el golpe de un bloque, no cambiar cuánto duele.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`probar.sh`](probar.sh) y [`escenas/`](escenas/) | Las pruebas, una escena por mod y otra con las demás plantas |
| [`mods.md`](mods.md), [`mods.txt`](mods.txt) y [`descargar.sh`](descargar.sh) | Qué mods son, y cómo bajarlos |
| [`fotos.sh`](fotos.sh) y [`medir.sh`](medir.sh) | Sacan las imágenes y los números de esta página |
| [`Injertos.java`](../capa/java/horizon/capa/Injertos.java) | Encuentra qué cambió cada mod, y sigue el hilo de unas funciones a otras |
| [`Bloques.java`](../capa/java-juego/horizon/juego/Bloques.java) y [`Toques.java`](../capa/java-juego/horizon/juego/Toques.java) | Qué partes de cada bloque hace Java, el arbusto y lo que se coloca |
| [`bloques.rs`](../mod/rush/src/bloques.rs) y [`toques.rs`](../mod/rush/src/toques.rs) | El lado de Rust: a quién se le pregunta y qué se hace con la respuesta |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código.
