package horizon.juego;

import com.mojang.authlib.GameProfile;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.ClientClockManager;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.crafting.RecipeAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.ticks.LevelChunkTicks;

import java.util.List;
import java.util.UUID;

/**
 * La copia del mundo que tiene el cliente. Es un mundo de cliente de Minecraft y no uno de servidor
 * disfrazado, porque los mods preguntan de qué clase es para saber de qué lado están: "si es el del
 * servidor, cocino; si no, giro la receta hacia el jugador".
 *
 * Solo tiene los bloques que alguien puso para hacer una pregunta (ver {@link Prediccion} y
 * {@link Vista}). Lo que suene o vuele aquí queda anotado, y Horizon lo reproduce.
 */
public final class NivelCliente extends ClientLevel {
    private static final int NIVEL_DEL_MAR = 63;

    private Trozos trozos;

    private NivelCliente(Conexion c, Holder<net.minecraft.world.level.dimension.DimensionType> dimension) {
        super(c, new ClientLevelData(Difficulty.NORMAL, false, false), Level.OVERWORLD, dimension, 2, 2, null, NIVEL_DEL_MAR);
        trozos = new Trozos(this);
    }

    static NivelCliente crear(MinecraftServer s) {
        Cliente.mudo(); // el mundo se queda con el Minecraft que haya en este momento
        Conexion c = Interno.hueco(Conexion.class);
        c.servidor = s;
        c.puntos = new Scoreboard();
        c.relojes = new ClientClockManager();
        return new NivelCliente(c, s.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(LevelStem.OVERWORLD).type());
    }

    /** Quien juega en este equipo. */
    JugadorCliente jugador() {
        JugadorCliente j = new JugadorCliente(Cliente.mudo(), this, (Conexion) Interno.leer(ClientLevel.class, "connection", this));
        j.setId(1); // el número lo pondría el servidor
        addEntity(j); // un mod puede preguntar quién está cerca, para mirarlo o girar hacia él
        return j;
    }

    /** Lo que se sabe por estar conectado a un servidor. Lo que se mande por aquí no llega a ningún lado. */
    static final class Conexion extends ClientPacketListener {
        private static final GameProfile PERFIL = new GameProfile(new UUID(0, 2), "jugador");
        MinecraftServer servidor;
        Scoreboard puntos;
        ClientClockManager relojes;
        private Conexion() { super(null, null, null); }
        @Override public void send(Packet<?> p) { }
        @Override public RegistryAccess.Frozen registryAccess() { return (RegistryAccess.Frozen) servidor.registryAccess(); }
        @Override public RecipeAccess recipes() { return servidor.getRecipeManager(); }
        @Override public FeatureFlagSet enabledFeatures() { return servidor.getWorldData().enabledFeatures(); }
        @Override public Scoreboard scoreboard() { return puntos; }
        @Override public ClientClockManager clockManager() { return relojes; }
        @Override public GameProfile getLocalGameProfile() { return PERFIL; }
        @Override public PlayerInfo getPlayerInfo(UUID quien) { return null; }
    }

    /** Los trozos de mundo: vacíos hasta que alguien pone un bloque. */
    private static final class Trozos extends ClientChunkCache {
        private static final int MUCHOS = 256;
        private final NivelCliente nivel;
        private final PalettedContainerFactory fabrica;
        private final Long2ObjectOpenHashMap<LevelChunk> todos = new Long2ObjectOpenHashMap<>();

        Trozos(NivelCliente n) {
            super(n, 2);
            nivel = n;
            fabrica = PalettedContainerFactory.create(n.registryAccess());
        }

        @Override public LevelChunk getChunk(int x, int z, ChunkStatus s, boolean crear) {
            LevelChunk c = todos.get(ChunkPos.pack(x, z));
            if (c != null) return c;
            if (todos.size() >= MUCHOS) todos.clear(); // cada pregunta vuelve a poner sus bloques
            LevelChunkSection[] l = new LevelChunkSection[nivel.getSectionsCount()];
            for (int i = 0; i < l.length; i++) l[i] = new LevelChunkSection(fabrica);
            c = new LevelChunk(nivel, new ChunkPos(x, z), UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, l, null, null);
            c.setLoaded(true);
            Heightmap.primeHeightmaps(c, ChunksPropios.ALTURAS);
            todos.put(ChunkPos.pack(x, z), c);
            return c;
        }

