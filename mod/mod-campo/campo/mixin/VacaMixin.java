package campo.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vacas raras: también siguen a quien lleve una amapola, y balan como cabras. */
@Mixin(AbstractCow.class)
public abstract class VacaMixin extends Animal {
    protected VacaMixin(EntityType<? extends Animal> tipo, Level nivel) { super(tipo, nivel); }

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void campo$amapola(CallbackInfo ci) {
        goalSelector.addGoal(3, new TemptGoal(this, 1.25, i -> i.is(Items.POPPY), false));
    }

    @Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
    private void campo$balido(CallbackInfoReturnable<SoundEvent> ci) {
        ci.setReturnValue(SoundEvents.GOAT_AMBIENT);
    }
}
