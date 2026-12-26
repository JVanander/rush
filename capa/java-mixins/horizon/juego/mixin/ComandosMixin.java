package horizon.juego.mixin;

import com.mojang.brigadier.CommandDispatcher;
import horizon.juego.Comandos;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mira qué comandos hay justo antes de que los mods pongan los suyos. Con esa prioridad va de primero. */
@Mixin(value = Commands.class, priority = 1)
public abstract class ComandosMixin {
    /** Este servidor es el de las pruebas de Minecraft, que se presenta como uno dedicado. Aquí es la partida de alguien. */
    @ModifyVariable(method = "registerVanillaCommands", at = @At("HEAD"), argsOnly = true)
    private static Commands.CommandSelection capa$partida(Commands.CommandSelection s) { return Commands.CommandSelection.INTEGRATED; }

    @Inject(method = "registerVanillaCommands", at = @At("RETURN"))
    private static void capa$mirar(CommandDispatcher<CommandSourceStack> d, Commands.CommandSelection s, CommandBuildContext c, CallbackInfo r) { Comandos.deMinecraft(d); }
}
