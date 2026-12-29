package horizon.pantalla;

import sun.misc.Unsafe;

import java.lang.reflect.Field;

/** Crear objetos de Minecraft sin correr su constructor, y escribir sus campos aunque sean finales. */
@SuppressWarnings({"deprecation", "removal"})
final class Fuerza {
    private Fuerza() { }

    private static final Unsafe U;
    static {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            U = (Unsafe) f.get(null);
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    @SuppressWarnings("unchecked")
    static <T> T hueco(Class<T> c) {
        try { return (T) U.allocateInstance(c); } catch (InstantiationException e) { throw new IllegalStateException(e); }
    }

    static void poner(Class<?> c, String campo, Object o, Object valor) {
        try { U.putObject(o, U.objectFieldOffset(c.getDeclaredField(campo)), valor); }
        catch (NoSuchFieldException e) { throw new IllegalStateException(e); }
    }

    static void numero(Class<?> c, String campo, Object o, int valor) {
        try { U.putInt(o, U.objectFieldOffset(c.getDeclaredField(campo)), valor); }
        catch (NoSuchFieldException e) { throw new IllegalStateException(e); }
    }

    static void si(Class<?> c, String campo, Object o, boolean valor) {
        try { U.putBoolean(o, U.objectFieldOffset(c.getDeclaredField(campo)), valor); }
        catch (NoSuchFieldException e) { throw new IllegalStateException(e); }
    }

    static void ponerFijo(Class<?> c, String campo, Object valor) {
        try {
            Field f = c.getDeclaredField(campo);
            U.putObject(U.staticFieldBase(f), U.staticFieldOffset(f), valor);
        } catch (NoSuchFieldException e) { throw new IllegalStateException(e); }
    }

    @SuppressWarnings("unchecked")
    static <T> T leer(Class<?> c, String campo, Object o) {
        try {
            Field f = c.getDeclaredField(campo);
            f.setAccessible(true);
            return (T) f.get(o);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** Los objetos que tiene uno, puestos en el otro: desde esa clase para arriba, y con los campos que agregan los mods. */
    static void heredar(Class<?> desde, Object de, Object a) {
        for (Class<?> c = desde; c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                long lugar = U.objectFieldOffset(f);
                U.putObject(a, lugar, U.getObject(de, lugar));
            }
        }
    }
}
