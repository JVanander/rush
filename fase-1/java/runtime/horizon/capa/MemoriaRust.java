package horizon.capa;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Lecturas y escrituras directas a la memoria que es dueña Rust.
 *
 * Usa la API de memoria foránea de Java (Panama, java.lang.foreign). Una vez
 * que el JIT compila estos métodos, cada lectura es una instrucción de carga
 * normal del procesador: no hay llamada a Rust ni copia de datos.
 *
 * TODA es un segmento que cubre toda la memoria del proceso. Es lo más simple
 * para una prueba, pero no es seguro: con una dirección mala Java puede leer o
 * romper cualquier cosa. En la capa real convendría un segmento por mundo o por
 * tipo de objeto, con su tamaño exacto, para que Java revise los límites.
 * (reinterpret es un método "restringido": por eso la JVM se arranca con
 * --enable-native-access.)
 */
public final class MemoriaRust {
    private MemoriaRust() { }

    static final MemorySegment TODA = MemorySegment.NULL.reinterpret(Long.MAX_VALUE);

    public static int leerInt(long dir) { return TODA.get(ValueLayout.JAVA_INT, dir); }
    public static void escribirInt(long dir, int v) { TODA.set(ValueLayout.JAVA_INT, dir, v); }

    public static float leerFloat(long dir) { return TODA.get(ValueLayout.JAVA_FLOAT, dir); }
    public static void escribirFloat(long dir, float v) { TODA.set(ValueLayout.JAVA_FLOAT, dir, v); }

    public static long leerLong(long dir) { return TODA.get(ValueLayout.JAVA_LONG, dir); }
    public static void escribirLong(long dir, long v) { TODA.set(ValueLayout.JAVA_LONG, dir, v); }

    public static double leerDouble(long dir) { return TODA.get(ValueLayout.JAVA_DOUBLE, dir); }
    public static void escribirDouble(long dir, double v) { TODA.set(ValueLayout.JAVA_DOUBLE, dir, v); }
}
