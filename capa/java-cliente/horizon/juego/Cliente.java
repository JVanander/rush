package horizon.juego;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import net.minecraft.network.PacketProcessor;
import net.minecraft.world.entity.Entity;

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
        private PacketProcessor mensajes;
        private DebugScreenOverlay medidas;
        @Override public void execute(Runnable r) { r.run(); }
        @Override public Thread getRunningThread() { return enSuHilo() ? Thread.currentThread() : hilo; }
        @Override public PacketProcessor packetProcessor() { return mensajes; }
        @Override public DebugScreenOverlay getDebugOverlay() { return medidas; }
        @Override public Entity getCameraEntity() { return player; }
    }

    /** El hilo de la ventana de Horizon, que es donde pasan los tics del cliente. */
    static Thread hilo;
    /** Horizon dibuja, adivina clics y avanza el cliente en hilos distintos, de uno en uno. Quien tiene el candado es el cliente. */
    public static boolean enSuHilo() { return Thread.currentThread() == hilo || Thread.holdsLock(Prediccion.class); }

    public static synchronized Minecraft mudo() {
        if (mc == null) {
            Mudo m = Interno.hueco(Mudo.class);
            m.mensajes = new PacketProcessor(null) { @Override public boolean isSameThread() { return enSuHilo(); } };
            m.medidas = Interno.hueco(DebugScreenOverlay.class);
            Interno.poner(Minecraft.class, "instance", null, mc = m);
        }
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

    /** Quien juega en este equipo. */
    public static JugadorCliente quien() { return Prediccion.alguien(); }

    /** Lo mismo, mientras Horizon presta su mundo: Rust tiene que estar atendiendo (`mirando` en bloques.rs). */
    public static <T> T prestado(Supplier<T> f) { return enElMundo(() -> Prediccion.nivel.prestado(f)); }
}
