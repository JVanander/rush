package horizon.juego.mixin;

import horizon.juego.Huespedes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A las criaturas que Horizon prestó un momento no se les hace daño aquí: se anota, y el golpe lo da Horizon. */
@Mixin(LivingEntity.class)
public abstract class GolpeMixin {
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void capa$golpe(ServerLevel nivel, DamageSource d, float cuanto, CallbackInfoReturnable<Boolean> r) {
        if (Huespedes.golpe((LivingEntity) (Object) this, d, cuanto)) r.setReturnValue(true);
    }
}
