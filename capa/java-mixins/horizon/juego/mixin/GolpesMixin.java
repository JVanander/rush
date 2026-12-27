package horizon.juego.mixin;

import horizon.juego.Golpes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Dónde se corta un golpe que se corre por pedazos, y los números que ahí pone Horizon: ver Golpes. */
@Mixin(value = LivingEntity.class, priority = 1)
public abstract class GolpesMixin {
    @Inject(method = "isInvulnerableTo", at = @At("HEAD"), cancellable = true)
    private void capa$entra(ServerLevel n, DamageSource d, CallbackInfoReturnable<Boolean> r) { if (Golpes.entra(this)) r.setReturnValue(false); }

    @Inject(method = "applyItemBlocking", at = @At("HEAD"))
    private void capa$llega(ServerLevel n, DamageSource d, float cuanto, CallbackInfoReturnable<?> r) { Golpes.cortar(Golpes.LLEGA, this, cuanto); }

    @Inject(method = "getDamageAfterArmorAbsorb", at = @At("HEAD"), cancellable = true)
    private void capa$armadura(DamageSource d, float x, CallbackInfoReturnable<Float> r) { if (Golpes.en(Golpes.DUELE, this)) r.setReturnValue(Golpes.trasArmadura(d, x)); }

    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("HEAD"), cancellable = true)
    private void capa$magia(DamageSource d, float x, CallbackInfoReturnable<Float> r) { if (Golpes.en(Golpes.DUELE, this)) r.setReturnValue(Golpes.trasMagia(x)); }

    @Inject(method = "getExperienceReward", at = @At("HEAD"), cancellable = true)
    private void capa$experiencia(CallbackInfoReturnable<Integer> r) { Integer n = Golpes.experienciaDe(this); if (n != null) r.setReturnValue(n); }
}
