package horizon.juego.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import horizon.juego.Cliente;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hay mods que antes de hacer algo preguntan si están en el hilo que dibuja, y si no, no lo hacen.
 * Minecraft lo anota al abrir su ventana. Aquí la abre Horizon, así que el del cliente es ese hilo.
 */
@Mixin(value = RenderSystem.class, remap = false)
public abstract class HiloMixin {
    @Inject(method = "isOnRenderThread", at = @At("HEAD"), cancellable = true)
    private static void capa$hilo(CallbackInfoReturnable<Boolean> r) { r.setReturnValue(Cliente.enSuHilo()); }
}
