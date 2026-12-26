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
    private final Consumer<Packet<?>> llega;

    Tubo(PacketFlow recibe, Consumer<Packet<?>> llega) { super(recibe); this.llega = llega; }

    @Override public void send(Packet<?> p) { llega.accept(p); }
    @Override public void send(Packet<?> p, ChannelFutureListener l) { llega.accept(p); }
    @Override public void send(Packet<?> p, ChannelFutureListener l, boolean ahora) { llega.accept(p); }
    @Override public boolean isConnected() { return true; }
}
