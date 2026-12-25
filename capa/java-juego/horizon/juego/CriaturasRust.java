package horizon.juego;

import horizon.capa.MemoriaRust;
import horizon.capa.PreguntasRust;
import net.minecraft.core.SectionPos;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Responde "¿qué criaturas hay cerca?" preguntándole a Rust, que es quien sabe
 * dónde están todas. Las que encuentra quedan prestadas desde ese momento.
 */
public final class CriaturasRust implements LevelEntityGetter<Entity> {
    private final Entity[] porLugar;
    private final long posRespuestas; // donde Rust deja la lista de lugares
    private final int mudada, destino; // dónde están esos datos, dentro de los de cada criatura
    private final long primera, tamano;

    public CriaturasRust(int lugares, long posRespuestas, long primera, long tamano, int mudada, int destino) {
        this.porLugar = new Entity[lugares];
        this.posRespuestas = posRespuestas;
        this.primera = primera;
        this.tamano = tamano;
        this.mudada = mudada;
        this.destino = destino;
    }

    public void poner(int lugar, Entity e) { poner(lugar, e, () -> { }, r -> { }); }

    /** 'alCambiarZona' corre cuando pasa a otra zona del mundo, y 'alIrse' si Java la quita. */
    public void poner(int lugar, Entity e, Runnable alCambiarZona, Consumer<Entity.RemovalReason> alIrse) {
        porLugar[lugar] = e;
        if (e == null) return;
        e.setLevelCallback(new EntityInLevelCallback() {
            private long zona = SectionPos.asLong(e.blockPosition());
            @Override public void onMove() {
                long ahora = SectionPos.asLong(e.blockPosition());
                if (ahora != zona) { zona = ahora; PreguntasRust.seMovio(lugar); alCambiarZona.run(); }
            }
            @Override public void onRemove(Entity.RemovalReason r) { alIrse.accept(r); }
        });
    }

    /** La criatura de ese lugar, que Rust acaba de prestar. Si Rust la movió, Java se entera aquí. */
    public Entity recibir(int lugar) {
        Entity e = porLugar[lugar];
        long p = primera + lugar * tamano;
        if (MemoriaRust.leerInt(p + mudada) != 0) {
            MemoriaRust.escribirInt(p + mudada, 0);
            long d = p + destino;
            e.setPos(MemoriaRust.leerDouble(d), MemoriaRust.leerDouble(d + 8), MemoriaRust.leerDouble(d + 16));
        }
        return e;
    }

    private Entity[] buscar(AABB c) {
        int n = PreguntasRust.cercanas(c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ);
        int[] lugares = new int[n];
        for (int i = 0; i < n; i++) lugares[i] = MemoriaRust.leerInt(posRespuestas + 4L * i);
        // Se copia la lista antes de usarla: una criatura puede hacer otra pregunta, que la pisaría.
        Entity[] r = new Entity[n];
        for (int i = 0; i < n; i++) r[i] = recibir(lugares[i]);
        return r;
    }

    @Override public Entity get(int id) { int l = PreguntasRust.porId(id); return l < 0 ? null : recibir(l); }
    @Override public Entity get(UUID id) { for (Entity e : getAll()) if (e.getUUID().equals(id)) return e; return null; }
    @Override public Iterable<Entity> getAll() {
        double x = Double.POSITIVE_INFINITY;
        return List.of(buscar(new AABB(-x, -x, -x, x, x, x)));
    }
    @Override public void get(AABB caja, Consumer<Entity> c) { for (Entity e : buscar(caja)) c.accept(e); }
    @Override public <U extends Entity> void get(EntityTypeTest<Entity, U> t, AbortableIterationConsumer<U> c) { dar(t, getAll(), c); }
    @Override public <U extends Entity> void get(EntityTypeTest<Entity, U> t, AABB caja, AbortableIterationConsumer<U> c) { dar(t, List.of(buscar(caja)), c); }

    private static <U extends Entity> void dar(EntityTypeTest<Entity, U> t, Iterable<Entity> todas, AbortableIterationConsumer<U> c) {
        for (Entity e : todas) {
            U u = t.tryCast(e);
            if (u != null && c.accept(u).shouldAbort()) return;
        }
    }
}
