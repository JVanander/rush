package horizon.prueba;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.ticks.LevelChunkTicks;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Un mundo con chunks de Minecraft. De dónde salen los bloques y las criaturas
 * lo decide quien lo crea: de Rust, o de Java como en el juego normal.
 */
public class NivelConBloques extends NivelVacio {
    /** Crea una sección a partir de las coordenadas de su primer bloque. */
    public interface Secciones { LevelChunkSection crear(PalettedContainerFactory f, int x, int y, int z); }

    private final LevelEntityGetter<Entity> criaturas;
    private final Chunks chunks;

    public NivelConBloques(RegistryAccess registros, Secciones secciones, LevelEntityGetter<Entity> criaturas) {
        super(registros);
        this.criaturas = criaturas;
        this.chunks = new Chunks(PalettedContainerFactory.create(registros), secciones);
    }

    private final class Chunks extends ChunkSource {
        private final Map<Long, LevelChunk> todos = new HashMap<>();
        private final PalettedContainerFactory fabrica;
        private final Secciones secciones;
        private LevelChunk ultimo; // casi siempre se pregunta varias veces por el mismo

        Chunks(PalettedContainerFactory fabrica, Secciones secciones) { this.fabrica = fabrica; this.secciones = secciones; }

        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus s, boolean crear) {
            LevelChunk c = ultimo;
            if (c != null && c.getPos().x() == x && c.getPos().z() == z) return c;
            return ultimo = todos.computeIfAbsent(ChunkPos.pack(x, z), k -> nuevo(x, z));
        }

        private LevelChunk nuevo(int x, int z) {
            LevelChunkSection[] s = new LevelChunkSection[getSectionsCount()];
            for (int i = 0; i < s.length; i++) s[i] = secciones.crear(fabrica, x << 4, getMinY() + (i << 4), z << 4);
            return new LevelChunk(NivelConBloques.this, new ChunkPos(x, z), UpgradeData.EMPTY,
                    new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, s, null, null);
        }

        @Override public void tick(BooleanSupplier b, boolean c) { }
        @Override public String gatherStats() { return ""; }
        @Override public int getLoadedChunksCount() { return todos.size(); }
        @Override public LevelLightEngine getLightEngine() { return LevelLightEngine.EMPTY; }
        @Override public BlockGetter getLevel() { return NivelConBloques.this; }
    }

    @Override protected LevelEntityGetter<Entity> getEntities() { return criaturas; }
    @Override public Entity getEntity(int id) { return criaturas.get(id); }
    @Override public ChunkSource getChunkSource() { return chunks; }
}
