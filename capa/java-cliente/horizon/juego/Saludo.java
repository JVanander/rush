package horizon.juego;

import horizon.capa.Injertos;
import io.netty.buffer.Unpooled;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.server.RunningOnDifferentThreadException;
import net.minecraft.server.ServerLinks;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;

/**
 * El saludo: lo que se dicen el servidor y el cliente antes de que el jugador entre al mundo.
 *
 * Minecraft lo llama "configuración". Ahí un mod compara qué tiene cada lado y manda sus ajustes, y espera la
 * respuesta para dejar pasar al jugador. Si nadie saluda, el mod del cliente cree que el servidor no lo tiene, y
 * apaga lo suyo.
 *
 * Los dos que conversan son los de Minecraft, con todo lo que les cuelgan Fabric y los mods. Lo que Minecraft se
 * diría a sí mismo (sus registros, dónde aparece el jugador) no se repite: eso ya lo hizo Horizon. Va de corrido
 * y en el hilo del servidor; en Minecraft esto también pasa fuera del hilo del cliente.
 */
public final class Saludo {
    private Saludo() { }

    /** La llama Toques.entra, por su nombre: el servidor no sabe si hay un cliente. */
    static void entre(JugadorRust j) {
        Queue<Runnable> pasos = new ArrayDeque<>(); // cada uno contesta cuando el otro terminó de hablar
        var s = j.level().getServer();
        var clave = net.minecraft.server.network.CommonListenerCookie.createInitial(j.getGameProfile(), false);
        Servidor[] lados = new Servidor[1];

        Tubo haciaElServidor = new Tubo(PacketFlow.CLIENTBOUND, p -> pasos.add(() -> { if (p instanceof ServerboundCustomPayloadPacket m) lados[0].handleCustomPayload(viaje(ServerboundCustomPayloadPacket.STREAM_CODEC, m)); }));
        var cliente = new ClientConfigurationPacketListenerImpl(Cliente.mudo(), haciaElServidor, new CommonListenerCookie(null, j.getGameProfile(), null, s.registryAccess(),
                s.getWorldData().enabledFeatures(), "fabric", null, null, Map.of(), null, Map.of(), ServerLinks.EMPTY, Map.of(), false, null));
        Interno.poner(Connection.class, "packetListener", haciaElServidor, cliente);

        // El del servidor es el mismo tubo de la partida: un mod le cuelga lo que averiguó aquí, y lo busca después.
        j.tubo.mientras(p -> pasos.add(() -> alCliente(pasos, p, cliente, lados[0])), () -> {
            Servidor servidor = new Servidor(s, j.tubo, clave);
            lados[0] = servidor;
            Interno.poner(Connection.class, "packetListener", j.tubo, servidor);
            servidor.startConfiguration();
            for (Runnable r; (r = pasos.poll()) != null; ) {
                try { r.run(); }
                catch (RunningOnDifferentThreadException e) { /* ningún mod lo esperaba, y Minecraft lo dejaría para después */ }
                catch (RuntimeException | LinkageError e) { Bloques.avisar("un mod falló al saludarse con su otro lado: " + e); }
            }
        });
        Servidor servidor = lados[0];
        if (!servidor.termino()) Bloques.avisar("un mod se quedó esperando una respuesta antes de dejar entrar al jugador, y se siguió sin ella: " + servidor.esperando());
        Injertos.juntos(new HashMap<>(), new Object[]{s.registryAccess()}, () ->
                Injertos.correr(() -> cliente, ClientConfigurationPacketListenerImpl.class.getName(), "handleConfigurationFinished", ClientboundFinishConfigurationPacket.INSTANCE));
    }

    private static void alCliente(Queue<Runnable> pasos, Packet<?> p, ClientConfigurationPacketListenerImpl cliente, Servidor servidor) {
        if (p instanceof ClientboundCustomPayloadPacket m) cliente.handleCustomPayload(viaje(ClientboundCustomPayloadPacket.CONFIG_STREAM_CODEC, m));
        else if (p instanceof ClientboundPingPacket m) pasos.add(() -> servidor.handlePong(new ServerboundPongPacket(m.getId()))); // detrás de lo que el cliente ya haya contestado: así sabe Fabric si del otro lado hay mods
    }

    /** Se escribe y se vuelve a leer, como en {@link Correo}: hay mods que cambian la lista que reciben, y no puede ser la misma del otro lado. */
    private static <T> T viaje(StreamCodec<FriendlyByteBuf, T> como, T p) {
        var b = new FriendlyByteBuf(Unpooled.buffer());
        try { como.encode(b, p); return como.decode(b); } finally { b.release(); }
    }

    /** El de Minecraft, sin las tareas de Minecraft: solo quedan las que agreguen los mods. */
    private static final class Servidor extends ServerConfigurationPacketListenerImpl {
        private boolean pregunto;

        Servidor(net.minecraft.server.MinecraftServer s, Connection c, net.minecraft.server.network.CommonListenerCookie clave) { super(s, c, clave); }

        /** Fabric vuelve a llamarlo después de cada paso previo, y lo corta mientras falte alguno. */
        @Override public void startConfiguration() {
            if (Injertos.correr(() -> this, ServerConfigurationPacketListenerImpl.class.getName(), "startConfiguration")) return;
            pregunto = true;
            Interno.llamar(ServerConfigurationPacketListenerImpl.class, "startNextTask", this, new Class<?>[0]);
        }

        boolean termino() { return pregunto && esperando() == null; }
        String esperando() {
            net.minecraft.server.network.ConfigurationTask t = Interno.leer(ServerConfigurationPacketListenerImpl.class, "currentTask", this);
            return t == null ? null : t.type().id();
        }
    }
}
