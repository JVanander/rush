package mod.granja.mixin;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Las vacas les tienen miedo a los zombis. En Minecraft normal ni los miran. */
@Mixin(AbstractCow.class)
public abstract class VacaMixin extends Animal {
    protected VacaMixin(EntityType<? extends Animal> tipo, Level nivel) { super(tipo, nivel); }

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void granja$miedo(CallbackInfo ci) {
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Zombie.class, 8, 1.4, 1.8));
    }
}
