package horizon.pantalla;

import horizon.capa.Injertos;
import horizon.juego.Cliente;
import horizon.juego.Eventos;
import horizon.juego.Vista;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * El globo de ayuda que sale al pasar el ratón sobre un objeto: las líneas que le agrega el
 * mod, y a veces un dibujo, como la comida que hay dentro de una olla. Rust pregunta desde
 * mod/rush/src/toques.rs, y solo cuando cambia el objeto.
 */
public final class Globos {
    private Globos() { }

    private static final int ANCHO = 427, ALTO = 240; // el tamaño de una pantalla cualquiera: al globo no le importa
    private static Font letra;

    private static Item.TooltipContext contexto() { return Item.TooltipContext.of(Vista.mundo()); }
    private static TooltipFlag modo(boolean avanzado, boolean creativo) { return new TooltipFlag.Default(avanzado, creativo); }

    /** Las líneas propias del objeto (Item.appendHoverText): cuántas, y cada una. */
    public static byte[] lineas(byte[] item, boolean avanzado) {
        synchronized (Vista.CANDADO) {
            ClienteMudo.solo(); // muchos mods preguntan ahí si Mayúsculas está apretada
            ItemStack s = Vista.leerItem(item);
            List<Component> l = new ArrayList<>();
            s.getItem().appendHoverText(s, contexto(), TooltipDisplay.DEFAULT, l::add, modo(avanzado, false));
            Apunte a = new Apunte().n(l.size());
            l.forEach(a::texto);
            return a.listo();
        }
    }

    /** ¿Algún mod retoca el globo de cualquier objeto? */
    public static boolean hayRetoques() { return Eventos.hay(Eventos.AYUDA) || hayInjertos() || GloboEntero.hace(); }
    /** ¿Alguno lo hace metiéndose en el método de Minecraft, en vez de usar el aviso de Fabric? */
    public static boolean hayInjertos() { return Injertos.hay(Injertos.PILA, LINEAS); }
    private static final String LINEAS = "getTooltipLines";

    /** Le agrega a la lista lo que ponen esos. Los de Fabric no: su aviso ya se dio. */
    private static List<Component> injertar(ItemStack s, TooltipFlag modo, List<Component> l) {
        return Cliente.enElMundo(() -> Injertos.contestar(() -> s, Injertos.PILA, LINEAS, "$fabric-", l, contexto(), Cliente.quien(), modo));
    }
    /** Una línea que el mod dibuja a su manera no es texto. Null si es un texto cualquiera. */
    private static ClientTooltipComponent aSuManera(Component c) {
        if (letra == null) letra = ClienteMudo.solo().font;
        ClientTooltipComponent d = ClientTooltipComponent.create(c.getVisualOrderText());
        return d instanceof ClientTextTooltip ? null : d;
    }

    /**
     * El globo entero, para los mods que retocan el de cualquier objeto. "Van" son las líneas que ya tiene.
     * Devuelve cuántas quedan y cada una: su número si ya estaba, -1 y el texto si es nueva, o -2, el ancho y el alto
     * si el mod la dibuja a su manera. Null si nadie tocó nada.
     */
    public static byte[] retocar(byte[] item, String van, boolean avanzado, boolean creativo) {
        synchronized (Vista.CANDADO) {
            List<Component> l = new ArrayList<>();
            ClienteMudo.solo();
            Map<Component, Integer> eran = new IdentityHashMap<>();
            for (String t : van.split("\n", -1)) { Component c = Component.literal(t); eran.put(c, l.size()); l.add(c); }
            ItemStack s = Vista.leerItem(item);
            // Si un mod cambió el nombre o los encantamientos, el globo entero lo arma Minecraft. Ahí ya corren su aviso y sus injertos.
            if (GloboEntero.hace()) l = GloboEntero.armar(s, contexto(), modo(avanzado, creativo), l);
            else {
                Eventos.disparar(Eventos.AYUDA, null, s, contexto(), modo(avanzado, creativo), l);
                if (hayInjertos()) l = injertar(s, modo(avanzado, creativo), l);
            }
            boolean igual = l.size() == eran.size();
            for (int i = 0; igual && i < l.size(); i++) igual = eran.getOrDefault(l.get(i), -1) == i;
            if (igual) return null;
            Apunte a = new Apunte().n(l.size());
            for (Component c : l) {
                Integer n = eran.get(c);
                if (n != null) { a.n(n); continue; }
                ClientTooltipComponent d = aSuManera(c);
                if (d == null) a.n(-1).texto(c); else a.n(-2, d.getWidth(letra), d.getHeight(letra));
            }
            return a.listo();
        }
    }

