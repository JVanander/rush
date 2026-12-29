package horizon.pantalla;

import horizon.juego.Comandos;
import horizon.juego.NivelServidor;
import horizon.juego.ServidorVacio;
import horizon.juego.Sesion;
import net.minecraft.client.gui.screens.inventory.HangingSignEditScreen;
import net.minecraft.client.gui.screens.inventory.SignEditScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lo único que Rust llama para las pantallas (mod/rush/src/pantalla.rs). Las llamadas pueden
 * venir del hilo que dibuja y del que mueve el mundo; por eso todas usan el mismo candado.
 *
 * Los ítems van como texto, uno por casilla y separados por saltos de línea: "minecraft:carrot 5",
 * o una línea vacía si no hay nada.
 */
public final class Pantallas {
    private Pantallas() { }

    private static final BlockPos MESA = new BlockPos(0, 200, 0); // aquí se prueban bloques sin que nadie los abra

    private static MundoCliente mundo;
    private static final Map<String, AbstractContainerMenu> modelos = new HashMap<>();
    private static Pantalla abierta;
    private static String cual = "";
    private static String objetos = "";

    /** Se llama una vez, después de arrancar los mods. Si ya hay un servidor de Minecraft, se usa ese. */
    public static synchronized void conectar(MinecraftServer s) { mundo = new MundoCliente(s); }

    /** Dentro de Horizon: se usa el servidor que ya creó la capa, y así arranca en un momento. */
    public static synchronized void conectar() throws Exception {
        NivelServidor n = Fuerza.leer(Class.forName("horizon.prueba.ServidorRust"), "nivel", null);
        conectar(n.getServer());
    }

    /** Lo mismo cuando no hay nada más corriendo. La carpeta es temporal. */
    public static synchronized void conectar(String carpeta) throws Exception { conectar(ServidorVacio.crear(Path.of(carpeta))); }

    /** Los comandos y las teclas que agregan los mods. Ver Comandos.lista y Teclas.lista. */
    public static synchronized String comandos() {
        MinecraftServer s = mundo.nivel.getServer();
        return Comandos.lista(s) + '\n' + Sesion.comandos(s) + '\n' + Teclas.lista();
    }

    // ---- Lo que no depende de un bloque puesto en el mundo ----

    /** Un menú de ese bloque recién fabricado, para preguntarle cómo es; null si no abre ninguno. */
    static AbstractContainerMenu modelo(String bloque) {
        mundo.entrar();
        return modelos.computeIfAbsent(bloque, b -> {
            mundo.poner(MESA, b);
            try {
                MenuProvider m = mundo.quien(MESA);
                return m == null ? null : mundo.menu(m);
            } finally { mundo.poner(MESA, "minecraft:air"); }
        });
    }

    static List<Slot> casillas(AbstractContainerMenu m) { return m.slots.stream().filter(s -> !(s.container instanceof Inventory)).toList(); }

    /** Tamaño, lugar de la mochila y lugar de cada casilla; ver Pantalla.forma(). Vacío si ese bloque no tiene pantalla. */
    public static synchronized int[] forma(String bloque) {
        AbstractContainerMenu m = modelo(bloque);
        if (m == null) return new int[0];
        synchronized (CLIENTE) {
            Pantalla antes = abierta;
            int[] f = new Pantalla(m, mundo.jugador, mundo.nivel.getBlockState(MESA).getBlock().getName(), 427, 240).forma();
            if (antes != null) antes.mostrar(); // esa consulta no debe quitar la que está abierta
            return f;
        }
    }

    /** Cuántos de ese objeto acepta la casilla: 0 es que no lo deja poner. */
    public static synchronized int acepta(String bloque, int casilla, String objeto) {
        AbstractContainerMenu m = modelo(bloque);
        List<Slot> l = m == null ? List.of() : casillas(m);
        if (casilla >= l.size()) return 0;
        ItemStack s = pila(objeto);
        return l.get(casilla).mayPlace(s) ? l.get(casilla).getMaxStackSize(s) : 0;
    }

