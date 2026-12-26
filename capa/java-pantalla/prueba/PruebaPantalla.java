import horizon.capa.Puente;

/** Uso: PruebaPantalla jars mixins clase argumento. Igual que el Árbitro: aquí todavía no hay clases de Minecraft. */
public final class PruebaPantalla {
    public static void main(String[] a) throws Exception {
        Puente.iniciar(a[0], a[1], "", "", 0, 0);
        try { Puente.clase(a[2]).getMethod("correr", String.class).invoke(null, a[3]); }
        catch (java.lang.reflect.InvocationTargetException e) { e.getCause().printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
