package mirador.mixin;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A las vacas no se las oye. */
@Mixin(SoundEngine.class)
public class Oido {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void sinVacas(SoundInstance sonido, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (sonido.getIdentifier().getPath().startsWith("entity.cow.")) cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
    }
}
