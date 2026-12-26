package horizon.pantalla;

import horizon.capa.Injertos;
import horizon.juego.Cliente;
import horizon.juego.JugadorCliente;
import horizon.juego.Vista;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lo que se ve encima del juego: la vida, la comida, la mira, los avisos. Lo pinta Horizon, y los
 * mods le agregan cosas de dos maneras.
 *
 * Las barras (vida, armadura, comida y aire) son un solo método de Minecraft que solo mira al jugador.
 * Si un mod lo tocó, corre aquí entero, con los cambios del mod, y Horizon pinta eso en vez de lo suyo.
 * Así da igual si el mod agrega, quita o mueve.
 *
 * De lo demás corre solo lo del mod: lo que va antes y lo que va después de cada parte. Lo de en medio
 * lo pone Horizon, a menos que el mod haya dicho que no.
 *
 * Rust pregunta una vez por tic, desde mod/rush/src/tablero.rs, y mientras tanto repite lo que ya sabe.
 */
public final class Tablero {
    private Tablero() { }

    /**
     * Una parte de la pantalla: el método de Minecraft que la dibuja y cómo la llama Fabric API. El lugar
     * en esta lista es el que usa Rust (CAPAS en tablero.rs): el orden en que las dibuja Horizon.
     */
    private record Capa(String metodo, String... fabric) { }
    private static final List<Capa> CAPAS = List.of(
            new Capa("extractCameraOverlays", "misc_overlays"), // debajo de todo; Horizon no avisa cuando la dibuja
            new Capa("extractCrosshair", "crosshair"),
            new Capa("extractItemHotbar", "hotbar"),
            new Capa("extractEffects", "mob_effects"),
            new Capa("extractBossOverlay", "boss_bar"),
            new Capa("extractVehicleHealth", "mount_health"),
            new Capa(null), // las barras: van aparte
            new Capa(null, "info_bar", "experience_level", "info_bar_foreground"),
            new Capa("extractSelectedItemName", "held_item_tooltip"),
            new Capa(null, "spectator_menu", "spectator_tooltip"),
            new Capa("extractSleepOverlay", "sleep"),
            new Capa("extractOverlayMessage", "overlay_message"),
            new Capa("extractTitle", "title_and_subtitle"),
            new Capa("extractScoreboardSidebar", "scoreboard"),
            new Capa("extractSubtitleOverlay", "subtitles"),
            new Capa("extractChat", "chat"),
            new Capa(null, "player_list"),
            new Capa("extractDemoOverlay", "demo_timer")); // encima de todo
    private static final int ULTIMA = CAPAS.size() - 1;
    private static final String TODO = "extractRenderState";

    private static final List<String> BARRAS = List.of("extractPlayerHealth", "extractArmor", "extractHearts", "extractHeart", "extractFood", "extractAirBubbles");
    private static final List<String> BARRAS_FABRIC = List.of("armor_bar", "health_bar", "food_bar", "air_bar");

    // ---- Qué hay que preguntar ----

    /** 1 si algún mod cambia las barras, 2 si dibuja en otra parte. Lo pide Rust cuando los mods ya arrancaron. */
    public static int cuales() {
        synchronized (Vista.CANDADO) {
            boolean barras = BARRAS.stream().anyMatch(m -> Injertos.cambiado(Injertos.HUD, m)) || BARRAS_FABRIC.stream().anyMatch(id -> tocada(capasDeFabric(id)));
            for (Capa c : CAPAS) if (hay(c)) conMods.add(c);
            return (barras ? 1 : 0) | (conMods.isEmpty() && !Injertos.hay(Injertos.HUD, TODO) ? 0 : 2);
        }
    }
    private static final List<Capa> conMods = new ArrayList<>();
    private static boolean hay(Capa c) {
        if (c.metodo != null && Injertos.hay(Injertos.HUD, c.metodo)) return true;
        for (String id : c.fabric) if (tocada(capasDeFabric(id))) return true;
        return false;
    }

    /** ¿Algún mod hace algo ahí en cada tic del cliente? */
    public static boolean hayTic() { return Injertos.hay(Injertos.HUD, "tick"); }
    public static void tic() { Injertos.correr(() -> ClienteMudo.solo().gui.hud, Injertos.HUD, "tick"); }

