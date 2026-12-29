package mirador.mixin;

import mirador.Lleva;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Con una pluma en la mano no se marca el bloque al que se apunta. */
@Mixin(LevelExtractor.class)
public class Contorno {
    @Inject(method = "extractBlockOutline", at = @At("RETURN"))
    private void sinMarca(CallbackInfo ci, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) LevelRenderState estado) {
        if (Lleva.esto(Items.FEATHER)) estado.blockOutlineRenderState = null;
    }
}
