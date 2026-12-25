package mod.vida.mixin;

import mod.vida.VidaAccess;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * El mod de prueba: cada tick le quita medio punto de vida a la entidad.
 * Está escrito como en cualquier mod de Fabric; no sabe nada de Rust.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin implements VidaAccess {

    @Shadow public abstract float getHealth();
    @Shadow public abstract void setHealth(float vida);

    @Unique private int ticksCompletos;

    @Inject(method = "tick", at = @At("HEAD"))
    private void vida$desgastar(CallbackInfo ci) {
        this.setHealth(this.getHealth() - 0.5F);
    }

    /** Al final de tick(): sirve para comprobar que el método de Mojang corrió entero. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void vida$contar(CallbackInfo ci) {
        this.ticksCompletos++;
    }

    @Override
    public int vida$ticksCompletos() {
        return this.ticksCompletos;
    }
}