    // ---- Las barras ----

    /**
     * La vida, la armadura, la comida y el aire, como las dibuja Minecraft con sus mods.
     * Lo que sigue al tic es lo que sabe Horizon del jugador; "como" lo explica {@link JugadorCliente#seVe}.
     * Null si no se pudo: entonces quedan las de Horizon.
     */
    public static byte[] barras(int ancho, int alto, int escala, int tic, float vida, float maxima, float absorbe, int armadura, int comida, float saturacion, int aire, int monta, int como) {
        synchronized (Vista.CANDADO) {
            Apuntador a = empezar(ancho, alto, escala);
            return Cliente.prestado(() -> {
                JugadorCliente j = Cliente.quien();
                j.seVe(vida, maxima, absorbe, armadura, comida, saturacion, aire, monta, como);
                try {
                    Hud h = ClienteMudo.solo().gui.hud;
                    Fuerza.numero(Hud.class, "tickCount", h, tic);
                    LATIDO.invoke(h); // cuándo parpadean los corazones
                    SALUD.invoke(h, a);
                    fallos.remove("las barras");
                    return a.listo();
                } catch (InvocationTargetException x) {
                    fallo("las barras", x.getCause());
                } catch (IllegalAccessException x) {
                    throw new IllegalStateException(x);
                } finally { j.seVioYa(); }
                return null;
            });
        }
    }
    private static final Method LATIDO = metodo("tickPlayerHealth"), SALUD = metodo("extractPlayerHealth", GuiGraphicsExtractor.class);
    private static Method metodo(String nombre, Class<?>... con) {
        try { Method m = Hud.class.getDeclaredMethod(nombre, con); m.setAccessible(true); return m; }
        catch (NoSuchMethodException x) { throw new IllegalStateException(x); }
    }

    private static Apuntador empezar(int ancho, int alto, int escala) {
        Thread.currentThread().setContextClassLoader(Tablero.class.getClassLoader());
        ClienteMudo.ventana(ancho, alto, escala);
        return Apuntador.suelto(ClienteMudo.solo(), ancho, alto);
    }

    // ---- Las demás partes ----

    /**
     * Lo que dibujan los mods. Primero, qué partes de Horizon taparon: un bit por cada una. Después, por cada
     * grupo de trazos, su turno y los bytes. El turno es dos veces el lugar de la parte en la lista, más uno si van después.
     */
    public static byte[] capas(int ancho, int alto, int escala) {
        synchronized (Vista.CANDADO) {
            Apuntador a = empezar(ancho, alto, escala);
            return Cliente.prestado(() -> {
                Apunte r = new Apunte();
                int[] tapadas = {0};
                Apunte antes = new Apunte(), despues = new Apunte();
                boolean[] sigue = {false};
                a.anotar(antes);
                Injertos.correr(() -> ClienteMudo.solo().gui.hud, Injertos.HUD, TODO, null, () -> { sigue[0] = true; a.anotar(despues); }, a);
                r.grupo(0, antes);
                for (Capa c : conMods) tapadas[0] |= capa(r, a, c);
                r.grupo(2 * ULTIMA + 1, despues);
                return new Apunte().n(sigue[0] ? tapadas[0] : -1).bytes(r.listo()).listo();
            });
        }
    }

    /** Una parte: devuelve su bit si un mod la tapó. */
    private static int capa(Apunte r, Apuntador a, Capa c) {
        int lugar = CAPAS.indexOf(c);
        Apunte antes = new Apunte(), despues = new Apunte();
        a.anotar(antes);
        boolean[] sigue = {false};
        Runnable horizon = () -> { sigue[0] = true; a.anotar(despues); };
        Runnable minecraft = c.metodo == null ? horizon : () -> Injertos.correr(() -> ClienteMudo.solo().gui.hud, Injertos.HUD, c.metodo, null, horizon, a);
        boolean fabric = false;
        for (String id : c.fabric) {
            var capas = capasDeFabric(id);
            if (!tocada(capas)) { if (c.fabric.length > 1) horizon.run(); continue; }
            fabric = true;
            for (Object capa : capas) if (!elemento(capa, id, a, minecraft)) sigue[0] = true; // que uno roto no esconda lo de Horizon
        }
        if (!fabric) minecraft.run();
        r.grupo(2 * lugar, antes).grupo(2 * lugar + 1, despues);
        return sigue[0] ? 0 : 1 << lugar;
    }

