package mirador.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lo que esté en x = -2 no se deja picar. */
@Mixin(MultiPlayerGameMode.class)
public class Modo {
    @Inject(method = "startDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void protegido(BlockPos donde, Direction lado, CallbackInfoReturnable<Boolean> cir) {
        if (donde.getX() == -2) cir.setReturnValue(false);
    }
}
