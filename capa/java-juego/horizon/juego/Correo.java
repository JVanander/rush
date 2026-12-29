package horizon.juego;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Los mensajes que un mod se manda a sí mismo entre el servidor y el cliente: "este jugador tiene
 * tanta saturación", "apretó el botón de ordenar". En una partida de un jugador los dos lados están
 * en este mismo programa, cada uno en su hilo, así que aquí no hay red: hay dos filas.
 *
 * Cada mensaje se escribe a bytes al mandarlo y se vuelve a leer al entregarlo, con el código del mod.
 * Parece trabajo de más, y no lo es: así los dos lados nunca comparten un objeto, y el árbitro puede
 * comparar los bytes. Solo pasa el objeto mismo cuando el mod no lo supo escribir.
 *
 * Las reglas de entrega (repartir solo lo que ya estaba en la fila, y pasar el objeto tal cual si el
 * mod no supo escribirlo) vienen de horizon-java-bridge, MIT © 2026 Ludovic Marie and the Horizon
 * contributors. Ver docs/horizon.md.
 */
final class Correo {
    private Correo() { }

    /** Un mensaje escrito, o el objeto si no se pudo escribir. O el aviso de que alguien entró, que va en la misma fila para llegar en orden. */
    record Carta(byte[] bytes, Packet<?> suelto, Quien entra) { }
    record Quien(UUID uuid, String nombre, int id) { }

    private static final Queue<Carta> alCliente = new ArrayDeque<>(), alServidor = new ArrayDeque<>();
    /** El jugador de este equipo. A los demás, si los hay, sus mensajes tendrían que viajar por la red de Horizon, y eso todavía no está. */
    private static volatile UUID dueno;

    static synchronized void olvidar() { alCliente.clear(); alServidor.clear(); dueno = null; }

    // ---- Mandar ----

    static void alCliente(UUID quien, ClientboundCustomPayloadPacket p) {
        byte[] b = escribir(p, () -> con(b1 -> ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.encode(b1, p)));
        Testigo.mensaje(p.payload().type().id().toString(), b);
        if (!Testigo.puro && quien.equals(dueno)) poner(alCliente, new Carta(b, b == null ? p : null, null));
    }

    static void alServidor(ServerboundCustomPayloadPacket p) {
        if (dueno == null) return;
        byte[] b = escribir(p, () -> con(b1 -> ServerboundCustomPayloadPacket.STREAM_CODEC.encode(b1, p)));
        poner(alServidor, new Carta(b, b == null ? p : null, null));
    }

    private static synchronized void poner(Queue<Carta> fila, Carta c) { fila.add(c); }

    private static byte[] escribir(Packet<?> p, java.util.function.Supplier<byte[]> como) {
        try { return como.get(); } catch (RuntimeException x) {
            Bloques.avisar("un mod no supo escribir su mensaje, y se entrega sin escribir (" + (p instanceof ClientboundCustomPayloadPacket c ? c.payload() : ((ServerboundCustomPayloadPacket) p).payload()).type().id() + "): " + x);
            return null;
        }
    }

    private static RegistryAccess registros() { return Bloques.nivel.registryAccess(); }

    private static byte[] con(java.util.function.Consumer<RegistryFriendlyByteBuf> f) {
        var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), registros());
        try {
            f.accept(b);
            byte[] r = new byte[b.readableBytes()];
            b.readBytes(r);
            return r;
        } finally { b.release(); }
    }

    // ---- Entregar ----

    /** Lo que ya está en la fila. Lo que un mod conteste mientras se reparte espera al próximo tic: si no, dos mods que se contestan no terminarían nunca. */
    static synchronized List<Carta> paraElCliente() { return sacar(alCliente); }
    static synchronized boolean hayParaElCliente() { return !alCliente.isEmpty(); }
    static synchronized Carta paraElServidor() { return alServidor.poll(); }
    static synchronized int esperanEnElServidor() { return alServidor.size(); }

    private static List<Carta> sacar(Queue<Carta> fila) {
        List<Carta> l = new ArrayList<>(fila);
        fila.clear();
        return l;
    }

    static ClientboundCustomPayloadPacket delServidor(Carta c) {
        return c.suelto != null ? (ClientboundCustomPayloadPacket) c.suelto : ClientboundCustomPayloadPacket.GAMEPLAY_STREAM_CODEC.decode(new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(c.bytes), registros()));
    }
    static ServerboundCustomPayloadPacket delCliente(byte[] b) { return ServerboundCustomPayloadPacket.STREAM_CODEC.decode(new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(b), registros())); }

    // ---- La presentación ----

    /**
     * Al entrar, cada lado le dice al otro qué mensajes entiende: un mod no manda nada a quien no lo
     * entendería. Es un mensaje más, "minecraft:register", con los nombres uno detrás de otro.
     */
    private static byte[] entiendo(Collection<String> canales) {
        return con(b -> {
            b.writeIdentifier(Identifier.parse("minecraft:register"));
            b.writeBytes(String.join("\0", canales).getBytes(StandardCharsets.US_ASCII));
        });
    }

    /** El mensaje con que el cliente se presenta, listo para el servidor. "Canales" separados por comas. */
    static ServerboundCustomPayloadPacket presentacion(String canales) { return delCliente(entiendo(List.of(canales.split(",")))); }

    /** Y el del servidor, listo para el cliente. O null si ningún mod del servidor recibe mensajes. */
    static ClientboundCustomPayloadPacket presentacionDelServidor() {
        String c = canales("net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking");
        return c.equals("-") ? null : delServidor(new Carta(entiendo(List.of(c.split(","))), null, null));
    }

    /** Antes de entrar, los mods de los dos lados se ponen de acuerdo: ver Saludo. Se busca por su nombre porque puede no haber cliente. */
    static void saludar(JugadorRust j) {
        try {
            var m = Class.forName("horizon.juego.Saludo", true, Correo.class.getClassLoader()).getDeclaredMethod("entre", JugadorRust.class);
            m.setAccessible(true);
            m.invoke(null, j);
        } catch (ClassNotFoundException e) { /* un servidor solo */ }
        catch (ReflectiveOperationException e) { Bloques.avisar("los mods no se pudieron saludar antes de entrar: " + (e.getCause() == null ? e : e.getCause())); }
    }

    /** Entró el jugador de este equipo: el cliente se entera antes que de cualquier otra cosa. */
    static synchronized void entra(UUID quien, String nombre, int id) {
        alCliente.clear();
        alServidor.clear();
        dueno = quien;
        alCliente.add(new Carta(null, null, new Quien(quien, nombre, id)));
    }
    static synchronized void sale(UUID quien) { if (quien.equals(dueno)) dueno = null; }

    /** Los mensajes que entienden los mods del cliente, o "-" si no hay ninguno. */
    static String delCliente() { return canales("net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking"); }

    /** Se busca por su nombre porque Fabric API es un mod más: puede no estar. */
    private static String canales(String clase) {
        try {
            var c = Class.forName(clase, true, Correo.class.getClassLoader());
            String r = ((Collection<?>) c.getMethod("getGlobalReceivers").invoke(null)).stream().map(Object::toString).sorted().collect(Collectors.joining(","));
            return r.isEmpty() ? "-" : r;
        } catch (ClassNotFoundException e) { return "-"; }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static String hex(byte[] b) { return b == null ? "-" : HexFormat.of().formatHex(b); }
}
