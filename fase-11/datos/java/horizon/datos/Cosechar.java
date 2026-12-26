package horizon.datos;

import horizon.capa.Puente;
import horizon.capa.PuenteFabric;

/** Arranca Minecraft con los mods, sin ventana ni mundo, y le pide a {@link Cosecha} lo que cambian por código. */
public final class Cosechar {
    /** a = jar de Minecraft, jar nuestro, mods separados por ';', carpeta de juego temporal, jars que se revisan (también con ';'), salida */
    public static void main(String[] a) throws Exception {
        PuenteFabric.iniciar(a[0], a[1], "", a[2], a[3], false, "", "", 0, 0);
        PuenteFabric.arrancar();
        Puente.clase("horizon.datos.Cosecha").getMethod("escribir", String.class, String.class, String.class)
                .invoke(null, a[3], a[4], a[5]);
        System.exit(0); // Minecraft deja hilos abiertos
    }
}
