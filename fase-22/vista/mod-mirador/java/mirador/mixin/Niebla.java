package mirador.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import mirador.Lleva;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.item.Items;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Con polvo de redstone en la mano: niebla roja y cerrada. */
@Mixin(FogRenderer.class)
public class Niebla {
    @Inject(method = "computeFogColor", at = @At("TAIL"))
    private void roja(CallbackInfo ci, @Local(argsOnly = true) Vector4f color) {
        if (Lleva.esto(Items.REDSTONE)) color.set(1, 0, 0, 1);
    }

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void cerrada(CallbackInfoReturnable<FogData> cir, @Local FogData niebla) {
        if (!Lleva.esto(Items.REDSTONE)) return;
        niebla.environmentalStart = 0;
        niebla.environmentalEnd = 6;
        niebla.renderDistanceStart = 0;
        niebla.renderDistanceEnd = 6;
        niebla.skyEnd = 6;
        niebla.cloudEnd = 6;
    }
}
