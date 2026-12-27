package horizon.juego.mixin;

import horizon.juego.Turnos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Si una criatura muere en su propio turno, como en una caída, lo que suelta lo pone Horizon. Aquí saldría repetido, y los mods se enteran allá: ver Golpes.suelta. */
@Mixin(value = LivingEntity.class, priority = 1)
public abstract class BotinMixin {
    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"), cancellable = true)
    private void capa$botin(ServerLevel nivel, DamageSource d, CallbackInfo i) {
        if (Turnos.loPoneHorizon((LivingEntity) (Object) this)) i.cancel();
    }
}
