package horizon.medir;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Todas las clases conocidas (Minecraft y mods), reducidas a lo que hace falta para medir. */
final class Clases {

    /** Una referencia a un campo o método tal como está escrita en el bytecode. */
    record Ref(String dueno, String nombre, String desc) { }

    static final class Metodo {
        final String nombre, desc;
        final int acceso;
        final List<Ref> campos = new ArrayList<>();
        final List<Ref> llamadas = new ArrayList<>();
        final List<Ref> lambdas = new ArrayList<>();
        Metodo(String nombre, String desc, int acceso) { this.nombre = nombre; this.desc = desc; this.acceso = acceso; }
    }

    static final class Clase {
        String nombre, padre;
        List<String> interfaces;
        final Map<String, Integer> campos = new HashMap<>();        // "nombre:desc" -> acceso
        final Map<String, Metodo> metodos = new LinkedHashMap<>();  // "nombre(desc)ret" -> método
    }

    /** Solo las clases que vienen en el jar de Mojang, con sus campos originales. */
    final Map<String, Clase> vanilla = new HashMap<>();
    /** Vanilla (con los parches del cargador, si los hay) y también las clases de los mods. */
    final Map<String, Clase> todas = new HashMap<>();
    private final Map<String, List<String>> hijas = new HashMap<>();

    /** Lee el jar de Minecraft y, encima, el que trae las clases parcheadas por Forge o NeoForge. */
    void leerMinecraft(Path jar, Path parches) throws IOException {
        leer(jar, vanilla);
        todas.putAll(vanilla);
        if (parches != null) leer(parches, todas);
        for (Clase c : vanilla.values()) {
            Clase k = todas.get(c.nombre);
            if (k.padre != null) hijas.computeIfAbsent(k.padre, x -> new ArrayList<>()).add(k.nombre);
            for (String i : k.interfaces) hijas.computeIfAbsent(i, x -> new ArrayList<>()).add(k.nombre);
        }
    }

    private static void leer(Path jar, Map<String, Clase> destino) throws IOException {
        try (ZipFile z = new ZipFile(jar.toFile())) {
            for (var es = z.entries(); es.hasMoreElements(); ) {
                ZipEntry e = es.nextElement();
                if (!e.getName().endsWith(".class") || e.getName().endsWith("package-info.class")) continue;
                Clase c = resumir(nodo(z.getInputStream(e).readAllBytes()));
                if (c.nombre.startsWith("net/minecraft/") || c.nombre.startsWith("com/mojang/")) destino.put(c.nombre, c);
            }
        }
    }

    static ClassNode nodo(byte[] b) {
        ClassNode cn = new ClassNode();
        new ClassReader(b).accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return cn;
    }

    static Clase resumir(ClassNode cn) {
        Clase c = new Clase();
        c.nombre = cn.name;
        c.padre = cn.superName;
        c.interfaces = cn.interfaces;
        for (FieldNode f : cn.fields) c.campos.put(f.name + ":" + f.desc, f.access);
        for (MethodNode m : cn.methods) {
            Metodo k = new Metodo(m.name, m.desc, m.access);
            for (AbstractInsnNode i : m.instructions) {
                switch (i) {
                    case FieldInsnNode f -> k.campos.add(new Ref(f.owner, f.name, f.desc));
                    case MethodInsnNode n -> { if (!n.owner.startsWith("[")) k.llamadas.add(new Ref(n.owner, n.name, n.desc)); }
                    case InvokeDynamicInsnNode d -> {
                        for (Object a : d.bsmArgs) {
                            if (!(a instanceof Handle h)) continue;
                            Ref r = new Ref(h.getOwner(), h.getName(), h.getDesc());
                            if (h.getTag() <= Opcodes.H_PUTSTATIC) k.campos.add(r);
                            else if (h.getOwner().equals(cn.name) && h.getName().contains("lambda$")
                                    || esSintetico(cn, h)) k.lambdas.add(r);
                            else k.llamadas.add(r);
                        }
                    }
                    default -> { }
                }
            }
            c.metodos.put(m.name + m.desc, k);
        }
        return c;
    }

