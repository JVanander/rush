package horizon.juego;

import horizon.capa.Injertos;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Quién está en el mundo y quién lo ve.
 *
 * Minecraft avisa cuando una criatura entra al mundo, cuando un jugador empieza a verla, cuando deja de verla y
 * cuando se va. Ahí un mod le pone nombre a un aldeano, o le manda a tu pantalla lo que sabe de una vaca. Las
 * criaturas las guarda Horizon, así que es él quien avisa: aquí se hacen las llamadas que los mods metieron en
 * esos cuatro lugares, con la criatura de verdad y con sus cambios de vuelta.
 */
final class Presencia {
    private Presencia() { }

    private static final String ENTIDAD = "(Lnet/minecraft/world/entity/Entity;)V";
    static final String NIVEL = "net.minecraft.server.level.ServerLevel$EntityCallbacks", LLEGA = "onTrackingStart" + ENTIDAD, SE_VA = "onTrackingEnd" + ENTIDAD;
    static final String PAREJA = "net.minecraft.server.level.ServerEntity", EMPIEZA = "addPairing", DEJA = "removePairing";
    private static final String VIDA = "net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.", RED = "net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents.";
    /** Los mismos cuatro, en los avisos de Fabric. */
    static final String CARGA = VIDA + "ENTITY_LOAD", DESCARGA = VIDA + "ENTITY_UNLOAD", VE = RED + "START_TRACKING", PIERDE = RED + "STOP_TRACKING";

    /** ¿Algún mod se entera de esto, por Fabric o por su cuenta? */
    static boolean interesa(String evento, String clase, String metodo) { return Eventos.hay(evento) || Injertos.cambiado(clase, metodo); }

    /** Cómo se vieron la última vez. Cuando una se va, Horizon ya no la tiene, y el mod quiere saber cuál era. */
    private static final Map<Integer, Entity> vistas = new HashMap<>();
    /** La que se acaba de ir. Falta contar que dejaron de verla, así que se olvida cuando se vaya la próxima. */
    private static int seFue;
    static void olvidar() { vistas.clear(); seFue = 0; }

    /** La criatura con ese número, con todo lo suyo. De las que Horizon no presta enteras (una flecha), solo se sabe qué es y dónde está. */
    private static Entity una(int id, String clase, Vec3 p) {
        JugadorRust j = JugadorRust.conNumero(id);
        if (j != null) return j;
        Entity e = Huespedes.traer(id);
        if (e == null) {
            EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(clase)).orElse(null);
            if (t == null || (e = t.create(Bloques.nivel, EntitySpawnReason.LOAD)) == null) return null;
            e.setId(id);
            e.snapTo(p.x, p.y, p.z);
        } else loDelMod(e);
        vistas.put(id, e);
        return e;
    }

    /** Si además la mueve Java, un mod pudo colgarle cosas que Horizon no guarda: su peso, su humor. También se copian. */
    private static void loDelMod(Entity e) {
        Entity par = Bloques.nivel.getEntity(e.getId());
        if (par == null || par == e || par.getType() != e.getType()) return;
        CompoundTag tiene = Huespedes.guardar(e), suyo = Huespedes.guardar(par);
        boolean falta = false;
        for (String k : suyo.keySet()) if (!tiene.contains(k)) { tiene.put(k, suyo.get(k)); falta = true; }
        if (falta) e.load(TagValueInput.create(ProblemReporter.DISCARDING, Bloques.nivel.registryAccess(), tiene));
    }

    static void llega(int id, String clase, Vec3 p) { Entity e = una(id, clase, p); if (e != null) llega(e); }
    static void llega(Entity e) { Injertos.correr(Presencia::avisos, NIVEL, LLEGA, e); }

    /** @param razon en el orden de Entity.RemovalReason */
    static void seVa(int id, int razon) {
        if (seFue != id) vistas.remove(seFue);
        seFue = id;
        Entity e = vistas.get(id);
        if (e != null) seVa(e, Entity.RemovalReason.values()[razon]);
    }
    static void seVa(Entity e, Entity.RemovalReason razon) {
        // En Minecraft, cuando avisa, ya está marcada como que no está.
        Interno.poner(Entity.class, "removalReason", e, razon);
        try { Injertos.correr(Presencia::avisos, NIVEL, SE_VA, e); }
        finally { if (e instanceof JugadorRust) Interno.poner(Entity.class, "removalReason", e, null); }
    }

    static void empiezaAVer(JugadorRust j, int id, String clase, Vec3 p) { Entity e = una(id, clase, p); if (e != null) Injertos.correr(() -> pareja(e), PAREJA, EMPIEZA, j); }
    static void dejaDeVer(JugadorRust j, int id) {
        Entity otro = JugadorRust.conNumero(id), e = otro != null ? otro : vistas.get(id);
        if (e != null) Injertos.correr(() -> pareja(e), PAREJA, DEJA, j);
    }

    /** A quien Minecraft le cuenta que alguien entró o salió del mundo. Es el mismo objeto que usa GestorRust. */
    private static Object avisos() { return Interno.leer(PersistentEntitySectionManager.class, "callbacks", Interno.leer(ServerLevel.class, "entityManager", Bloques.nivel)); }

    /** Lo que Minecraft guarda por cada criatura que alguien ve. Aquí solo hace falta para saber de cuál se habla. */
    private static ServerEntity pareja(Entity e) {
        ServerEntity s = Interno.hueco(ServerEntity.class);
        Interno.poner(ServerEntity.class, "entity", s, e);
        return s;
    }

    // ---- "¿Quién ve a esta criatura?" ----

    /** Desde qué distancia se ve cada clase, en bloques: "minecraft:cow 160", una por línea. */
    static String alcances() {
        StringBuilder sb = new StringBuilder();
        for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) sb.append(BuiltInRegistries.ENTITY_TYPE.getKey(t)).append(' ').append(t.clientTrackingRange() * 16).append('\n');
        return sb.toString();
    }

    /**
     * La lista donde Minecraft anota quién ve a cada criatura. Un mod la lee, casi siempre por PlayerLookup.tracking de
     * Fabric, para saber a quién mandarle un mensaje. Aquí no se anota nada: se mide cuando alguien pregunta.
     */
    static final class QuienVe extends Int2ObjectOpenHashMap<Object> {
        @Override public Object get(int id) {
            if (!Bloques.activo() && !Turnos.dentro() && !Testigo.puro) return super.get(id);
            Entity e = JugadorRust.conNumero(id);
            if (e == null) e = Turnos.dentro() ? Bloques.nivel.getEntity(id) : Huespedes.traer(id);
            if (e == null) return null;
            double lejos = e.getType().clientTrackingRange() * 16.0;
            Set<Object> ven = new HashSet<>();
            for (ServerPlayer j : JugadorRust.presentes()) {
                double x = j.getX() - e.getX(), z = j.getZ() - e.getZ();
                if (j != e && x * x + z * z <= lejos * lejos) ven.add(j.connection);
            }
            if (!Turnos.dentro()) ven = Testigo.ven(id, ven);
            Object r = Interno.hueco(SEGUIDA);
            Interno.poner(SEGUIDA, "entity", r, e);
            Interno.poner(SEGUIDA, "seenBy", r, ven);
            return r;
        }
    }
    private static final Class<?> SEGUIDA;
    static {
        try { SEGUIDA = Class.forName("net.minecraft.server.level.ChunkMap$TrackedEntity", false, Presencia.class.getClassLoader()); }
        catch (ClassNotFoundException x) { throw new ExceptionInInitializerError(x); }
    }
}
