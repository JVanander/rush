package horizon.capa;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.util.Arrays;

import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Mediciones del lado de Java. Rust llama a Banco.correr() una vez y recibe
 * un texto con una línea por medición:   clave|nanosegundos|descripción
 *
 * Método de medición (sin JMH, para que sea fácil de leer):
 *  - cada prueba corre varias rondas de calentamiento para que el JIT compile,
 *  - después 9 rondas medidas con System.nanoTime(),
 *  - se reporta la MEDIANA de nanosegundos por operación.
 * Todo resultado se suma en 'sumidero' para que el JIT no borre el bucle.
 */
public final class Banco {
    private Banco() { }

    // Punteros a funciones de Rust: Rust los pasa como propiedades -D al crear
    // la JVM. Como son "static final", el JIT los trata como constantes.
    private static final Linker LINKER = Linker.nativeLinker();
    static final MethodHandle SUMAR_UNO = LINKER.downcallHandle(
            MemorySegment.ofAddress(Long.decode(System.getProperty("horizon.fn.sumar_uno"))),
            FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    static final MethodHandle LEER_INT = LINKER.downcallHandle(
            MemorySegment.ofAddress(Long.decode(System.getProperty("horizon.fn.leer_int"))),
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    static volatile long sumidero;

    interface Cuerpo { long correr(int n) throws Throwable; }

    static double medir(Cuerpo c, int n, long opsPorRonda) throws Throwable {
        for (int i = 0; i < 8; i++) sumidero += c.correr(n);            // calentamiento
        double[] r = new double[9];
        for (int k = 0; k < r.length; k++) {
            long t0 = System.nanoTime();
            sumidero += c.correr(n);
            r[k] = (System.nanoTime() - t0) / (double) opsPorRonda;
        }
        Arrays.sort(r);
        return r[r.length / 2];
    }

    /** Un objeto Java normal, para comparar contra campos en memoria de Rust. */
    static final class Datos { int a, b, c, d; }

    public static String correr(long dirHornos, int numHornos, int tamHorno,
                                long dirGrande, int camposGrande, Object[] proxies) throws Throwable {
        StringBuilder sb = new StringBuilder();
        final int N = 2_000_000;

        // --- Llamadas de Java a Rust ---
        linea(sb, "java_a_java_base", medir(n -> {
            long s = 0; for (int i = 0; i < n; i++) s += Puente.vacioEstatico(i); return s;
        }, N, N), "Java -> Java, método vacío (referencia; el JIT lo vuelve casi gratis)");

        linea(sb, "java_a_rust_jni", medir(n -> {
            long s = 0; for (int i = 0; i < n; i++) s += Puente.rustSumarUno(i); return s;
        }, N, N), "Java -> Rust, método native de JNI (RegisterNatives)");

        linea(sb, "java_a_rust_panama", medir(n -> {
            long s = 0; for (int i = 0; i < n; i++) s += (int) SUMAR_UNO.invokeExact(i); return s;
        }, N, N), "Java -> Rust, downcall de Panama (java.lang.foreign)");

        // --- Leer campos: Java normal vs memoria compartida vs una llamada por campo ---
        Datos[] datos = new Datos[numHornos];
        for (int i = 0; i < numHornos; i++) { datos[i] = new Datos(); datos[i].a = i; datos[i].d = 1; }
        final int REP = 200;
        long lecturas = (long) REP * numHornos * 4;

        linea(sb, "leer_campo_java", medir(rep -> {
            long s = 0;
            for (int r = 0; r < rep; r++)
                for (Datos d : datos) s += d.a + d.b + d.c + d.d;
            return s;
        }, REP, lecturas), "leer un campo int de un objeto Java normal");

        linea(sb, "leer_memoria_compartida", medir(rep -> {
            long s = 0;
            for (int r = 0; r < rep; r++)
                for (int h = 0; h < numHornos; h++) {
                    long base = dirHornos + (long) h * tamHorno;
                    s += MemoriaRust.leerInt(base) + MemoriaRust.leerInt(base + 4)
                       + MemoriaRust.leerInt(base + 8) + MemoriaRust.leerInt(base + 12);
                }
            return s;
        }, REP, lecturas), "leer un campo int que vive en Rust, por memoria compartida (Panama)");

        final int REP_LLAMADA = 20;
        long lecturasLlamada = (long) REP_LLAMADA * numHornos * 4;
        linea(sb, "leer_por_llamada_panama", medir(rep -> {
            long s = 0;
            for (int r = 0; r < rep; r++)
                for (int h = 0; h < numHornos; h++) {
                    long base = dirHornos + (long) h * tamHorno;
                    for (int f = 0; f < 4; f++) s += (int) LEER_INT.invokeExact(base + f * 4L);
                }
            return s;
        }, REP_LLAMADA, lecturasLlamada), "leer un campo int con una llamada a Rust por campo (Panama)");

        linea(sb, "leer_por_llamada_jni", medir(rep -> {
            long s = 0;
            for (int r = 0; r < rep; r++)
                for (int h = 0; h < numHornos; h++) {
                    long base = dirHornos + (long) h * tamHorno;
                    for (int f = 0; f < 4; f++) s += Puente.rustLeerInt(base + f * 4L);
                }
            return s;
        }, REP_LLAMADA, lecturasLlamada), "leer un campo int con una llamada a Rust por campo (JNI)");

        // --- El ejemplo del documento: un método que toca 200 campos ---
        long tamGrande = camposGrande * 4L;
        linea(sb, "metodo_200_campos_memoria", medir(rep -> {
            long s = 0;
            for (int r = 0; r < rep; r++)
                for (int e = 0; e < numHornos; e++) {
                    long base = dirGrande + e * tamGrande;
                    for (int f = 0; f < camposGrande; f++) s += MemoriaRust.leerInt(base + f * 4L);
                }
            return s;
        }, 20, 20L * numHornos), "un método que lee 200 campos de Rust, por memoria compartida (ns por entidad)");

        linea(sb, "metodo_200_campos_llamadas", medir(rep -> {
            long s = 0;
            for (int r = 0; r < rep; r++)
                for (int e = 0; e < numHornos; e++) {
                    long base = dirGrande + e * tamGrande;
                    for (int f = 0; f < camposGrande; f++) s += (int) LEER_INT.invokeExact(base + f * 4L);
                }
            return s;
        }, 2, 2L * numHornos), "el mismo método, con una llamada Panama a Rust por campo (ns por entidad)");

        // --- Tick en lote: una sola entrada a Java para todos los hornos ---
        linea(sb, "tick_lote_dentro_de_java", medir(rep -> {
            for (int r = 0; r < rep; r++) tickLote(proxies);
            return 0;
        }, 50, 50L * proxies.length), "tick() con Mixin de cada horno, el bucle corre dentro de Java (ns por horno)");

        return sb.toString();
    }

    /** Rust también puede llamar esto directo: un cruce para todos los hornos. */
    public static void tickLote(Object[] proxies) {
        for (Object p : proxies) ((Tickeable) p).tick();
    }

    private static void linea(StringBuilder sb, String clave, double ns, String desc) {
        sb.append(clave).append('|').append(String.format(java.util.Locale.ROOT, "%.2f", ns))
          .append('|').append(desc).append('\n');
    }
}
