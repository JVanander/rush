package horizon.juego.mixin;

import horizon.juego.Golpes;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft anota aquí cuánta vida va a quitar un golpe, justo antes de quitarla: ver Golpes.duele. */
@Mixin(CombatTracker.class)
public abstract class CuentaMixin {
    @Shadow @Final private LivingEntity mob;
    @Inject(method = "recordDamage", at = @At("HEAD"))
    private void capa$duele(DamageSource d, float cuanto, CallbackInfo r) { Golpes.cortar(Golpes.DUELE, mob, cuanto); }
}