    /**
     * La barrita de abajo del objeto: el ancho en los bits de arriba y el color en los de abajo, o -1 si no lleva.
     *
     * @param quedan los tics que le quedan al jugador usando lo que tiene en la mano, o 0
     */
    public static long barra(byte[] item, int quedan) {
        synchronized (Vista.CANDADO) {
            ItemStack s = Vista.leerItem(item);
            ClienteMudo.con(Vista.usando(s, quedan));
            return s.isBarVisible() ? (long) s.getBarWidth() << 32 | s.getBarColor() & 0xffffffL : -1;
        }
    }

    /** El idioma que eligió el jugador, como "es_mx". */
    public static void idioma(String codigo) { Idioma.usar(codigo); }

    /** Las teclas Mayúsculas, Control y Alt, como en {@link Teclas}. */
    public static void teclas(int cuales) { Teclas.son(cuales); }

    /** El jugador apretó o soltó algo. Con nombre es una tecla; sin él, el botón del ratón con ese número. */
    public static void aprieta(String tecla, int boton, boolean abajo) {
        if (tecla == null) Teclas.boton(boton, abajo); else Teclas.tecla(tecla, abajo);
    }

    /** Una tecla de un mod cambió. Ver {@link Teclas#propia}. */
    public static void tecla(String nombre, boolean abajo, int veces) { synchronized (horizon.juego.Prediccion.class) { Teclas.propia(nombre, abajo, veces); } }

    private static ClientTooltipComponent dibujo(byte[] item) {
        if (letra == null) letra = ClienteMudo.solo().font; // el dibujo de un mod la busca en Minecraft.getInstance()
        ItemStack s = Vista.leerItem(item);
        // El de los objetos de Minecraft ya lo pone Horizon: de esos, solo el que agregue un mod.
        boolean deMinecraft = s.getItem().getClass().getName().startsWith("net.minecraft.");
        if (deMinecraft && s.getItem().getTooltipImage(s).isPresent()) return null;
        return s.getTooltipImage().map(ClientTooltipComponent::create).orElse(null);
    }

    /** Ancho y alto del dibujo, uno en cada mitad; o -1 si no lleva. */
    public static long tamano(byte[] item) {
        synchronized (Vista.CANDADO) {
            ClientTooltipComponent c = dibujo(item);
            return c == null ? -1 : (long) c.getWidth(letra) << 32 | c.getHeight(letra);
        }
    }

    /** Los trazos del dibujo, desde la esquina 0,0. Los lee `pintar` en pantalla.rs. */
    public static byte[] dibujar(byte[] item, int ancho, int alto) {
        synchronized (Vista.CANDADO) { return trazar(dibujo(item), ancho, alto); }
    }
    private static byte[] trazar(ClientTooltipComponent c, int ancho, int alto) {
        if (c == null) return new byte[0];
        Apuntador a = Apuntador.suelto(ClienteMudo.solo(), ANCHO, ALTO);
        c.extractText(a, letra, 0, 0);
        c.extractImage(letra, 0, 0, ancho, alto, a);
        return a.listo();
    }

    /** Lo mismo con una línea que un mod dibuja a su manera: la número "cual" de las que contó {@link #retocar}. */
    public static byte[] dibujarLinea(byte[] item, int cual, boolean avanzado, boolean creativo, int ancho, int alto) {
        synchronized (Vista.CANDADO) {
            ItemStack s = Vista.leerItem(item);
            var suyas = injertar(s, modo(avanzado, creativo), new ArrayList<>(List.of(s.getHoverName()))).stream().map(Globos::aSuManera).filter(Objects::nonNull).toList();
            return trazar(cual < suyas.size() ? suyas.get(cual) : null, ancho, alto);
        }
    }
}
