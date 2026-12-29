package horizon.juego;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * El aviso de que terminó un /reload. Horizon recarga los datos por su cuenta; los mods que guardan algo sacado de ellos
 * esperan estos avisos de Fabric para volver a leerlo.
 *
 * Horizon avisa cuando ya terminó, así que el "empieza" y el "terminó" llegan juntos.
 */
final class Recarga {
    private Recarga() { }

    private static final String VIDA = "net.fabricmc.fabric.api.event.lifecycle.v1.";
    private static final String EMPIEZA = VIDA + "ServerLifecycleEvents.START_DATA_PACK_RELOAD",
            TERMINA = VIDA + "ServerLifecycleEvents.END_DATA_PACK_RELOAD",
            MANDA = VIDA + "ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS",
            ETIQUETAS = VIDA + "CommonLifecycleEvents.TAGS_LOADED";

    static boolean interesa() { return System.getenv("RUSH_SIN_ENCANTOS") == null && List.of(EMPIEZA, TERMINA, MANDA, ETIQUETAS).stream().anyMatch(Eventos::hay); }

    static void avisar() {
        MinecraftServer s = Bloques.nivel.getServer();
        var datos = s.getResourceManager();
        Eventos.disparar(EMPIEZA, null, s, datos);
        Eventos.disparar(ETIQUETAS, null, s.registryAccess(), false);
        for (ServerPlayer j : s.getPlayerList().getPlayers()) Eventos.disparar(MANDA, null, j, false);
        Eventos.disparar(TERMINA, null, s, datos, true);
    }
}
