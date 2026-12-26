package horizon.extraer;

/** Lo privado de Minecraft que hay que leer o llamar. Si Mojang lo renombra, falla con su nombre. */
final class Interno {
    private Interno() { }

    @SuppressWarnings("unchecked")
    static <T> T leer(Class<?> c, String campo, Object o) {
        try {
            var f = c.getDeclaredField(campo);
            f.setAccessible(true);
            return (T) f.get(o);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    @SuppressWarnings("unchecked")
    static <T> T llamar(Class<?> c, String metodo, Object o, Class<?> tipo, Object valor) {
        try {
            var m = c.getDeclaredMethod(metodo, tipo);
            m.setAccessible(true);
            return (T) m.invoke(o, valor);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
