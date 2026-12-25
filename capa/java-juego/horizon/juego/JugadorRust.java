package horizon.juego;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.util.UUID;

/**
 * Un jugador del juego en Rust, visto desde Java. Es un jugador de Minecraft de
 * verdad, para que las criaturas y los mods lo reconozcan, pero no hace nada por
 * su cuenta: Rust dice dónde está, qué lleva y cómo está parado.
 */
public final class JugadorRust extends ServerPlayer {
    private static final EquipmentSlot[] LUGARES = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public JugadorRust(NivelServidor n, UUID quien) { this(n, new GameProfile(quien, "jugador")); }

    private JugadorRust(NivelServidor n, GameProfile perfil) {
        super(n.getServer(), n, perfil, ClientInformation.createDefault());
        // Minecraft da por hecho que todo jugador tiene una conexión. Esta no lleva a ningún lado.
        new ServerGamePacketListenerImpl(n.getServer(), new net.minecraft.network.Connection(PacketFlow.SERVERBOUND), this, CommonListenerCookie.createInitial(perfil, false)) {
            @Override public void send(Packet<?> p) { }
            @Override public void send(Packet<?> p, ChannelFutureListener l) { }
        };
    }

    /** El modo de juego, la postura, si se agacha, corre o es invisible, y los seis ítems que se le ven ("-" si no hay). */
    public void estado(String texto) {
        String[] t = texto.split(" ");
        GameType modo = GameType.byName(t[0]);
        if (gameMode.getGameModeForPlayer() != modo) gameMode.changeGameModeForPlayer(modo);
        setPose(Pose.valueOf(t[1]));
        setShiftKeyDown(t[2].equals("1"));
        setSprinting(t[3].equals("1"));
        setInvisible(t[4].equals("1"));
        // Se escribe directo: setItemSlot() haría sonar la armadura, y ese sonido ya lo hizo Rust.
        for (int i = 0; i < LUGARES.length; i++) {
            String id = t[5 + i];
            ItemStack ahora = id.equals("-") ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id)));
            if (!ItemStack.isSameItem(equipment.get(LUGARES[i]), ahora)) equipment.set(LUGARES[i], ahora);
        }
    }
}
