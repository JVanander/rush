package horizon.pantalla;

import horizon.juego.Cliente;
import horizon.juego.Prediccion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.Set;

/**
 * Las pantallas del juego las dibuja Horizon, así que lo que un mod les agrega no aparece solo.
 * Aquí se abre la misma pantalla de Java, con los mismos ítems, detrás de la de Horizon: la clase
 * original corre con todo lo que los mods le metieron, y de lo que dibuja se pasa solo lo de ellos.
 * Los clics sobre lo que agregó un mod le llegan a esa pantalla, y lo que ella mueve se repite en
 * Horizon.
 *
 * Todo corre con el candado del cliente.
 */
public final class Espejo {
    private Espejo() { }

    private static final int PANEL = 0xFFC6C6C6; // el gris de las ventanas del juego, para tapar un título que un mod cambió

    private static String cual = "";
    private static AbstractContainerScreen<?> pantalla;
    private static ClienteMudo.JugadorLocal jugador;
    private static final List<String> clics = new ArrayList<>();
    private static long ultimoTic;
    private static String anunciado = "";

    static boolean es(Player p) { return jugador != null && p == jugador; }

    /** Cómo está un menú: para saber si un clic movió algo. */
    static List<String> como(AbstractContainerMenu m) {
        List<String> r = new ArrayList<>();
        for (Slot s : m.slots) r.add(Pantallas.texto(s.getItem()));
        r.add(Pantallas.texto(m.getCarried()));
        return r;
    }

    private record Pedido(int menu, int casilla, int tecla, ContainerInput que) { }
    private static final Queue<Pedido> pedidos = new ConcurrentLinkedQueue<>(); // los clics que todavía no se hicieron

    static void pedir(int menu, int casilla, int tecla, ContainerInput que) { pedidos.add(new Pedido(menu, casilla, tecla, que)); }

    /** Hace los clics pedidos, en orden. Con el turno del juego tomado. */
    static void atender() {
        for (Pedido c; (c = pedidos.poll()) != null; ) {
            if (pantalla == null || pantalla.getMenu().containerId != c.menu()) continue; // era de otra pantalla
            List<String> antes = como(jugador.containerMenu);
            ((ClienteMudo.ModoMudo) ClienteMudo.solo().gameMode).hacer(c.menu(), c.casilla(), c.tecla(), c.que(), jugador);
            if (!antes.equals(como(jugador.containerMenu))) clics.add(c.casilla() + " " + c.tecla() + " " + c.que().name());
        }
    }

    /** Lo que un mod pidió desde otro hilo. */
    private static void ponerseAlDia() {
        if (!pedidos.isEmpty() && pantalla != null) ClienteMudo.enElMundo(() -> { usar(); sinServidor(() -> { atender(); return null; }); return null; });
    }

