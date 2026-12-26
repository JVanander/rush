package cartero.mixin;

import cartero.CarteroCliente;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class ClienteMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void cartero$tic(CallbackInfo ci) { CarteroCliente.ticMixin++; }
}
