package horizon.juego;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Las criaturas y las cosas del suelo que un mod toca de paso: el perro al que le das de
 * comer, la papa que cae en un cesto, el zombi al que le pega un tomate.
 *
 * Son de Horizon. Cuando el código de un mod las necesita, se copian aquí con todos sus datos,
 * el código corre sobre la copia, y al terminar se le cuenta a Horizon solo lo que cambió. El
 * daño lo aplica Horizon, con su armadura y sus sonidos: Java solo dice cuánto y de quién.
 */
public final class Huespedes {
    private Huespedes() { }

    private record Visita(Entity e, CompoundTag datos, float vida, Vec3 impulso, Map<Holder<MobEffect>, MobEffectInstance> efectos) { }
    private static final Map<Integer, Visita> aqui = new LinkedHashMap<>();
    /** Lo que ya se cuenta de otra manera, o que solo es de Horizon. */
    private static final Set<String> APARTE = Set.of("Health", "HurtTime", "HurtByTimestamp", "DeathTime", "Pos", "Rotation", "UUID", "Motion", "active_effects",
            "fall_distance", "OnGround", "Item", "Brain", "last_hurt_by_mob", "last_hurt_by_player", "last_hurt_by_player_memory_time", "ticks_since_last_hurt_by_mob");

    /** La criatura con ese número en Horizon, o null si Java no la conoce o ya no está. */
    static Entity traer(int id) {
        Visita v = aqui.get(id);
        if (v != null) return v.e;
        byte[] d = Testigo.criatura(id);
        return d == null ? null : recibir(id, d);
    }

