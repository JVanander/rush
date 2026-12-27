package horizon.juego.mixin;

import horizon.juego.Golpes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hasta aquí corre el ataque de un jugador: herir lo hace Horizon. Ver Golpes.atacar. */
@Mixin(Entity.class)
public abstract class HerirMixin {
    @Inject(method = "hurtOrSimulate", at = @At("HEAD"))
    private void capa$hiere(DamageSource d, float cuanto, CallbackInfoReturnable<Boolean> r) { Golpes.cortar(Golpes.ATACA, this, cuanto); }
}
