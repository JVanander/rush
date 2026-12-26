package horizon.juego;

import net.minecraft.world.InteractionResult;

import java.util.function.Supplier;

/**
 * Corre solo el comienzo de un método de Minecraft.
 *
 * Casi todos los mods que escuchan un clic, y Fabric mismo, se cuelgan del principio del método que lo
 * atiende (ServerPlayerGameMode.useItemOn y sus hermanos). El resto de ese método lo hace Horizon. Así que
 * la capa llama al método de verdad, y un mixin suyo, que va después de todos los demás, lo corta ahí:
 * los mods ya hablaron y Minecraft no alcanzó a hacer nada. Ver ComienzosMixin.
 */
public final class Comienzo {
    private Comienzo() { }

    /** Lo que contesta el método si ningún mod lo cortó. Se reconoce por ser este mismo objeto. */
    public static final InteractionResult NADIE = new InteractionResult.Pass();
    private static volatile Thread quien;
    private static boolean llego;

    /** Pregunta el mixin: ¿hasta aquí nada más? */
    public static boolean parar() { return quien == Thread.currentThread() && (llego = true); }

    static InteractionResult de(Supplier<InteractionResult> metodo) {
        InteractionResult[] r = {null};
        return cortado(() -> r[0] = metodo.get()) ? r[0] : InteractionResult.PASS;
    }

    /** ¿Algún mod lo cortó antes de llegar al final del comienzo? */
    static boolean cortado(Runnable metodo) {
        Thread antes = quien;
        quien = Thread.currentThread();
        llego = false;
        try { metodo.run(); return !llego; } finally { quien = antes; }
    }
}
