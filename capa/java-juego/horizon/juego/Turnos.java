package horizon.juego;

import horizon.capa.Injertos;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * El turno entero de una criatura de Horizon, hecho por el código de Minecraft con lo que le cambiaron los mods.
 *
 * La criatura es de Horizon. Java tiene una pareja de cada una, que sigue viva de un turno al siguiente
 * porque recuerda cosas: a quién persigue, por dónde iba. Al llegar se le cargan todos sus datos. En cada
 * turno se prestan los números que cambian siempre (posición, vida) y, una vez por segundo, se
 * cruzan los demás. Lo que le hace al mundo (romper un bloque, herir a otra, sonar) sale por el mismo
 * camino que usan los bloques: {@link Bloques} y {@link Salidas}.
 */
public final class Turnos {
    private Turnos() { }

    /** Lo enciende el mod nativo. En las fases 7 y 8 no hay Horizon, y un turno es solo el de Minecraft. */
    private static boolean completo;
    /** Además se escribe todo lo que hace cada turno, para el árbitro. */
    static boolean anota;
    /** La que tiene el turno ahora, o null. */
    private static Entity sujeto;
    private static int poniendo;
    /** Lo que se ve de su turno: gestos y brazos. */
    private static final StringBuilder gestos = new StringBuilder();
    /** Las que están en el agua, que Horizon necesita saber para dibujarlas nadando. */
    private static final Set<Integer> mojadas = new java.util.HashSet<>();
    /** De cada una, los datos que Java y Horizon saben los dos. */
    private static final Map<Integer, CompoundTag> sabidos = new HashMap<>();

    public static void encender(boolean anotar) { completo = true; anota = anotar; }

    // Para el árbitro, que repite los turnos en Minecraft puro.
    public static void encenderPuro() { encender(true); repite = true; }
    /** Es el árbitro: mientras dura el turno, el mundo contesta lo que contestó Horizon. */
    private static boolean repite;
    /** Algo que Java le preguntó a Horizon en el turno que viene, y qué contestó. */
    public static void supo(String l) { if (!Testigo.supo(l)) throw new IllegalStateException("no se entiende: " + l); }

    /** Lo que los mods hacen cuando alguien le pega. El daño ya lo hizo Horizon; esto corre al empezar su turno. */
    private static final List<Runnable> golpes = new ArrayList<>();
    static void golpeada(LivingEntity v, DamageSource d, float cuanto) {
        // Lo del principio ya corrió antes del golpe (Golpes.llega). Lo de Fabric se salta: pide variables de adentro del método, que aquí no hay.
        if (completo) golpes.add(() -> Injertos.alFinal(() -> v, Injertos.VIVA, "hurtServer", "fabric-", true, Bloques.nivel, d, cuanto));
    }
    /** Las que murieron en su propio turno: los mods ya se enteraron. */
    private static final Set<Integer> muertas = new java.util.HashSet<>();
    static boolean yaMurio(int id) { return muertas.contains(id); }

    static boolean dentro() { return sujeto != null; }
    public static boolean loPoneHorizon(LivingEntity e) { return e == sujeto; }
    static Entity sujeto() { return sujeto; }

    public static void turno(NivelServidor n, Entity e, long hora) {
        if (!completo) { n.turno(e); return; }
        gestos.setLength(0);
        Testigo.puro = repite;
        Testigo.empiezaTurno();
        int antes = Bloques.entrar(Bloques.TODO, hora, Bloques.SIN_AZAR);
        sujeto = e;
        try {
            golpes.forEach(Runnable::run);
            n.turno(e);
            Bloques.cerrarEntrada(); // aquí Horizon recibe los golpes y lo que recogió del suelo
        } finally {
            golpes.clear();
            Huespedes.olvidar();
            sujeto = null;
            Bloques.salir(antes, 0);
            if (repite) { Testigo.olvidarLoQueSupo(); Testigo.puro = false; }
        }
    }

    // ---- Sus datos ----

    /** Los que cambian en cada turno, y viajan por otro lado. */
    private static final Set<String> RAPIDOS = Set.of("Health", "HurtTime", "HurtByTimestamp", "DeathTime", "Pos", "Rotation", "Motion", "fall_distance", "OnGround", "Fire", "Age",
            "Air", "TicksFrozen", "PortalCooldown", "invulnerable_time", "UUID", "Brain", "Passengers", "last_hurt_by_mob", "last_hurt_by_player", "last_hurt_by_player_memory_time",
            "ticks_since_last_hurt_by_mob");

    public static String rapidos() { return String.join(" ", RAPIDOS); }

