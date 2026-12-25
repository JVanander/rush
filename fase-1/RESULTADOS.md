# Resultados medidos (fase 1)

Aquí medimos cuánto tarda cada paso entre Rust y Java. Es importante porque un juego repite esos pasos miles de veces por segundo.

**Para tener una referencia:** Minecraft se actualiza 20 veces por segundo, así que cada actualización (*tick*) dispone de 50 milisegundos, es decir, 50 millones de nanosegundos (ns). Un paso de 50 ns repetido 1000 veces gasta el 0,1 % de ese tiempo.

## Lo más importante, en dos gráficas

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-1-lote-oscuro.svg">
  <img alt="Gráfica: 93 ns con una llamada por horno, 9,5 ns con una llamada para todos" src="../docs/graficas/fase-1-lote-claro.svg">
</picture>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../docs/graficas/fase-1-memoria-oscuro.svg">
  <img alt="Gráfica: 1469 ns con una llamada por campo, 127 ns con memoria compartida" src="../docs/graficas/fase-1-memoria-claro.svg">
</picture>

Las dos usan los datos de la [segunda máquina](#segunda-máquina-ryzen-7-4700u-25-dic-2026). El detalle completo sigue abajo.

## Cómo se midió

- **Máquina:** una computadora virtual en la nube, 4 núcleos Intel Xeon a 2.1 GHz, Linux x86_64. Una PC de escritorio moderna probablemente dé números más bajos.
- **Software:** OpenJDK 21.0.13 (Panama en modo preview), recolector ZGC, Rust 1.100 en modo release.
- **Método:** todo dentro del mismo proceso. Cada medición corre 8 rondas de calentamiento (para que el JIT de Java compile) y luego 9 rondas medidas; se toma la mediana de nanosegundos por operación. Se corrió el programa completo 3 veces; la tabla muestra el rango de esas 3 corridas.
- **Precisión:** no es JMH ni un banco de pruebas formal. Hay que tomar los números como orden de magnitud, con unos ±30 % de ruido entre corridas.
- Para repetirlo: `bash run.sh`. Los números de cada corrida quedan en `build/resultados.txt`.

## Cruces entre Rust y Java

Un *cruce* es cuando un lenguaje llama a código del otro. Java ofrece dos formas de hacerlo: **JNI**, la clásica, y **Panama**, la nueva. "Lo que decía el documento" se refiere al [plan original](../docs/planes/01-capa-de-traduccion-jvm.md), que usaba estimaciones.

| Medición | Resultado | Lo que decía el documento |
|---|---|---|
| Java → Rust, Panama (downcall) | 6.6 a 8.4 ns | 8 a 10 ns ✔ |
| Java → Rust, JNI (método `native`) | 6.8 a 8.7 ns | 8 a 10 ns ✔ |
| Rust → Java, Panama (upcall stub) | 27 a 53 ns | 50 a 200 ns, sin verificar |
| Rust → Java, JNI directo | 40 a 50 ns | 50 a 200 ns, sin verificar |
| Rust → Java, JNI con el crate `jni` | 62 a 67 ns | (el crate agrega una revisión de excepciones) |
| Java → Java, método vacío (referencia) | 0.24 ns | |

## Leer campos

Un *campo* es un dato de un objeto, como el combustible de un horno. Hay dos formas de que Java lea uno que está en Rust: ir directo a la memoria, o llamar a una función de Rust que se lo entregue.

| Medición | Resultado | Lo que decía el documento |
|---|---|---|
| Campo de un objeto Java normal | 0.3 a 0.4 ns | |
| Campo de Rust por memoria compartida | 0.4 a 0.6 ns | 1 a 2 ns ✔ (mejor) |
| Campo de Rust con una llamada por campo (Panama) | 6.8 a 9.9 ns | |
| Campo de Rust con una llamada por campo (JNI) | 7.3 a 10.9 ns | |

Leer un campo que vive en Rust por memoria compartida cuesta casi lo mismo que leer un campo Java normal. Con una llamada por campo es de 15 a 25 veces más caro.

## El ejemplo del documento: un método que toca 200 campos

| Medición | Por entidad | Con 1 000 entidades, por tick | Del presupuesto de 50 ms |
|---|---|---|---|
| Una llamada a Rust por campo | 1.6 a 2.1 µs | 1.6 a 2.1 ms | 3 a 4 % |
| Memoria compartida | 16 a 43 ns | 0.016 a 0.043 ms | menos de 0.1 % |

El documento estimaba 2 ms con llamadas (correcto) y 0.2 ms con memoria compartida. La memoria compartida salió entre 5 y 10 veces mejor de lo estimado.

## Tick con gancho

Cuánto tarda en actualizarse un horno, según quién lo hace y cómo se le llama. "En lote" es hacer una sola llamada para todos los hornos.

| Medición | Por horno |
|---|---|
| `tick()` en Rust, sin gancho | 0.5 a 0.6 ns |
| `tick()` con Mixin en Java, Rust llama una vez por horno | 53 a 55 ns |
| `tick()` con Mixin en Java, una sola llamada para todos los hornos | 5 a 9 ns |
| `tick()` con Mixin, el bucle corre dentro de Java | 8 a 14 ns |

Con 1 000 hornos con gancho y una llamada por horno, el costo es unos 0.05 ms por tick (0.1 % del presupuesto). Con 100 000 entidades con gancho serían unos 5 ms (11 %). En lote baja unas 10 veces.

## Costos de arranque

Estos se pagan una sola vez, al abrir el juego. No afectan la velocidad mientras se juega.

| Medición | Resultado |
|---|---|
| Arrancar HotSpot dentro del proceso | 55 a 75 ms (315 ms la primera vez, con los archivos fríos) |
| Arrancar Mixin y el cascarón | 150 a 180 ms |
| Cargar la primera clase con Mixin + cascarón | 108 a 153 ms |

Con un solo Mixin. Un pack real con cientos de Mixins va a tardar segundos al cargar, así que conviene guardar las clases ya tejidas en caché, como propone el documento.

## Qué cambia en el diseño

- **La llamada de Rust a Java es el cruce caro.** Cuesta unos 50 ns, unas 100 veces el `tick()` de Rust de un horno. El documento la daba como "50 a 200 ns sin verificar"; quedó en la parte baja del rango, pero comparada con código Rust sigue siendo grande.
- **Los ganchos deberían llamarse en lote.** En vez de una llamada a Java por entidad, una llamada por método con gancho y por tick, pasando la lista de entidades. Eso baja el costo unas 10 veces. Hay un detalle: cambia el orden en que se tickean las entidades respecto a vanilla si se mezclan tipos con y sin gancho.
- **La memoria compartida funciona mejor de lo estimado** y es lo que hace viable que un método con gancho toque muchos campos.

## Segunda máquina: Ryzen 7 4700U (25 dic 2026)

Laptop con Linux, OpenJDK 25.0.5.1, Mixin 0.17.5, ASM 9.10.1 y Rust 1.99.1. Es **una sola corrida**, así que sirve como orden de magnitud. Las tres pruebas funcionales (con mod, sin mods y `--forzar-java`) pasaron.

| Medición | Nube (arriba) | Esta máquina |
|---|---|---|
| Rust → Java, Panama (upcall stub) | 27 a 53 ns | 24 ns |
| Rust → Java, JNI directo | 40 a 50 ns | 73 ns |
| Rust → Java, JNI con el crate `jni` | 62 a 67 ns | 94 ns |
| Java → Rust, Panama / JNI | 6.6 a 8.7 ns | 7.3 / 7.2 ns |
| Leer un campo de Rust por memoria compartida | 0.4 a 0.6 ns | 0.66 ns |
| Método de 200 campos, memoria compartida | 16 a 43 ns | 127 ns |
| Método de 200 campos, una llamada por campo | 1.6 a 2.1 µs | 1.5 µs |
| `tick()` con Mixin, una llamada por horno | 53 a 55 ns | 93 ns |
| `tick()` con Mixin, en lote | 5 a 9 ns | 9.5 ns |

Las conclusiones se mantienen: llamar en lote sale unas 10 veces más barato, y la memoria compartida le gana a la llamada por campo (aquí unas 12 veces). Aquí el upcall de Panama costó un tercio que el JNI directo; hay que repetirlo antes de elegir uno.
