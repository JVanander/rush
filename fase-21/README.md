# Fase 21: los mods saben quién llega y quién se va

**La pregunta:** cuando aparece un aldeano, ¿se entera el mod que les pone nombre? Las criaturas las crea y las guarda Horizon, y Java no estaba mirando.

**La respuesta:** ahora sí. Horizon avisa cuando algo aparece, cuando se va, cuando empiezas a verlo y cuando dejas de verlo. Y antes de que entres al mundo, las dos mitades de cada mod ya se pueden saludar.

![Tres aldeanos en un camino, cada uno con su nombre encima](aldeanos.png)

*Villager Names en Horizon: cada aldeano que aparece recibe un nombre, y lo conserva al cerrar y volver a abrir.*

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué se nota](#qué-se-nota-al-jugar) · [cómo funciona](#cómo-funciona) · [pruebas](#cómo-sabemos-que-está-bien) · [cuánto avanzamos](#cuánto-avanzamos) · [errores](#errores-que-aparecieron) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué se nota al jugar

| Mod | Qué hace |
|---|---|
| **Villager Names** | Le pone nombre a cada aldeano nuevo. Si ya tenía uno, lo respeta |
| **Animal Weights** | Los animales de granja engordan si viven bien. Una lupa dice cuánto pesan, y los gordos sueltan más |
| **Universal Bone Meal** | El polvo de hueso sirve en plantas que no lo aceptaban, como la caña de azúcar |

![La misma fila de cañas de azúcar, antes y después de usar polvo de hueso](cana.png)

*Universal Bone Meal en Horizon: la misma fila de cañas, antes y después del polvo de hueso.*

Ninguno tiene código hecho para él. En el [pack que usamos de meta](../docs/ruta.md), 9 mods esperan el aviso de que algo aparece, 7 el de que se va, 10 preguntan quién está viendo a una criatura, y 11 usan el saludo.

## Cómo funciona

### Cuatro avisos por criatura

En Minecraft, una criatura pasa por estos momentos, siempre en este orden:

```mermaid
flowchart LR
  V["Empiezas<br/>a verla"] --> A["Aparece<br/>en el mundo"]
  A --> P["Vive"]
  P --> S["Se va: murió,<br/>la recogiste o<br/>quedó lejos"]
  S --> D["Dejas<br/>de verla"]
```

*No es un error: Minecraft te la empieza a mostrar un instante antes de contarla como parte del mundo.*

Horizon anota quién llegó y quién se fue. Al empezar y al terminar cada tick, rush lee esas notas y corre lo que los mods metieron en cada momento.

- **Una sola vez.** Algunos animales se mueven con el código de Minecraft, y ese código también avisa. Ahora calla, y solo habla una parte. Si no, un aldeano podría recibir dos nombres.
- **Se va con su razón.** No es lo mismo morir que quedar lejos: en el segundo caso, volverá. El mod recibe la misma razón que en Minecraft.
- **Lo que cambie el mod llega al mundo.** El nombre queda en el aldeano de Horizon, y se guarda con la partida.

Horizon solo dice quién ve a quién si la partida está abierta a otros jugadores. Por eso esa parte la mide rush, cuatro veces por segundo, con las distancias de Minecraft.

### El saludo

Muchos mods tienen dos mitades: una en el servidor, que manda, y otra en el cliente, que dibuja. Aunque juegues solo, las dos existen. Antes de que entres al mundo, Minecraft les da un momento para ponerse de acuerdo:

```mermaid
sequenceDiagram
  participant S as El mod, en el servidor
  participant C as El mod, en tu pantalla
  S->>C: ¿Qué mensajes entiendes?
  C->>S: Estos
  S->>C: Esta es mi configuración
  C->>S: Recibida
  Note over S,C: Ahora sí, entra el jugador
```

En Horizon ese momento no existía. Universal Bone Meal lo mostró: su mitad del cliente no recibía el saludo, creía que el servidor no tenía el mod, y borraba la lista de plantas.

Ahora la conversación ocurre entera, con las clases de Minecraft y lo que Fabric les agrega. Lo que Minecraft se diría a sí mismo se salta, porque eso ya lo hizo Horizon.

### Otras tres piezas

- **Objetos de Minecraft cambiados por dentro.** El polvo de hueso no está cambiado en la función que lo usa, sino en otra a la que esa llama. Ahora se siguen esas llamadas, y si un mod cambió alguna, ese uso lo hace Java.
- **Un sorteo más de botín.** Un mod puede pedir que lo que suelta un animal se sortee otra vez. Así suelta más una vaca gorda.
- **`@e` en los comandos de los mods.** Un comando de un mod que busca criaturas en todo el mundo ya encuentra las de Horizon.

## Cómo sabemos que está bien

La ronda completa, con 104 mods a la vez, son 383 pruebas. En la última corrida salieron bien 381. Las otras dos eran errores de las propias pruebas: están contados [abajo](#errores-que-aparecieron), y al corregirlos y repetir esas escenas salieron bien.

- **Un mod testigo,** [Avisador](mod-avisador), escribe cada aviso que recibe. Con él se cuentan, criatura por criatura: un aldeano, una vaca, un zombi, un bote, un objeto y un soporte de armadura avisan una vez que aparecen y una vez que se ven. Al alejarte y volver, las cuentas cuadran.
- **Antes de este cambio,** el mismo testigo no recibía ningún aviso de aparición ni de vista. Solo los de muerte.
- **El árbitro** repitió en Minecraft puro todo lo que hicieron los mods con los bloques, los objetos y los avisos, sin ninguna diferencia. La caña crece lo mismo en los dos.

## Cuánto avanzamos

La [prueba automática](../fase-14/README.md) juega los mods en Minecraft y en Horizon, y cuenta qué cambios de cada uno corren. Esta vez con cinco mods más:

| | [Fase 20](../fase-20/README.md) | Ahora |
|---|---:|---:|
| Mods del pack que cargan juntos | 83 | **88** |
| Cambios que corren, en los mods de antes | 384 de 582 | 385 de 583 |
| Cambios que corren, con los cinco nuevos | | 400 de 630 |

La cuenta casi no sube, y es lo esperable: mide el código que los mods meten en Minecraft, y los avisos de esta fase les llegan por otra puerta, la de Fabric. De lo que traen los mods nuevos falta sobre todo lo que se dibuja. Es la parte que sigue.

## Errores que aparecieron

- **Contestar antes de tiempo.** En el saludo, el servidor manda su lista y después pregunta «¿sigues ahí?». Contestábamos esa pregunta enseguida, antes de que llegara la lista del cliente, y el servidor entendía que del otro lado no había mods.
- **Dar el mensaje sin copiarlo.** Un mod cambió la lista que recibió, y era la misma que tenía el otro lado. Ahora cada mensaje se escribe y se vuelve a leer.
- **La olla de Farmer's Delight daba un error al abrirse,** aunque la pantalla salía. Un mod preguntaba quién la abrió, y le contestábamos con otra cosa.
- **La grava se quejaba al caer.** Pedía turno en un lugar donde ya no estaba. En Minecraft ese turno llega y no hace nada.
- **Una vaca gorda soltaba lo mismo que una flaca.** La prueba falló una vez, y parecía mala suerte con el sorteo. Era que ese segundo sorteo no corría nunca.
- **Varias pruebas estaban mal, y no el juego.** En una, el jugador se moría de la caída antes de recoger el objeto. Otras esperaban un tiempo fijo, y con el equipo ocupado la respuesta llegaba tarde. Y el árbitro no conocía a los bebés que nunca crecen, como el del ahogado: Horizon los marca con una edad especial. Nacen el 5 % de las veces, así que tardó en aparecer.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo), y los mods armados con [`mod/build.sh`](../mod/README.md). El testigo se arma aparte, y se suma a la lista:

```bash
bash fase-21/mod-avisador/build.sh fabric-api.jar   # deja mod-avisador/build/avisador.jar
bash probar.sh 21                                   # las cuatro escenas
bash probar.sh 21:avisos                            # solo contar avisos
bash fase-21/fotos.sh                               # las imágenes
```

## Lo que todavía no cubre

- **Lo que un mod le guarda a un animal se pierde al cerrar.** Horizon guarda los datos que conoce, como el nombre. El peso de Animal Weights no lo conoce, así que al volver a abrir empieza de nuevo.
- **Recargar los datos con la partida abierta.** Con `/reload`, los mods no se enteran.
- **Solo la superficie.** En el Nether y el End no hay avisos.
- **Penchant y ClientSort** cargan con los demás, pero solo a medias: corren 6 de los 24 cambios del primero y 3 de los 9 del segundo.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`Presencia.java`](../capa/java-juego/horizon/juego/Presencia.java) · [`presencia.rs`](../mod/rush/src/presencia.rs) | Quién llega, quién se va y quién ve a quién |
| [`Saludo.java`](../capa/java-cliente/horizon/juego/Saludo.java) | La conversación antes de entrar |
| [`Tubo.java`](../capa/java-juego/horizon/juego/Tubo.java) | La conexión que no sale a ninguna red |
| [`Golpes.java`](../capa/java-juego/horizon/juego/Golpes.java) | El sorteo de botín que pide un mod |
| [`mod-avisador/`](mod-avisador) | El mod testigo |
| [`escenas/`](escenas) · [`fotos.sh`](fotos.sh) | Las pruebas y las imágenes |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código.
