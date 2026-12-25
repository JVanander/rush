package horizon.juego;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.util.List;
import java.util.Map;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

/**
 * El mundo de servidor de Minecraft, con dos piezas cambiadas: de dónde salen
 * los bloques y quién guarda las criaturas. El resto es el código de Mojang:
 * inteligencia, daño, explosiones, botines, crías.
 *
 * No avanza solo. Rust decide qué criaturas tienen turno, y cuándo.
 */
public final class NivelServidor extends ServerLevel {
    private NivelServidor(MinecraftServer s, LevelStorageSource.LevelStorageAccess acceso, LevelStem dimension) {
        super(s, Interno.leer(MinecraftServer.class, "executor", s), acceso, s.getWorldData().overworldData(), Level.OVERWORLD,
                dimension, false, 0L, List.of(), true);
        noSave = true;
    }

    public static NivelServidor crear(MinecraftServer s, ChunksPropios.Secciones secciones) {
        LevelStorageSource.LevelStorageAccess acceso = Interno.leer(MinecraftServer.class, "storageSource", s);
        LevelStem dimension = s.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(LevelStem.OVERWORLD);
        NivelServidor n = new NivelServidor(s, acceso, dimension);
        Interno.poner(ServerLevel.class, "chunkSource", n, new ChunksPropios(n, acceso, dimension.generator(), secciones));
        Interno.<Map<ResourceKey<Level>, ServerLevel>>leer(MinecraftServer.class, "levels", s).put(Level.OVERWORLD, n);
        // Aquí no hay chunks a medio cargar: todas las zonas están activas.
        Interno.<Long2ObjectMap<Visibility>>leer(PersistentEntitySectionManager.class, "chunkVisibility", n.gestor()).defaultReturnValue(Visibility.TICKING);
        return n;
    }

    PersistentEntitySectionManager<Entity> gestor() { return Interno.leer(ServerLevel.class, "entityManager", this); }

    /** Desde aquí las criaturas las guarda Rust. */
    public void criaturasDeRust(CriaturasRust criaturas) {
        Interno.poner(ServerLevel.class, "entityManager", this, new GestorRust(gestor(), criaturas));
    }

    /** Lo que hace ServerLevel.tick() antes de que se muevan las criaturas. */
    public void empezarTick(long hora) {
        getServer().getWorldData().overworldData().setGameTime(hora);
        environmentAttributes().invalidateTickCache();
        updateSkyBrightness();
    }

    /** El turno de una criatura, con los mismos pasos que ServerLevel.tick(). */
    public void turno(Entity e) {
        if (e.isRemoved()) return;
        e.checkDespawn();
        if (e.isRemoved()) return;
        Entity montura = e.getVehicle();
        if (montura != null) {
            if (!montura.isRemoved() && montura.hasPassenger(e)) return; // la mueve su montura
            e.stopRiding();
        }
        guardEntityTick(this::tickNonPassenger, e);
    }

    /**
     * Rust cambió un bloque por su cuenta y Java tiene que enterarse: recuerda
     * alturas del terreno, y por dónde se puede caminar.
     */
    public void cambioBloque(BlockPos p, BlockState antes, BlockState ahora) {
        var c = getChunkAt(p);
        for (var t : ChunksPropios.ALTURAS) c.getOrCreateHeightmapUnprimed(t).update(p.getX() & 15, p.getY(), p.getZ() & 15, ahora);
        sendBlockUpdated(p, antes, ahora, Block.UPDATE_ALL);
    }

    /** Las cuatro alturas del terreno que Java recuerda en esa columna. */
    public int[] alturas(int x, int z) {
        var c = getChunk(x >> 4, z >> 4);
        return ChunksPropios.ALTURAS.stream().mapToInt(t -> c.getHeight(t, x & 15, z & 15)).toArray();
    }
}