    // ---- Lo que los mods anotan en HudElementRegistry, de Fabric API ----

    private static final String FABRIC = "net.fabricmc.fabric.";

    /** Los elementos que van en ese lugar, en orden; uno es el de Minecraft. Ninguno si no está Fabric API. */
    private static List<?> capasDeFabric(String id) {
        Object raiz = RAICES.get(Identifier.withDefaultNamespace(id));
        if (raiz == null) return List.of();
        try {
            Method m = raiz.getClass().getMethod("layers");
            m.setAccessible(true);
            return (List<?>) m.invoke(raiz);
        } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
    }
    private static final Map<Object, Object> RAICES = new HashMap<>(); // Fabric los busca por identidad, no por nombre
    private static Class<?> elemento;
    private static Method elementoDe, quitado, dibujar, avanzar;
    static {
        try {
            Class<?> capa = Class.forName(FABRIC + "impl.client.rendering.hud.HudLayer");
            elemento = Class.forName(FABRIC + "api.client.rendering.v1.hud.HudElement");
            elementoDe = capa.getMethod("element", elemento);
            quitado = capa.getMethod("isRemoved");
            dibujar = elemento.getMethod(TODO, GuiGraphicsExtractor.class);
            avanzar = elemento.getMethod("update", DeltaTracker.class);
            RAICES.putAll((Map<?, ?>) Class.forName(FABRIC + "impl.client.rendering.hud.HudElementRegistryImpl").getField("ROOT_ELEMENTS").get(null));
        } catch (ClassNotFoundException x) { // sin Fabric API nadie anotó nada
        } catch (ReflectiveOperationException x) { System.err.println("[rush] esta versión de Fabric API guarda de otra manera lo que los mods dibujan sobre el juego: " + x); }
    }

    /** Hace de elemento de Minecraft: cuando le toca, corre eso. */
    private static Object deMinecraft(Runnable r) {
        return Proxy.newProxyInstance(Tablero.class.getClassLoader(), new Class<?>[] {elemento}, (yo, m, con) -> switch (m.getName()) {
            case TODO -> { r.run(); yield null; }
            case "equals" -> yo == con[0];
            case "hashCode" -> System.identityHashCode(yo);
            case "toString" -> "lo de Minecraft";
            default -> null;
        });
    }

    /** ¿Hay algo más que lo de Minecraft, o lo quitaron? */
    private static boolean tocada(List<?> capas) {
        if (capas.isEmpty()) return false;
        Object nada = deMinecraft(() -> { });
        try {
            for (Object c : capas) if ((boolean) quitado.invoke(c) || elementoDe.invoke(c, nada) != nada) return true;
            return false;
        } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
    }

    private static boolean elemento(Object capa, String id, Apuntador a, Runnable minecraft) {
        String nombre = "lo que un mod dibuja junto a " + id;
        try {
            if ((boolean) quitado.invoke(capa)) return true;
            Object e = elementoDe.invoke(capa, deMinecraft(minecraft));
            nombre = e.getClass().getName();
            avanzar.invoke(e, ClienteMudo.solo().getDeltaTracker());
            dibujar.invoke(e, a);
            fallos.remove(nombre);
            return true;
        } catch (InvocationTargetException x) {
            fallo(nombre, x.getCause());
        } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
        return false;
    }

    private static final Map<String, String> fallos = new HashMap<>();
    /** Se intenta cada vez, pero se dice una sola. */
    private static void fallo(String que, Throwable t) {
        String dice = t + Injertos.donde(t);
        if (!dice.equals(fallos.put(que, dice))) System.err.println("[rush] no se pudo dibujar " + que + " sobre el juego: " + dice);
    }
}
