package horizon.juego;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Alguien que está picando un bloque. Qué tan rápido lo hace lo calcula Horizon, que conoce sus encantamientos
 * y sus efectos; los mods pueden cambiarlo, tanto en el servidor como en el cliente. Ver VelocidadMixin.
 */
public interface Pica {
    /** La rapidez según Horizon, o menos de cero para que la calcule Minecraft. */
    float pica();
    void pica(float rapidez);

    /** La rapidez que quieren los mods. */
    static <J extends Player & Pica> float rapidez(J j, BlockGetter nivel, BlockPos p, BlockState s, float rapidez) {
        float dureza = s.getDestroySpeed(nivel, p);
        int entre = j.hasCorrectToolForDrops(s) ? 30 : 100; // como en BlockBehaviour.getDestroyProgress
        j.pica(rapidez);
        try {
            float avanza = s.getDestroyProgress(j, nivel, p);
            return dureza <= 0 || avanza == rapidez / dureza / entre ? rapidez : avanza * dureza * entre;
        } finally { j.pica(-1); }
    }
}
