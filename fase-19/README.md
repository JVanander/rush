# Fase 19: los mapas

**La pregunta:** hay mods que cambian los mapas: qué dibujan, qué marcas llevan, qué dicen. En Horizon los mapas son suyos, no de Java. ¿Pueden cambiarlos igual?

**La respuesta:** sí. Los tres mods de mapas del modpack corren completos, y por primera vez algo de rush funciona también en el Nether.

![Tres mapas en la mano. El primero, del Nether, es solo ruido café y gris. El segundo, del mismo lugar, muestra lagos de lava roja y tierra. El tercero, de un bosque, tiene la flecha del jugador en el borde con el texto «700m»](mapas.png)

*Izquierda: un mapa del Nether en Horizon solo. En Minecraft es igual: el techo no deja ver nada. Centro: el mismo lugar con Better Nether Map, donde el rojo es lava. Derecha: con MapDistanceFix, el mapa dice a cuántos bloques estás.*

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué se nota](#qué-se-nota-al-jugar) · [cómo funciona](#cómo-funciona) · [pruebas](#cómo-sabemos-que-está-bien) · [costo](#cuánto-cuesta) · [cuánto avanzamos](#cuánto-avanzamos) · [errores](#errores-que-aparecieron) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué se nota al jugar

| Mod | Qué hace |
|---|---|
| **Better Nether Map** | Los mapas del Nether muestran el terreno a cierta altura, en vez de ruido |
| **MapDistanceFix** | Si te alejas mucho, tu flecha no desaparece: se queda en el borde y dice a cuántos bloques estás |
| **Interdimensional Map Markers** | Un mapa de la superficie también sirve en el Nether, y al revés. Allá, un bloque vale por ocho, y la marca ya sale en su lugar |

Ninguno tiene código hecho para él. Otro mod que cambie esos mismos momentos debería funcionar también.

## Cómo funciona

Horizon guarda los mapas y los dibuja. Java tiene una copia de cada uno, y rush lo llama en tres momentos:

```mermaid
flowchart LR
  A["Estrenas<br/>un mapa"] --> J
  B["Lo llevas<br/>en la mano"] --> J
  C["Lo llevas<br/>encima"] --> J
  J{{"Java corre el código de Minecraft<br/>con los mods, sobre su copia"}}
  J --> D["Los detalles<br/>del mapa nuevo"]
  J --> E["Los puntos<br/>que cambiaron"]
  J --> F["Dónde va<br/>cada marca"]
  D & E & F --> H["Horizon los pone<br/>en el mapa de verdad"]
```

Tres decisiones hacen que esto no sea lento:

- **Solo viaja lo que cambia.** Un mapa tiene 16 384 puntos. Java los recibe una vez, y después solo cuando Horizon los cambió por su cuenta.
- **La altura del terreno la dice Horizon.** Ya la sabe. Calcularla en Java para todo lo que cabe en un mapa sería mucho trabajo repetido.
- **Si ningún mod cambió los mapas, no se pregunta nada.** Horizon sigue solo, como siempre.

**¿Y el Nether?** Hasta ahora, Java solo conocía la superficie. Un mapa nada más necesita *leer* el terreno, así que rush arma un mundo que sabe leer y no puede cambiar nada. Debería servir igual en el End, pero solo lo probamos en la superficie y en el Nether.

## Cómo sabemos que está bien

- **12 comprobaciones nuevas**, en [una escena](escenas/mapas.sh): estrena mapas arriba y en el Nether, cambia el terreno, se aleja 500 bloques y cuenta los puntos de cada color en el archivo guardado.
- **El [árbitro](../docs/glosario.md#de-este-proyecto) repitió cada mapa en Minecraft puro**, con los mismos mods y el mismo terreno, y salieron los mismos puntos y las mismas marcas.
- **Lo de antes sigue funcionando.** La ronda completa son 309 comprobaciones. En la última pasaron 308. La otra es una revisión de las criaturas que se cortó a la mitad sin decir por qué: al repetirla sola, pasó. Si vuelve a ocurrir, ahora queda anotado con qué código terminó.

## Cuánto cuesta

Con un mapa en la mano, entre 2 y 3 milésimas de segundo por [tick](../docs/glosario.md), de las 50 que hay. Sin mapa en la mano no se pinta nada. Lo medimos en un mundo normal, con 98 mods, arriba y en el Nether.

## Cuánto avanzamos

La [prueba automática](../fase-14/README.md) juega los mismos 83 mods en Minecraft y en Horizon:

| | [Fase 18](../fase-18/README.md) | Ahora |
|---|---:|---:|
| Cambios que corren en Horizon | 258 de 585 | **271 de 581** |
| Mods que corren completos | 16 | **20** |
| Mods a los que no les corre ningún cambio | 8 | **5** |

De los 13 cambios nuevos, 12 son de los mapas. El resto sube y baja un poco en cada partida, porque depende de por dónde pase el robot.

## Errores que aparecieron

- **Las flechas iban a salir dobles.** En Minecraft, la marca de un jugador se llama como él. Nosotros le decíamos «jugador» en un lado y por su nombre en el otro, y habrían sido dos marcas distintas. Ahora hay una prueba que las cuenta.
- **Una prueba esperaba lo que no era.** Buscaba el punto blanco que Minecraft pone cuando estás lejos. MapDistanceFix lo cambia por la flecha normal: estaba bien el juego, y mal la prueba.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo), y los mods armados con [`mod/build.sh`](../mod/README.md).

```bash
bash probar.sh 19:mapas     # solo esta escena, cerca de un minuto
bash probar.sh              # la ronda completa, unos siete minutos
bash fase-19/fotos.sh       # la imagen de arriba
```

## Lo que todavía no cubre

- **Los mapas en marcos.** Se ven, pero lo que un mod les cambie a sus marcas ahí no está probado.
- **Los estandartes.** Horizon los sigue ubicando él. Un mod que los cambie no se nota.
- **Varios jugadores.** Cada uno ve lo suyo según el código, pero no lo hemos jugado con más gente.
- **Dimensiones agregadas por mods.** Solo están las de Minecraft.
- **Lo demás en el Nether.** Aquí solo se lee el terreno. Los bloques, golpes y criaturas de los mods siguen siendo solo para la superficie.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`Mapas.java`](../capa/java-juego/horizon/juego/Mapas.java) | Las copias, el mundo que solo sabe leer y los tres momentos |
| [`mapas.rs`](../mod/rush/src/mapas.rs) | Decide qué mandarle a Java y lee lo que contesta |
| [`mapas_enlace.rs`](../mod/rush/src/mapas_enlace.rs) | Conoce los mapas de Horizon por dentro, y pone los cambios |
| [`escenas/`](escenas) | Las pruebas |
| [`fotos.sh`](fotos.sh) | Saca la imagen |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código.
