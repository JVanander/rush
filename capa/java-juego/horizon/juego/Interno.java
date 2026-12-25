package horizon.juego;

import java.lang.reflect.Field;

/** Campos privados de Minecraft que hay que leer o cambiar al armar el mundo. Si Mojang los renombra, falla con su nombre. */
final class Interno {
    private Interno() { }

    private static Field campo(Class<?> c, String nombre) throws NoSuchFieldException {
        Field f = c.getDeclaredField(nombre);
        f.setAccessible(true);
        return f;
    }

    @SuppressWarnings("unchecked")
    static <T> T leer(Class<?> c, String nombre, Object o) {
        try { return (T) campo(c, nombre).get(o); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    static void poner(Class<?> c, String nombre, Object o, Object valor) {
        try { campo(c, nombre).set(o, valor); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
