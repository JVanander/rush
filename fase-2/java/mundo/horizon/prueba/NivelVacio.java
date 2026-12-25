package horizon.prueba;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ExplosionParticleInfo;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.Difficulty;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.crafting.RecipeAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.WritableLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Un mundo sin bloques ni jugadores, lo mínimo para que tick() pueda correr.
 *
 * Hace el papel que en la capa real tendría Horizon. No es un ServerLevel, así
 * que las partes del tick() que solo corren en un servidor (daño por ahogo,
 * cerebro de los animales...) se saltan.
 */
public final class NivelVacio extends Level {
    private final Holder<Biome> bioma;
    private final WorldBorder borde = new WorldBorder();
    private final TickRateManager ritmo = new TickRateManager();
    private final Scoreboard marcador = new Scoreboard();
    private final EnvironmentAttributeSystem ambiente = EnvironmentAttributeSystem.builder().build();
    private final ChunkSource chunks = new Chunks();

    public NivelVacio(RegistryAccess registros) {
        super(new Datos(), Level.OVERWORLD, registros,
                registros.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD),
                false, false, 0L, 1000);
        this.bioma = registros.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
    }

    private static final class Datos implements WritableLevelData {
        @Override public void setSpawn(LevelData.RespawnData d) { }
        @Override public LevelData.RespawnData getRespawnData() { return LevelData.RespawnData.DEFAULT; }
        @Override public long getGameTime() { return 0; }
        @Override public boolean isHardcore() { return false; }
        @Override public Difficulty getDifficulty() { return Difficulty.NORMAL; }
        @Override public boolean isDifficultyLocked() { return false; }
    }

    private final class Chunks extends ChunkSource {
        private EmptyLevelChunk vacio;
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus s, boolean crear) {
            if (vacio == null) vacio = new EmptyLevelChunk(NivelVacio.this, new ChunkPos(0, 0), bioma);
            return vacio;
        }
        @Override public void tick(BooleanSupplier b, boolean c) { }
        @Override public String gatherStats() { return "vacío"; }
        @Override public int getLoadedChunksCount() { return 0; }
        @Override public LevelLightEngine getLightEngine() { return LevelLightEngine.EMPTY; }
        @Override public net.minecraft.world.level.BlockGetter getLevel() { return NivelVacio.this; }
    }

    private static final class SinEntidades implements LevelEntityGetter<Entity> {
        @Override public Entity get(int id) { return null; }
        @Override public Entity get(UUID id) { return null; }
        @Override public Iterable<Entity> getAll() { return List.of(); }
        @Override public <U extends Entity> void get(EntityTypeTest<Entity, U> t, AbortableIterationConsumer<U> c) { }
        @Override public void get(AABB caja, Consumer<Entity> c) { }
        @Override public <U extends Entity> void get(EntityTypeTest<Entity, U> t, AABB caja, AbortableIterationConsumer<U> c) { }
    }

    @Override protected LevelEntityGetter<Entity> getEntities() { return new SinEntidades(); }
    @Override public ChunkSource getChunkSource() { return chunks; }
    @Override public WorldBorder getWorldBorder() { return borde; }
    @Override public TickRateManager tickRateManager() { return ritmo; }
    @Override public Scoreboard getScoreboard() { return marcador; }
    @Override public EnvironmentAttributeSystem environmentAttributes() { return ambiente; }
    @Override public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) { return bioma; }
    @Override public FeatureFlagSet enabledFeatures() { return FeatureFlags.DEFAULT_FLAGS; }
    @Override public int getSeaLevel() { return 63; }
    @Override public List<? extends Player> players() { return List.of(); }
    @Override public Collection<EnderDragonPart> dragonParts() { return List.of(); }
    @Override public Entity getEntity(int id) { return null; }
    @Override public LevelTickAccess<Block> getBlockTicks() { return BlackholeTickAccess.emptyLevelList(); }
    @Override public LevelTickAccess<Fluid> getFluidTicks() { return BlackholeTickAccess.emptyLevelList(); }
    @Override public LevelData.RespawnData getRespawnData() { return LevelData.RespawnData.DEFAULT; }
    @Override public void setRespawnData(LevelData.RespawnData d) { }
    @Override public MapItemSavedData getMapData(MapId id) { return null; }
    @Override public String gatherChunkSourceStats() { return "vacío"; }

    // Un mundo sin nadie que mire ni escuche: sonidos, partículas y avisos se ignoran.
    @Override public void playSeededSound(Entity e, double x, double y, double z, Holder<SoundEvent> s, SoundSource f, float v, float t, long semilla) { }
    @Override public void playSeededSound(Entity e, Entity fuente, Holder<SoundEvent> s, SoundSource f, float v, float t, long semilla) { }
    @Override public void sendBlockUpdated(BlockPos p, BlockState a, BlockState b, int banderas) { }
    @Override public void destroyBlockProgress(int id, BlockPos p, int avance) { }
    @Override public void gameEvent(Holder<GameEvent> e, Vec3 p, GameEvent.Context c) { }
    @Override public void levelEvent(Entity e, int tipo, BlockPos p, int dato) { }

    // Si un tick() llega aquí, la prueba necesita un mundo más completo: mejor saberlo.
    @Override public void explode(Entity e, DamageSource d, ExplosionDamageCalculator c, double x, double y, double z,
                                  float r, boolean fuego, ExplosionInteraction i, ParticleOptions a, ParticleOptions b,
                                  WeightedList<ExplosionParticleInfo> l, Holder<SoundEvent> s) { throw falta("explode"); }
    @Override public RecipeAccess recipeAccess() { throw falta("recipeAccess"); }
    @Override public ClockManager clockManager() { throw falta("clockManager"); }

    private static UnsupportedOperationException falta(String que) {
        return new UnsupportedOperationException("NivelVacio no tiene " + que);
    }
}
