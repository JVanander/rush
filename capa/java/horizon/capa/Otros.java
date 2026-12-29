package horizon.capa;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Los cambios que {@link Injertos} no corre: @ModifyArgs, que le da a un mod todos los datos de una llamada juntos para
 * que los cambie.
 */
public final class Otros {
    private Otros() { }

    private static final Map<String, List<Method>> LISTAS = new ConcurrentHashMap<>();

    /**
     * @param metodo  un nombre, o el nombre con el principio de sus tipos si hay varios que se llaman igual
     * @param valores con qué iba a hacer Minecraft la llamada; los mods los cambian aquí mismo
     * @return si un mod dijo que el método no siguiera
     */
    public static boolean args(Supplier<Object> quien, String clase, String metodo, Object[] valores, Object... datos) {
        for (Method que : LISTAS.computeIfAbsent(clase + '.' + metodo, k -> buscar(clase, metodo))) {
            CallbackInfo aviso = null;
            try {
                Class<?>[] tipos = que.getParameterTypes();
                Object[] con = new Object[tipos.length];
                con[0] = new Valores(valores);
                for (int k = 1; k < con.length; k++) {
                    if (tipos[k] == CallbackInfo.class) con[k] = aviso = new CallbackInfo(metodo, true);
                    else for (Object d : datos) if (MethodType.methodType(tipos[k]).wrap().returnType().isInstance(d)) { con[k] = d; break; }
                }
                que.invoke(Modifier.isStatic(que.getModifiers()) ? null : quien.get(), con);
                if (aviso != null && aviso.isCancelled()) return true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError x) {
                Throwable t = x.getCause() == null ? x : x.getCause();
                System.err.println("[rush] un mod quiso cambiar los datos de una llamada en " + metodo + " y no se pudo (" + que.getName() + "): " + t + Injertos.donde(t));
                LISTAS.get(clase + '.' + metodo).remove(que); // en cada cuadro diría lo mismo
            }
        }
        return false;
    }

    private static List<Method> buscar(String clase, String metodo) {
        List<Method> r = new java.util.concurrent.CopyOnWriteArrayList<>();
        try {
            if (Puente.cargador == null) return r;
            Class<?> c = Puente.cargador.loadClass(clase);
            byte[] bytes = Puente.cargador.parchadas.get(clase);
            if (bytes == null) return r;
            ClassNode n = new ClassNode();
            new ClassReader(bytes).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            List<String> vistos = new ArrayList<>();
            for (var m : n.methods) {
                if (!(metodo.indexOf('(') < 0 ? m.name.equals(metodo) : (m.name + m.desc).startsWith(metodo))) continue;
                for (var i : m.instructions) {
                    if (!(i instanceof MethodInsnNode l) || !l.owner.equals(n.name) || !l.name.startsWith("args$") || l.name.contains("$fabric-") || vistos.contains(l.name + l.desc)) continue;
                    vistos.add(l.name + l.desc);
                    Class<?>[] tipos = MethodType.fromMethodDescriptorString(l.desc, Puente.cargador).parameterArray();
                    if (tipos.length == 0 || tipos[0] != Args.class) continue;
                    Method que = c.getDeclaredMethod(l.name, tipos);
                    que.setAccessible(true);
                    r.add(que);
                }
            }
        } catch (ReflectiveOperationException | LinkageError x) { System.err.println("[rush] no se pudo ver qué cambian los mods en " + clase + '.' + metodo + ": " + x); }
        return r;
    }

    private static final class Valores extends Args {
        Valores(Object[] v) { super(v); }
        @Override public <T> void set(int k, T v) { values[k] = v; }
        @Override public void setAll(Object... v) { System.arraycopy(v, 0, values, 0, values.length); }
    }
}