    /** Horizon entrega todo lo que guarda de esa criatura: acaba de llegar, o algo la cambió sin que lo hiciera Java. */
    public static void cargar(int id, byte[] datos) {
        Entity e = Bloques.nivel.getEntity(id);
        CompoundTag c = (CompoundTag) Entidades.leer(datos);
        c.remove("Passengers");
        // Lo que un mod le agregó no está en Horizon, y se queda como lo tenía Java.
        if (sabidos.containsKey(id)) c = Huespedes.guardar(e).merge(c);
        UUID antes = e.getUUID();
        e.load(TagValueInput.create(ProblemReporter.DISCARDING, Bloques.nivel.registryAccess(), c));
        Bloques.nivel.cambioDeNumero(antes, e.getUUID());
        e.getEntityData().packDirty(); // Horizon ya lo muestra así
        sabidos.put(id, Huespedes.guardar(e));
    }

    /** Se fue de Horizon. Aquí se va sin más: un cubo de magma muerto no se parte otra vez, porque Horizon ya lo hizo. */
    public static void quitar(NivelServidor n, int id) {
        Entity e = n.getEntity(id);
        yendose = true;
        try { if (e != null) e.discard(); } finally { yendose = false; }
        olvidar(id);
    }
    static boolean yendose;
    public static void olvidar(int id) { sabidos.remove(id); mojadas.remove(id); muertas.remove(id); }
    public static void olvidarTodo() { sabidos.clear(); mojadas.clear(); muertas.clear(); }

    /** Lo que cambió en Java desde la última vez, o null. */
    private static CompoundTag cambios(Entity e) {
        CompoundTag antes = sabidos.get(e.getId()), ahora = Huespedes.guardar(e), c = new CompoundTag();
        if (antes == null) return null;
        sabidos.put(e.getId(), ahora);
        for (String k : ahora.keySet()) {
            Tag t = ahora.get(k);
            if (!RAPIDOS.contains(k) && !t.equals(antes.get(k))) c.put(k, t);
        }
        // Una lista que ya no está (se le pasaron los efectos) se dice vacía: Horizon solo agrega o cambia.
        for (String k : antes.keySet()) if (antes.get(k) instanceof ListTag && !ahora.contains(k)) c.put(k, new ListTag());
        return c.isEmpty() ? null : c;
    }

    // ---- Lo que se ve ----

    /** Un gesto que Minecraft le avisa a los clientes con un número: el gólem levanta los brazos, el conejo salta. */
    static void gesto(Entity e, byte cual) { if (dentro()) gestos.append("gesto ").append(e.getId()).append(' ').append(cual).append('\n'); }

    static void paquete(Entity e, Packet<?> p) {
        if (dentro() && p instanceof ClientboundAnimatePacket a) gestos.append("brazo ").append(e.getId()).append(' ').append(a.getAction()).append('\n');
    }

    /** Para el árbitro: los bloques que cambia ella misma, y no los que cambian por eso. */
    static void empiezaAPoner(BlockPos p, BlockState s) {
        if (dentro() && poniendo++ == 0) Testigo.pone(p, Block.getId(s));
    }
    static void terminaDePoner() { if (dentro()) poniendo--; }

    private static final int VIDA = Interno.<EntityDataAccessor<Float>>leer(LivingEntity.class, "DATA_HEALTH_ID", null).id();

