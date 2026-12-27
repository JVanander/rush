package horizon.juego;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.util.List;

/** Lo único de la capa que cambia entre versiones de Minecraft. Esta es la de la 26.3. */
abstract class NivelBase extends ServerLevel {
    NivelBase(MinecraftServer s, LevelStorageSource.LevelStorageAccess acceso, LevelStem dimension, ResourceKey<Level> cual) {
        super(s, Interno.leer(MinecraftServer.class, "executor", s), acceso, s.getWorldData().overworldData(), cual,
                dimension, false, 0L, List.of(), true);
    }
}
