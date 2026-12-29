package horizon.pantalla;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.util.ArrayList;
import java.util.List;

/**
 * La pantalla que se abre detrás de la de Horizon, sin abrir el juego: lo que los mods dibujan encima
 * y lo que piden al hacer clic. Comprueba ClientSort en un cofre y en la mochila. La pantalla de comercio solo se abre, para ver que no falle:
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

        // La mochila no trae nombre de menú. Tiene lo que las otras no: el retrato de quien juega, y pregunta en cada tic si está en creativo.
        String[] mochila = new String[46];
        java.util.Arrays.fill(mochila, "");
        mochila[9] = "minecraft:bread 3";
        mochila[36] = "minecraft:stone 5";
        // Un tic que falla no corta el dibujo, solo se anota: por eso se mira lo que anotó.
        var anotado = new java.io.ByteArrayOutputStream();
        var antes = System.err;
        String dentro;
        System.setErr(new java.io.PrintStream(anotado, true));
        try {
            dibujar("", "Crafting", String.join("\n", mochila), 0, 0);
            Thread.sleep(60); // un tic dura 50 ms
            dentro = dibujar("", "Crafting", String.join("\n", mochila), 0, 0);
        } finally { System.setErr(antes); }
        System.out.println("mochila:\n" + recorte(dentro) + "\n" + anotado);
        ver("la mochila corre sus tics sin fallar", !anotado.toString().contains("falló"));
        ver("la mochila se dibuja entera, con los botones de los mods", !botones().isEmpty() && !dentro.isEmpty());
        ver("y sigue siendo la mochila, con lo que tenía", pantalla() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen && total() == 8);
        Espejo.cerrar();

        // La primera opción de la mesa de encantar: es del juego, así que el clic tiene que seguir hasta Horizon.
        String[] mesa = new String[38];
        java.util.Arrays.fill(mesa, "");
        mesa[0] = "minecraft:iron_pickaxe 1";
        mesa[1] = "minecraft:lapis_lazuli 3";
        dibujar("minecraft:enchantment", "Enchant", String.join("\n", mesa), 0, 0);
        List<AbstractWidget> encima = botones();
        for (AbstractWidget b : encima) System.out.println("en la mesa de encantar: " + b.getClass().getName() + " " + b.getX() + "," + b.getY() + " " + b.getWidth() + "x" + b.getHeight());
        boolean quitado = Espejo.clic(X + 114, Y + 24, 0, 0);
        String movio = Espejo.clics();
        System.out.println("clic en la primera opción: quitado " + quitado + ", movió «" + movio + "»");
        ver("elegir un encantamiento le llega a Horizon", !quitado && movio.isEmpty());
        Espejo.cerrar();

        // Las demás ventanas del juego, con sus casillas vacías: ninguna puede fallar al abrirse ni al dibujarse, aunque ningún mod la cambie.
        List<String> mal = new ArrayList<>();
        int cuantas = 0;
        for (var id : net.minecraft.core.registries.BuiltInRegistries.MENU.keySet()) {
            if (!id.getNamespace().equals("minecraft")) continue;
            cuantas++;
            anotado.reset();
            System.setErr(new java.io.PrintStream(anotado, true));
            try {
                dibujar(id.toString(), "Prueba", "", 0, 0);
                Thread.sleep(60);
                dibujar(id.toString(), "Prueba", "", X + 88, Y + 40);
                // En esta prueba todo lo que agregan los mods es de una clase suya: si sale una del juego, es que rush se la quitaría a Horizon.
                for (AbstractWidget b : botones()) if (b.getClass().getName().startsWith("net.minecraft.")) mal.add(id.getPath() + ": rush cree que es de un mod " + b.getClass().getName());
                if (anotado.toString().contains("[rush]")) mal.add(id.getPath() + ": " + anotado.toString().lines().filter(l -> l.contains("[rush]")).findFirst().orElse(""));
            } catch (Exception | LinkageError e) { mal.add(id.getPath() + ": " + e); }
            finally { System.setErr(antes); Espejo.cerrar(); }
        }
        mal.forEach(System.out::println);
        ver("las " + cuantas + " ventanas de Minecraft se abren, se dibujan sin fallar y conservan sus botones", cuantas > 20 && mal.isEmpty());

        ver("al abrir la pantalla de un bloque, otro hilo no le cambia el mundo al cliente", aSolas());

        System.out.println(fallos + " fallos");
        if (fallos > 0) System.exit(1);
    }

    /**
     * El hilo que avanza el cliente pone el mundo un momento y lo quita. Si lo hace mientras otro hilo arma la pantalla
     * de un bloque, un mod puede ver que hay mundo y quedarse sin él antes de usarlo. Aquí, con la pantalla a medio
     * armar, el tic intenta entrar: tiene que esperar a que la pantalla esté lista.
     */
    private static boolean aSolas() throws Exception {
        var armando = new java.util.concurrent.atomic.AtomicReference<Thread>(Thread.currentThread());
        var entro = new java.util.concurrent.CountDownLatch(1);
        var seMetio = new java.util.concurrent.atomic.AtomicBoolean();
        Thread tic = new Thread(() -> {
            synchronized (horizon.juego.Prediccion.class) { ClienteMudo.enElMundo(() -> { entro.countDown(); return null; }); }
        }, "tic del cliente");
        // El aviso «antes de armar una pantalla» de Fabric API. Va por su nombre: al compilar esta prueba no se tiene a mano.
        Class<?> avisos = Class.forName("net.fabricmc.fabric.api.client.screen.v1.ScreenEvents"), aviso = Class.forName(avisos.getName() + "$BeforeInit");
        Object oyente = java.lang.reflect.Proxy.newProxyInstance(aviso.getClassLoader(), new Class<?>[]{aviso}, (yo, metodo, args) -> {
            if (!metodo.getName().equals("beforeInit") || !armando.compareAndSet(Thread.currentThread(), null)) return null; // solo la primera
            tic.start();
            seMetio.set(entro.await(1, java.util.concurrent.TimeUnit.SECONDS));
            return null;
        });
        Object evento = avisos.getField("BEFORE_INIT").get(null);
        Class.forName("net.fabricmc.fabric.api.event.Event").getMethod("register", Object.class).invoke(evento, oyente);
        boolean armada = Pantallas.forma("minecraft:furnace").length > 0;
        boolean despues = entro.await(10, java.util.concurrent.TimeUnit.SECONDS); // y al terminar, el tic sigue: no quedaron trabados
        System.out.println("dos hilos: se armó " + armada + ", el tic se metió en medio " + seMetio + ", y siguió después " + despues);
        return armada && armando.get() == null && !seMetio.get() && despues;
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
