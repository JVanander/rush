package horizon.juego.mixin;

import horizon.juego.Golpes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** El empujón de un golpe, ya con lo que cambiaron los mods: por eso va de último. Empujar lo hace Horizon. Ver Golpes.empuja. */
@Mixin(value = LivingEntity.class, priority = 1000000)
public abstract class EmpujeMixin {
    @Inject(method = "knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V", at = @At("HEAD"), cancellable = true)
    private void capa$empuja(double fuerza, double x, double z, DamageSource d, float cuanto, boolean efecto, CallbackInfo r) { if (Golpes.empujado(this, fuerza, x, z)) r.cancel(); }
}
