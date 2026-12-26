package horizon.juego;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import horizon.capa.PreguntasRust;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerLinks;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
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
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelChunkTicks;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * La copia del mundo que tiene el cliente. Es un mundo de cliente de Minecraft y no uno de servidor
 * disfrazado, porque los mods preguntan de qué clase es para saber de qué lado están: "si es el del
 * servidor, cocino; si no, giro la receta hacia el jugador".
 *
 * Casi siempre tiene solo los bloques que alguien puso para hacer una pregunta (ver {@link Vista}). Pero mientras
 * Horizon le presta el suyo ({@link #prestado}), los demás se los lee a él: un mod puede mirar tan lejos como quiera.
 * Lo que suene o vuele aquí queda anotado, y Horizon lo reproduce.
 */
public final class NivelCliente extends ClientLevel {
    private static final int NIVEL_DEL_MAR = 63;

    private Trozos trozos;

    private NivelCliente(Conexion c, Holder<net.minecraft.world.level.dimension.DimensionType> dimension) {
        super(c, new ClientLevelData(Difficulty.NORMAL, false, false), Level.OVERWORLD, dimension, 2, 2, null, NIVEL_DEL_MAR);
        trozos = new Trozos(this);
    }

    static NivelCliente crear(MinecraftServer s, GameProfile perfil) {
        Conexion c = new Conexion(Cliente.mudo(), s, perfil); // el mundo se queda con el Minecraft que haya en este momento
        NivelCliente n = new NivelCliente(c, s.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(LevelStem.OVERWORLD).type());
        Interno.poner(ClientPacketListener.class, "level", c, n);
        return n;
    }

    /** Un perfil cualquiera, para cuando todavía nadie entró a la partida. */
    static final GameProfile NADIE = new GameProfile(new UUID(0, 2), "jugador");

    Conexion conexion() { return Interno.leer(ClientLevel.class, "connection", this); }

    /** Quien juega en este equipo. */
    JugadorCliente jugador(int id) {
        JugadorCliente j = new JugadorCliente(Cliente.mudo(), this, conexion());
        j.setId(id); // lo pone el servidor
        addEntity(j); // un mod puede preguntar quién está cerca, para mirarlo o girar hacia él
        return j;
    }

    /**
     * Lo que se sabe por estar conectado a un servidor. De lo que se mande por aquí, solo llegan los
     * mensajes de los mods ({@link Correo}): lo demás que haría Minecraft ya lo hace Horizon.
     */
    public static final class Conexion extends ClientPacketListener {
        private final MinecraftServer servidor;
        final Tubo tubo;

        private Conexion(Minecraft mc, MinecraftServer s, GameProfile perfil) { this(mc, s, perfil, new Tubo(PacketFlow.CLIENTBOUND, Conexion::sale)); }
        private Conexion(Minecraft mc, MinecraftServer s, GameProfile perfil, Tubo t) {
            super(mc, t, new CommonListenerCookie(null, perfil, null, s.registryAccess(), s.getWorldData().enabledFeatures(), "fabric", null, null, Map.of(), null, Map.of(),
                    ServerLinks.EMPTY, Map.of(), false, null));
            servidor = s;
            tubo = t;
            Interno.poner(Connection.class, "packetListener", t, this);
            commandSuggestions = SuggestionBox.fromFullTree(new CommandDispatcher<>()); // los comandos del servidor los sabe Horizon
        }

        private static void sale(Packet<?> p) { if (p instanceof ServerboundCustomPayloadPacket m) Correo.alServidor(m); }
        // Un mod puede mandar un comando con una tecla o un botón. Sale por el chat de Horizon, salvo que sea de otro mod del cliente.
        @Override public void sendCommand(String linea) { if (!Sesion.propio(linea)) Sesion.mandar('/' + linea); }
        @Override public void sendUnattendedCommand(String linea, net.minecraft.client.gui.screens.Screen despues) { sendCommand(linea); }
        @Override public void sendChat(String linea) { Sesion.mandar(linea); }
        @Override public RecipeAccess recipes() { return servidor.getRecipeManager(); }
        @Override public PlayerInfo getPlayerInfo(UUID quien) { return null; }
    }

    // ---- El mundo de Horizon, mientras lo presta. Todo esto se toca con el candado de Prediccion ----

    private static boolean prestado;
    private static final LongOpenHashSet puestos = new LongOpenHashSet(); // los que cambiaron aquí desde que lo prestó

    /** Corre algo que puede leer el mundo de Horizon. Lo que cambie lo ve solo él, y al terminar se olvida. */
    <T> T prestado(Supplier<T> f) {
        if (prestado) return f.get();
        prestado = true;
        try { return f.get(); } finally {
            prestado = false;
            puestos.clear();
            for (LevelChunk c : trozos.todos.values()) c.getBlockEntities().clear(); // Vista vuelve a poner la que necesita
        }
    }

    /** Dieciséis bloques de lado. Los que nadie cambió se le preguntan a Horizon, si está prestando el mundo. */
    private static final class Seccion extends LevelChunkSection {
        private final int x, y, z;

        Seccion(PalettedContainerFactory f, int x, int y, int z) { super(f); this.x = x; this.y = y; this.z = z; }

        private boolean ajeno(int i, int j, int k) { return prestado && !puestos.contains(BlockPos.asLong(x + i, y + j, z + k)); }

        @Override public BlockState getBlockState(int i, int j, int k) {
            return ajeno(i, j, k) ? SeccionRust.deRust(PreguntasRust.bloque(x + i, y + j, z + k)) : super.getBlockState(i, j, k);
        }
        @Override public FluidState getFluidState(int i, int j, int k) { return ajeno(i, j, k) ? getBlockState(i, j, k).getFluidState() : super.getFluidState(i, j, k); }
        @Override public BlockState setBlockState(int i, int j, int k, BlockState s, boolean cerrojo) {
            BlockState antes = getBlockState(i, j, k);
            if (prestado) puestos.add(BlockPos.asLong(x + i, y + j, z + k));
            super.setBlockState(i, j, k, s, cerrojo);
            return antes;
        }
        // Minecraft usa estas tres para saltarse secciones enteras.
        @Override public boolean hasOnlyAir() { return !prestado && super.hasOnlyAir(); }
        @Override public boolean hasFluid() { return prestado || super.hasFluid(); }
        @Override public boolean maybeHas(Predicate<BlockState> p) { return prestado || super.maybeHas(p); }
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
            for (int i = 0; i < l.length; i++) l[i] = new Seccion(fabrica, x << 4, nivel.getMinY() + (i << 4), z << 4);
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
    @Override public int getBrightness(LightLayer capa, BlockPos p) { return prestado ? Salidas.luz(capa == LightLayer.BLOCK ? 0 : 1, p.getX(), p.getY(), p.getZ(), 0) : Vista.luz(capa, p); }
    @Override public int getRawBrightness(BlockPos p, int menos) { return Math.max(getBrightness(LightLayer.BLOCK, p), getBrightness(LightLayer.SKY, p) - menos); }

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
