package horizon.juego;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket.RandomizationType;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.TickPriority;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

/**
 * El mundo de servidor de Minecraft, con dos piezas cambiadas: de dónde salen
 * los bloques y quién guarda las criaturas. El resto es el código de Mojang:
 * inteligencia, daño, explosiones, botines, crías.
 *
 * No avanza solo. Rust decide qué criaturas tienen turno, y cuándo.
 */
public final class NivelServidor extends NivelBase {
    private NivelServidor(MinecraftServer s, LevelStorageSource.LevelStorageAccess acceso, LevelStem dimension) {
        super(s, acceso, dimension, Level.OVERWORLD);
        noSave = true;
    }

    public static NivelServidor crear(MinecraftServer s, ChunksPropios.Secciones secciones) {
        boolean primero = Bloques.nivel == null; // los que se crean después son copias para el cliente
        if (primero) Eventos.disparar(Eventos.EMPIEZA, null, s);
        LevelStorageSource.LevelStorageAccess acceso = Interno.leer(MinecraftServer.class, "storageSource", s);
        LevelStem dimension = s.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(LevelStem.OVERWORLD);
        NivelServidor n = new NivelServidor(s, acceso, dimension);
        Interno.poner(ServerLevel.class, "chunkSource", n, new ChunksPropios(n, acceso, dimension.generator(), secciones));
        Interno.<Map<ResourceKey<Level>, ServerLevel>>leer(MinecraftServer.class, "levels", s).put(Level.OVERWORLD, n);
        if (primero) Bloques.nivel(n);
        // Aquí no hay chunks a medio cargar: todas las zonas están activas.
        Interno.<Long2ObjectMap<Visibility>>leer(PersistentEntitySectionManager.class, "chunkVisibility", n.gestor()).defaultReturnValue(Visibility.TICKING);
        if (primero) {
            // Los mismos avisos, y en el mismo orden, que da Fabric cuando arranca un servidor: muchos mods leen aquí su configuración.
            Eventos.disparar(Eventos.MUNDO, null, s, n);
            Eventos.disparar(Eventos.EMPEZO, null, s);
        }
        return n;
    }

    PersistentEntitySectionManager<Entity> gestor() { return Interno.leer(ServerLevel.class, "entityManager", this); }

    /** Desde aquí las criaturas las guarda Rust. */
    public void criaturasDeRust(CriaturasRust criaturas) {
        Interno.poner(ServerLevel.class, "entityManager", this, new GestorRust(gestor(), criaturas));
    }

    /** Al cargarle sus datos, la criatura toma el número único que ya tenía en Horizon. */
    void cambioDeNumero(UUID antes, UUID ahora) {
        if (antes.equals(ahora)) return;
        if (gestor() instanceof GestorRust g) { g.cambioDeNumero(antes, ahora); return; }
        // El árbitro usa el de Minecraft, que no espera que cambie: ahí una criatura nace con el suyo.
        Set<UUID> hay = Interno.leer(PersistentEntitySectionManager.class, "knownUuids", gestor());
        Map<UUID, Entity> porNumero = Interno.leer(net.minecraft.world.level.entity.EntityLookup.class, "byUuid", Interno.leer(PersistentEntitySectionManager.class, "visibleEntityStorage", gestor()));
        if (hay.remove(antes)) hay.add(ahora);
        Entity e = porNumero.remove(antes);
        if (e != null) porNumero.put(ahora, e);
    }

    /** La hora del último tick que se empezó. */
    private long empezado = Long.MIN_VALUE;

    /** Lo que hace ServerLevel.tick() antes de que se muevan las criaturas. */
    public void empezarTick(long hora) {
        if (hora == empezado) return; // todas las criaturas del mismo tick lo piden, y Minecraft lo hace una vez
        empezado = hora;
        getServer().getWorldData().overworldData().setGameTime(hora);
        environmentAttributes().invalidateTickCache();
        updateSkyBrightness();
    }

