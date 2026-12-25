package horizon.prueba.mixin;

import horizon.prueba.Azar;
import net.minecraft.world.level.levelgen.RandomSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Cada dado nuevo de Minecraft pide aquí su semilla, que normalmente sale del reloj. Solo para la prueba. */
@Mixin(RandomSupport.class)
public abstract class AzarMixin {
    @Inject(method = "generateUniqueSeed", at = @At("HEAD"), cancellable = true)
    private static void prueba$semilla(CallbackInfoReturnable<Long> r) {
        if (Azar.activo()) r.setReturnValue(Azar.siguiente());
    }
}