    /** Con nombres de Forge o Fabric, las lambdas ya no se llaman "lambda$...". */
    private static boolean esSintetico(ClassNode cn, Handle h) {
        if (!h.getOwner().equals(cn.name)) return false;
        for (MethodNode m : cn.methods) {
            if (m.name.equals(h.getName()) && m.desc.equals(h.getDesc())) return (m.access & Opcodes.ACC_SYNTHETIC) != 0;
        }
        return false;
    }

    /** La clase de Mojang que declara de verdad ese campo, o null si no es de Mojang. */
    String duenoCampo(String dueno, String clave) {
        Clase c = todas.get(dueno);
        while (c != null) {
            if (c.campos.containsKey(clave)) {
                Clase v = vanilla.get(c.nombre);
                return v != null && v.campos.containsKey(clave) ? c.nombre : null;
            }
            for (String i : c.interfaces) { // constantes de interfaces
                String r = duenoCampo(i, clave);
                if (r != null) return r;
            }
            c = todas.get(c.padre);
        }
        return null;
    }

    boolean esEstatico(String dueno, String clave) {
        return (vanilla.get(dueno).campos.get(clave) & Opcodes.ACC_STATIC) != 0;
    }

    /** La clase de Mojang que declara ese método, buscando hacia arriba, o null. */
    String duenoMetodo(String dueno, String clave) {
        Clase c = todas.get(dueno);
        if (c == null) return null;
        if (c.metodos.containsKey(clave)) {
            Clase v = vanilla.get(c.nombre);
            return v != null && v.metodos.containsKey(clave) ? c.nombre : null;
        }
        String r = c.padre == null ? null : duenoMetodo(c.padre, clave);
        for (String i : c.interfaces) if (r == null) r = duenoMetodo(i, clave);
        return r;
    }

    /** Los métodos que se leen como parte de este: él mismo y las lambdas que crea. */
    List<Metodo> cuerpo(String clase, String clave) {
        List<Metodo> r = new ArrayList<>();
        Deque<String> faltan = new ArrayDeque<>(List.of(clave));
        Set<String> vistos = new HashSet<>();
        Clase c = todas.get(clase);
        while (!faltan.isEmpty()) {
            String k = faltan.pop();
            Metodo m = c.metodos.get(k);
            if (m == null || !vistos.add(k)) continue;
            r.add(m);
            for (Ref l : m.lambdas) faltan.push(l.nombre() + l.desc());
        }
        return r;
    }

    /**
     * Todo lo que se podría ejecutar a partir de unos métodos, si las llamadas
     * se quedaran en Java. Es un techo: una llamada a un método que tiene varias
     * versiones (tick() de cada entidad, por ejemplo) las cuenta todas.
     */
    Set<String> alcanzable(Collection<String> inicio) {
        Set<String> vistos = new HashSet<>(inicio);
        Deque<String> faltan = new ArrayDeque<>(inicio);
        while (!faltan.isEmpty()) {
            String[] p = faltan.pop().split(" ", 2);
            for (Metodo m : cuerpo(p[0], p[1])) {
                for (Ref l : m.llamadas) {
                    String clave = l.nombre() + l.desc();
                    String d = duenoMetodo(l.dueno(), clave);
                    if (d == null) continue;
                    if (vistos.add(d + " " + clave)) faltan.push(d + " " + clave);
                    if (l.nombre().startsWith("<") || (vanilla.get(d).metodos.get(clave).acceso & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) continue;
                    Deque<String> sub = new ArrayDeque<>(hijas.getOrDefault(vanilla.containsKey(l.dueno()) ? l.dueno() : d, List.of()));
                    Set<String> v2 = new HashSet<>(sub);
                    while (!sub.isEmpty()) {
                        String s = sub.pop();
                        Clase v = vanilla.get(s);
                        if (v != null && v.metodos.containsKey(clave) && vistos.add(s + " " + clave)) faltan.push(s + " " + clave);
                        for (String h : hijas.getOrDefault(s, List.of())) if (v2.add(h)) sub.push(h);
                    }
                }
            }
        }
        return vistos;
    }
}
