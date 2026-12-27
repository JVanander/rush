package horizon.prueba;

import horizon.capa.Puente;

import java.lang.reflect.InvocationTargetException;

/**
 * Arranca al árbitro en su propio proceso: Java solo, sin Rust. Aquí no se puede
 * nombrar ninguna clase de Minecraft, porque todavía no están cargadas.
 *
 * Uso: Arbitro minecraft.jar;prueba.jar;mod.jar configsDeMixin guion.txt [medir]
 *      Arbitro minecraft.jar;prueba.jar configsDeMixin guion.txt mod.jar;fabric-api.jar carpeta     con mods de Fabric
 */
public final class Arbitro {
    private Arbitro() { }

    public static void main(String[] a) throws Exception {
        // Con la tabla vacía el cargador no toca ninguna clase: solo aplica los mods.
        boolean fabric = a.length > 4, medir = a.length == 4; // con un cuarto argumento solo mide
        if (fabric) {
            Class<?> f = Class.forName("horizon.capa.PuenteFabric"), s = String.class;
            String[] jars = a[0].split(";", 2);
            f.getMethod("iniciar", s, s, s, s, s, boolean.class, s, s, long.class, long.class).invoke(null, jars[0], jars[1], a[1], a[3], a[4], true, "", "", 0L, 0L);
            f.getMethod("arrancar").invoke(null);
        } else Puente.iniciar(a[0], a[1], "", "", 0, 0);
        try {
            Puente.clase("horizon.prueba.ServidorPuro").getMethod(medir ? "medir" : "repetir", String.class).invoke(null, a[2]);
        } catch (InvocationTargetException e) {
            e.getCause().printStackTrace(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true)); // Minecraft pasa System.err por su registro, y al salir se pierde
            System.exit(1); // el servidor de Minecraft deja hilos abiertos
        }
        System.exit(0);
    }
}