    /**
     * Cómo está el mundo de Horizon: dificultad, lluvia y tormenta (de 0 a 1), la hora del día y las reglas del juego que hayan
     * cambiado, como "3 0.0 0.0 18000 minecraft:mob_griefing=false".
     */
    public void ambiente(String s) {
        empezado = Long.MIN_VALUE;
        String[] t = s.split(" ");
        Difficulty d = Difficulty.valueOf(t[0].toUpperCase(java.util.Locale.ROOT));
        if (getDifficulty() != d) getServer().getWorldData().setDifficulty(d);
        setRainLevel(Float.parseFloat(t[1]));
        setThunderLevel(Float.parseFloat(t[2]));
        Segun.hora(this, Long.parseLong(t[3]));
        for (int i = 4; i < t.length; i++) {
            int igual = t[i].indexOf('=');
            var r = BuiltInRegistries.GAME_RULE.getValue(Identifier.parse(t[i].substring(0, igual)));
            if (r != null) regla(r, t[i].substring(igual + 1));
        }
    }
    private <T> void regla(GameRule<T> r, String v) { r.deserialize(v).ifSuccess(x -> getGameRules().set(r, x, null)); }

    /** Lo que Java recuerda del terreno ahí (las alturas) se vuelve a mirar. */
    public void olvidarChunk(int x, int z) { ((ChunksPropios) getChunkSource()).olvidar(x, z); }
    public void olvidarTerreno() { ((ChunksPropios) getChunkSource()).olvidarTodo(); }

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
     * Rust golpeó a una criatura y ya calculó el daño. Aquí queda anotado lo que
     * recuerda Minecraft de un golpe (el final de LivingEntity.hurtServer), que es
     * lo que miran después las criaturas y los mods: con qué fue y quién lo hizo.
     * La hora la dice Rust: el reloj de Java puede haber avanzado ya, si un mod escucha los tics.
     */
    public void golpe(LivingEntity v, Identifier tipo, Entity quien, boolean conLaMano, Vec3 desde, int inmune, float cuanto, long hora) {
        var tipos = registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
        var t = tipos.get(ResourceKey.create(Registries.DAMAGE_TYPE, tipo)).orElseGet(() -> tipos.getOrThrow(DamageTypes.GENERIC));
        DamageSource d = quien == null ? new DamageSource(t, desde) : new DamageSource(t, conLaMano ? quien : null, quien);
        v.setNoActionTime(0);
        if (v instanceof Animal a) a.resetLove();
        Interno.poner(LivingEntity.class, "lastHurt", v, cuanto);
        Interno.poner(LivingEntity.class, "damageCooldownTime", v, inmune);
        Interno.llamar(LivingEntity.class, "resolveMobResponsibleForDamage", v, DamageSource.class, d);
        Interno.llamar(LivingEntity.class, "resolvePlayerResponsibleForDamage", v, DamageSource.class, d);
        if (v instanceof Mob m) m.ambientSoundTime = -m.getAmbientSoundInterval(); // el quejido ya sonó
        Interno.poner(LivingEntity.class, "lastDamageSource", v, d);
        Interno.poner(LivingEntity.class, "lastDamageStamp", v, hora);
        Turnos.golpeada(v, d, cuanto);
    }

