package horizon.medir;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import horizon.medir.Clases.Clase;
import horizon.medir.Clases.Metodo;
import horizon.medir.Clases.Ref;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Mide qué partes de Minecraft tocan los mods de un pack.
 *
 * Uso: Medidor nombre cargador carpetaMods salida.json minecraft.jar [parches.jar|-] [mapaMojang|-] [mapaPack|-]
 *
 * Lee los jars y nunca los ejecuta. Por eso cuenta todos los Mixins declarados,
 * aunque el mod decida al arrancar no aplicar alguno: el resultado es un techo.
 */
public final class Medidor {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/";

    /** Lo que toca un jar. Los conjuntos usan "clase nombre(desc)ret" y "clase nombre:desc". */
    static final class Uso {
        int clases, mixins, camposAgregados, sinResolver, selectores;
        final Set<String> ganchos = new TreeSet<>();        // métodos de Mojang que cambia un Mixin
        final Set<String> camposMixin = new TreeSet<>();    // campos que usa el código del Mixin
        final Set<String> llamadasMixin = new TreeSet<>();  // métodos de Mojang que llama el código del Mixin
        final Set<String> camposCodigo = new TreeSet<>();   // campos que usa el resto del mod
        final Set<String> llamadasCodigo = new TreeSet<>(); // métodos que llama el resto del mod
        final Set<String> reemplazos = new TreeSet<>();     // métodos de Mojang que el mod redefine en clases propias
        final Set<String> noEncontrados = new TreeSet<>();

        void sumar(Uso o) {
            clases += o.clases; mixins += o.mixins; camposAgregados += o.camposAgregados;
            sinResolver += o.sinResolver; selectores += o.selectores;
            ganchos.addAll(o.ganchos); camposMixin.addAll(o.camposMixin); llamadasMixin.addAll(o.llamadasMixin);
            camposCodigo.addAll(o.camposCodigo); llamadasCodigo.addAll(o.llamadasCodigo);
            reemplazos.addAll(o.reemplazos); noEncontrados.addAll(o.noEncontrados);
        }
    }

    private static final Pattern REGEX = Pattern.compile("(?:(?:name=)?/(.*?)/)?(?:desc=/(.*)/)?(?<=/)");

    private final Clases clases = new Clases();

    public static void main(String[] a) throws Exception {
        new Medidor().medir(a);
    }

    private static Path ruta(String[] a, int i) {
        return a.length <= i || a[i].equals("-") ? null : Path.of(a[i]);
    }

