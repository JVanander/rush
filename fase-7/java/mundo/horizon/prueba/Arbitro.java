package horizon.prueba;

import horizon.capa.Puente;

import java.lang.reflect.InvocationTargetException;

/**
 * Arranca al árbitro en su propio proceso: Java solo, sin Rust. Aquí no se puede
 * nombrar ninguna clase de Minecraft, porque todavía no están cargadas.
 *
 * Uso: Arbitro minecraft.jar;prueba.jar;mod.jar configsDeMixin guion.txt
 */
public final class Arbitro {
    private Arbitro() { }

    public static void main(String[] a) throws Exception {
        // Con la tabla vacía el cargador no toca ninguna clase: solo aplica los mods.
        Puente.iniciar(a[0], a[1], "", "", 0, 0);
        boolean medir = a.length > 3; // con un cuarto argumento solo mide
        try {
            Puente.clase("horizon.prueba.ServidorPuro").getMethod(medir ? "medir" : "repetir", String.class).invoke(null, a[2]);
        } catch (InvocationTargetException e) {
            e.getCause().printStackTrace();
            System.exit(1); // el servidor de Minecraft deja hilos abiertos
        }
        System.exit(0);
    }
}
