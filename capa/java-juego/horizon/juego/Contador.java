package horizon.juego;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Cuántos jugadores tienen abierto un cofre, un barril o un armario. Minecraft lo lleva
 * solo en memoria, sin guardarlo con el bloque, y de ahí sale cuándo se mueve la tapa.
 * El árbitro necesita saberlo para empezar desde el mismo punto.
 */
final class Contador {
    private Contador() { }

    private static final Map<Class<?>, Optional<Field>> CAMPOS = new HashMap<>();

    private static ContainerOpenersCounter de(BlockEntity e) {
        if (e == null) return null;
        Optional<Field> f = CAMPOS.computeIfAbsent(e.getClass(), Contador::buscar);
        try { return f.isEmpty() ? null : (ContainerOpenersCounter) f.get().get(e); } catch (IllegalAccessException x) { throw new IllegalStateException(x); }
    }

    private static Optional<Field> buscar(Class<?> c) {
        for (; c != null && c != BlockEntity.class; c = c.getSuperclass())
            for (Field f : c.getDeclaredFields()) if (f.getType() == ContainerOpenersCounter.class) { f.setAccessible(true); return Optional.of(f); }
        return Optional.empty();
    }

    /** Cuántos la tienen abierta. Cero también si es de las que no cuentan. */
    static int leer(BlockEntity e) {
        var c = de(e);
        return c == null ? 0 : c.getOpenerCount();
    }

    static void poner(BlockEntity e, int cuantos) {
        var c = de(e);
        if (c != null) Interno.poner(ContainerOpenersCounter.class, "openCount", c, cuantos);
    }
}