    private void medir(String[] a) throws Exception {
        boolean fabric = a[1].equals("fabric");
        clases.leerMinecraft(Path.of(a[4]), ruta(a, 5));
        Nombres nombres = Nombres.leer(ruta(a, 6), ruta(a, 7));
        List<Mods.Jar> mods = Mods.leer(Path.of(a[2]), fabric);

        // Primero todas las clases de todos los mods: unas heredan de otras.
        for (Mods.Jar mod : mods) for (Mods.Jar j : mod.todos()) for (byte[] b : j.clases.values()) {
            try {
                Clase c = Clases.resumir(Clases.nodo(b));
                clases.todas.putIfAbsent(c.nombre, c);
            } catch (RuntimeException e) { /* clase dañada o de otra versión de Java */ }
        }

        // Una librería que llevan varios mods se analiza una sola vez.
        Map<String, Uso> porId = new HashMap<>();
        List<Map<String, Object>> salida = new ArrayList<>();
        List<String> saltados = new ArrayList<>();
        for (Mods.Jar mod : mods) {
            if (mod.deOtroCargador) { saltados.add(mod.archivo); continue; }
            Uso total = new Uso();
            Set<String> ids = new TreeSet<>();
            for (Mods.Jar j : mod.todos()) {
                if (ids.add(j.id)) total.sumar(porId.computeIfAbsent(j.id, k -> analizar(j)));
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", mod.id);
            m.put("incluye", ids);
            m.put("clases", total.clases);
            m.put("mixins", total.mixins);
            m.put("camposAgregados", total.camposAgregados);
            m.put("selectores", total.selectores);
            m.put("sinResolver", total.sinResolver);
            m.put("noEncontrados", total.noEncontrados);
            m.put("ganchos", metodos(total.ganchos, nombres));
            m.put("camposMixin", campos(total.camposMixin, nombres));
            m.put("camposCuerpo", campos(camposDe(total.ganchos), nombres));
            m.put("llamadasMixin", metodos(total.llamadasMixin, nombres));
            m.put("llamadasCuerpo", metodos(llamadasDe(total.ganchos), nombres));
            m.put("camposCodigo", campos(total.camposCodigo, nombres));
            m.put("llamadasCodigo", metodos(total.llamadasCodigo, nombres));
            m.put("reemplazos", metodos(total.reemplazos, nombres));
            salida.add(m);
        }

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("pack", a[0]);
        r.put("saltados", saltados);
        // Cuánto hay en Minecraft, para poder decir "tanto por ciento".
        Set<String> todosCampos = new TreeSet<>(), todosMetodos = new TreeSet<>();
        for (Clase c : clases.vanilla.values()) {
            for (var f : c.campos.entrySet()) if ((f.getValue() & Opcodes.ACC_STATIC) == 0) todosCampos.add(c.nombre + " " + f.getKey());
            for (Metodo m : c.metodos.values()) if ((m.acceso & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_SYNTHETIC)) == 0) todosMetodos.add(c.nombre + " " + m.nombre + m.desc);
        }
        r.put("minecraftCampos", campos(todosCampos, nombres));
        r.put("minecraftMetodos", metodos(todosMetodos, nombres));
        Set<String> ganchos = new TreeSet<>();
        for (var e : porId.values()) ganchos.addAll(e.ganchos);
        Set<String> alcance = clases.alcanzable(ganchos);
        r.put("alcanceMetodos", metodos(alcance, nombres));
        r.put("alcanceCampos", campos(camposDe(alcance), nombres));
        r.put("mods", salida);
        Files.createDirectories(Path.of(a[3]).toAbsolutePath().getParent());
        try (var w = Files.newBufferedWriter(Path.of(a[3]))) {
            new GsonBuilder().disableHtmlEscaping().create().toJson(r, w);
        }
        System.out.printf("%s: %d mods, %d saltados (otro cargador), %d métodos con gancho%n", a[0], salida.size(), saltados.size(), ganchos.size());
    }

    // ---- Un jar ----

