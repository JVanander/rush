package horizon.juego;

import net.minecraft.core.Holder;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.notifications.EmptyNotificationService;
import net.minecraft.server.players.PlayerList;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.PlayerDataStorage;

/**
 * Los jugadores de este servidor no están conectados a él, sino al juego en Rust.
 * Lo que Minecraft les enviaría se anota aquí. Por ahora, solo los sonidos.
 */
public final class ListaJugadores extends PlayerList {
    private final StringBuilder sonidos = new StringBuilder();

    ListaJugadores(MinecraftServer s, LayeredRegistryAccess<RegistryLayer> registros, PlayerDataStorage datos) {
        super(s, registros, datos, new EmptyNotificationService());
    }

    /** Es el último paso de todo sonido, así que ya trae lo que le hayan cambiado los mods. */
    @Override public void broadcast(Player menos, double x, double y, double z, double radio, ResourceKey<Level> mundo, Packet<?> p) {
        if (p instanceof ClientboundSoundPacket s) anotar(s.getSound(), s.getSource(), x, y, z, s.getVolume(), s.getPitch());
        else if (p instanceof ClientboundSoundEntityPacket s) anotar(s.getSound(), s.getSource(), x, y, z, s.getVolume(), s.getPitch());
    }

    private void anotar(Holder<SoundEvent> s, SoundSource categoria, double x, double y, double z, double volumen, double tono) {
        sonidos.append("suena ").append(s.value().location()).append(' ').append(categoria.ordinal());
        for (double d : new double[]{x, y, z, volumen, tono}) sonidos.append(' ').append(Long.toHexString(Double.doubleToLongBits(d)));
        sonidos.append('\n');
    }

    /** Los sonidos desde la última vez, uno por línea. */
    public String sacarSonidos() {
        if (sonidos.isEmpty()) return "";
        String s = sonidos.toString();
        sonidos.setLength(0);
        return s;
    }
}
