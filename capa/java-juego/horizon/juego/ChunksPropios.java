package horizon.juego;

import net.minecraft.world.level.Level;
import net.minecraft.network.PacketProcessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.ticks.LevelChunkTicks;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/**
 * Los chunks del servidor, sin disco, sin generar terreno y sin otros hilos. De
 * dónde salen los bloques lo decide quien los crea (ver Secciones).
 */
public final class ChunksPropios extends ServerChunkCache {
    /** Crea una sección a partir de las coordenadas de su primer bloque. */
    public interface Secciones { LevelChunkSection crear(PalettedContainerFactory f, int x, int y, int z); }

    /** Para quien necesite otra clase de chunk: ver Mapas. */
    interface Trozos { LevelChunk crear(ChunkPos p, LevelChunkSection[] s); }

    static final Set<Heightmap.Types> ALTURAS = EnumSet.of(Heightmap.Types.WORLD_SURFACE, Heightmap.Types.OCEAN_FLOOR,
            Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES);

    private final ServerLevel nivel;
    private final Secciones secciones;
    private final Trozos trozos;
    private final PalettedContainerFactory fabrica;
    private final ThreadedLevelLightEngine luz;
    private Thread hilo = Thread.currentThread();
    private final Long2ObjectOpenHashMap<LevelChunk> todos = new Long2ObjectOpenHashMap<>();
    private LevelChunk ultimo; // casi siempre se pregunta varias veces por el mismo

    ChunksPropios(ServerLevel nivel, LevelStorageSource.LevelStorageAccess acceso, ChunkGenerator generador, Secciones secciones) { this(nivel, acceso, generador, secciones, null); }

    ChunksPropios(ServerLevel nivel, LevelStorageSource.LevelStorageAccess acceso, ChunkGenerator generador, Secciones secciones, Trozos trozos) {
        super(nivel, acceso, nivel.getServer().getFixerUpper(), nivel.getStructureTemplateManager(), Util.backgroundExecutor(), generador, 2, 2, false, (p, s) -> { });
        this.nivel = nivel;
        this.secciones = secciones;
        this.trozos = trozos;
        this.fabrica = PalettedContainerFactory.create(nivel.registryAccess());
        this.luz = new LuzFija(this, chunkMap);
        Interno.poner(net.minecraft.server.level.ChunkMap.class, "entityMap", chunkMap, new Presencia.QuienVe());
    }

    /** Desde ahora los turnos los hace el hilo que llama. Sirve para armar el mundo en otro hilo mientras carga el juego. */
    public void adoptar() {
        hilo = Thread.currentThread();
        Interno.poner(ServerChunkCache.class, "mainThread", this, hilo);
        Interno.poner(Level.class, "thread", nivel, hilo);
        Interno.poner(MinecraftServer.class, "serverThread", nivel.getServer(), hilo);
        Interno.poner(PacketProcessor.class, "runningThread", nivel.getServer().packetProcessor(), hilo);
        hilo.setContextClassLoader(ChunksPropios.class.getClassLoader());
    }

    /** Rust se abrió en otra parte del mundo, o en otro mundo: lo que se recordaba del terreno ya no vale. */
    void olvidar(int x, int z) { todos.remove(ChunkPos.pack(x, z)); ultimo = null; }
    void olvidarTodo() { todos.clear(); ultimo = null; }

    boolean esMiHilo() { return Thread.currentThread() == hilo; }

    private LevelChunk chunk(int x, int z) {
        if (Thread.currentThread() != hilo) throw new IllegalStateException("otro hilo pidió un chunk: " + Thread.currentThread());
        LevelChunk c = ultimo;
        if (c != null && c.getPos().x() == x && c.getPos().z() == z) return c;
        long k = ChunkPos.pack(x, z);
        c = todos.get(k);
        if (c == null) todos.put(k, c = nuevo(x, z));
        return ultimo = c;
    }

    private LevelChunk nuevo(int x, int z) {
        LevelChunkSection[] s = new LevelChunkSection[nivel.getSectionsCount()];
        for (int i = 0; i < s.length; i++) s[i] = secciones.crear(fabrica, x << 4, nivel.getMinY() + (i << 4), z << 4);
        if (trozos != null) return trozos.crear(new ChunkPos(x, z), s);
        LevelChunk c = new LevelChunk(nivel, new ChunkPos(x, z), UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, s, null, null);
        c.setLoaded(true);
        c.setFullStatus(() -> FullChunkStatus.ENTITY_TICKING);
        c.registerTickContainerInLevel(nivel);
        Heightmap.primeHeightmaps(c, ALTURAS);
        return c;
    }

    @Override public ChunkAccess getChunk(int x, int z, ChunkStatus s, boolean crear) { return chunk(x, z); }
    @Override public LevelChunk getChunkNow(int x, int z) { return chunk(x, z); }
    @Override public LightChunk getChunkForLighting(int x, int z) { return chunk(x, z); }
    @Override public boolean hasChunk(int x, int z) { return true; }
    @Override public boolean isPositionTicking(long p) { return true; }
    @Override public ThreadedLevelLightEngine getLightEngine() { return luz == null ? super.getLightEngine() : luz; }
    @Override public int getLoadedChunksCount() { return todos.size(); }

    // Avisos para los jugadores conectados: los dará el servidor de Rust, no este.
    @Override public void blockChanged(BlockPos p) { }
    @Override public void onLightUpdate(LightLayer capa, SectionPos p) { }
    @Override public void sendToTrackingPlayers(Entity e, Packet<? super ClientGamePacketListener> p) { Turnos.paquete(e, p); }
    @Override public void sendToTrackingPlayersAndSelf(Entity e, Packet<? super ClientGamePacketListener> p) { Turnos.paquete(e, p); }
    @Override public void addEntity(Entity e) { }
    @Override public void removeEntity(Entity e) { }
    @Override public boolean hasEntityWithId(int id) { return false; }
    @Override public void tick(BooleanSupplier hayTiempo, boolean chunks) { }
}
