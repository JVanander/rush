package horizon.extraer;

import horizon.capa.Puente;
import horizon.capa.PuenteFabric;

/** Arranca Minecraft con los mods que se le pasen y le pide al Extractor la lista de lo que agregan. */
public final class Extraer {
    public static void main(String[] a) throws Exception {
        long t = System.nanoTime();
        PuenteFabric.iniciar(a[0], a[1], "", a[2], a[3], false, "", "", 0, 0);
        paso("mods encontrados", t);
        PuenteFabric.arrancar();
        paso("código de los mods", t);
        Puente.clase("horizon.extraer.Extractor").getMethod("escribir", String.class, String.class, String.class, String.class)
                .invoke(null, a[3], a[4], a[5], a[6]);
        paso("lista escrita", t);
        System.exit(0); // Minecraft deja hilos abiertos
    }

    private static void paso(String que, long desde) {
        System.err.printf("[extraer] %.1f s  %s%n", (System.nanoTime() - desde) / 1e9, que);
    }
}