    /** Lo que Minecraft les mandaría a los clientes para que la vean como quedó, con sus mismos bytes. */
    private static byte[] loQueSeVe(Entity e) {
        var l = e.getEntityData().packDirty();
        if (l != null) l = l.stream().filter(v -> v.id() != VIDA).toList(); // la vida ya viaja con los números
        if (l == null || l.isEmpty()) return null;
        var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), Bloques.nivel.registryAccess());
        ClientboundSetEntityDataPacket.STREAM_CODEC.encode(b, new ClientboundSetEntityDataPacket(e.getId(), l));
        byte[] r = new byte[b.readableBytes()];
        b.readBytes(r);
        return r;
    }

    /** Lo que salió de su turno, una cosa por línea, o null si no hay nada que contar. "Datos" es si toca cruzar los que cambian poco. */
    public static String despues(int id, boolean datos) {
        Entity e = Bloques.nivel.getEntity(id);
        StringBuilder sb = new StringBuilder(gestos);
        if (e == null) { olvidar(id); sb.append("sefue\n"); }
        else {
            if (e instanceof LivingEntity v) { sb.append(Bloques.nivel.herida(v)); if (v.isDeadOrDying()) muertas.add(id); }
            if (e.isInWater() ? mojadas.add(id) : mojadas.remove(id)) sb.append("agua ").append(e.isInWater() ? 1 : 0).append('\n');
            byte[] b = loQueSeVe(e);
            if (b != null) sb.append("sevio ").append(HexFormat.of().formatHex(b)).append('\n');
            CompoundTag c = datos ? cambios(e) : null;
            if (c != null) sb.append("datos ").append(HexFormat.of().formatHex(Entidades.escribir(c))).append('\n');
        }
        String r = Testigo.terminaTurno(sb, !repite);
        return r.isEmpty() && !anota ? null : r;
    }

    /**
     * Para el árbitro. Minecraft guarda los efectos de una criatura (hambre, congelación...) en una tabla sin orden fijo: con dos
     * o más, la lista sale distinta en cada arranque, también sin rush. Aquí se ordenan, y todo lo demás queda como estaba.
     */
    public static String efectosEnOrden(String lineas) {
        StringBuilder sb = new StringBuilder();
        for (String l : lineas.split("\n", -1)) {
            if (l.startsWith("datos ")) {
                CompoundTag c = (CompoundTag) Entidades.leer(HexFormat.of().parseHex(l.substring(l.lastIndexOf(' ') + 1)));
                if (c.get("active_effects") instanceof ListTag t) {
                    ListTag orden = new ListTag();
                    t.stream().sorted(java.util.Comparator.comparing(Tag::toString)).forEach(orden::add);
                    c.put("active_effects", orden);
                    l = l.substring(0, l.lastIndexOf(' ') + 1) + c;
                }
            }
            sb.append(l).append('\n');
        }
        return sb.toString();
    }

    // ---- Qué especies mueve Java ----

    /**
     * Si una clase la usan más especies que estas, es de todas: cambiarla no dice nada de una en particular. Las piezas
     * (perseguir la comida, huir cuando le pegan) son algo que el mod quiso cambiar en todas las que las usan.
     */
    private static boolean esDePocas(Class<?> c, int usan) { return usan <= (Entity.class.isAssignableFrom(c) ? 10 : 40); }

    /** Montarlas, domarlas y criarlas lo hace Horizon: mientras tanto el turno es suyo. */
    private static final Set<String> DE_HORIZON = Set.of("RunAroundLikeCrazyGoal", "BreedGoal", "Fox$FoxBreedGoal");

    /** Las que piden algo que Java todavía no recibe de Horizon. Las sigue moviendo Horizon. */
    private static final Map<String, String> FALTA = Map.of(
            "minecraft:villager", "su cama y su puesto de trabajo", "minecraft:bee", "su colmena",
            "minecraft:ender_dragon", "su pelea", "minecraft:wither", "su barra de vida");

    /** Lo que otros le hacen: nacer, morir, que un jugador la toque o la monte, guardarse. No es parte de su turno. */
    private static final Set<String> APARTE = Set.of("<init>", "<clinit>", "createAttributes", "finalizeSpawn", "die", "dropAllDeathLoot", "dropCustomDeathLoot", "mobInteract", "interact", "interactAt",
            "tameWithName", "getBreedOffspring", "readAdditionalSaveData", "addAdditionalSaveData", "openTradingScreen", "notifyTrade", "updateTrades", "addOffersFromTradeSet",
            "addOffersFromItemListings", "addOffersFromItemListingsWithoutDuplicates", "restock", "catchUpDemand", "needsToRestock", "tickRidden", "executeRidersJump", "tame", "tryToTame",
            "spawnChildFromBreeding", "leashElasticDistance", "leashSnapDistance");

    /** Lo que Horizon hace solo, pero un mod pudo cambiar, y los métodos de Minecraft que lo hacen. */
    private static final Map<String, Set<String>> MOMENTOS = new TreeMap<>(Map.of("muere", Set.of("die"), "repone", Set.of("restock", "shouldRestock", "catchUpDemand", "needsToRestock", "allowedToRestock")));
    private static final List<String> AL_MORIR = List.of("net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DEATH", "net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH",
            "net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY");

    /**
     * Las especies de Minecraft que un mod cambió por dentro, como "criatura|minecraft:squid". Se arma una de cada una y se
     * mira de qué piezas está hecha: su clase, sus metas, cómo se mueve y cómo busca el camino.
     *
     * Con "momento|minecraft:villager|muere" se dice además en qué momentos hay que preguntarle a Java, aunque el turno sea de Horizon.
     */
    public static String especies() {
        Map<String, Set<Class<?>>> piezas = new TreeMap<>();
        for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
            var id = BuiltInRegistries.ENTITY_TYPE.getKey(t);
            if (!id.getNamespace().equals("minecraft") || !DefaultAttributes.hasSupplier(t)) continue;
            try { if (t.create(Bloques.nivel, EntitySpawnReason.LOAD) instanceof Mob m) piezas.put(id.toString(), piezas(m)); }
            catch (RuntimeException | Error e) { System.err.println("[rush] no se pudo armar " + id + " para mirarla, y la sigue moviendo Horizon: " + e); }
        }
        Map<Class<?>, Integer> usan = new HashMap<>();
        for (var v : piezas.values()) for (Class<?> c : v) usan.merge(c, 1, Integer::sum);
        Map<Class<?>, String> cambiadas = new HashMap<>();
        usan.keySet().forEach(c -> {
            if (DE_HORIZON.contains(corto(c))) return;
            var m = Injertos.cambiados(c.getName());
            m.keySet().removeAll(APARTE);
            if (!m.isEmpty()) cambiadas.put(c, m.entrySet().stream().map(e -> e.getKey() + " por " + e.getValue().substring(e.getValue().lastIndexOf('.') + 1)).collect(Collectors.joining(", ")));
        });
        StringBuilder sb = new StringBuilder();
        for (String a : AL_MORIR) if (Eventos.hay(a)) { sb.append("momento|*|muere\n"); break; }
        piezas.forEach((id, v) -> MOMENTOS.forEach((momento, metodos) -> {
            String por = v.stream().filter(LivingEntity.class::isAssignableFrom).flatMap(c -> Injertos.cambiados(c.getName()).entrySet().stream())
                    .filter(e -> metodos.contains(e.getKey())).map(e -> e.getKey() + " por " + e.getValue()).distinct().collect(Collectors.joining(", "));
            if (!por.isEmpty()) sb.append("momento|").append(id).append('|').append(momento).append('\n');
        }));
        piezas.forEach((id, v) -> {
            List<Class<?>> suyas = v.stream().filter(c -> cambiadas.containsKey(c) && esDePocas(c, usan.get(c))).toList();
            if (suyas.isEmpty()) return;
            String por = suyas.stream().map(c -> corto(c) + " (" + cambiadas.get(c) + ")").collect(Collectors.joining(", "));
            if (FALTA.containsKey(id)) System.err.println("[rush] " + id + " la sigue moviendo Horizon, porque a Java le falta " + FALTA.get(id) + ": " + por);
            else { sb.append("criatura|").append(id).append('\n'); System.err.println("[rush] a " + id + " la mueve Java: " + por); }
        });
        cambiadas.forEach((c, de) -> { if (!esDePocas(c, usan.get(c))) System.err.println("[rush] de todas (" + usan.get(c) + " especies): " + corto(c) + " (" + de + ")"); });
        return sb.toString();
    }

    private static String corto(Class<?> c) { return c.getName().substring(c.getName().lastIndexOf('.') + 1); }

    /** Las clases de todo lo que lleva adentro, con las de más arriba y las que se declaran en ellas. */
    private static Set<Class<?>> piezas(Mob m) {
        Set<Class<?>> r = new LinkedHashSet<>();
        Set<Object> vistos = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Object> cola = new ArrayDeque<>(List.of(m));
        while (!cola.isEmpty()) {
            Object o = cola.poll();
            if (o == null || !vistos.add(o)) continue;
            if (o instanceof Collection<?> l) { l.stream().filter(java.util.Objects::nonNull).forEach(cola::add); continue; }
            if (o instanceof Map<?, ?> k) { k.values().stream().filter(java.util.Objects::nonNull).forEach(cola::add); continue; }
            if (o instanceof Optional<?> x) { x.ifPresent(cola::add); continue; }
            if (o instanceof Object[] a) { Arrays.stream(a).filter(java.util.Objects::nonNull).forEach(cola::add); continue; }
            if (!o.getClass().getName().startsWith("net.minecraft.world.entity.") || o instanceof Enum || o instanceof Record || o instanceof EntityType || o instanceof Entity && o != m) continue;
            for (Class<?> c = o.getClass(); c.getName().startsWith("net.minecraft."); c = c.getSuperclass()) {
                r.add(c);
                r.addAll(Arrays.asList(c.getDeclaredClasses()));
                for (var f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    try { f.setAccessible(true); Object v = f.get(o); if (v != null) cola.add(v); } catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
                }
            }
        }
        // Algunas tienen su inteligencia en otra clase, con puras funciones: CopperGolem y CopperGolemAi.
        try { r.add(Class.forName(m.getClass().getName() + "Ai", false, m.getClass().getClassLoader())); } catch (ClassNotFoundException e) { /* casi ninguna */ }
        return r;
    }
}