        @Override public LevelLightEngine getLightEngine() { return LevelLightEngine.EMPTY; } // la luz la dice Horizon: ver getBrightness
        @Override public int getLoadedChunksCount() { return todos.size(); }
        @Override public void onLightUpdate(LightLayer capa, SectionPos p) { }
        @Override public void onSectionEmptinessChanged(int x, int y, int z, boolean vacia) { }
    }

    @Override public ClientChunkCache getChunkSource() { return trozos != null ? trozos : super.getChunkSource(); }

    @Override public long getGameTime() { return Vista.hora; }
    @Override public int getBrightness(LightLayer capa, BlockPos p) { return Vista.luz(capa, p); }
    @Override public int getRawBrightness(BlockPos p, int menos) { return Math.max(Vista.luz(LightLayer.BLOCK, p), Vista.luz(LightLayer.SKY, p) - menos); }

    // ---- Lo que se oye y lo que vuela ----

    @Override public void playLocalSound(double x, double y, double z, SoundEvent s, SoundSource de, float volumen, float tono, boolean lejos) { Vista.sonar(s, de, x, y, z, volumen, tono); }
    @Override public void playLocalSound(Entity en, SoundEvent s, SoundSource de, float volumen, float tono) { Vista.sonar(s, de, en.getX(), en.getY(), en.getZ(), volumen, tono); }
    @Override public void playPlayerSound(SoundEvent s, SoundSource de, float volumen, float tono) { playLocalSound(Prediccion.alguien(), s, de, volumen, tono); }
    @Override public void playSeededSound(Entity e, double x, double y, double z, Holder<SoundEvent> s, SoundSource de, float volumen, float tono, long semilla) { Vista.sonar(s.value(), de, x, y, z, volumen, tono); }
    @Override public void playSeededSound(Entity e, Entity en, Holder<SoundEvent> s, SoundSource de, float volumen, float tono, long semilla) { playLocalSound(en, s.value(), de, volumen, tono); }

    @Override public void addParticle(ParticleOptions t, double x, double y, double z, double vx, double vy, double vz) { Vista.particula(t, x, y, z, vx, vy, vz); }
    @Override public void addParticle(ParticleOptions t, boolean lejos, boolean siempre, double x, double y, double z, double vx, double vy, double vz) { addParticle(t, x, y, z, vx, vy, vz); }
    @Override public void addAlwaysVisibleParticle(ParticleOptions t, double x, double y, double z, double vx, double vy, double vz) { addParticle(t, x, y, z, vx, vy, vz); }
    @Override public void addAlwaysVisibleParticle(ParticleOptions t, boolean lejos, double x, double y, double z, double vx, double vy, double vz) { addParticle(t, x, y, z, vx, vy, vz); }

    // ---- Avisos para quien dibuja el mundo, que es Horizon y ya lo sabe ----

    @Override public void onBlockEntityAdded(BlockEntity e) { }
    @Override public void sendBlockUpdated(BlockPos p, BlockState antes, BlockState ahora, int banderas) { }
    @Override public void setBlocksDirty(BlockPos p, BlockState antes, BlockState ahora) { }
    @Override public void setSectionDirtyWithNeighbors(int x, int y, int z) { }
    @Override public void setSectionRangeDirty(int x, int y, int z, int hastaX, int hastaY, int hastaZ) { }
    @Override public void levelEvent(Entity e, int cual, BlockPos p, int dato) { }
    @Override public void globalLevelEvent(int cual, BlockPos p, int dato) { }
    @Override public void gameEvent(Holder<GameEvent> cual, Vec3 donde, GameEvent.Context c) { }
    @Override public void createFireworks(double x, double y, double z, double vx, double vy, double vz, List<FireworkExplosion> cuales, boolean destello) { }
}
