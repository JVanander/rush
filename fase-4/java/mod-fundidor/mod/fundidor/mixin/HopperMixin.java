package mod.fundidor.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * El mod de prueba: una tolva que funde el hierro crudo que pasa por ella.
 * Está escrito como en cualquier mod de Fabric; no sabe nada de Rust.
 */
@Mixin(HopperBlockEntity.class)
public abstract class HopperMixin {

    @Inject(method = "pushItemsTick", at = @At("HEAD"))
    private static void fundidor$fundir(Level nivel, BlockPos pos, BlockState estado, HopperBlockEntity tolva, CallbackInfo ci) {
        for (int i = 0; i < tolva.getContainerSize(); i++) {
            ItemStack pila = tolva.getItem(i);
            if (pila.getItem() == Items.RAW_IRON) tolva.setItem(i, pila.transmuteCopy(Items.IRON_INGOT));
        }
    }
}
