package horizon.pantalla;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.util.ArrayList;
import java.util.List;

/**
 * La pantalla que se abre detrás de la de Horizon, sin abrir el juego: lo que los mods dibujan encima
 * y lo que piden al hacer clic. Comprueba ClientSort. La pantalla de comercio solo se abre, para ver que no falle:
 * el título que le pone un mod depende del aldeano y eso se ve jugando.
 */
public final class PruebaEspejo {
    private static final int ANCHO = 427, ALTO = 240, X = (ANCHO - 176) / 2, Y = (ALTO - 168) / 2;
    private static int fallos;

    public static void correr(String nada) throws Exception {
        Pantallas.conectar(System.getenv("CARPETA_MUNDO"));
        // Un cofre desordenado, con el mismo objeto repartido. Las 36 casillas del jugador van vacías.
        String[] casillas = new String[63];
        java.util.Arrays.fill(casillas, "");
        casillas[4] = "minecraft:stone 10";
        casillas[9] = "minecraft:apple 2";
        casillas[13] = "minecraft:diamond 3";
        casillas[22] = "minecraft:stone 7";
        casillas[26] = "minecraft:diamond 2";
        String cofre = String.join("\n", casillas);

        String sobre = dibujar("minecraft:generic_9x3", "Chest", cofre, 0, 0);
        System.out.println("cofre, lo que dibujan los mods:\n" + recorte(sobre));
        List<AbstractWidget> botones = botones();
        for (AbstractWidget b : botones) System.out.println("botón " + b.getClass().getSimpleName() + " " + b.getX() + "," + b.getY() + " " + b.getWidth() + "x" + b.getHeight() + " " + b.getMessage().getString());
        ver("los mods pusieron botones en el cofre", !botones.isEmpty() && !sobre.isEmpty());

        // El primer botón que mueva algo y deje el cofre en tres casillas es el de ordenar.
        boolean ordeno = false;
        for (AbstractWidget b : botones) {
            Espejo.cerrar();
            dibujar("minecraft:generic_9x3", "Chest", cofre, 0, 0);
            int x = b.getX() + b.getWidth() / 2, y = b.getY() + b.getHeight() / 2;
            boolean suyo = Espejo.clic(x, y, 0, 0);
            String clics = esperarClics();
            int quedan = ocupadas(), total = total();
            System.out.println("clic en " + x + "," + y + ": del mod " + suyo + ", " + clics.lines().count() + " clics, " + quedan + " casillas, " + total + " objetos");
            if (quedan == 3 && total == 24 && !clics.isEmpty()) { ordeno = true; break; }
        }
        ver("un botón juntó y ordenó el cofre con clics que Horizon puede repetir", ordeno);
        Espejo.cerrar();

        String[] comercio = new String[39];
        java.util.Arrays.fill(comercio, "");
        String trato = dibujar("minecraft:merchant", "Farmer", String.join("\n", comercio), 0, 0);
        System.out.println("comercio:\n" + recorte(trato));
        Espejo.cerrar();

        System.out.println(fallos + " fallos");
        if (fallos > 0) System.exit(1);
    }

    private static String dibujar(String menu, String titulo, String casillas, int rx, int ry) throws Exception {
        int izquierda = menu.endsWith("merchant") ? (ANCHO - 276) / 2 : X;
        return Leer.todo(Espejo.cuadro(menu, titulo, izquierda, Y, ANCHO, ALTO, casillas, "", rx, ry));
    }

    /** Un mod puede ir pidiendo clics de a uno desde un hilo suyo: se juntan como en cada tic del juego. */
    private static String esperarClics() throws InterruptedException {
        StringBuilder r = new StringBuilder();
        for (int i = 0, quieto = 0; i < 100 && quieto < 20; i++) {
            Thread.sleep(50);
            String mas = Espejo.clics();
            if (mas.isEmpty()) quieto++;
            else { r.append(mas).append('\n'); quieto = 0; }
        }
        return r.toString();
    }

    private static String recorte(String s) { return s.length() > 1500 ? s.substring(0, 1500) + "…" : s; }

    private static void ver(String que, boolean bien) {
        System.out.println((bien ? "  bien   " : "  FALLÓ  ") + que);
        if (!bien) fallos++;
    }

    private static AbstractContainerScreen<?> pantalla() throws Exception {
        var f = Espejo.class.getDeclaredField("pantalla");
        f.setAccessible(true);
        return (AbstractContainerScreen<?>) f.get(null);
    }

    private static List<AbstractWidget> botones() throws Exception {
        List<AbstractWidget> r = new ArrayList<>();
        var m = Espejo.class.getDeclaredMethod("agregados");
        m.setAccessible(true);
        if (pantalla() != null) for (Object o : (List<?>) m.invoke(null)) if (o instanceof AbstractWidget w) r.add(w);
        return r;
    }

    private static int ocupadas() throws Exception { return (int) pantalla().getMenu().slots.stream().limit(27).filter(s -> !s.getItem().isEmpty()).count(); }

    private static int total() throws Exception {
        return pantalla().getMenu().slots.stream().mapToInt(s -> s.getItem().getCount()).sum() + pantalla().getMenu().getCarried().getCount();
    }
}