    /**
     * Un cuadro. Las medidas son las de la ventana de Horizon, en sus cuadritos.
     *
     * @param menu     "minecraft:generic_9x3"… o vacío para la mochila del jugador
     * @param casillas lo que hay en cada casilla del menú, "objeto cantidad" por línea
     * @param llevado  lo que se lleva en el ratón
     * @return lo que dibujaron los mods, contado desde la esquina de arriba de la ventana
     */
    public static byte[] cuadro(String menu, String titulo, int izquierda, int arriba, int ancho, int alto, String casillas, String llevado, int rx, int ry) {
        synchronized (Prediccion.class) {
            ClienteMudo.ventana(ancho, alto, 1);
            ponerseAlDia();
            return ClienteMudo.enElMundo(() -> {
                String clave = menu + ' ' + ancho + 'x' + alto;
                if (!clave.equals(cual)) {
                    cerrarYa();
                    cual = clave; // aunque falle, para no reintentar en cada cuadro
                    abrir(menu, titulo, ancho, alto);
                }
                if (pantalla == null) return new byte[0];
                usar();
                llenar(casillas, llevado);
                Fuerza.numero(AbstractContainerScreen.class, "leftPos", pantalla, izquierda);
                Fuerza.numero(AbstractContainerScreen.class, "topPos", pantalla, arriba);
                raton(rx, ry);
                return dibujar(titulo, izquierda, arriba, ancho, alto, rx, ry);
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static void abrir(String menu, String titulo, int ancho, int alto) {
        // El control de las pruebas: sin la pantalla de Java, los mods no cambian ninguna y fase-22/pantallas falla.
        if (System.getenv("RUSH_SIN_PANTALLAS") != null) return;
        Minecraft mc = ClienteMudo.solo();
        ClienteMudo.JugadorLocal j = Fuerza.hueco(ClienteMudo.JugadorLocal.class);
        j.verdadero = Cliente.quien();
        // Es el mismo jugador, con otra mochila y otros menús: lo que le pregunten un dibujo, un globo o un mod, lo sabe.
        if (j.verdadero instanceof net.minecraft.client.player.LocalPlayer l) Fuerza.heredar(net.minecraft.client.player.LocalPlayer.class, l, j);
        j.recetas = new net.minecraft.client.ClientRecipeBook();
        Abilities puede = new Abilities();
        if (j.verdadero != null) puede.apply(j.verdadero.getAbilities().pack());
        // Con la mochila de creativo abierta, Horizon no pasa por aquí. Si alguien cambia de modo con esta abierta, Minecraft querría poner la otra él mismo.
        if (menu.isEmpty()) puede.instabuild = false;
        Fuerza.poner(Player.class, "abilities", j, puede);
        j.conEfectos();
        EntityEquipment puesto = new EntityEquipment();
        j.mochila = new Inventory(j, puesto);
        Fuerza.poner(net.minecraft.world.entity.LivingEntity.class, "equipment", j, puesto);
        Fuerza.poner(net.minecraft.client.player.LocalPlayer.class, "connection", j, Prediccion.conexion());
        InventoryMenu propio = new InventoryMenu(j.mochila, false, j);
        Fuerza.poner(Player.class, "inventoryMenu", j, propio);
        jugador = j;
        mc.player = j;
        try {
            Screen s;
            if (menu.isEmpty()) {
                j.containerMenu = propio;
                s = new InventoryScreen(j);
            } else {
                MenuType<?> t = BuiltInRegistries.MENU.getValue(Identifier.parse(menu));
                AbstractContainerMenu m = t.create(1, j.mochila);
                j.containerMenu = m;
                var k = MenuScreens.class.getDeclaredMethod("getConstructor", MenuType.class);
                k.setAccessible(true);
                var fabrica = (MenuScreens.ScreenConstructor<AbstractContainerMenu, ?>) k.invoke(null, t);
                s = fabrica.create(m, j.mochila, Component.literal(titulo));
            }
            Screen abierta = sinServidor(() -> poner(s, ancho, alto));
            if (abierta instanceof AbstractContainerScreen<?> c) pantalla = c;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            System.err.println("[rush] los mods no pueden cambiar la pantalla " + (menu.isEmpty() ? "de la mochila" : menu) + ": " + e);
            e.printStackTrace();
        }
    }

    /** Gui.setScreen no se puede llamar aquí: le cambia el título a una ventana que no hay. Se pone y se arma, como hace él. */
    private static Screen poner(Screen s, int ancho, int alto) {
        ClienteMudo.mostrar(s);
        s.init(ancho, alto);
        return s;
    }

    /**
     * Los mods del servidor no ven lo que hay en los cofres de Horizon. Para la pantalla es como jugar
     * en un servidor sin ellos: así un mod que ordena lo hace con clics, que sí llegan.
     */
    private static <T> T sinServidor(java.util.function.Supplier<T> f) {
        Set<Identifier> canales = null, antes = null;
        try {
            Object a = Class.forName("net.fabricmc.fabric.impl.networking.client.ClientNetworkingImpl", true, Espejo.class.getClassLoader())
                    .getMethod("getClientPlayAddon").invoke(null);
            if (a != null) {
                canales = Fuerza.leer(Class.forName("net.fabricmc.fabric.impl.networking.AbstractChanneledNetworkAddon", true, a.getClass().getClassLoader()), "sendableChannels", a);
                antes = Set.copyOf(canales);
                canales.clear();
            }
        } catch (ClassNotFoundException sinFabricApi) { }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        try { return f.get(); } finally { if (canales != null) canales.addAll(antes); }
    }

    private static void usar() {
        Minecraft mc = ClienteMudo.solo();
        mc.player = jugador;
        ClienteMudo.mostrar(pantalla);
    }

    private static void llenar(String casillas, String llevado) {
        if (!clics.isEmpty()) return; // Horizon todavía no repite lo último: la copia va adelante
        AbstractContainerMenu m = pantalla.getMenu();
        String[] l = casillas.split("\n", -1);
        for (int i = 0; i < Math.min(l.length, m.slots.size()); i++) {
            Slot s = m.slots.get(i);
            if (!Pantallas.texto(s.getItem()).equals(l[i])) s.set(Pantallas.pila(l[i]));
        }
        if (!Pantallas.texto(m.getCarried()).equals(llevado)) m.setCarried(Pantallas.pila(llevado));
    }

    private static void raton(int x, int y) { ClienteMudo.raton.x = x; ClienteMudo.raton.y = y; }

    /** Los botones y demás que puso un mod: ni los de la propia pantalla del juego, ni el del libro de recetas. */
    private static List<Renderable> agregados() {
        List<Renderable> r = new ArrayList<>();
        for (Object o : Fuerza.<List<?>>leer(Screen.class, "renderables", pantalla)) {
            if (!delJuego(o)) r.add((Renderable) o);
        }
        return r;
    }

    /**
     * Si es de la ventana del juego. Las piezas que usa cualquiera, como un botón, pueden ser de un mod.
     * Una lista que se desliza es del juego si todo lo que tiene adentro lo es: así son las opciones de
     * la mesa de encantar, el telar y el cortapiedras.
     */
    private static boolean delJuego(Object o) {
        Class<?> c = o.getClass();
        if (c.getName().startsWith("net.minecraft.client.gui.screens.") || c.getName().startsWith("net.minecraft.client.gui.components.inventory.")) return true;
        if (c == ImageButton.class) return pantalla instanceof InventoryScreen;
        if (c == net.minecraft.client.gui.components.EditBox.class) return pantalla instanceof net.minecraft.client.gui.screens.inventory.AnvilScreen;
        return c.getName().startsWith("net.minecraft.") && o instanceof net.minecraft.client.gui.components.events.ContainerEventHandler k && k.children().stream().allMatch(Espejo::delJuego);
    }

    private static byte[] dibujar(String titulo, int izquierda, int arriba, int ancho, int alto, int rx, int ry) {
        tic();
        Minecraft mc = ClienteMudo.solo();
        Apuntador a = Apuntador.suelto(mc, ancho, alto);
        Class<?> g = net.minecraft.client.gui.GuiGraphicsExtractor.class;
        Fuerza.numero(g, "mouseX", a, rx);
        Fuerza.numero(g, "mouseY", a, ry);
        List<Renderable> suyos = agregados();
        // La pantalla entera, anotando solo lo que venga de un mod. Sus botones van aparte: varios son de una clase del juego.
        List<Object> todos = Fuerza.leer(Screen.class, "renderables", pantalla);
        List<Object> estaban = new ArrayList<>(todos);
        todos.removeAll(suyos);
        a.soloMods = true;
        try {
            pantalla.extractBackground(a);
            pantalla.extractRenderState(a);
        } finally { todos.clear(); todos.addAll(estaban); }
        titulos(a, titulo, izquierda, arriba);
        a.soloMods = false;
        for (Renderable w : suyos) w.extractRenderState(a);
        return a.listo();
    }

    /** Un mod puede cambiar el título: Horizon escribe el de siempre, así que se tapa y se escribe el nuevo. */
    private static void titulos(Apuntador a, String titulo, int izquierda, int arriba) {
        if (pantalla instanceof net.minecraft.client.gui.screens.inventory.BeaconScreen) return; // el faro no lleva título: lo primero que escribe es otra cosa
        Apuntador prueba = Apuntador.suelto(ClienteMudo.solo(), a.guiWidth(), a.guiHeight());
        prueba.letreros = new ArrayList<>();
        prueba.pose().translate(izquierda, arriba);
        try {
            var m = metodo(pantalla.getClass(), "extractLabels");
            m.invoke(pantalla, prueba);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        if (prueba.letreros.isEmpty()) return;
        var t = prueba.letreros.get(0); // el título es lo primero que se escribe
        if (t.texto().getString().equals(titulo)) return;
        var letra = ClienteMudo.solo().font;
        int x0, x1;
        if (pantalla instanceof net.minecraft.client.gui.screens.inventory.MerchantScreen) { // va centrado, a la derecha de las ofertas
            x0 = izquierda + 101;
            x1 = izquierda + 274;
        } else {
            x0 = t.x() - 1;
            x1 = t.x() + Math.max(letra.width(titulo), letra.width(t.texto())) + 1;
        }
        if (!t.texto().getString().equals(anunciado)) System.err.println("[rush] un mod cambió el título de la pantalla: " + (anunciado = t.texto().getString()));
        a.fill(x0, t.y() - 1, x1, t.y() + 9, PANEL);
        a.text(letra, t.texto(), t.x(), t.y(), t.color(), t.sombra());
    }

    private static java.lang.reflect.Method metodo(Class<?> c, String nombre) throws NoSuchMethodException {
        for (; c != null; c = c.getSuperclass()) {
            for (var m : c.getDeclaredMethods()) if (m.getName().equals(nombre) && m.getParameterCount() == 1) { m.setAccessible(true); return m; }
        }
        throw new NoSuchMethodException(nombre);
    }

    private static void tic() {
        long ahora = System.nanoTime();
        if (ahora - ultimoTic < 50_000_000) return;
        ultimoTic = ahora;
        try { pantalla.tick(); }
        catch (RuntimeException e) { System.err.println("[rush] " + pantalla.getClass().getName() + " falló en su tic: " + e); }
    }

    private static boolean sobreUnAgregado(int x, int y) {
        for (Renderable r : agregados()) if (r instanceof AbstractWidget w && w.isMouseOver(x, y)) return true;
        return false;
    }

    private static Slot casilla(int x, int y) {
        int px = x - Fuerza.<Integer>leer(AbstractContainerScreen.class, "leftPos", pantalla);
        int py = y - Fuerza.<Integer>leer(AbstractContainerScreen.class, "topPos", pantalla);
        for (Slot s : pantalla.getMenu().slots) if (px >= s.x - 1 && px < s.x + 17 && py >= s.y - 1 && py < s.y + 17) return s;
        return null;
    }

    /**
     * Un clic. Lo del juego (tomar y dejar ítems) lo hace Horizon; aquí llega lo que es de los mods.
     *
     * @return si el clic era de un mod, para que Horizon no haga nada más con él
     */
    public static boolean clic(int x, int y, int boton, int juntas) {
        synchronized (Prediccion.class) {
            if (pantalla == null) return false;
            return ClienteMudo.enElMundo(() -> {
                usar();
                raton(x, y);
                boolean agregado = sobreUnAgregado(x, y), enCasilla = casilla(x, y) != null;
                if (!agregado && enCasilla && boton < 2) return false; // el juego movería el ítem dos veces
                var e = new MouseButtonEvent(x, y, new MouseButtonInfo(boton(boton), juntas(juntas)));
                int antes = clics.size();
                sinServidor(() -> { pantalla.mouseClicked(e, false); pantalla.mouseReleased(e); return null; });
                return agregado || clics.size() > antes;
            });
        }
    }

    /** Horizon cuenta los botones como GLFW (0 izquierdo, 1 derecho, 2 medio); Minecraft 26, como SDL (1, 3, 2). */
    static int boton(int glfw) { return glfw == 0 ? 1 : glfw == 1 ? 3 : glfw == 2 ? 2 : glfw + 1; }

    /** Lo mismo con las teclas que van juntas: Mayúsculas, Control, Alt y la del sistema. */
    static int juntas(int glfw) { return (glfw & 1) | (glfw & 2) << 5 | (glfw & 4) << 6 | (glfw & 8) << 7; }

    /** El número de la letra que dice la tecla: "key.keyboard.s" es la 's'. Para las demás, el de la tecla. */
    private static int letra(String nombre, int tecla) {
        String n = nombre.substring(nombre.lastIndexOf('.') + 1);
        return n.length() == 1 ? n.charAt(0) : tecla;
    }

    /** @return si un mod movió algo con esa tecla */
    public static boolean tecla(String nombre, int juntas) {
        synchronized (Prediccion.class) {
            if (pantalla == null || nombre.matches("key\\.keyboard\\.([0-9]|q|f|e|escape)")) return false; // esas son del juego
            return ClienteMudo.enElMundo(() -> {
                usar();
                int n = com.mojang.blaze3d.platform.InputConstants.getKey(nombre).getValue();
                int antes = clics.size();
                sinServidor(() -> pantalla.keyPressed(new KeyEvent(n, letra(nombre, n), juntas(juntas), false)));
                return clics.size() > antes;
            });
        }
    }

    /** Los clics que pidió un mod desde la última vez: "casilla botón tipo" por línea. */
    public static String clics() {
        synchronized (Prediccion.class) {
            ponerseAlDia();
            String r = String.join("\n", clics);
            clics.clear();
            return r;
        }
    }

    public static void cerrar() {
        synchronized (Prediccion.class) {
            if (cual.isEmpty()) return;
            ClienteMudo.enElMundo(() -> { cerrarYa(); return null; });
        }
    }

    private static void cerrarYa() {
        pedidos.clear();
        if (pantalla != null) {
            usar();
            try { pantalla.removed(); }
            catch (RuntimeException e) { System.err.println("[rush] " + pantalla.getClass().getName() + " falló al cerrarse: " + e); }
            ClienteMudo.mostrar(null);
        }
        pantalla = null;
        jugador = null;
        cual = "";
        clics.clear();
    }
}
