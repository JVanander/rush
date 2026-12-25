package horizon.capa;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Lecturas y escrituras a la memoria que es dueña Rust.
 *
 * En la fase 1 Java podía tocar toda la memoria del proceso. Aquí solo ve el
 * bloque de entidades: una dirección equivocada lanza IndexOutOfBoundsException
 * en vez de romper memoria ajena. Por eso las "direcciones" que guardan los
 * proxies no son punteros, sino posiciones (en bytes) dentro del bloque.
 */
public final class MemoriaRust {
    private MemoriaRust() { }

    /** Puente.iniciar la llena ANTES de que nadie use esta clase. */
    static final class Region {
        static long base;
        static long bytes;
    }

    // static final: así el JIT la trata como constante y cada lectura queda barata.
    private static final MemorySegment MUNDO = crear();

    private static MemorySegment crear() {
        if (Region.base == 0) throw new IllegalStateException("Rust todavía no entregó su memoria");
        return MemorySegment.ofAddress(Region.base).reinterpret(Region.bytes);
    }

    public static int leerInt(long pos) { return MUNDO.get(ValueLayout.JAVA_INT, pos); }
    public static void escribirInt(long pos, int v) { MUNDO.set(ValueLayout.JAVA_INT, pos, v); }

    public static void escribirLong(long pos, long v) { MUNDO.set(ValueLayout.JAVA_LONG, pos, v); }

    public static float leerFloat(long pos) { return MUNDO.get(ValueLayout.JAVA_FLOAT, pos); }
    public static void escribirFloat(long pos, float v) { MUNDO.set(ValueLayout.JAVA_FLOAT, pos, v); }

    public static double leerDouble(long pos) { return MUNDO.get(ValueLayout.JAVA_DOUBLE, pos); }
    public static void escribirDouble(long pos, double v) { MUNDO.set(ValueLayout.JAVA_DOUBLE, pos, v); }
}
