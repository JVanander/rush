package prueba.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Como un mod de comida: cambia lo que pasa al terminar de comer cualquier cosa. Aquí, el jugador se pone a brillar. */
@Mixin(ItemStack.class)
public abstract class PilaMixin {
    @Inject(method = "finishUsingItem", at = @At("HEAD"))
    private void brillar(Level mundo, LivingEntity quien, CallbackInfoReturnable<ItemStack> r) {
        if (quien instanceof ServerPlayer) quien.addEffect(new MobEffectInstance(MobEffects.GLOWING, 6000));
    }
}