    private static Entity recibir(int id, byte[] d) {
        CompoundTag c = (CompoundTag) Entidades.leer(d);
        c.remove("Passengers");
        Entity e = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, Bloques.nivel.registryAccess(), c), Bloques.nivel, EntitySpawnReason.LOAD, EntityProcessor.NOP);
        if (e == null) return null;
        e.setId(id);
        aqui.put(id, new Visita(e, guardar(e), e instanceof LivingEntity l ? l.getHealth() : 0, e.getDeltaMovement(), e instanceof LivingEntity l ? efectos(l) : Map.of()));
        return e;
    }

    static CompoundTag guardar(Entity e) {
        TagValueOutput o = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, Bloques.nivel.registryAccess());
        e.saveWithoutId(o);
        CompoundTag c = o.buildResult();
        c.getList("attributes").ifPresent(l -> l.sort(Comparator.comparing(t -> ((CompoundTag) t).getStringOr("id", ""))));
        return c;
    }

    // Minecraft no guarda en ningún orden fijo los efectos ni los atributos: cambia cada vez que arranca. Aquí van por nombre.
    private static Map<Holder<MobEffect>, MobEffectInstance> efectos(LivingEntity l) {
        Map<Holder<MobEffect>, MobEffectInstance> m = new TreeMap<>(Comparator.comparing(Holder::getRegisteredName));
        for (MobEffectInstance x : l.getActiveEffects()) m.put(x.getEffect(), new MobEffectInstance(x));
        return m;
    }

    /** El número que tiene en Horizon: 0 si no es de allá, y -1 si es el jugador que está usando algo. */
    static int numero(Entity e) {
        if (e == null) return 0;
        if (Turnos.dentro() && Bloques.nivel.getEntity(e.getId()) == e) return e.getId(); // en el turno de una criatura, las de alrededor son las parejas de siempre
        if (e instanceof JugadorRust) return -1;
        Visita v = aqui.get(e.getId());
        return v != null && v.e == e ? e.getId() : 0;
    }

    /** Agrega a la lista lo que Horizon tiene en esa caja. Los jugadores no vienen: a esos los conoce JugadorRust. */
    @SuppressWarnings("unchecked")
    static <T extends Entity> void cerca(Class<?> clase, Entity menos, AABB caja, Predicate<? super T> cual, List<? super T> lista, int maximo) {
        boolean soloCosas = ItemEntity.class.isAssignableFrom(clase);
        // Lo que no son cosas ni seres vivos (flechas, botes) Horizon no lo puede prestar entero.
        if (!soloCosas && !clase.isAssignableFrom(LivingEntity.class) && !LivingEntity.class.isAssignableFrom(clase)) return;
        for (int id : Testigo.cerca(caja, soloCosas)) {
            if (lista.size() >= maximo) return;
            Entity e = traer(id);
            if (e == null || e == menos || e.isRemoved() || !clase.isInstance(e) || !e.getBoundingBox().intersects(caja) || lista.contains(e)) continue;
            if (cual.test((T) e)) lista.add((T) e);
        }
    }

    // ---- Los golpes ----

    private record Golpe(LivingEntity a, String tipo, float cuanto, Entity directo, Entity quien) { }
    private static final List<Golpe> golpes = new ArrayList<>();

    /** Llega desde GolpeMixin y desde JugadorRust. Falso si esa criatura no es una copia: entonces sigue lo de Minecraft. */
    public static boolean golpe(LivingEntity e, DamageSource d, float cuanto) {
        if (e == Turnos.sujeto()) return false; // lo que le pasa en su propio turno lo resuelve Minecraft
        if (!(e instanceof JugadorRust) && numero(e) == 0 && !CUALQUIERAS.containsValue(e)) return false;
        if (d.typeHolder().unwrapKey().isPresent()) golpes.add(new Golpe(e, d.typeHolder().getRegisteredName(), cuanto, d.getDirectEntity(), d.getEntity()));
        return true;
    }

    /** Lo que se le pegó a la de {@link #cualquiera}, y se olvida. */
    static float sacarGolpe() {
        float n = 0;
        for (Golpe g : golpes) n += g.cuanto;
        golpes.clear();
        return n;
    }

    // ---- Al terminar ----

    /** Terminó lo que las trajo: se le cuenta a Horizon qué cambió, y se van. */
    static void despedir() {
        if (aqui.isEmpty() && golpes.isEmpty()) return;
        aqui.forEach(Huespedes::contar);
        var van = List.copyOf(golpes); // si uno la mata, un mod puede pegarle a otra
        golpes.clear();
        for (Golpe g : van) if (numero(g.a) != 0) Testigo.herir(numero(g.a), g.tipo, g.cuanto, numero(g.directo), numero(g.quien));
        aqui.clear();
    }

    /** Para el árbitro, y cuando se cambia de mundo. */
    static void olvidar() { aqui.clear(); golpes.clear(); }

    private static void contar(int id, Visita v) {
        Entity e = v.e;
        if (e instanceof ItemEntity i) {
            boolean nada = i.isRemoved() || i.getItem().isEmpty();
            if (nada || !guardar(i).getCompoundOrEmpty("Item").equals(v.datos.getCompoundOrEmpty("Item"))) Testigo.enElSuelo(id, nada ? null : Bloques.item(i.getItem()));
            return;
        }
        if (e.isRemoved()) { Testigo.desaparecer(id); return; }
        if (e instanceof LivingEntity l) {
            if (l.getHealth() != v.vida) Testigo.vida(id, l.getHealth());
            var ahora = efectos(l);
            for (var x : ahora.entrySet()) if (!x.getValue().equals(v.efectos.get(x.getKey()))) Testigo.efectoEn(id, x.getValue());
            for (var k : v.efectos.keySet()) if (!ahora.containsKey(k)) Testigo.sinEfecto(id, k.getRegisteredName());
        }
        Vec3 m = e.getDeltaMovement();
        if (!m.equals(v.impulso)) Testigo.empujar(id, m.x, m.y, m.z);
        CompoundTag ahora = guardar(e), cambio = new CompoundTag();
        for (String k : ahora.keySet()) {
            Tag t = ahora.get(k);
            if (!APARTE.contains(k) && !t.equals(v.datos.get(k))) cambio.put(k, t);
        }
        if (!cambio.isEmpty()) Testigo.datosDe(id, Entidades.escribir(cambio));
    }

    // ---- Cuando Horizon solo dice de qué clase es ----

    private static final Map<String, Entity> CUALQUIERAS = new HashMap<>();

    /** Para el conversor: lo que agregan los mods y vuela como una bola de nieve, con el objeto que se ve volando. Uno por línea. */
    public static String lanzables() {
        StringBuilder sb = new StringBuilder();
        for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(t);
            if (!id.getNamespace().equals("minecraft") && t.create(Bloques.nivel, EntitySpawnReason.LOAD) instanceof ThrowableItemProjectile p)
                sb.append(id).append('|').append(BuiltInRegistries.ITEM.getKey(p.getItem().getItem())).append('\n');
        }
        return sb.toString();
    }

    /** Una de esa clase, sana y sin historia. Siempre es la misma. */
    static Entity cualquiera(String clase, double x, double y, double z) {
        if (clase.equals("minecraft:player")) {
            JugadorRust j = JugadorRust.deMentira(Bloques.nivel);
            j.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); // en creativo ni las caídas ni el fuego le hacen nada
            j.mirar(x, y, z, 0, 0, false);
            return j;
        }
        Entity e = CUALQUIERAS.get(clase);
        if (e == null) {
            EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(clase)).orElse(null);
            if (t == null || (e = t.create(Bloques.nivel, EntitySpawnReason.LOAD)) == null) return null;
            CUALQUIERAS.put(clase, e);
        }
        e.snapTo(x, y, z);
        e.setDeltaMovement(Vec3.ZERO);
        if (e instanceof LivingEntity l) { l.setHealth(l.getMaxHealth()); l.removeAllEffects(); }
        return e;
    }
}