    /** Si algo la hirió en su propio turno, como una caída: con qué, cuánto le dura la protección y cuánto fue. */
    public String herida(LivingEntity v) {
        DamageSource d = v.getLastDamageSource(0);
        if (d == null) return "";
        float cuanto = Interno.leer(LivingEntity.class, "lastHurt", v);
        return "hiere " + d.typeHolder().getRegisteredName() + ' ' + Interno.<Integer>leer(LivingEntity.class, "damageCooldownTime", v)
                + ' ' + Long.toHexString(Double.doubleToLongBits(cuanto)) + '\n';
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

    // ---- Cuando lo que corre es un bloque ----
    // El mundo es de Rust. Estos son los embudos por los que pasa todo lo que un bloque
    // puede hacerle; fuera de ese momento queda el comportamiento de la fase 10.

    /** El cliente tiene su propio mundo y su propio hilo: lo que haga un bloque del servidor no es asunto suyo. */
    private boolean deBloques() { return this == Bloques.nivel && Bloques.activo(); }

    @Override public boolean setBlock(BlockPos p, BlockState s, int banderas, int limite) {
        Turnos.empiezaAPoner(p, s);
        try { return deBloques() ? Bloques.poner(p, s, banderas) : super.setBlock(p, s, banderas, limite); } finally { Turnos.terminaDePoner(); }
    }

    @Override public BlockEntity getBlockEntity(BlockPos p) { return deBloques() || Bloques.sustituto != null && Bloques.sustituto.getBlockPos().equals(p) ? Bloques.entidad(p) : super.getBlockEntity(p); }
    @Override public void setBlockEntity(BlockEntity e) { if (deBloques()) Bloques.ponerEntidad(e); else super.setBlockEntity(e); }
    @Override public void removeBlockEntity(BlockPos p) { if (deBloques()) Bloques.quitarEntidad(p); else super.removeBlockEntity(p); }
    @Override public void blockEntityChanged(BlockPos p) { if (deBloques()) Bloques.cambioEntidad(p); else super.blockEntityChanged(p); }
    @Override public void sendBlockUpdated(BlockPos p, BlockState antes, BlockState ahora, int banderas) {
        if (deBloques()) Bloques.cambioQueSeVe(p); else super.sendBlockUpdated(p, antes, ahora, banderas);
    }

    @Override public List<Entity> getEntities(Entity menos, AABB caja, Predicate<? super Entity> cual) {
        List<Entity> l = super.getEntities(menos, caja, cual);
        if (Turnos.dentro() || !deBloques() && !Testigo.puro) return l; // en su turno, una criatura ya tiene cerca a las demás
        l = new java.util.ArrayList<>(l);
        Huespedes.<Entity>cerca(Entity.class, menos, caja, cual, l, Integer.MAX_VALUE);
        return JugadorRust.conPantalla(l, menos, caja, cual);
    }

    /** Aquí no hay más jugadores que los de Horizon. Fabric API busca en esta lista a quién mandarle un mensaje. */
    @Override public List<ServerPlayer> players() { return this == Bloques.nivel && !Turnos.dentro() && (Bloques.activo() || Testigo.puro) ? JugadorRust.presentes() : super.players(); }

    /** Lo que hay suelto o vivo cerca, que es de Horizon: ver Huespedes. */
    @Override public <T extends Entity> void getEntities(EntityTypeTest<Entity, T> t, AABB caja, Predicate<? super T> cual, List<? super T> lista, int maximo) {
        super.getEntities(t, caja, cual, lista, maximo);
        if (Turnos.dentro() && !ItemEntity.class.isAssignableFrom(t.getBaseClass())) return; // las cosas del suelo sí hay que pedirlas
        if (deBloques() || Testigo.puro) Huespedes.<T>cerca(t.getBaseClass(), null, caja, e -> t.tryCast(e) != null && cual.test(e), lista, maximo);
    }

    private static final AABB TODO_EL_MUNDO = new AABB(-3e7, -4096, -3e7, 3e7, 4096, 3e7);
    /** Sin caja son todas las del mundo: así las busca un comando de un mod que dice "@e". */
    @Override public <T extends Entity> void getEntities(EntityTypeTest<Entity, T> t, Predicate<? super T> cual, List<? super T> lista, int maximo) {
        super.getEntities(t, cual, lista, maximo);
        if (!Turnos.dentro() && (deBloques() || Testigo.puro)) Huespedes.<T>cerca(t.getBaseClass(), null, TODO_EL_MUNDO, e -> t.tryCast(e) != null && cual.test(e), lista, maximo);
    }

    @Override public boolean addFreshEntity(Entity e) { return Golpes.recoge(e) || !Turnos.yendose && (deBloques() || Testigo.puro ? Bloques.nacer(e) : super.addFreshEntity(e)); }

    @Override public void scheduleTick(BlockPos p, Block b, int demora, TickPriority t) { scheduleTick(p, b, demora); }
    @Override public void scheduleTick(BlockPos p, Block b, int demora) { if (deBloques() || Testigo.puro) Bloques.programar(p, b, "", demora); else super.scheduleTick(p, b, demora); }
    @Override public void scheduleTick(BlockPos p, Fluid f, int demora, TickPriority t) { scheduleTick(p, f, demora); }
    @Override public void scheduleTick(BlockPos p, Fluid f, int demora) {
        if (deBloques() || Testigo.puro) Bloques.programar(p, null, BuiltInRegistries.FLUID.getKey(f).toString(), demora); else super.scheduleTick(p, f, demora);
    }

    @Override public void updateNeighborsAt(BlockPos p, Block b, Orientation o) { if (deBloques()) Bloques.avisarVecinos(p, b); else super.updateNeighborsAt(p, b, o); }
    @Override public void updateNeighborsAt(BlockPos p, Block b) { updateNeighborsAt(p, b, null); }
    /** A los comparadores les avisa Horizon cuando recibe los datos nuevos. */
    @Override public void updateNeighbourForOutputSignal(BlockPos p, Block b) { if (deBloques()) Bloques.avisarComparadores(p); else super.updateNeighbourForOutputSignal(p, b); }
    @Override public void blockEvent(BlockPos p, Block b, int uno, int dos) { if (deBloques()) Bloques.eventoBloque(p, b, uno, dos); else super.blockEvent(p, b, uno, dos); }

    @Override public void broadcastEntityEvent(Entity e, byte cual) { Turnos.gesto(e, cual); super.broadcastEntityEvent(e, cual); }

    @Override public BlockState getBlockState(BlockPos p) { return Testigo.vio(p, super.getBlockState(p)); }
    @Override public FluidState getFluidState(BlockPos p) {
        FluidState f = super.getFluidState(p);
        return !Testigo.anotaVistos() || isOutsideBuildHeight(p) ? f : Testigo.vio(p, super.getBlockState(p)).getFluidState();
    }

    private boolean luzDeHorizon() { return deBloques() || Testigo.puro; }

    @Override public int getBrightness(LightLayer capa, BlockPos p) {
        return luzDeHorizon() ? Testigo.luz(capa == LightLayer.SKY ? 1 : 0, p, 0) : super.getBrightness(capa, p);
    }
    @Override public int getRawBrightness(BlockPos p, int menos) {
        return luzDeHorizon() ? Testigo.luz(2, p, menos) : super.getRawBrightness(p, menos);
    }
    @Override public boolean canSeeSky(BlockPos p) { return luzDeHorizon() ? Testigo.luz(3, p, 0) != 0 : super.canSeeSky(p); }
    @Override public boolean isRainingAt(BlockPos p) { return luzDeHorizon() ? Testigo.luz(4, p, 0) != 0 : super.isRainingAt(p); }

    /** Minecraft tiene siete formas de pedir partículas, y todas terminan en esta. Horizon admite una sola rapidez, no una por eje: va la mayor. */
    @Override public <T extends ParticleOptions> int sendParticles(T t, boolean lejos, boolean siempre, double x, double y, double z, int cuantas,
                                                                   double ex, double ey, double ez, double vx, double vy, double vz, RandomizationType azar) {
        if ((deBloques() || Testigo.puro) && !Bloques.callado) Testigo.particulas(t, x, y, z, ex, ey, ez, vx == vy && vy == vz ? vx : Math.max(vx, Math.max(vy, vz)), cuantas);
        return 0; // los jugadores están en Horizon
    }
}