    /**
     * Shift + clic sobre un ítem de la mochila: a qué casillas va lo decide el mod.
     *
     * @param dentro lo que hay en las casillas del bloque
     * @param objeto lo que se mueve
     * @return cómo quedan las casillas, y en la última línea lo que sobró
     */
    public static synchronized String guardar(String bloque, String dentro, String objeto) {
        AbstractContainerMenu m = modelo(bloque);
        if (m == null) return "";
        List<Slot> l = casillas(m);
        llenar(l, dentro, "");
        Slot desde = m.slots.stream().filter(s -> s.container instanceof Inventory && s.getContainerSlot() == 9).findFirst().orElseThrow();
        desde.set(pila(objeto));
        for (int i = 0; i < 64 && desde.hasItem(); i++) if (m.quickMoveStack(mundo.jugador, desde.index).isEmpty()) break;
        StringBuilder r = new StringBuilder();
        for (Slot s : l) r.append(texto(s.getItem())).append('\n');
        r.append(texto(desde.getItem()));
        desde.set(ItemStack.EMPTY);
        // Si el mod lo pasó a otra parte de la mochila, no lo guardó en el bloque: eso lo hace Horizon.
        for (Slot s : m.slots) if (s.container instanceof Inventory && s.hasItem()) { s.set(ItemStack.EMPTY); r = null; }
        llenar(l, "", dentro);
        return r == null ? "" : r.toString();
    }

    // ---- La pantalla que está abierta ----

    /**
     * Estas pantallas las arma el hilo del servidor o el que dibuja, y usan el mismo Minecraft.getInstance() que el hilo
     * que avanza el cliente, que le pone y le quita el mundo. Con su candado, ese hilo espera a que la pantalla termine.
     * Siempre se toma después del de esta clase, nunca al revés.
     */
    private static final Object CLIENTE = horizon.juego.Vista.CANDADO;

    /**
     * Un cuadro de la pantalla del bloque que está en x, y, z.
     *
     * @param alrededor cambios desde el cuadro anterior: "dx dy dz bloque" por línea, contando desde el bloque
     * @param datos     los números del menú (cuánto lleva cocinado, etc.)
     * @param dentro    lo que hay en las casillas
     */
    public static synchronized byte[] cuadro(int x, int y, int z, int ancho, int alto, String alrededor, int[] datos, String dentro, int ratonX, int ratonY) {
        mundo.entrar();
        BlockPos p = new BlockPos(x, y, z);
        for (String l : alrededor.split("\n")) {
            if (l.isEmpty()) continue;
            String[] t = l.split(" ", 4);
            mundo.poner(p.offset(Integer.parseInt(t[0]), Integer.parseInt(t[1]), Integer.parseInt(t[2])), t[3]);
        }
        String esta = x + " " + y + " " + z + " " + ancho + " " + alto + " " + BuiltInRegistries.BLOCK.getKey(mundo.nivel.getBlockState(p).getBlock());
        synchronized (CLIENTE) {
            if (abierta == null || !esta.equals(cual)) {
                MenuProvider m = mundo.quien(p);
                if (m == null) return new byte[0];
                abierta = new Pantalla(mundo.menu(m), mundo.jugador, m.getDisplayName(), ancho, alto);
                cual = esta;
                objetos = "";
            }
            abierta.datos(datos);
            if (!dentro.equals(objetos)) { llenar(abierta.casillas(), dentro, objetos); objetos = dentro; }
            return abierta.dibujar(ratonX, ratonY);
        }
    }

    /** Un clic donde no hay casilla. Devuelve qué botón del menú se apretó, o Integer.MIN_VALUE. */
    public static synchronized int clic(int x, int y, int tecla) {
        mundo.entrar();
        synchronized (CLIENTE) { return abierta == null ? ClienteMudo.NADA : abierta.clic(x, y, tecla); }
    }

    public static synchronized void cerrar() {
        synchronized (CLIENTE) {
            if (abierta != null) abierta.cerrar();
            abierta = null;
        }
    }

