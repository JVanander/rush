package horizon.juego;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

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
        super(s, acceso, dimension);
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
     * Rust golpeó a una criatura y ya calculó el daño. Aquí queda anotado lo que
     * recuerda Minecraft de un golpe (el final de LivingEntity.hurtServer), que es
     * lo que miran después las criaturas y los mods: con qué fue y quién lo hizo.
     */
    public void golpe(LivingEntity v, Identifier tipo, Entity quien, boolean conLaMano, Vec3 desde, int inmune, float cuanto) {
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
        Interno.poner(LivingEntity.class, "lastDamageStamp", v, getGameTime());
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
}
