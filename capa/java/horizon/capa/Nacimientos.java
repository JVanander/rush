package horizon.capa;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.ref.PhantomReference;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;

/**
 * Reparte los lugares del mostrador cuando es Java quien crea las criaturas: el
 * huevo de una gallina, una flecha, lo que suelta un zombi al morir.
 *
 * Cada una recibe su lugar al empezar su constructor, y lo conserva hasta que
 * nadie en Java la recuerda. No basta con que muera: un lobo puede seguir
 * mirando a su presa muerta, y no debe leer los datos de otra criatura.
 */
public final class Nacimientos {
    private Nacimientos() { }

    private static long primera, tamano;
    private static int[] libres;
    private static int cuantos;
    private static Huella[] huellas; // lugar -> aviso de que ya se puede reusar
    private static final ReferenceQueue<Object> OLVIDADAS = new ReferenceQueue<>();
    private static VarHandle pos;

    private static final class Huella extends PhantomReference<Object> {
        final int lugar;
        Huella(Object e, int lugar) { super(e, OLVIDADAS); this.lugar = lugar; }
    }

    /** El lugar 0 empieza en 'primera' y cada uno mide 'tamano' bytes. */
    public static void preparar(int lugares, long primera, long tamano) throws Exception {
        Nacimientos.primera = primera;
        Nacimientos.tamano = tamano;
        huellas = new Huella[lugares];
        libres = new int[lugares];
        for (int i = 0; i < lugares; i++) libres[i] = lugares - 1 - i;
        cuantos = lugares;
        Class<?> raiz = Puente.raiz();
        pos = MethodHandles.publicLookup().findVarHandle(raiz, GeneradorCascaron.CAMPO_POS, long.class);
    }

    /** Lo llama el constructor de la clase raíz (ver GeneradorCascaron, línea "cuna" de la tabla). */
    public static long nuevo(Object criatura) {
        if (libres == null) return GeneradorCascaron.POS_BORRADOR;
        revisar();
        if (cuantos == 0) esperar();
        int l = libres[--cuantos];
        huellas[l] = new Huella(criatura, l);
        long p = primera + l * tamano;
        // Un constructor da por hecho que sus campos empiezan en cero.
        for (long i = 0; i < tamano; i += 8) MemoriaRust.escribirLong(p + i, 0);
        return p;
    }

    public static int lugar(Object criatura) { return (int) (((long) pos.get(criatura) - primera) / tamano); }

    public static int ocupados() { revisar(); return huellas.length - cuantos; }

    private static void revisar() {
        for (Reference<?> r; (r = OLVIDADAS.poll()) != null; ) liberar(r);
    }

    private static void liberar(Reference<?> r) {
        int l = ((Huella) r).lugar;
        huellas[l] = null;
        libres[cuantos++] = l;
    }

    /** No quedan lugares: se le pide a Java que limpie ya, en vez de cuando le convenga. */
    private static void esperar() {
        for (int i = 0; i < 20 && cuantos == 0; i++) {
            System.gc();
            try {
                Reference<?> r = OLVIDADAS.remove(100);
                if (r != null) liberar(r);
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            revisar();
        }
        if (cuantos == 0) throw new IllegalStateException("no quedan lugares en el mostrador: hay " + huellas.length + " criaturas en uso");
    }
}
