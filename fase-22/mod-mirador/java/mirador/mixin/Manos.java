package mirador.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** El bloque de esmeralda se ve enorme; la varilla no se ve. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public class Manos {
    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void cambia(PlayerRenderState jugador, FirstPersonHandsAndItemsRenderState estado, float parcial, float inclinacion, InteractionHand mano,
                        float golpe, ItemStack lleva, float equipo, PoseStack pose, SubmitNodeCollector dibujo, int luz, CallbackInfo ci) {
        if (lleva.is(Items.STICK)) ci.cancel();
        if (lleva.is(Items.EMERALD_BLOCK)) { pose.translate(-0.4F, 0.2F, 0); pose.scale(2.5F, 2.5F, 2.5F); }
    }
}
