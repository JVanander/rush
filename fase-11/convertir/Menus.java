import horizon.capa.Puente;
import horizon.capa.PuenteFabric;
import java.nio.file.Files;
import java.nio.file.Path;

/** Lo corre menus.sh. Uso: Menus minecraft nuestros mods carpeta menus.txt lanzables.txt carteles.txt comandos.txt */
public final class Menus {
    public static void main(String[] a) throws Exception {
        PuenteFabric.iniciar(a[0], a[1], "azar.mixins.json;capa.mixins.json", a[2], a[3], true, "", "", 0, 0);
        PuenteFabric.arrancar();
        Class<?> p = Puente.clase("horizon.pantalla.Pantallas");
        p.getMethod("conectar", String.class).invoke(null, System.getenv("CARPETA_MUNDO"));
        Files.writeString(Path.of(a[4]), (String) p.getMethod("menus").invoke(null));
        Files.writeString(Path.of(a[5]), (String) Puente.clase("horizon.juego.Huespedes").getMethod("lanzables").invoke(null));
        Files.writeString(Path.of(a[6]), (String) p.getMethod("carteles").invoke(null));
        Files.writeString(Path.of(a[7]), p.getMethod("comandos").invoke(null) + "\n" + Puente.clase("horizon.juego.Bloques").getMethod("conTurno").invoke(null) + "\n" + Puente.clase("horizon.juego.Turnos").getMethod("especies").invoke(null)
                + "\n" + Puente.clase("horizon.juego.Bloques").getMethod("cambiados").invoke(null));
        System.exit(0); // el servidor de Minecraft deja hilos abiertos
    }
}
