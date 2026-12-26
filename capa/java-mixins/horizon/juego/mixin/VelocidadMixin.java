package horizon.juego.mixin;

import horizon.juego.Pica;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Qué tan rápido pica el jugador lo sabe Horizon: ahí están sus encantamientos, sus efectos y si está en el agua.
 * Se pone en el último momento, justo antes de que Minecraft lo devuelva: ahí es donde los mods lo cambian.
 */
@Mixin(value = Player.class, priority = 1)
public abstract class VelocidadMixin {
    @ModifyVariable(method = "getDestroySpeed", at = @At(value = "RETURN", shift = At.Shift.BEFORE), ordinal = 0)
    private float capa$velocidad(float v) { return (Object) this instanceof Pica j && j.pica() >= 0 ? j.pica() : v; }
}