    private Uso analizar(Mods.Jar jar) {
        Uso u = new Uso();
        u.clases = jar.clases.size();
        Set<String> paquetesMixin = new HashSet<>();
        Map<String, JsonObject> refmapDe = new HashMap<>();
        Set<String> clasesMixin = new LinkedHashSet<>();
        for (String config : jar.configs) {
            JsonObject c = Mods.json(jar.otros.get(config));
            if (!c.has("package")) continue;
            String paquete = c.get("package").getAsString().replace('.', '/') + "/";
            paquetesMixin.add(paquete);
            byte[] rm = c.has("refmap") ? jar.otros.get(c.get("refmap").getAsString()) : null;
            JsonObject refmap = rm == null ? null : Mods.json(rm).getAsJsonObject("mappings");
            for (String lista : List.of("mixins", "client", "server")) {
                for (String n : Mods.lista(c, lista)) {
                    String clase = paquete + n.replace('.', '/');
                    if (jar.clases.containsKey(clase)) { clasesMixin.add(clase); if (refmap != null) refmapDe.put(clase, refmap); }
                }
            }
        }
        for (String n : clasesMixin) {
            JsonObject rm = refmapDe.get(n);
            analizarMixin(Clases.nodo(jar.clases.get(n)), rm != null && rm.has(n) ? rm.getAsJsonObject(n) : null, u);
        }
        for (String n : jar.clases.keySet()) {
            Clase c = clases.todas.get(n);
            if (c == null || paquetesMixin.stream().anyMatch(n::startsWith)) continue;
            for (Metodo m : c.metodos.values()) {
                anotarRefs(m, null, u.camposCodigo, u.llamadasCodigo);
                if ((m.acceso & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0 && !m.nombre.startsWith("<")) {
                    String d = heredado(c, m.nombre + m.desc);
                    if (d != null) u.reemplazos.add(d + " " + m.nombre + m.desc);
                }
            }
        }
        return u;
    }

    /** El método de Mojang que esta clase estaría redefiniendo, o null. */
    private String heredado(Clase c, String clave) {
        String d = c.padre == null ? null : clases.duenoMetodo(c.padre, clave);
        for (String i : c.interfaces) if (d == null) d = clases.duenoMetodo(i, clave);
        return d;
    }

    private void anotarRefs(Metodo m, String propia, Set<String> campos, Set<String> llamadas) {
        for (Ref f : m.campos) {
            if (f.dueno().equals(propia)) continue;
            String d = clases.duenoCampo(f.dueno(), f.nombre() + ":" + f.desc());
            if (d != null && !clases.esEstatico(d, f.nombre() + ":" + f.desc())) campos.add(d + " " + f.nombre() + ":" + f.desc());
        }
        for (Ref l : m.llamadas) {
            if (l.dueno().equals(propia)) continue;
            String d = clases.duenoMetodo(l.dueno(), l.nombre() + l.desc());
            if (d != null) llamadas.add(d + " " + l.nombre() + l.desc());
        }
    }

    private void analizarMixin(ClassNode cn, JsonObject refmap, Uso u) {
        AnnotationNode mixin = anotacion(cn.visibleAnnotations, cn.invisibleAnnotations, MIXIN + "Mixin;");
        if (mixin == null) return;
        List<String> objetivos = new ArrayList<>();
        for (Object t : lista(valor(mixin, "value"))) objetivos.add(((Type) t).getInternalName());
        for (Object t : lista(valor(mixin, "targets"))) {
            String s = traducir(refmap, (String) t).replace('.', '/');
            objetivos.add(s.startsWith("L") && s.endsWith(";") ? s.substring(1, s.length() - 1) : s);
        }
        objetivos.removeIf(o -> !clases.vanilla.containsKey(o)); // Mixins a otros mods: no interesan
        if (objetivos.isEmpty()) return;
        u.mixins++;

        for (FieldNode f : cn.fields) {
            if (anotacion(f.visibleAnnotations, f.invisibleAnnotations, MIXIN + "Shadow;") == null) { u.camposAgregados++; continue; }
            for (String o : objetivos) pedirCampo(o, f.name.replaceFirst("^shadow\\$", ""), f.desc, u);
        }
        Clase resumen = Clases.resumir(cn);
        // Los valores iniciales de los campos del Mixin van a dar a los constructores de Mojang.
        boolean iniciaCampos = resumen.metodos.values().stream().filter(m -> m.nombre.equals("<init>"))
                .flatMap(m -> m.campos.stream()).anyMatch(f -> f.dueno().equals(cn.name));
        boolean iniciaEstaticos = resumen.metodos.containsKey("<clinit>()V");
        for (String o : objetivos) for (Metodo m : clases.vanilla.get(o).metodos.values()) {
            boolean llamaAlPadre = m.llamadas.stream().noneMatch(l -> l.nombre().equals("<init>") && l.dueno().equals(o)); // no es this(...)
            if (iniciaCampos && m.nombre.equals("<init>") && llamaAlPadre || iniciaEstaticos && m.nombre.equals("<clinit>")) u.ganchos.add(o + " " + m.nombre + m.desc);
        }
        for (MethodNode m : cn.methods) {
            anotarRefs(resumen.metodos.get(m.name + m.desc), cn.name, u.camposMixin, u.llamadasMixin);
            // Refs que javac escribe con la clase del Mixin pero que son heredadas (this.level, por ejemplo).
            for (Ref f : resumen.metodos.get(m.name + m.desc).campos) if (f.dueno().equals(cn.name) && !resumen.campos.containsKey(f.nombre() + ":" + f.desc())) for (String o : objetivos) pedirCampo(o, f.nombre(), f.desc(), u);
            analizarMetodo(cn, m, objetivos, refmap, u);
        }
    }

    private void analizarMetodo(ClassNode cn, MethodNode m, List<String> objetivos, JsonObject refmap, Uso u) {
        boolean especial = false;
        for (AnnotationNode an : anotaciones(m.visibleAnnotations, m.invisibleAnnotations)) {
            if (an.desc.equals(MIXIN + "Shadow;")) {
                especial = true;
                for (String o : objetivos) pedirMetodo(o, m.name.replaceFirst("^shadow\\$", "") + m.desc, u);
            } else if (an.desc.equals(MIXIN + "gen/Accessor;")) {
                especial = true;
                Type t = m.desc.startsWith("()") ? Type.getReturnType(m.desc) : Type.getArgumentTypes(m.desc)[0];
                String n = pedido(an, m.name, refmap);
                int p = n.indexOf(':');
                for (String o : objetivos) pedirCampo(o, sinDueno(p < 0 ? n : n.substring(0, p)), p < 0 ? t.getDescriptor() : n.substring(p + 1), u);
            } else if (an.desc.equals(MIXIN + "gen/Invoker;")) {
                especial = true;
                for (String o : objetivos) for (String k : buscar(o, pedido(an, m.name, refmap) + (pedido(an, m.name, refmap).contains("(") ? "" : m.desc))) u.llamadasMixin.add(o + " " + k);
            } else if (an.desc.equals(MIXIN + "Unique;")) {
                especial = true;
            } else if (valor(an, "method") != null) { // Inject, Redirect, ModifyArg, WrapOperation...
                especial = true;
                for (Object s : lista(valor(an, "method"))) {
                    if (!(s instanceof String texto)) continue;
                    u.selectores++;
                    String sel = traducir(refmap, texto);
                    boolean alguno = false;
                    for (String o : objetivos) for (String k : buscar(o, sel)) {
                        alguno = true;
                        if (esVanilla(o, k)) u.ganchos.add(o + " " + k);
                    }
                    if (!alguno) { u.sinResolver++; u.noEncontrados.add(cn.name + " -> " + objetivos.get(0) + " " + sel); }
                }
            }
        }
        if (especial || m.name.startsWith("<") || (m.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC)) != 0) return;
        // @Overwrite, o un método sin anotar que reemplaza o redefine uno de Mojang.
        for (String o : objetivos) {
            String k = m.name + m.desc;
            if (esVanilla(o, k)) u.ganchos.add(o + " " + k);
            else {
                String d = heredado(clases.vanilla.get(o), k);
                if (d != null) u.reemplazos.add(d + " " + k);
            }
        }
    }

