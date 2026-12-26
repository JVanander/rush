import horizon.capa.Puente;
import horizon.capa.PuenteFabric;

/** Uso: PruebaPantallaFabric minecraft nuestros mixins mods carpeta clase argumento */
public final class PruebaPantallaFabric {
    public static void main(String[] a) throws Exception {
        PuenteFabric.iniciar(a[0], a[1], a[2], a[3], a[4], true, "", "", 0, 0);
        PuenteFabric.arrancar();
        try { Puente.clase(a[5]).getMethod("correr", String.class).invoke(null, a[6]); }
        catch (java.lang.reflect.InvocationTargetException e) { e.getCause().printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
