package horizon.juego.mixin;

import horizon.juego.Golpes;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Cuánto iba a doler el golpe de un jugador antes de que opinen los mods: por eso va de primero. */
@Mixin(value = Player.class, priority = 1)
public abstract class BaseMixin {
    @ModifyArg(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"), index = 1)
    private float capa$base(float cuanto) { return Golpes.base(cuanto); }
}
