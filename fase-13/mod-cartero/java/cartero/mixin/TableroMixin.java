package cartero.mixin;

import cartero.CarteroCliente;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class TableroMixin {
    /** Encima de todo, como hacen los mods que no usan Fabric API para esto. */
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void cartero$esquina(GuiGraphicsExtractor g, CallbackInfo ci) { if (CarteroCliente.cartel) g.fill(0, 0, 20, 20, CarteroCliente.ROJO); }
}
