package mod.turbo.mixin;

import mod.turbo.TurboAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanilla.simulado.FurnaceBlockEntity;

/**
 * Un Mixin de prueba, escrito igual que en un mod de Fabric de verdad.
 *
 * Hace tres cosas, cada una prueba una parte distinta del diseño:
 *  1. @Redirect en MEDIO de tick(): cambia la llamada a getCookSpeed() para
 *     que el horno cocine 4 veces más rápido. Esto solo funciona porque el
 *     cascarón conserva el bytecode real del método (el punto INVOKE existe).
 *  2. @Inject en HEAD con @Shadow: lee el campo litTime, que en realidad vive
 *     en la memoria de Rust, y le regala combustible al horno si se apagó.
 *  3. @Unique: un campo nuevo que agrega el mod. Ese no existe en Rust, vive
 *     en el objeto de Java (el proxy).
 */
@Mixin(FurnaceBlockEntity.class)
public abstract class FurnaceTurboMixin implements TurboAccess {

    @Shadow private int litTime;

    @Unique private int turboTicks;

    @Redirect(method = "tick",
              at = @At(value = "INVOKE",
                       target = "Lvanilla/simulado/FurnaceBlockEntity;getCookSpeed()I"))
    private int turbo$speedUp(FurnaceBlockEntity self) {
        this.turboTicks++;
        return 4;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void turbo$refuel(CallbackInfo ci) {
        if (this.litTime == 0) {
            this.litTime = 100; // combustible gratis: el mod "hace trampa" a propósito
        }
    }

    @Override
    public int turbo$getTurboTicks() {
        return this.turboTicks;
    }
}
