package cartero;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Los mensajes, de todas las formas que usan los mods: textos, números, objetos con sus datos, uno enorme y uno que no se sabe escribir. */
final class Mensajes {
    private Mensajes() { }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> tipo(String n) { return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("cartero", n)); }

    /** Del servidor al cliente. */
    record Saludo(String nombre, int criatura, ItemStack regalo) implements CustomPacketPayload {
        static final Type<Saludo> TIPO = tipo("saludo");
        static final StreamCodec<RegistryFriendlyByteBuf, Saludo> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Saludo::nombre, ByteBufCodecs.VAR_INT, Saludo::criatura, ItemStack.OPTIONAL_STREAM_CODEC, Saludo::regalo, Saludo::new);
        @Override public Type<Saludo> type() { return TIPO; }
    }
    /** Del cliente al servidor. */
    record Gracias(String nota, ItemStack devuelto) implements CustomPacketPayload {
        static final Type<Gracias> TIPO = tipo("gracias");
        static final StreamCodec<RegistryFriendlyByteBuf, Gracias> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Gracias::nota, ItemStack.OPTIONAL_STREAM_CODEC, Gracias::devuelto, Gracias::new);
        @Override public Type<Gracias> type() { return TIPO; }
    }
    /** Va y viene, restando uno cada vez. */
    record Pelota(int quedan, long salio) implements CustomPacketPayload {
        static final Type<Pelota> TIPO = tipo("pelota");
        static final StreamCodec<RegistryFriendlyByteBuf, Pelota> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pelota::quedan, ByteBufCodecs.VAR_LONG, Pelota::salio, Pelota::new);
        @Override public Type<Pelota> type() { return TIPO; }
    }
    record Enorme(byte[] datos) implements CustomPacketPayload {
        static final Type<Enorme> TIPO = tipo("enorme");
        static final StreamCodec<RegistryFriendlyByteBuf, Enorme> CODEC = StreamCodec.composite(ByteBufCodecs.BYTE_ARRAY, Enorme::datos, Enorme::new);
        @Override public Type<Enorme> type() { return TIPO; }
    }
    /** En una partida de un jugador Minecraft no lo escribe, así que un mod puede tener este error y no saberlo. */
    record Roto(BlockPos lugar) implements CustomPacketPayload {
        static final Type<Roto> TIPO = tipo("roto");
        static final StreamCodec<RegistryFriendlyByteBuf, Roto> CODEC = StreamCodec.of((b, r) -> { throw new IllegalStateException("no sé escribirme"); }, b -> new Roto(BlockPos.ZERO));
        @Override public Type<Roto> type() { return TIPO; }
    }
    /** Cómo está el jugador según el servidor: lo que manda AppleSkin. */
    record Hambre(float saturacion, float cansancio) implements CustomPacketPayload {
        static final Type<Hambre> TIPO = tipo("hambre");
        static final StreamCodec<RegistryFriendlyByteBuf, Hambre> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Hambre::saturacion, ByteBufCodecs.FLOAT, Hambre::cansancio, Hambre::new);
        @Override public Type<Hambre> type() { return TIPO; }
    }
}
