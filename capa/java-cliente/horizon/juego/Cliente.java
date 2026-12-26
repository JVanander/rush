package horizon.juego;

import net.minecraft.client.Minecraft;

import java.util.function.Supplier;

/**
 * Minecraft.getInstance(), sin ventana ni tarjeta gráfica: el cliente de verdad es Horizon. Aquí
 * nace vacío, con el mundo y el jugador que ve este equipo. Lo que además pide una pantalla (la
 * letra, el ratón, las opciones) se lo pone después ClienteMudo.
 */
public final class Cliente {
    private Cliente() { }

    private static Minecraft mc;

    /** "Para después" es ahora: aquí no hay cuadros que esperar. */
    private static final class Mudo extends Minecraft {
        private Mudo() { super(null); }
        @Override public void execute(Runnable r) { r.run(); }
    }

    public static synchronized Minecraft mudo() {
        if (mc == null) Interno.poner(Minecraft.class, "instance", null, mc = Interno.hueco(Mudo.class));
        return mc;
    }

    /**
     * Mientras corre esto, el cliente está dentro de un mundo. Hay que tener el candado de {@link Prediccion}.
     * Afuera de aquí no lo está: las pantallas no lo necesitan, y algunas lo revisarían a fondo.
     */
    public static <T> T enElMundo(Supplier<T> f) {
        Minecraft m = mudo();
        var nivel = m.level;
        var jugador = m.player;
        m.level = Prediccion.deMentira();
        m.player = Prediccion.alguien();
        try { return f.get(); } finally { m.level = nivel; m.player = jugador; }
    }
}
