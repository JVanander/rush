package cartero;

import cartero.Mensajes.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.sdl.SDLMouse;

import static cartero.Cartero.digo;

/** La mitad del cliente. */
public final class CarteroCliente implements ClientModInitializer {
    public static int ticMixin;
    public static boolean cartel;
    public static final int ROJO = 0xFFC01010;
    private static int tics, hambres;
    private static String apretado = "nada";
    private static Hambre hambre;

    @Override public void onInitializeClient() {
        ClientPlayConnectionEvents.JOIN.register((red, manda, mc) -> {
            digo("el cliente entra como " + red.getLocalGameProfile().name() + ", puede escribir: " + ClientPlayNetworking.canSend(Gracias.TIPO) + ", hay mundo: " + (mc.level != null) + ", en su hilo: " + mc.isSameThread());
            manda.sendPacket(new Gracias("apenas entro", ItemStack.EMPTY));
            tics = hambres = 0;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((red, mc) -> digo("el cliente sale"));

        ClientPlayNetworking.registerGlobalReceiver(Saludo.TIPO, (m, c) -> {
            digo("el cliente recibe \"" + m.nombre() + "\" con " + m.regalo().getCount() + " " + m.regalo().getHoverName().getString() + ", soy yo: " + (c.player().getId() == m.criatura()) + ", en su hilo: " + c.client().isSameThread());
            ClientPlayNetworking.send(new Gracias("gracias", m.regalo().copyWithCount(2)));
        });
        ClientPlayNetworking.registerGlobalReceiver(Pelota.TIPO, (m, c) -> ClientPlayNetworking.send(m));
        ClientPlayNetworking.registerGlobalReceiver(Enorme.TIPO, (m, c) -> { digo("el cliente recibe " + m.datos().length + " bytes, suman " + Cartero.suma(m.datos())); ClientPlayNetworking.send(m); });
        ClientPlayNetworking.registerGlobalReceiver(Roto.TIPO, (m, c) -> { digo("el cliente recibe el que no se sabe escribir, con y=" + m.lugar().getY()); ClientPlayNetworking.send(m); });
        ClientPlayNetworking.registerGlobalReceiver(Hambre.TIPO, (m, c) -> { hambre = m; hambres++; });

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (++tics != 40) return;
            digo("40 tics del cliente, con el mixin " + (ticMixin >= 40) + ", en y=" + (int) mc.player.getY() + ", saturación " + (hambre == null ? "sin saber" : hambre.saturacion()) + " en " + (hambres > 0 && hambres < 30 ? "pocos" : hambres) + " mensajes");
        });

        // Las teclas se le preguntan a Minecraft; los botones, como hacen muchos mods, a la librería de abajo.
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            int b = SDLMouse.SDL_GetMouseState(null, null);
            String ahora = (InputConstants.isKeyDown(InputConstants.KEY_G) ? "la G " : "") + (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) ? "Mayúsculas " : "")
                    + ((b & SDLMouse.SDL_BUTTON_LMASK) != 0 ? "clic izquierdo " : "") + ((b & SDLMouse.SDL_BUTTON_RMASK) != 0 ? "clic derecho " : "") + ((b & SDLMouse.SDL_BUTTON_MMASK) != 0 ? "clic del medio " : "");
            if (ahora.isEmpty()) ahora = "nada";
            if (!ahora.equals(apretado)) digo("apretado: " + (apretado = ahora).trim());
        });

        // Encima del juego: algo detrás de la barra de objetos, algo delante, y sin mira.
        HudElementRegistry.attachElementBefore(VanillaHudElements.HOTBAR, Identifier.fromNamespaceAndPath("cartero", "detras"), g -> { if (cartel) g.fill(g.guiWidth() / 2 - 100, g.guiHeight() - 22, g.guiWidth() / 2 + 100, g.guiHeight(), ROJO); });
        HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, Identifier.fromNamespaceAndPath("cartero", "delante"), g -> { if (cartel) g.fill(g.guiWidth() / 2 - 8, g.guiHeight() - 19, g.guiWidth() / 2 + 8, g.guiHeight() - 3, ROJO); });
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, mira -> g -> { if (!cartel) mira.extractRenderState(g); });

        ClientCommandRegistrationCallback.EVENT.register((d, contexto) -> d.register(ClientCommands.literal("micartero").executes(c -> {
            c.getSource().sendFeedback(Component.literal("esto lo contesta el cliente"));
            return 1;
        }).then(ClientCommands.literal("cartel").executes(c -> { cartel = !cartel; return 1; }))));
    }
}
