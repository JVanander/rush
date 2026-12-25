package horizon.capa;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.*;

/**
 * Las preguntas que Java le hace a Rust mientras corre un tick: funciones de
 * Rust que se llaman como si fueran métodos.
 */
public final class PreguntasRust {
    private PreguntasRust() { }

    /** Dónde están las funciones. Hay que llenarla ANTES de que nadie use esta clase. */
    public static final class Direcciones {
        static long[] funciones;

        public static void poner(long bloque, long ponerBloque, long cercanas, long porId, long seMovio) {
            funciones = new long[]{bloque, ponerBloque, cercanas, porId, seMovio};
        }

        /** Con las dos que hacen falta si Java también crea y quita criaturas. */
        public static void poner(long bloque, long ponerBloque, long cercanas, long porId, long seMovio, long nacio, long murio) {
            funciones = new long[]{bloque, ponerBloque, cercanas, porId, seMovio, nacio, murio};
        }
    }

    // "critical" abarata el cruce. Solo sirve para funciones muy cortas que nunca llaman a Java.
    private static final MethodHandle BLOQUE = funcion(0, FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT), Linker.Option.critical(false));
    private static final MethodHandle PONER = funcion(1, FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT));
    private static final MethodHandle CERCANAS = funcion(2, FunctionDescriptor.of(JAVA_INT, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE, JAVA_DOUBLE));
    private static final MethodHandle POR_ID = funcion(3, FunctionDescriptor.of(JAVA_INT, JAVA_INT));
    private static final MethodHandle SE_MOVIO = funcion(4, FunctionDescriptor.ofVoid(JAVA_INT));

    private static MethodHandle funcion(int i, FunctionDescriptor forma, Linker.Option... opciones) {
        return Linker.nativeLinker().downcallHandle(MemorySegment.ofAddress(Direcciones.funciones[i]), forma, opciones);
    }

    /** ¿Qué bloque hay aquí? Con los números de Rust. */
    public static int bloque(int x, int y, int z) {
        try { return (int) BLOQUE.invokeExact(x, y, z); } catch (Throwable t) { throw new IllegalStateException(t); }
    }

    /** Cambia un bloque y devuelve el que había. */
    public static int ponerBloque(int x, int y, int z, int bloque) {
        try { return (int) PONER.invokeExact(x, y, z, bloque); } catch (Throwable t) { throw new IllegalStateException(t); }
    }

    /** ¿Qué criaturas tocan esta caja? Rust las presta, deja sus lugares en la lista de respuestas y devuelve cuántas son. */
    public static int cercanas(double x0, double y0, double z0, double x1, double y1, double z1) {
        try { return (int) CERCANAS.invokeExact(x0, y0, z0, x1, y1, z1); } catch (Throwable t) { throw new IllegalStateException(t); }
    }

    /** El lugar de esa criatura, ya prestada, o -1 si no existe. */
    public static int porId(int id) {
        try { return (int) POR_ID.invokeExact(id); } catch (Throwable t) { throw new IllegalStateException(t); }
    }

    /** Avisa que una criatura pasó a otra zona del mundo, para que Rust sepa dónde buscarla. */
    public static void seMovio(int lugar) {
        try { SE_MOVIO.invokeExact(lugar); } catch (Throwable t) { throw new IllegalStateException(t); }
    }

    /** Aparte, porque no todos los programas las tienen. */
    private static final class Avisos {
        static final MethodHandle NACIO = funcion(5, FunctionDescriptor.ofVoid(JAVA_INT, JAVA_INT, JAVA_INT));
        static final MethodHandle MURIO = funcion(6, FunctionDescriptor.ofVoid(JAVA_INT));
    }

    /** Java agregó una criatura al mundo. Sus datos ya están en ese lugar. */
    public static void nacio(int lugar, int id, int tipo) {
        try { Avisos.NACIO.invokeExact(lugar, id, tipo); } catch (Throwable t) { throw new IllegalStateException(t); }
    }

    /** Java quitó una criatura del mundo. */
    public static void murio(int lugar) {
        try { Avisos.MURIO.invokeExact(lugar); } catch (Throwable t) { throw new IllegalStateException(t); }
    }
}
