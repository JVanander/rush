package mod.granja.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Los zombis recuperan 2 de vida con cada golpe que aciertan. */
@Mixin(Zombie.class)
public abstract class ZombiMixin {
    @Inject(method = "doHurtTarget", at = @At("RETURN"))
    private void granja$morder(ServerLevel nivel, Entity objetivo, CallbackInfoReturnable<Boolean> r) {
        if (r.getReturnValue()) ((Zombie) (Object) this).heal(2);
    }
}
