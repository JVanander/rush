package horizon.pantalla;

import horizon.juego.Eventos;
import horizon.juego.Vista;
import net.minecraft.client.gui.Font;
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
    public static boolean hayRetoques() { return Eventos.hay(Eventos.AYUDA); }

    /**
     * El globo entero, para los mods que retocan el de cualquier objeto. "Van" son las líneas que ya tiene.
     * Devuelve cuántas quedan y cada una: su número si ya estaba, o -1 y el texto si es nueva. Null si nadie tocó nada.
     */
    public static byte[] retocar(byte[] item, String van, boolean avanzado, boolean creativo) {
        synchronized (Vista.CANDADO) {
            List<Component> l = new ArrayList<>();
            ClienteMudo.solo();
            Map<Component, Integer> eran = new IdentityHashMap<>();
            for (String t : van.split("\n", -1)) { Component c = Component.literal(t); eran.put(c, l.size()); l.add(c); }
            Eventos.disparar(Eventos.AYUDA, null, Vista.leerItem(item), contexto(), modo(avanzado, creativo), l);
            boolean igual = l.size() == eran.size();
            for (int i = 0; igual && i < l.size(); i++) igual = eran.getOrDefault(l.get(i), -1) == i;
            if (igual) return null;
            Apunte a = new Apunte().n(l.size());
            for (Component c : l) { int n = eran.getOrDefault(c, -1); a.n(n); if (n < 0) a.texto(c); }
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

    private static ClientTooltipComponent dibujo(byte[] item) {
        if (letra == null) letra = ClienteMudo.solo().font; // el dibujo de un mod la busca en Minecraft.getInstance()
        return Vista.leerItem(item).getTooltipImage().map(ClientTooltipComponent::create).orElse(null);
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
        synchronized (Vista.CANDADO) {
            ClientTooltipComponent c = dibujo(item);
            if (c == null) return new byte[0];
            Apuntador a = Apuntador.suelto(letra, ANCHO, ALTO);
            c.extractText(a, letra, 0, 0);
            c.extractImage(letra, 0, 0, ancho, alto, a);
            return a.listo();
        }
    }
}
