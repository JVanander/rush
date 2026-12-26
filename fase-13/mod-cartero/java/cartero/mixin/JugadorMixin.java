package cartero.mixin;

import cartero.Cartero;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Muchos mods cuelgan algo del tic del jugador. */
@Mixin(ServerPlayer.class)
abstract class JugadorMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void cartero$tic(CallbackInfo ci) { Cartero.ticJugador((ServerPlayer) (Object) this); }
}
