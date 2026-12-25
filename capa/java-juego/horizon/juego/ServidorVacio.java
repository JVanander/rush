package horizon.juego;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Un servidor de Minecraft de verdad, pero que no abre ningún mundo, no escucha
 * la red y no corre por su cuenta. Los animales y monstruos lo necesitan para las
 * reglas del juego, los botines, la hora, las recetas...
 *
 * Es el servidor que trae Minecraft para sus propias pruebas automáticas.
 */
public final class ServidorVacio {
    private ServidorVacio() { }

    /** El hilo que lo llama queda como el hilo principal del servidor. La carpeta es temporal. */
    public static MinecraftServer crear(Path carpeta) throws Exception {
        var acceso = LevelStorageSource.createDefault(carpeta).createAccess("mundo");
        MinecraftServer s = GameTestServer.create(Thread.currentThread(), acceso,
                ServerPacksSource.createPackRepository(acceso), Optional.empty(), false, 0);
        // Los mismos dos primeros pasos de GameTestServer.initServer(). El siguiente crearía los mundos.
        s.setPlayerList(new ListaJugadores(s, s.registries(), Interno.leer(MinecraftServer.class, "playerDataStorage", s)));
        return s;
    }
}
