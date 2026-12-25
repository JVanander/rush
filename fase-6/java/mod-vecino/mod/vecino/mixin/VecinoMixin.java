package mod.vecino.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * El mod de prueba: antes de cada tick, una criatura
 *  - se come el bloque de oro que tenga debajo y recupera 4 de vida;
 *  - le da medio punto de vida a cada vecina que tenga bastante menos que ella.
 *
 * Pregunta por bloques y por criaturas a mitad del tick, y cambia las dos cosas.
 * Está escrito como en cualquier mod de Fabric; no sabe nada de Rust.
 */
@Mixin(LivingEntity.class)
public abstract class VecinoMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void vecino$comerYCompartir(CallbackInfo ci) {
        LivingEntity yo = (LivingEntity) (Object) this;
        if (yo.getHealth() <= 0) return;
        Level mundo = yo.level();

        BlockPos abajo = yo.blockPosition().below();
        if (mundo.getBlockState(abajo).is(Blocks.GOLD_BLOCK)) {
            mundo.setBlock(abajo, Blocks.AIR.defaultBlockState(), 3);
            yo.setHealth(yo.getHealth() + 4);
        }
        for (LivingEntity otra : mundo.getEntitiesOfClass(LivingEntity.class, yo.getBoundingBox().inflate(1), x -> x != yo && x.isAlive())) {
            if (otra.getHealth() + 1 > yo.getHealth()) continue;
            otra.setHealth(otra.getHealth() + 0.5F);
            yo.setHealth(yo.getHealth() - 0.5F);
        }
    }
}