    private boolean esVanilla(String clase, String clave) {
        return clases.vanilla.get(clase).metodos.containsKey(clave);
    }

    private void pedirCampo(String clase, String nombre, String desc, Uso u) {
        String clave = nombre + ":" + desc, d = clases.duenoCampo(clase, clave);
        if (d != null && !clases.esEstatico(d, clave)) u.camposMixin.add(d + " " + clave);
    }

    private void pedirMetodo(String clase, String clave, Uso u) {
        String d = clases.duenoMetodo(clase, clave);
        if (d != null) u.llamadasMixin.add(d + " " + clave);
    }

    /** @Accessor("x") o, sin valor, el nombre que sale de getX / setX / isX / callX. */
    private static String pedido(AnnotationNode an, String metodo, JsonObject refmap) {
        String v = (String) valor(an, "value");
        if (v == null || v.isEmpty()) {
            String s = metodo.substring(metodo.indexOf('$') + 1);
            var mt = Pattern.compile("^(get|set|is|call|invoke|new|create)([A-Z].*)").matcher(s);
            if (mt.find()) s = mt.group(2);
            v = s.equals(s.toUpperCase(Locale.ROOT)) ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
        }
        String t = traducir(refmap, v);
        return t.contains(";") && t.startsWith("L") ? sinDueno(t) : t;
    }

    private static String sinDueno(String s) {
        int p = s.indexOf('(') < 0 ? s.length() : s.indexOf('(');
        int dos = s.indexOf(':') < 0 ? p : Math.min(p, s.indexOf(':'));
        int i = s.lastIndexOf(';', dos);
        return i < 0 || !s.startsWith("L") ? s : s.substring(i + 1);
    }

