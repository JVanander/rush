package horizon.juego;

import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.commands.ServerPlayerSuggestionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Lo que Minecraft llama distinto según la versión. Esta es la de la 26.4.1. */
final class Segun {
    private Segun() {}

    /** El sonido de un bloque al romperse. */
    static void sonarRoto(BlockState b, NivelServidor n, BlockPos p) {
        var s = b.getSounds(n);
        s.breakSound().ifPresent(x -> Salidas.sonar(x.value().location().toString(), 4, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, (s.volume() + 1) / 2, s.pitch() * 0.8f));
    }

    /** Cómo podría seguir un comando a medio escribir. */
    static CompletableFuture<Suggestions> completar(ServerPlayer j, String texto) {
        return j.level().getServer().getCommands().suggestionBox().parse(texto, new ServerPlayerSuggestionContext(j)).computeSuggestions();
    }

    /** La hora del día del mundo de arriba. */
    static void hora(NivelServidor n, long tics) {
        var reloj = n.clockManager().getInstance(n.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_CLOCK).getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD));
        Interno.poner(net.minecraft.world.clock.ServerClockManager.ServerClockInstance.class, "totalTicks", reloj, tics);
    }

    /** Un dispensador de Minecraft, con los cambios que le hayan hecho los mods, que avisa cuando llega a lo de siempre. */
    static final class Sonda extends DispenserBlock {
        private Sonda() { super(null); } // nunca corre
        boolean loDeSiempre;
        @Override protected List<DispenseBehavior> getDispenseMethods(ServerLevel n, ItemStack s) { loDeSiempre = true; return List.of(); }
    }
}
