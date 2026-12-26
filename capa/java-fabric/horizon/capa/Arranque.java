package horizon.capa;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Lo que los mods enganchan al arranque del juego.
 *
 * Algunos mods terminan de prepararse cuando Minecraft acaba de arrancar, y para enterarse
 * meten una llamada en su constructor (o en el main del servidor). Aquí ese arranque nunca
 * corre: no hay ventana ni tarjeta gráfica que preparar. Entonces se lee el método ya
 * parchado, se buscan las llamadas que metieron los mods y se hacen solo esas, en su orden.
 *
 * Una que necesite algo que aquí no existe falla sola: se avisa y se sigue con las demás.
 */
final class Arranque {
    private Arranque() { }

    /** Las clases cuyo arranque nos interesa. CargadorCascaron guarda cómo quedaron después de Mixin. */
    static final String CLIENTE = "net.minecraft.client.Minecraft", SERVIDOR = "net.minecraft.server.Main";

    /** @param quien el objeto sobre el que corren; no se pide si todas son estáticas o si no hay ninguna */
    static void correr(CargadorCascaron cargador, String clase, String metodo, Supplier<Object> quien) throws ClassNotFoundException {
        Class<?> c = cargador.loadClass(clase);
        byte[] bytes = cargador.arranque.get(clase);
        if (bytes == null) return; // ningún mod la tocó
        for (String[] e : enganches(bytes, metodo)) {
            if (e[0].contains("$fabric-registry-sync-v0$")) continue; // cierra las listas de Minecraft: PuenteFabric ya lo hizo
            try {
                Class<?>[] tipos = MethodType.fromMethodDescriptorString(e[1], cargador).parameterArray();
                Method m = c.getDeclaredMethod(e[0], tipos);
                m.setAccessible(true);
                Object[] datos = new Object[tipos.length];
                for (int i = 0; i < tipos.length; i++) datos[i] = tipos[i] == CallbackInfo.class ? new CallbackInfo(metodo, true) : vacio(tipos[i]);
                m.invoke(java.lang.reflect.Modifier.isStatic(m.getModifiers()) ? null : quien.get(), datos);
            } catch (InvocationTargetException x) {
                avisar(e[0], x.getCause());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError x) {
                avisar(e[0], x);
            }
        }
    }

    /** Mixin llama handler$abc000$mod$nombre a lo que un mod mete con @Inject. */
    private static Set<String[]> enganches(byte[] bytes, String metodo) {
        ClassNode n = new ClassNode();
        new ClassReader(bytes).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Set<String> vistos = new LinkedHashSet<>();
        Set<String[]> r = new LinkedHashSet<>();
        for (var m : n.methods) {
            if (!m.name.equals(metodo)) continue;
            for (var i : m.instructions)
                if (i instanceof MethodInsnNode l && l.owner.equals(n.name) && l.name.startsWith("handler$") && vistos.add(l.name + l.desc)) r.add(new String[] {l.name, l.desc});
        }
        return r;
    }

    private static Object vacio(Class<?> t) {
        if (!t.isPrimitive()) return null;
        return java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(t, 1), 0);
    }

    private static void avisar(String quien, Throwable t) {
        System.err.println("[rush] un mod quiso hacer algo al arrancar el juego y no se pudo (" + quien.replaceFirst("^handler\\$\\w+?\\$", "") + "): " + t);
    }
}
