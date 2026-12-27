# Fase 18: los golpes y las muertes

**La pregunta:** muchos mods cambian una pelea: cuánto duele un golpe, cuánto empuja, quién se entera, qué suelta el que muere. ¿Pueden hacerlo si las peleas las calcula Horizon?

**La respuesta:** sí. Horizon sigue haciendo las cuentas, pero en cada momento del golpe le pregunta a Java si algún mod opina distinto.

![Un jugador en modo creativo golpea a un gólem de hierro con la mano vacía. El gólem cae de un solo golpe y suelta hierro](golpe.gif)

*Un gólem de hierro tiene 100 puntos de vida, y un puñetazo quita 1. Aquí cae de uno solo, por el mod Creative One-Punch.*

**Sigue siendo una prueba**, y hay cambios de los mods que todavía no llegan. Están [al final](#lo-que-todavía-no-cubre).

Si es lo primero que lees del proyecto, empieza por [Cómo funciona](../docs/como-funciona.md). Las palabras técnicas están en el [glosario](../docs/glosario.md).

**En esta página:** [qué se nota](#qué-se-nota-al-jugar) · [cómo funciona](#cómo-funciona) · [pruebas](#cómo-sabemos-que-está-bien) · [cuánto avanzamos](#cuánto-avanzamos) · [errores](#errores-que-aparecieron) · [cómo correrlo](#cómo-correrlo) · [límites](#lo-que-todavía-no-cubre)

## Qué se nota al jugar

| Mod | Qué hace |
|---|---|
| **Creative One-Punch** | En creativo, un golpe con la mano vacía mata a cualquier criatura. Con una espada o en supervivencia, todo sigue normal |
| **HerdMentality** | Si le pegas a una vaca, huye toda la manada. También si la matas de un golpe. A los cerdos que lo ven no les importa |
| **Farmer's Delight** | Sus cuchillos empujan menos que otras herramientas |

Lo mismo les sirve a las librerías que usan otros mods para enterarse de un golpe o de una muerte: Collective, Puzzles Lib, Balm, Architectury y Bookshelf. Ninguno tiene código hecho para él.

## Cómo funciona

En Minecraft, un golpe pasa por varios métodos, uno tras otro. Un mod puede haber cambiado cualquiera. Horizon tiene los mismos momentos, y avisa en cada uno:

```mermaid
flowchart LR
  A["Atacar"] --> B["El golpe<br/>llega"] --> C["Duele"] --> D["Empuja"] --> E["Muere"] --> F["Suelta cosas<br/>y experiencia"]
  A -.-> J{{"Java corre ese pedazo<br/>con los mods"}}
  B -.-> J
  C -.-> J
  D -.-> J
  E -.-> J
  F -.-> J
```

En cada aviso, rush hace cuatro cosas:

1. **Arma una copia** de la criatura, con la vida, la armadura y el lugar que tiene en Horizon.
2. **Corre el método de Minecraft**, ya cambiado por los mods, sobre esa copia.
3. **Lo corta** justo donde empieza lo que Horizon ya hizo o va a hacer. Así nada pasa dos veces.
4. **Devuelve un número:** cuánto duele, cuánto empuja, o que el golpe no llega.

Lo que un mod hace *después* de un golpe suele tocar a otros, como asustar a la manada. En medio de un golpe Horizon no deja cambiar a los demás, así que eso espera al final del [tick](../docs/glosario.md).

Al arrancar, rush mira qué métodos cambiaron tus mods. Si ninguno cambió los empujones, Horizon ni siquiera pregunta por ellos.

## Cómo sabemos que está bien

- **18 comprobaciones nuevas**, en [tres escenas](escenas). También revisan que lo normal siga normal: con todos los mods puestos, un golpe de 4 le quita 4 a una vaca, y a un zombi uno de 10 le quita 9,84.
- **Lo de antes sigue funcionando.** La ronda completa son 296 comprobaciones, y todas pasan.
- **El [árbitro](../docs/glosario.md#de-este-proyecto) repitió cada pedazo en Minecraft puro**, con los mismos mods, y contestó lo mismo.

Hay algo que el árbitro no revisa: compara el pedazo que corre en Java, no la cuenta entera del golpe, que es de Horizon. Esa la cubren las comprobaciones con números conocidos.

La de la manada cuenta cuántos animales se movieron, porque también pasean solos. En tres partidas seguidas huyeron de 4 a 6 vacas de seis, y sin golpe, de 0 a 2.

## Cuánto avanzamos

La [prueba automática](../fase-14/README.md) juega los mismos 83 mods en Minecraft y en Horizon:

| | [Fase 16](../fase-16/README.md) | Ahora |
|---|---:|---:|
| Cambios que corren en Horizon | 236 de 575 | **258 de 585** |
| Mods que corren completos | 14 | **16** |

El segundo número de la primera fila cambia un poco en cada partida, porque depende de por dónde pase el robot.

## Errores que aparecieron

- **Rush se confundía a sí mismo con un mod.** Para enterarnos de los golpes, nosotros también cambiamos ese método. Al buscar qué habían metido los mods, encontrábamos lo nuestro, y ahí terminaba la lista. Los demás nunca corrían.
- **Lo del principio parecía del final.** Si un mod modificaba un dato al entrar a un método, todo lo que venía después se tomaba como parte del final. Esto y lo anterior podían afectar a cualquier método, no solo a los golpes.
- **Las que morían no avisaban.** Lo de después de un golpe corría en el siguiente turno de la criatura, y una muerta ya no tiene otro.
- **Las grabaciones de otras fases no abrían el juego.** Se rompieron cuando [`mod/jugar.sh`](../mod/jugar.sh) empezó a usar el lanzador oficial. Ya funcionan.

## Cómo correrlo

Necesitas lo mismo que en la [fase 11](../fase-11/README.md#cómo-correrlo), y los mods armados con [`mod/build.sh`](../mod/README.md).

```bash
bash probar.sh 18:golpes,muertes,manada     # solo estas escenas, cerca de un minuto
bash probar.sh                              # la ronda completa, unos siete minutos
bash fase-18/fotos.sh                       # la animación de arriba
```

## Lo que todavía no cubre

- **Los escudos.** Un mod que cambie cómo bloquean no se nota.
- **Las caídas y los botes.** Se dañan por otro camino. Seaworthy Boats sigue incompleto por eso.
- **Quién es invulnerable.** Lo decide Horizon solo.
- **Lo que hace cada especie al ser golpeada.** Si un mod cambia cómo se defiende un enderman en particular, todavía no llega.
- **Los sorteos.** Si un mod agrega algo al botín, sale lo que debe, pero vuela hacia otro lado que en Minecraft.
- **Varios jugadores y otras dimensiones.** Sigue siendo solo para la superficie, y no lo hemos probado con más gente.

## Qué hace cada archivo

| Archivo | Papel |
|---|---|
| [`Golpes.java`](../capa/java-juego/horizon/juego/Golpes.java) | Arma las copias, corre cada pedazo y lo corta |
| [`golpes.rs`](../mod/rush/src/golpes.rs) | Recibe los avisos de Horizon y le pregunta a Java |
| [`GolpesMixin.java`](../capa/java-mixins/horizon/juego/mixin/GolpesMixin.java) y sus vecinos | Dónde se corta cada método |
| [`Injertos.java`](../capa/java/horizon/capa/Injertos.java) | Averigua qué metieron los mods en un método, y corre solo el principio o solo el final |
| [`escenas/`](escenas) | Las pruebas |
| [`fotos.sh`](fotos.sh) | Graba la animación |

Cada mod es de sus autores y tiene su propia licencia. Aquí no se incluye nada de ellos: ni archivos, ni código.
