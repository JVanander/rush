package horizon.prueba;

import horizon.capa.Puente;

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
        Puente.clase(medir ? "horizon.prueba.Medidas" : "horizon.prueba.Guion")
                .getMethod(medir ? "puro" : "repetir", String.class).invoke(null, a[2]);
        System.exit(0);
    }
}
