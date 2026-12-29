package horizon.pantalla;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

/**
 * Una pantalla abierta. Es la clase original del juego o del mod, sin cambiarle nada;
 * lo único distinto es el lápiz con el que dibuja (ver Apuntador).
 */
public final class Pantalla {
    final int ancho, alto;
    private final Minecraft mc;
    private final AbstractContainerMenu menu;
    private final AbstractContainerScreen<?> pantalla;
    private final List<Slot> casillas = new ArrayList<>(); // sin las de la mochila
    private Slot mochila; // la primera de la mochila
    private long ultimoTic = System.nanoTime();
    private boolean quieta;

    @SuppressWarnings("unchecked")
    Pantalla(AbstractContainerMenu menu, Player jugador, Component titulo, int ancho, int alto) {
        this.ancho = ancho;
        this.alto = alto;
        this.menu = menu;
        mc = ClienteMudo.con(jugador);
        mc.player.containerMenu = menu;
        var fabrica = (MenuScreens.ScreenConstructor<AbstractContainerMenu, ?>) constructor(menu.getType());
        if (fabrica == null) throw new IllegalStateException("ningún mod registró una pantalla para este menú");
        Screen s = fabrica.create(menu, jugador.getInventory(), titulo);
        if (!(s instanceof AbstractContainerScreen<?> c)) throw new IllegalStateException("la pantalla " + s.getClass().getName() + " no es de casillas");
        pantalla = c;
        ClienteMudo.mostrar(s);
        s.init(ancho, alto);
        sinLibro();
        for (Slot x : menu.slots) {
            if (!(x.container instanceof Inventory)) casillas.add(x);
            else if (x.getContainerSlot() == 9) mochila = x;
        }
    }

    private static Object constructor(MenuType<?> t) {
        try {
            var m = MenuScreens.class.getDeclaredMethod("getConstructor", MenuType.class);
            m.setAccessible(true);
            return m.invoke(null, t);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** El botón del libro de recetas todavía no tiene recetas que mostrar: mejor no ponerlo que ponerlo sin que sirva. */
    private void sinLibro() {
        for (String lista : new String[]{"children", "renderables", "narratables"}) {
            Fuerza.<List<?>>leer(Screen.class, lista, pantalla).removeIf(w -> w instanceof GuiEventListener && w.getClass().getName().endsWith("$RecipeBookToggleButton"));
        }
    }

    private int campo(String nombre) { return Fuerza.<Integer>leer(AbstractContainerScreen.class, nombre, pantalla); }
    int izquierda() { return campo("leftPos"); }
    int arriba() { return campo("topPos"); }

    /** Si en ese punto hay una casilla: sus ítems los dibuja Horizon. */
    boolean enCasilla(int x, int y) {
        int px = x - izquierda(), py = y - arriba();
        for (Slot s : menu.slots) if (s.x == px && s.y == py) return true;
        return false;
    }

    /** Tamaño de la ventana, dónde empieza la mochila y dónde va cada casilla: x, y (o -1000 si no se muestra). */
    int[] forma() {
        int[] r = new int[4 + casillas.size() * 2];
        r[0] = campo("imageWidth");
        r[1] = campo("imageHeight");
        r[2] = mochila == null ? 8 : mochila.x;
        r[3] = mochila == null ? 84 : mochila.y;
        for (int i = 0; i < casillas.size(); i++) {
            Slot s = casillas.get(i);
            r[4 + i * 2] = s.isActive() ? s.x : -1000;
            r[5 + i * 2] = s.isActive() ? s.y : -1000;
        }
        return r;
    }

    /** Un cuadro. El ratón se cuenta desde la esquina de la ventana. */
    byte[] dibujar(int x, int y) {
        tic();
        x += izquierda();
        y += arriba();
        for (Slot s : menu.slots) { // el globo de un ítem lo muestra Horizon
            int sx = izquierda() + s.x, sy = arriba() + s.y;
            if (s.hasItem() && x >= sx - 1 && x < sx + 17 && y >= sy - 1 && y < sy + 17) { x = y = -1000; break; }
        }
        raton(x, y);
        Apuntador a = Apuntador.nuevo(this, mc, x, y);
        pantalla.extractBackground(a);
        pantalla.extractRenderState(a);
        return a.listo();
    }

    /** Veinte veces por segundo, como en Minecraft: algunas pantallas tienen animaciones. */
    private void tic() {
        long ahora = System.nanoTime();
        if (quieta || ahora - ultimoTic < 50_000_000) return;
        ultimoTic = ahora;
        try { pantalla.tick(); }
        catch (RuntimeException e) { // quieta, pero se puede usar
            quieta = true;
            System.err.println("[rush] " + pantalla.getClass().getName() + " se queda sin animación: " + e);
            e.printStackTrace();
        }
    }

    private static void raton(int x, int y) { ClienteMudo.raton.x = x; ClienteMudo.raton.y = y; }

    static int cuantosDatos(AbstractContainerMenu m) { return Fuerza.<List<?>>leer(AbstractContainerMenu.class, "dataSlots", m).size(); }

    void dato(int i, int v) { menu.setData(i, v); }

    void datos(int[] v) {
        for (int i = Math.min(v.length, cuantosDatos(menu)) - 1; i >= 0; i--) menu.setData(i, v[i]);
    }

    /** Un clic fuera de las casillas. Devuelve el botón del menú que se apretó, o NADA. */
    int clic(int x, int y, int tecla) {
        ClienteMudo.boton = ClienteMudo.NADA;
        raton(x + izquierda(), y + arriba());
        var e = new MouseButtonEvent(x + izquierda(), y + arriba(), new MouseButtonInfo(Espejo.boton(tecla), 0));
        pantalla.mouseClicked(e, false);
        pantalla.mouseReleased(e);
        return ClienteMudo.boton;
    }

    void mostrar() { ClienteMudo.mostrar(pantalla); mc.player.containerMenu = menu; }
    void cerrar() { ClienteMudo.mostrar(null); }

    AbstractContainerMenu menu() { return menu; }
    List<Slot> casillas() { return casillas; }
}
