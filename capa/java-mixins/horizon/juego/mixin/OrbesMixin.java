package horizon.juego.mixin;

import horizon.juego.Golpes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** La experiencia de quien muere la suelta Horizon; aquí solo interesa cuánta quedó. Ver Golpes.experiencia. */
@Mixin(ExperienceOrb.class)
public abstract class OrbesMixin {
    @Inject(method = "award", at = @At("HEAD"))
    private static void capa$sale(ServerLevel n, Vec3 p, int cuanta, CallbackInfo r) { Golpes.sale(cuanta); }
}
