package horizon.prueba;

import horizon.juego.ChunksPropios;
import horizon.juego.JugadorRust;
import horizon.juego.ListaJugadores;
import horizon.juego.NivelServidor;
import horizon.juego.ServidorVacio;
import horizon.juego.Turnos;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;
import java.util.UUID;

/** Lo que hacen igual la corrida con Rust y la de Minecraft puro. */
public final class Escena {
    private Escena() { }

    public static NivelServidor crear(ChunksPropios.Secciones secciones) throws Exception {
        Azar.activar();
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path carpeta = Path.of(System.getenv("CARPETA_MUNDO")); // la crea y la borra run.sh
        return NivelServidor.crear(ServidorVacio.crear(carpeta), secciones);
    }

    static void sembrar(NivelServidor n, long a, long b) {
        Azar.sembrar(a * 1_000_003 + b);
        n.getRandom().setSeed(Azar.siguiente());
    }

    /** Como el comando /summon: con su equipo, su color y a veces siendo cría. */
    static Entity nacer(NivelServidor n, String tipo, int semilla, double x, double y, double z) {
        sembrar(n, -1, semilla);
        EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(tipo));
        Entity e = t.create(n, EntitySpawnReason.COMMAND);
        if (e == null) throw new IllegalArgumentException("no se puede crear " + tipo);
        e.snapTo(x, y, z, semilla * 37 % 360, 0);
        if (e instanceof Mob m) m.finalizeSpawn(n, n.getCurrentDifficultyAt(m.blockPosition()), EntitySpawnReason.COMMAND, null);
        n.addFreshEntityWithPassengers(e);
        return e;
    }

    /** La pareja en Java de una criatura que ya existe en otro sitio, con el mismo número (fase 8). */
    static void llegar(NivelServidor n, String tipo, int id, int edad, double x, double y, double z) {
        sembrar(n, -2, id);
        Entity e = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(tipo)).create(n, EntitySpawnReason.LOAD);
        if (e == null) throw new IllegalArgumentException("no se puede crear " + tipo);
        e.setId(id);
        if (e instanceof AgeableMob a) a.setAge(edad);
        e.snapTo(x, y, z, 0, 0);
        n.addFreshEntity(e);
    }

    /** Lo que hace Mob.checkDespawn cuando hay un jugador a menos de 32 bloques. */
    static void acompañar(NivelServidor n, int id) { ((LivingEntity) n.getEntity(id)).setNoActionTime(0); }

    /** Un jugador que ya está jugando en Rust (fase 10). */
    static void entrar(NivelServidor n, String quien, int id, double x, double y, double z) {
        sembrar(n, -2, id);
        JugadorRust j = new JugadorRust(n, UUID.fromString(quien));
        j.setId(id);
        j.snapTo(x, y, z, 0, 0);
        n.addNewPlayer(j);
    }

    static void jugador(NivelServidor n, int id, String estado) { ((JugadorRust) n.getEntity(id)).estado(estado); }

    static void golpe(NivelServidor n, int id, String tipo, int quien, boolean conLaMano, double x, double y, double z, int inmune, double cuanto, long hora) {
        n.golpe((LivingEntity) n.getEntity(id), Identifier.parse(tipo), quien < 0 ? null : n.getEntity(quien), conLaMano, new Vec3(x, y, z), inmune, (float) cuanto, hora);
    }

    /** Lo que salió del turno de una criatura, además de sus números: sus sonidos y si algo la hirió. */
    static String despues(NivelServidor n, Entity e) {
        return ((ListaJugadores) n.getServer().getPlayerList()).sacarSonidos() + (e instanceof LivingEntity v ? n.herida(v) : "");
    }

    static void turno(NivelServidor n, Entity e, long tick) {
        sembrar(n, tick, e.getId());
        Turnos.turno(n, e, tick);
    }
}
