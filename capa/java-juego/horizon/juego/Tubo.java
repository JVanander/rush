package horizon.juego;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

import java.util.function.Consumer;

/**
 * Una conexión de Minecraft que no lleva a ninguna red. Todo lo que se mande por ella, sea quien sea
 * el que lo manda (Minecraft, Fabric API o un mod por su cuenta), llega a un solo lugar.
 */
final class Tubo extends Connection {
    private Consumer<Packet<?>> llega;

    Tubo(PacketFlow recibe, Consumer<Packet<?>> llega) {
        super(recibe);
        this.llega = llega;
        // Por el canal no pasa nada, pero hay mods que le cuelgan sus apuntes. Es el de una partida de un jugador en Minecraft.
        var canal = new io.netty.channel.local.LocalChannel();
        canal.pipeline().addLast("packet_handler", this);
        Interno.poner(Connection.class, "channel", this, canal);
    }

    /** Mientras corre esto, lo que se mande llega a otro lugar. */
    void mientras(Consumer<Packet<?>> otro, Runnable que) {
        var antes = llega;
        Object quien = Interno.leer(Connection.class, "packetListener", this);
        llega = otro;
        try { que.run(); } finally {
            llega = antes;
            Interno.poner(Connection.class, "packetListener", this, quien);
        }
    }

    @Override public void send(Packet<?> p) { llega.accept(p); }
    @Override public void send(Packet<?> p, ChannelFutureListener l) { llega.accept(p); }
    @Override public void send(Packet<?> p, ChannelFutureListener l, boolean ahora) { llega.accept(p); }
    @Override public boolean isConnected() { return true; }
}
