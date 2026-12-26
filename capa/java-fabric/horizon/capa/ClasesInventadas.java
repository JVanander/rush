package horizon.capa;

import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.lang.invoke.MethodHandles;

/**
 * Las clases que no están en ningún jar porque las escribe Mixin sobre la marcha:
 * las clases anónimas que un parche agrega a una clase de Minecraft, y los paquetes
 * de argumentos de @ModifyArgs.
 *
 * Va como "padre" del CargadorCascaron, que le pregunta por todo lo que no encuentra
 * en sus jars. Una clase anónima usa cosas privadas de su paquete, así que se crea
 * dentro del CargadorCascaron, al lado de la clase a la que pertenece.
 */
final class ClasesInventadas extends ClassLoader {
    static { registerAsParallelCapable(); }

    CargadorCascaron cargador;
    IMixinTransformer mixin;

    ClasesInventadas(ClassLoader padre) { super("inventadas", padre); }

    @Override
    protected Class<?> findClass(String nombre) throws ClassNotFoundException {
        byte[] bytes = mixin == null ? null : mixin.transformClassBytes(nombre, nombre, null);
        if (bytes == null) throw new ClassNotFoundException(nombre);
        bytes = cargador.cascaron.transformar(bytes);
        int corte = nombre.indexOf('$');
        String duena = corte < 0 ? null : nombre.substring(0, corte);
        if (duena == null || cargador.bytesOriginales(duena.replace('.', '/')) == null) {
            // Es pública y no pertenece a ninguna clase del juego (@ModifyArgs).
            return new Suelta(cargador).definir(nombre, bytes);
        }
        try {
            return MethodHandles.privateLookupIn(Class.forName(duena, false, cargador), MethodHandles.lookup()).defineClass(bytes);
        } catch (IllegalAccessException e) {
            throw new ClassNotFoundException(nombre, e);
        }
    }

    private static final class Suelta extends ClassLoader {
        Suelta(ClassLoader padre) { super(padre); }
        Class<?> definir(String nombre, byte[] b) { return defineClass(nombre, b, 0, b.length); }
    }
}
