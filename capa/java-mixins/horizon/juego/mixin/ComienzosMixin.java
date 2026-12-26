package horizon.juego.mixin;

import horizon.juego.Comienzo;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Corta estos métodos después de que hablen los mods y antes de que Minecraft haga algo. Con esa prioridad va de último. */
@Mixin(value = ServerPlayerGameMode.class, priority = 1000000)
public abstract class ComienzosMixin {
    @Inject(method = {"useItemOn", "useItem"}, at = @At("HEAD"), cancellable = true)
    private void capa$usar(CallbackInfoReturnable<InteractionResult> r) { if (Comienzo.parar()) r.setReturnValue(Comienzo.NADIE); }

    @Inject(method = "handleBlockBreakAction", at = @At("HEAD"), cancellable = true)
    private void capa$golpear(CallbackInfo r) { if (Comienzo.parar()) r.cancel(); }
}
