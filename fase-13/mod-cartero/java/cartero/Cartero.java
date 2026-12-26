package cartero;

import cartero.Mensajes.*;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.Arrays;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** La mitad del servidor. Todo lo que descubre lo dice en el registro, con "[cartero]" delante: de ahí lo lee la prueba. */
public final class Cartero implements ModInitializer {
    static void digo(String que) { System.err.println("[cartero] " + que); }

    private static float saturacion = -1, cansancio = -1;
    private static int tics;

    @Override public void onInitialize() {
        var alCliente = PayloadTypeRegistry.clientboundPlay();
        var alServidor = PayloadTypeRegistry.serverboundPlay();
        alCliente.register(Saludo.TIPO, Saludo.CODEC);
        alCliente.register(Pelota.TIPO, Pelota.CODEC);
        alCliente.registerLarge(Enorme.TIPO, Enorme.CODEC, 4 << 20);
        alCliente.register(Roto.TIPO, Roto.CODEC);
        alCliente.register(Hambre.TIPO, Hambre.CODEC);
        alServidor.register(Gracias.TIPO, Gracias.CODEC);
        alServidor.register(Pelota.TIPO, Pelota.CODEC);
        alServidor.registerLarge(Enorme.TIPO, Enorme.CODEC, 4 << 20);
        alServidor.register(Roto.TIPO, Roto.CODEC);

        ServerPlayConnectionEvents.JOIN.register((red, manda, servidor) -> {
            var j = red.player;
            digo("entra " + j.getPlainTextName() + ", le puedo escribir: " + ServerPlayNetworking.canSend(j, Saludo.TIPO) + ", juegan " + servidor.getPlayerCount());
            manda.sendPacket(regalo(j));
            j.sendSystemMessage(Component.literal("[cartero] te mandé un regalo"));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((red, servidor) -> digo("se fue " + red.player.getPlainTextName()));

        ServerPlayNetworking.registerGlobalReceiver(Gracias.TIPO, (m, c) -> {
            digo("el servidor recibe \"" + m.nota() + "\" con " + m.devuelto().getCount() + " " + m.devuelto().getHoverName().getString() + ", en su hilo: " + c.server().isSameThread());
            c.player().getInventory().add(m.devuelto());
        });
        ServerPlayNetworking.registerGlobalReceiver(Pelota.TIPO, (m, c) -> {
            if (m.quedan() > 0) ServerPlayNetworking.send(c.player(), new Pelota(m.quedan() - 1, m.salio()));
            else digo("la pelota paró después de " + (c.player().level().getGameTime() - m.salio() > 5 ? "varios tics" : "un solo tic"));
        });
        ServerPlayNetworking.registerGlobalReceiver(Enorme.TIPO, (m, c) -> digo("el servidor recibe " + m.datos().length + " bytes, suman " + suma(m.datos())));
        ServerPlayNetworking.registerGlobalReceiver(Roto.TIPO, (m, c) -> { throw new IllegalStateException("este mensaje siempre falla"); });

        CommandRegistrationCallback.EVENT.register((d, contexto, donde) -> d.register(literal("cartero")
                .executes(c -> { c.getSource().sendSuccess(() -> Component.literal("cartero a la orden, " + c.getSource().getTextName()), false); return 1; })
                .then(literal("suma").then(argument("a", IntegerArgument.integer(0, 100)).then(argument("b", IntegerArgument.integer()).executes(c -> {
                    int r = IntegerArgument.getInteger(c, "a") + IntegerArgument.getInteger(c, "b");
                    c.getSource().sendSuccess(() -> Component.literal("suma " + r), false);
                    return r;
                }))))
                .then(literal("pelota").then(argument("veces", IntegerArgument.integer(1)).executes(c -> {
                    var j = c.getSource().getPlayerOrException();
                    ServerPlayNetworking.send(j, new Pelota(IntegerArgument.getInteger(c, "veces"), j.level().getGameTime()));
                    return 1;
                })))
                .then(literal("enorme").executes(c -> {
                    byte[] b = new byte[300_000];
                    for (int i = 0; i < b.length; i++) b[i] = (byte) (i * 31);
                    digo("el servidor manda " + b.length + " bytes, suman " + suma(b));
                    ServerPlayNetworking.send(c.getSource().getPlayerOrException(), new Enorme(b));
                    return 1;
                }))
                .then(literal("roto").executes(c -> { ServerPlayNetworking.send(c.getSource().getPlayerOrException(), new Roto(c.getSource().getPlayerOrException().blockPosition())); return 1; }))
                .then(literal("regalo").executes(c -> { var j = c.getSource().getPlayerOrException(); ServerPlayNetworking.send(j, regalo(j)); return 1; }))
                .then(literal("vecinos").executes(c -> {
                    var n = c.getSource().getLevel();
                    var p = c.getSource().getPosition();
                    c.getSource().sendSuccess(() -> Component.literal("todos " + PlayerLookup.all(c.getSource().getServer()).size() + ", mundo " + PlayerLookup.level(n).size() + ", cerca " + PlayerLookup.around(n, p, 5).size()
                            + ", lejos " + PlayerLookup.around(n, p.add(100, 0, 0), 5).size()), false);
                    return 1;
                }))
                .then(literal("bloque").then(argument("lugar", BlockPosArgument.blockPos()).executes(c -> {
                    var p = BlockPosArgument.getLoadedBlockPos(c, "lugar");
                    c.getSource().getLevel().setBlockAndUpdate(p, Blocks.GOLD_BLOCK.defaultBlockState());
                    c.getSource().sendSuccess(() -> Component.literal("oro en " + p.toShortString()), true);
                    return 1;
                })))
                .then(literal("turno").then(argument("lugar", BlockPosArgument.blockPos()).executes(c -> {
                    var p = BlockPosArgument.getLoadedBlockPos(c, "lugar");
                    c.getSource().getLevel().scheduleTick(p, c.getSource().getLevel().getBlockState(p).getBlock(), 4);
                    return 1;
                })))
                .then(literal("dame").then(argument("objeto", ItemArgument.item()).executes(c -> {
                    ItemStack s = ItemArgument.getItem(c, "objeto").createItemStack(2);
                    c.getSource().getPlayerOrException().getInventory().add(s);
                    return 1;
                })))
                .then(literal("quien").then(argument("jugador", EntityArgument.player()).executes(c -> {
                    var j = EntityArgument.getPlayer(c, "jugador");
                    c.getSource().sendSuccess(() -> Component.literal("es " + j.getPlainTextName()), false);
                    return 1;
                })))
                .then(literal("color").then(argument("cual", StringArgument.word())
                        .suggests(SuggestionProviders.serverOnly((servidor, c, b) -> { for (String s : new String[] {"rojo", "verde", "azul"}) if (s.startsWith(b.getRemainingLowerCase())) b.suggest(s, Component.literal("el color " + s)); return b.buildFuture(); }))
                        .executes(c -> { c.getSource().sendSuccess(() -> Component.literal("pintado de " + StringArgument.getString(c, "cual")), false); return 1; })))
                .then(literal("jefe").requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER))).executes(c -> { c.getSource().sendSuccess(() -> Component.literal("sí, jefe"), false); return 1; }))
                .then(literal("falla").executes(c -> { throw new SimpleCommandExceptionType(Component.literal("esto falla a propósito")).create(); }))
                .then(literal("revienta").executes(c -> { throw new IllegalStateException("un error del mod"); }))));
    }

    private static Saludo regalo(ServerPlayer j) {
        ItemStack s = new ItemStack(Items.DIAMOND, 3);
        s.set(DataComponents.CUSTOM_NAME, Component.literal("Regalo"));
        return new Saludo("hola", j.getId(), s);
    }

    static int suma(byte[] b) { return Arrays.hashCode(b); }

    /** Desde el mixin: le cuenta al cliente su saturación cada vez que cambia. */
    public static void ticJugador(ServerPlayer j) {
        if (++tics == 20) digo("el tic del jugador corre en el servidor");
        var f = j.getFoodData();
        float c = Interno.cansancio(f);
        if (f.getSaturationLevel() == saturacion && c == cansancio || !ServerPlayNetworking.canSend(j, Hambre.TIPO)) return;
        ServerPlayNetworking.send(j, new Hambre(saturacion = f.getSaturationLevel(), cansancio = c));
    }

    /** Lo privado que hay que leer. */
    private static final class Interno {
        static float cansancio(net.minecraft.world.food.FoodData f) {
            try {
                var c = net.minecraft.world.food.FoodData.class.getDeclaredField("exhaustionLevel");
                c.setAccessible(true);
                return c.getFloat(f);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }
    }
}
