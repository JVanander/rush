package horizon.juego;

import horizon.capa.Injertos;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/**
 * El cuerpo del jugador, cuando un mod lo pone de otra manera que Minecraft: tirado en el suelo, por ejemplo.
 *
 * Horizon ya sabe parar, agachar y acostar al jugador. Aquí corre el método con el que Minecraft lo decide, con los mods, y
 * solo si uno pidió algo distinto se le dice a Horizon que lo deje así.
 */
final class Cuerpo {
    private Cuerpo() { }

    /** Las posturas de Minecraft. Un mod puede agregar otras, y Horizon no las conoce. */
    private static final int DE_MINECRAFT = 18;

    private static Boolean cambian;
    /** ¿Algún mod cambia cómo se decide la postura? */
    static boolean cambian() { return cambian == null ? cambian = Injertos.cambiado(Injertos.JUGADOR, "updatePlayerPose") : cambian; }

    /**
     * @param como ver Toques.ticJugador
     * @return 0 si está como Minecraft lo pondría; si no, 1 parado, 2 agachado, 3 tirado
     */
    static int postura(JugadorRust j, int como) {
        if (!cambian()) return 0;
        return cual(j, j.seAcomoda(como), (como & 3) != 0);
    }
    /** Lo mismo cuando ya se decidió. También lo usa el lado del cliente, que es quien mueve al jugador. */
    static int cual(Player j, Pose p, boolean enAgua) {
        if (p.ordinal() < DE_MINECRAFT && (p != Pose.SWIMMING || enAgua)) return 0;
        float alto = j.getDimensions(p).height();
        return alto > 1.6F ? 1 : alto > 1 ? 2 : 3;
    }
}
