package horizon.juego;

import horizon.capa.Puente;

import java.lang.reflect.InvocationTargetException;

/**
 * Arranca al árbitro de los bloques en su propio proceso: Java solo, sin Horizon.
 * Aquí no se puede nombrar ninguna clase de Minecraft, porque todavía no están cargadas.
 *
 * Uso: Juez guion.txt minecraft.jar prueba.jar [mod.jar;fabric-api.jar carpeta]
 */
public final class Juez {
    private Juez() { }

    public static void main(String[] a) throws Exception {
        try {
            if (a.length > 3) {
                Class<?> f = Class.forName("horizon.capa.PuenteFabric"), s = String.class;
                f.getMethod("iniciar", s, s, s, s, s, boolean.class, s, s, long.class, long.class)
                        .invoke(null, a[1], a[2], "azar.mixins.json;capa.mixins.json", a[3], a[4], true, "", "", 0L, 0L);
                f.getMethod("arrancar").invoke(null);
            } else Puente.iniciar(a[1] + ";" + a[2], "azar.mixins.json;capa.mixins.json", "", "", 0, 0);
            Puente.clase("horizon.juego.Repetidor").getMethod("repetir", String.class).invoke(null, a[0]);
        } catch (InvocationTargetException e) {
            e.getCause().printStackTrace();
            System.exit(1); // el servidor de Minecraft deja hilos abiertos
        }
        System.exit(0);
    }
}
