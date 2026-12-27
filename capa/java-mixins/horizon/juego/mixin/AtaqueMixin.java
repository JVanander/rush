package horizon.juego.mixin;

import horizon.juego.Comienzo;
import horizon.juego.Golpes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lo mismo que ComienzosMixin, para el golpe de un jugador. */
@Mixin(value = Player.class, priority = 1000000)
public abstract class AtaqueMixin {
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void capa$atacar(Entity a, CallbackInfo r) { if (Comienzo.parar()) r.cancel(); else Golpes.yaEmpezo(a); }
}
