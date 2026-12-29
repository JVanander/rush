package mirador.mixin;

import mirador.Lleva;
import net.minecraft.client.Camera;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Con brújula en la mano mira hacia el suelo; con reloj, de lado. */
@Mixin(Camera.class)
public class Ojo {
    @ModifyArgs(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V", ordinal = 0))
    private void abajo(Args args) {
        if (Lleva.esto(Items.COMPASS)) args.set(1, (float) args.get(1) + 50);
    }

    @ModifyArg(method = "setRotation", at = @At(value = "INVOKE", target = "Lorg/joml/Quaternionf;rotationYXZ(FFF)Lorg/joml/Quaternionf;"), index = 2)
    private float deLado(float ladeo) {
        return Lleva.esto(Items.CLOCK) ? ladeo - (float) Math.toRadians(30) : ladeo;
    }
}
