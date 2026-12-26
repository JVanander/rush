# Cómo funciona

Esta página sigue **un solo ejemplo de principio a fin**: un mod que le quita medio punto de vida a cada criatura en cada actualización del juego. Es el mod de prueba real de la [fase 2](../fase-2/README.md).

No hace falta saber programar en Java ni en Rust. Si una palabra no te suena, está en el [glosario](glosario.md).

1. [Qué hace un mod](#1-qué-hace-un-mod)
2. [Por qué no funciona en Rust](#2-por-qué-no-funciona-en-rust)
3. [Preparar el código de Minecraft](#3-preparar-el-código-de-minecraft)
4. [Dónde vive cada dato](#4-dónde-vive-cada-dato)
5. [Una actualización, paso a paso](#5-una-actualización-paso-a-paso)
6. [Cuándo usar Java y cuándo Rust](#6-cuándo-usar-java-y-cuándo-rust)
7. [Cuánto cuesta](#7-cuánto-cuesta)
8. [Lo que aún no sabemos](#8-lo-que-aún-no-sabemos)

## 1. Qué hace un mod

Minecraft actualiza cada criatura 20 veces por segundo. Ese trabajo está en un método llamado `tick()`: ahí la criatura cae, se quema, se cura o envejece.

Nuestro mod quiere agregar algo a ese método. Con Mixin, se escribe así:

```java
@Mixin(LivingEntity.class)                      // quiero cambiar esta clase de Minecraft
public abstract class LivingEntityMixin {

    @Inject(method = "tick", at = @At("HEAD"))  // al principio de su método tick()
    private void desgastar(CallbackInfo ci) {
        this.setHealth(this.getHealth() - 0.5F); // quita medio punto de vida
    }
}
```

Cuando el juego arranca, Mixin toma el código original de `tick()` y mete esa línea al principio. El archivo de Minecraft en tu disco no cambia; el cambio ocurre en memoria.

## 2. Por qué no funciona en Rust

El mod da por hecho tres cosas:

- que existe una clase llamada `LivingEntity`,
- que tiene un método `tick()` **con el código de Mojang**, porque muchos mods se meten en medio de él y no solo al principio,
- que puede leer y cambiar la vida de la criatura.

En un juego escrito en Rust no hay nada de eso. Podríamos escribir una clase falsa con esos nombres, pero estaría vacía por dentro, y los mods que buscan un punto concreto del código no lo encontrarían.

Por eso usamos **la clase verdadera**, sacada de tu copia de Minecraft. El problema pasa a ser otro: que esa clase trabaje con los datos del juego en Rust, y no con los suyos.

## 3. Preparar el código de Minecraft

Esto pasa una vez por clase, la primera vez que se usa. Todo ocurre en la memoria de tu computadora.

```mermaid
flowchart TD
  A["1. Se lee LivingEntity<br/>de tu Minecraft"] --> B["2. Mixin le agrega<br/>el código del mod"]
  B --> C["3. Se compara con el original<br/>y se anota qué métodos cambiaron"]
  C --> E["4. Los accesos a ciertos datos<br/>se desvían a la memoria de Rust"]
  E --> F["Lista para usarse:<br/>es el cascarón"]
```

**Paso 2, el mod.** Va antes que nuestros cambios porque los mods esperan encontrar el código tal como lo escribió Mojang.

**Paso 3, la comparación.** En el ejemplo, el único método distinto es `tick()`. Lo llamamos *gancho*, y va a una lista que Rust consulta después.

**Paso 4, el desvío.** Es el truco central. El código de Minecraft suma uno a la edad de la criatura así:

```java
this.tickCount = this.tickCount + 1;
```

Y después del paso 4 hace esto (simplificado):

```java
MemoriaRust.escribirInt(posicion + 12, MemoriaRust.leerInt(posicion + 12) + 1);
```

La lógica es idéntica. Solo cambió el lugar donde está el número. A la clase que resulta la llamamos **cascarón**: conserva todo su código, pero ya no guarda esos datos.

## 4. Dónde vive cada dato

Rust reserva un bloque de memoria con 24 bytes por criatura, siempre en el mismo orden:

| Byte | Dato | Qué es | Nombre en Minecraft |
|---|---|---|---|
| 0 | vida | Cuánta vida le queda | dato `DATA_HEALTH_ID` |
| 4 | tiempo de daño | Cuánto falta para que deje de verse roja tras un golpe | `hurtTime` |
| 8 | tiempo de muerte | Cuánto lleva la animación de muerte | `deathTime` |
| 12 | edad | Cuántos ticks ha vivido | `tickCount` |
| 16 | distancia de caída | Cuánto ha caído, para calcular el daño al aterrizar | `fallDistance` |

Cada criatura de Java solo necesita saber **dónde empieza su fila**. Para leer su edad suma 12 a esa posición. De ahí salía el `posicion + 12` del paso anterior.

```mermaid
flowchart LR
  subgraph J["Criatura en Java"]
    P["dónde empieza su fila"]
    U["todo lo demás:<br/>inventario, efectos,<br/>datos que agregó el mod"]
  end
  subgraph R["Memoria de Rust"]
    F1["fila de la criatura 1"]
    F2["fila de la criatura 2"]
  end
  P --> F2
```

Los datos que no están en la tabla se quedan en Java, como en el juego normal. Compartir más datos es agregar más filas a esta tabla, siempre que sean números. Con objetos complejos todavía no sabemos hacerlo.

**El caso especial de la vida.** Esperábamos que la vida fuera un campo normal, como la edad. No lo es: Minecraft la guarda en una lista aparte de datos que debe enviar a los jugadores cuando cambian. Así que no desviamos los métodos que leen la vida, sino la casilla de esa lista. Gracias a eso, `getHealth()` y `setHealth()` siguen intactos, y otro mod puede cambiarlos.

## 5. Una actualización, paso a paso

Con todo preparado, esto pasa en cada tick. La criatura empieza con 6 de vida:

```mermaid
sequenceDiagram
  participant R as Rust
  participant J as Java
  participant M as Memoria de Rust
  R->>J: actualiza a todas las criaturas
  loop Cada criatura
    J->>M: ¿cuánta vida tiene? 6
    Note over J: el mod resta 0,5
    J->>M: guarda 5,5
    Note over J: sigue el tick() de Mojang
    J->>M: guarda edad, caída...
  end
  J-->>R: listo
  R->>M: ¿cuánta vida tiene? 5,5
```

Lo importante es lo que **no** aparece: nadie le envía a Rust el nuevo valor. Java escribió en la memoria de Rust, así que ya está ahí.

También funciona al revés. Si Rust pone la vida en 3,25, la siguiente vez que el código de Minecraft pregunte por ella recibe 3,25.

## 6. Cuándo usar Java y cuándo Rust

Horizon ya tiene su propia versión en Rust de muchas partes del juego. Si ningún mod cambió una parte, no hay razón para pasar por Java.

Para eso sirve la lista de ganchos del paso 3:

| ¿El método está en la lista? | Qué se ejecuta |
|---|---|
| No | La versión de Rust |
| Sí | La versión de Java, con el código de Mojang y los cambios del mod |

Esta elección se probó en la [fase 1](../fase-1/README.md), con un horno que tiene las dos versiones. En la fase 2 siempre se llama a Java, porque no escribimos una versión en Rust de `LivingEntity`.

## 7. Cuánto cuesta

Un tick tiene 50 milisegundos, que son 50 millones de nanosegundos (ns). Estos son los costos que medimos, repartidos en ese presupuesto.

**Leer datos.** Al principio parecía natural que Java le *pidiera* cada dato a Rust. Es unas 12 veces más lento que leer la memoria directamente:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="graficas/fase-1-memoria-oscuro.svg">
  <img alt="Gráfica: leer 200 campos tarda 1469 ns con una llamada por campo y 127 ns con memoria compartida" src="graficas/fase-1-memoria-claro.svg">
</picture>

**Pasar de Rust a Java.** Cada cruce cuesta. Si Rust llama a Java una vez por objeto, lo paga en cada uno. Si le pasa todos juntos, lo paga una sola vez:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="graficas/fase-1-lote-oscuro.svg">
  <img alt="Gráfica: un tick con Mixin tarda 93 ns con una llamada por horno y 9,5 ns con una llamada para todos" src="graficas/fase-1-lote-claro.svg">
</picture>

En la práctica, con 1000 hornos son 0,093 milisegundos por tick de una forma y 0,0095 de la otra. Las dos caben de sobra en 50, pero un juego con mods tiene miles de cosas que actualizar.

Son mediciones de una laptop y sirven como orden de magnitud. [Aquí están todas](../fase-1/RESULTADOS.md).

## 8. Lo que aún no sabemos

- **Cómo compartir todos los objetos complejos.** Más de la mitad de los datos que usan los mods no son números, según la [fase 3](../fase-3/README.md). La [fase 4](../fase-4/README.md) resolvió los inventarios: Rust guarda qué ítem es y cuántos hay, y un número que representa los detalles que no entiende. Faltan los mapas, las listas que crecen y otros.
- **Qué hacer con todas las llamadas.** El `tick()` de una criatura llama a muchos otros métodos. La [fase 6](../fase-6/README.md) mostró una salida: el código de Minecraft sigue en Java y le pregunta a Rust lo que necesita del mundo. Ya funciona con los bloques y las criaturas cercanas, y en la [fase 7](../fase-7/README.md) alcanzó para que los animales y monstruos piensen. Falta lo demás, y buena parte del trabajo sigue haciéndose en Java, que es lo caro.
- **Cómo conectarlo a Horizon.** Leímos su código: [guarda los datos de otra manera](horizon.md) y no se pueden compartir como en esta página. La [fase 5](../fase-5/README.md) probó una alternativa: prestarle a Java una copia mientras corre el mod. Funciona y cuesta poco. La [fase 8](../fase-8/README.md) ya lo hizo dentro de Horizon, por ahora solo con vacas, y la [fase 9](../fase-9/README.md) lo logró sin cambiarle nada al juego. En la [fase 10](../fase-10/README.md) la vaca ya ve al jugador, siente los golpes y se oye.
- **Cuántos mods funcionarán.** Este ejemplo *cambia* algo que ya existe. Otros mods *agregan* cosas nuevas, y para esos hay un paso más: explicarle a Horizon qué trae el mod. La [fase 11](../fase-11/README.md#cómo-entra-un-mod-de-java-en-horizon) lo hizo con Farmer's Delight, y la [fase 12](../fase-12/README.md) con otros 35 mods al mismo tiempo. Los que siguen piden [piezas que aún no existen](ruta.md#la-ruta).
- **Qué pasa con varios hilos.** Todas las pruebas hacen una cosa a la vez. Un juego real reparte trabajo entre varios núcleos del procesador.