    /** Los métodos de esa clase que elige un selector de Mixin. Mixin no busca en las clases padre. */
    private List<String> buscar(String clase, String selector) {
        String s = selector.replace(" ", "");
        Collection<Metodo> metodos = clases.todas.get(clase).metodos.values();
        List<String> r = new ArrayList<>();
        var regex = REGEX.matcher(s); // por ejemplo: /^with/ desc=/Stack;$/
        if (regex.matches()) {
            Pattern n = Pattern.compile(regex.group(1) == null ? "" : regex.group(1));
            Pattern d = Pattern.compile(regex.group(2) == null ? "" : regex.group(2));
            for (Metodo m : metodos) if (n.matcher(m.nombre).find() && d.matcher(m.desc).find()) r.add(m.nombre + m.desc);
            return r;
        }
        if (s.startsWith("L") && s.contains(";") && (s.indexOf('(') < 0 || s.indexOf(';') < s.indexOf('('))) s = s.substring(s.indexOf(';') + 1);
        int par = s.indexOf('(');
        String nombre = par < 0 ? s : s.substring(0, par), desc = par < 0 ? null : s.substring(par);
        if (nombre.contains(".")) nombre = nombre.substring(nombre.lastIndexOf('.') + 1);
        boolean varios = nombre.endsWith("*") || nombre.endsWith("+") || nombre.endsWith("}");
        nombre = nombre.replaceAll("(\\*|\\+|\\{.*})$", "");
        for (Metodo m : metodos) {
            if (!nombre.isEmpty() && !m.nombre.equals(nombre)) continue;
            if (desc != null && !m.desc.equals(desc)) continue;
            r.add(m.nombre + m.desc);
            if (!varios) break; // sin cantidad, Mixin se queda con el primero
        }
        return r;
    }

    private static String traducir(JsonObject refmap, String s) {
        return refmap != null && refmap.has(s) ? refmap.get(s).getAsString() : s;
    }

    // ---- Campos y llamadas dentro del código de Mojang que tiene gancho ----

    private Set<String> camposDe(Collection<String> metodos) {
        Set<String> r = new TreeSet<>();
        for (String m : metodos) {
            String[] p = m.split(" ", 2);
            for (Metodo c : clases.cuerpo(p[0], p[1])) anotarRefs(c, null, r, new HashSet<>());
        }
        return r;
    }

    private Set<String> llamadasDe(Collection<String> metodos) {
        Set<String> r = new TreeSet<>();
        for (String m : metodos) {
            String[] p = m.split(" ", 2);
            for (Metodo c : clases.cuerpo(p[0], p[1])) anotarRefs(c, null, new HashSet<>(), r);
        }
        return r;
    }

    // ---- Nombres de salida: "clase|miembro|desc" con nombres de Mojang ----

    private static List<String> metodos(Collection<String> l, Nombres n) {
        return l.stream().map(s -> {
            int e = s.indexOf(' '), p = s.indexOf('(');
            return n.clase(s.substring(0, e)) + "|" + n.miembro(s.substring(e + 1, p)) + "|" + n.desc(s.substring(p));
        }).sorted().toList();
    }

    private static List<String> campos(Collection<String> l, Nombres n) {
        return l.stream().map(s -> {
            int e = s.indexOf(' '), p = s.indexOf(':');
            return n.clase(s.substring(0, e)) + "|" + n.miembro(s.substring(e + 1, p)) + "|" + n.desc(s.substring(p + 1));
        }).sorted().toList();
    }

    // ---- Anotaciones ----

    private static List<AnnotationNode> anotaciones(List<AnnotationNode> a, List<AnnotationNode> b) {
        List<AnnotationNode> r = new ArrayList<>();
        if (a != null) r.addAll(a);
        if (b != null) r.addAll(b);
        return r;
    }

    private static AnnotationNode anotacion(List<AnnotationNode> a, List<AnnotationNode> b, String desc) {
        for (AnnotationNode n : anotaciones(a, b)) if (n.desc.equals(desc)) return n;
        return null;
    }

    private static Object valor(AnnotationNode a, String clave) {
        if (a.values != null) for (int i = 0; i < a.values.size(); i += 2) if (a.values.get(i).equals(clave)) return a.values.get(i + 1);
        return null;
    }

    private static List<?> lista(Object o) {
        return o == null ? List.of() : o instanceof List<?> l ? l : List.of(o);
    }
}
