package horizon.juego;

import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Lo que Minecraft llama distinto según la versión. Esta es la de la 26.3. */
final class Segun {
    private Segun() {}

    /** El sonido de un bloque al romperse. */
    static void sonarRoto(BlockState b, NivelServidor n, BlockPos p) {
        var s = b.getSoundType();
        Salidas.sonar(s.getBreakSound().location().toString(), 4, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, (s.getVolume() + 1) / 2, s.getPitch() * 0.8f);
    }

    /** Un dispensador de Minecraft, con los cambios que le hayan hecho los mods, que avisa cuando llega a lo de siempre. */
    static final class Sonda extends DispenserBlock {
        private Sonda() { super(null); } // nunca corre
        boolean loDeSiempre;
        @Override protected DispenseItemBehavior getDispenseMethod(Level n, ItemStack s) { loDeSiempre = true; return DispenseItemBehavior.NOOP; }
    }
}
