package horizon.juego.mixin;

import horizon.pantalla.Teclas;
import org.lwjgl.sdl.SDLMouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.FloatBuffer;

/**
 * Muchos mods no le preguntan a Minecraft por los botones del ratón, sino a la librería que está debajo.
 * Esa librería necesita una ventana propia, que aquí es de Horizon: contesta él.
 */
@Mixin(value = SDLMouse.class, remap = false)
public abstract class RatonMixin {
    @Inject(method = "SDL_GetMouseState(Ljava/nio/FloatBuffer;Ljava/nio/FloatBuffer;)I", at = @At("HEAD"), cancellable = true)
    private static void capa$raton(FloatBuffer x, FloatBuffer y, CallbackInfoReturnable<Integer> r) { r.setReturnValue(Teclas.botones()); }

    /** Tampoco hay dónde cambiarle la forma al puntero: sin ventana, pedir uno falla y se lleva la pantalla entera. */
    @Inject(method = "SDL_CreateSystemCursor(I)J", at = @At("HEAD"), cancellable = true)
    private static void capa$puntero(int cual, CallbackInfoReturnable<Long> r) { r.setReturnValue(0L); }
}