    /** Lo que alguna pantalla quiso dibujar y todavía no sabemos pasar a Horizon. */
    public static synchronized String faltan() { return String.join(", ", Apuntador.FALTAN); }

    // ---- Ítems ----

    private static void llenar(List<Slot> l, String ahora, String antes) {
        String[] a = ahora.split("\n", -1), b = antes.split("\n", -1);
        for (int i = 0; i < l.size(); i++) {
            String x = i < a.length ? a[i] : "", y = i < b.length ? b[i] : "";
            if (!x.equals(y) || antes.isEmpty()) l.get(i).set(pila(x));
        }
    }

    static ItemStack pila(String t) {
        int e = t.indexOf(' ');
        if (t.isEmpty()) return ItemStack.EMPTY;
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(e < 0 ? t : t.substring(0, e))), e < 0 ? 1 : Integer.parseInt(t.substring(e + 1)));
    }

    static String texto(ItemStack s) { return s.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(s.getItem()) + " " + s.getCount(); }

    /** Los bloques de mods que abren una pantalla, con lo que Horizon necesita saber de su menú: "bloque|menú|casillas|números|solo sacar|caras". */
    public static synchronized String menus() {
        List<String> r = new ArrayList<>();
        for (var b : BuiltInRegistries.BLOCK) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(b);
            if (id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) continue;
            AbstractContainerMenu m;
            try { m = modelo(id.toString()); }
            catch (RuntimeException e) { System.err.println("[rush] no se pudo abrir el menú de " + id + ": " + e); continue; }
            if (m == null) continue;
            List<Slot> l = casillas(m);
            List<String> salidas = new ArrayList<>();
            for (int i = 0; i < l.size(); i++) {
                Slot s = l.get(i);
                if (BuiltInRegistries.ITEM.stream().noneMatch(o -> s.mayPlace(new ItemStack(o)))) salidas.add(String.valueOf(i));
            }
            r.add(id + "|" + BuiltInRegistries.MENU.getKey(m.getType()) + "|" + l.size() + "|" + Pantalla.cuantosDatos(m) + "|" + String.join(",", salidas) + "|" + caras(id.toString()));
        }
        return String.join("\n", r);
    }

    /** Los carteles de mods: "bloque|fondo del editor|color de la letra|si brilla". Un mod puede cambiar las tres cosas con un mixin, así que se miran ya hechas. */
    public static synchronized String carteles() {
        mundo.entrar();
        List<String> r = new ArrayList<>();
        for (var b : BuiltInRegistries.BLOCK) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(b);
            if (id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) || !(b instanceof SignBlock c)) continue;
            try {
                if (!(c.newBlockEntity(MESA, b.defaultBlockState()) instanceof SignBlockEntity e)) continue;
                boolean cuelga = b instanceof CeilingHangingSignBlock || b instanceof WallHangingSignBlock;
                var editor = cuelga ? new HangingSignEditScreen(e, SignTextSlot.FRONT, false) : new SignEditScreen(e, SignTextSlot.FRONT, false);
                Identifier fondo = Fuerza.leer(cuelga ? HangingSignEditScreen.class : SignEditScreen.class, "texture", editor);
                SignText t = e.getText(SignTextSlot.FRONT);
                r.add(id + "|" + fondo + "|" + t.getColor().getName() + "|" + t.hasGlowingText());
            } catch (RuntimeException x) { System.err.println("[rush] no se pudo ver cómo es el cartel " + id + ": " + x); }
        }
        return String.join("\n", r);
    }

    private static String caras(String bloque) {
        try {
            return Embudos.caras(mundo, MESA, () -> {
                mundo.poner(MESA, "minecraft:air");
                mundo.poner(MESA, bloque);
                return casillas(mundo.menu(mundo.quien(MESA)));
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.err.println("[rush] los embudos no van a servir con " + bloque + ": " + e);
            return ";;;;;";
        } finally { mundo.poner(MESA, "minecraft:air"); }
    }
}
