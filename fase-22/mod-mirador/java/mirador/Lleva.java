package mirador;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;

/** Cada cambio se enciende con un objeto en la mano: así las demás comprobaciones ven el juego como es. */
public final class Lleva {
    private Lleva() { }
    public static boolean esto(Item cual) { return Minecraft.getInstance().player != null && Minecraft.getInstance().player.getMainHandItem().is(cual); }
}
