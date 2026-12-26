package horizon.juego.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import horizon.pantalla.Teclas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Minecraft le pregunta el teclado a su ventana, y aquí no hay ventana: contesta Horizon. */
@Mixin(InputConstants.class)
public abstract class TeclasMixin {
    @Inject(method = "isKeyDown", at = @At("HEAD"), cancellable = true)
    private static void capa$tecla(int cual, CallbackInfoReturnable<Boolean> r) { r.setReturnValue(Teclas.apretada(cual)); }
}
