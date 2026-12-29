package horizon.capa;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.invoke.MethodType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Lo que los mods meten en un método de Minecraft que aquí no corre.
 *
 * Un mod se entera de que alguien entró a la partida porque metió una llamada en el método de
 * Minecraft que recibe a los jugadores. Aquí los recibe Horizon, y ese método no corre nunca.
 * Entonces se lee el método ya parchado, se buscan las llamadas que metieron los mods y se hacen
 * solo esas, en su orden y con los datos de verdad. Lo de Minecraft no se repite.
 *
 * Una que necesite algo que aquí no existe falla sola: se avisa una vez y se sigue con las demás.
 *
 * Solo sirve para lo que un mod agrega (@Inject). Lo que cambia por dentro del método (@Redirect,
 * @ModifyArg) no tiene sentido sin el resto del método, y se avisa que no se va a notar.
 */
public final class Injertos {
    private Injertos() { }

    public static final String CLIENTE = "net.minecraft.client.Minecraft", SERVIDOR = "net.minecraft.server.Main",
            LISTA = "net.minecraft.server.players.PlayerList", RED_CLIENTE = "net.minecraft.client.multiplayer.ClientPacketListener", MUNDO_CLIENTE = "net.minecraft.client.multiplayer.ClientLevel",
            CABLE = "net.minecraft.network.Connection", JUGADOR_SERVIDOR = "net.minecraft.server.level.ServerPlayer", JUGADOR = "net.minecraft.world.entity.player.Player",
            MUNDO = "net.minecraft.server.level.ServerLevel", BLOQUE = "net.minecraft.world.level.block.state.BlockBehaviour",
            JUGADOR_CLIENTE = "net.minecraft.client.player.LocalPlayer",
            YUNQUE = "net.minecraft.world.inventory.AnvilMenu", ENCANTAR = "net.minecraft.world.inventory.EnchantmentMenu",
            MAPA = "net.minecraft.world.item.MapItem", MAPA_VACIO = "net.minecraft.world.item.EmptyMapItem", MAPA_DATOS = "net.minecraft.world.level.saveddata.maps.MapItemSavedData",
            ORBE = "net.minecraft.world.entity.ExperienceOrb", HUD = "net.minecraft.client.gui.Hud", PILA = "net.minecraft.world.item.ItemStack", VIVA = "net.minecraft.world.entity.LivingEntity", COLOCA = "net.minecraft.world.item.BlockItem";

    /** Las criaturas y los bloques interesan todos: cualquiera pudo cambiar. */
    static boolean interesa(String clase) { return CLASES.contains(clase) || clase.matches("net\\.minecraft\\.(world\\.(entity|level\\.block|item)\\..*|server\\.level\\.Server\\w+(\\$EntityCallbacks)?|server\\.network\\.ServerConfiguration\\w+|server\\.MinecraftServer|commands\\.Commands|world\\.level\\.(ServerExplosion|Level)|client\\.multiplayer\\.(chat\\.)?\\w+|client\\.Camera|client\\.player\\.\\w+|server\\.PlayerAdvancements|client\\.renderer\\.(fog\\.FogRenderer|FirstPersonHandsAndItemsRenderer|extract\\.LevelExtractor|entity\\.(LivingEntityRenderer|EntityRenderer))|client\\.sounds\\.SoundEngine)"); }

    /** Las clases que interesan. CargadorCascaron guarda cómo quedaron después de Mixin. */
    static final Set<String> CLASES = Set.of(CLIENTE, SERVIDOR, LISTA, RED_CLIENTE, MUNDO_CLIENTE, CABLE, JUGADOR_SERVIDOR, JUGADOR, MUNDO, BLOQUE, ORBE, HUD, PILA, COLOCA, MAPA, MAPA_VACIO, MAPA_DATOS, YUNQUE, ENCANTAR, JUGADOR_CLIENTE);

    /**
     * @param aviso   en qué lugar va el CallbackInfo: antes están los datos del método, y después sus variables, que aquí no hay
     * @param primero si corre antes de que el método haga cualquier otra cosa
     * @param pasados lo que Minecraft ya habría llamado cuando le toca
     */
    private record Injerto(Method que, Class<?>[] tipos, int aviso, boolean primero, Set<String> pasados, boolean[] fallo) {
        /** Mixin llama handler$abc000$mod$nombre a lo que un mod mete con @Inject. */
        String nombre() { return que.getName().replaceFirst("^\\w+\\$\\w+?\\$", ""); }
    }

    private static final Map<String, List<Injerto>> LISTAS = new ConcurrentHashMap<>();

    /** ¿Algún mod metió algo ahí? Lo de Fabric API no cuenta: está siempre, y solo sirve para avisarles a otros. */
    public static boolean hay(String clase, String metodo) { return lista(clase, metodo).stream().anyMatch(i -> !i.nombre().startsWith("fabric-")); }

    /** Los métodos de esa clase que cambió algún mod, y cuál fue: "aiStep" -> "squidnoglitch". Mixin deja marcado lo que mete. */
    public static Map<String, String> cambiados(String clase) {
        Map<String, String> r = new java.util.TreeMap<>();
        byte[] bytes = Puente.cargador.parchadas.get(clase);
        if (bytes == null) return r;
        ClassNode n = new ClassNode();
        new ClassReader(bytes).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Set<String> deMinecraft = deMinecraft(clase);
        for (var m : n.methods) {
            String suyo = deQuien(m.name);
            if (!deMinecraft.contains(suyo)) continue; // lo que un mod agrega y Minecraft no conoce, solo lo usa el mod
            for (var i : m.instructions) if (i instanceof MethodInsnNode l && l.owner.equals(n.name) && l.name.matches(METIDO)) r.put(suyo, l.name.split("\\$")[2]);
            // Un método entero, nuevo o que reemplaza al de Minecraft.
            for (var a : m.visibleAnnotations == null ? List.<org.objectweb.asm.tree.AnnotationNode>of() : m.visibleAnnotations)
                if (a.desc.endsWith("/MixinMerged;") && !a.values.get(1).toString().matches("(net\\.fabricmc|horizon)\\..*|.*(Accessor|Invoker)\\w*")) r.putIfAbsent(m.name, a.values.get(1).toString());
        }
        return r;
    }
    /** A qué otros métodos de su propia familia llama cada método de una clase. */
    private static final Map<String, Map<String, Set<String>>> LLAMADAS = new ConcurrentHashMap<>();

    private static Map<String, Set<String>> llamadas(String clase, Set<String> familia) {
        return LLAMADAS.computeIfAbsent(clase, k -> {
            Map<String, Set<String>> r = new HashMap<>();
            ClassNode n = new ClassNode();
            byte[] bytes = Puente.cargador.parchadas.get(clase);
            try (var in = bytes != null ? new java.io.ByteArrayInputStream(bytes) : Puente.cargador.getResourceAsStream(clase.replace('.', '/') + ".class")) {
                new ClassReader(in).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            } catch (java.io.IOException | RuntimeException x) { return r; }
            for (var m : n.methods) for (var i : m.instructions) {
                Set<String> a = r.computeIfAbsent(deQuien(m.name), q -> new HashSet<>());
                if (i instanceof MethodInsnNode l && familia.contains(l.owner)) a.add(l.name);
                if (i instanceof org.objectweb.asm.tree.InvokeDynamicInsnNode d)
                    for (Object x : d.bsmArgs) if (x instanceof org.objectweb.asm.Handle h && familia.contains(h.getOwner())) a.add(h.getName());
            }
            return r;
        });
    }

    /**
     * ¿Algún mod cambió ese método, o alguno de los que usa por dentro? Un mod que apura los cultivos puede haber tocado
     * randomTick, pero también getGrowthSpeed, que solo lo llama randomTick. Devuelve qué cambió y quién, o null.
     *
     * @param clases la clase y las de más arriba, hasta donde interese
     */
    public static String porDentro(List<String> clases, String metodo) {
        // Lo que pase por Block vuelve a la clase: wheat.updateShape llama a state.canSurvive, y ese es el suyo.
        Set<String> familia = new HashSet<>(List.of("net/minecraft/world/level/block/Block", "net/minecraft/world/level/block/state/BlockBehaviour", "net/minecraft/world/level/block/state/BlockState"));
        for (String c : clases) familia.add(c.replace('.', '/'));
        Set<String> vistos = new HashSet<>(Set.of(metodo));
        var cola = new java.util.ArrayDeque<>(vistos);
        while (!cola.isEmpty()) {
            String m = cola.poll();
            for (String c : clases) {
                String quien = cambiados(c).get(m);
                if (quien != null) return m + " por " + quien.substring(quien.lastIndexOf('.') + 1);
                for (String o : llamadas(c, familia).getOrDefault(m, Set.of())) if (vistos.add(o)) cola.add(o);
            }
        }
        return null;
    }

    /** A qué métodos de otra clase llama ese método: los daños que puede hacer un bloque están en DamageSources. */
    public static Set<String> llamaA(String clase, String metodo, String otra) {
        Set<String> r = new java.util.TreeSet<>();
        try (var in = Puente.cargador.getResourceAsStream(clase.replace('.', '/') + ".class")) {
            ClassNode n = new ClassNode();
            new ClassReader(in).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (var m : n.methods) if (m.name.equals(metodo) || m.name.startsWith("lambda$" + metodo + "$"))
                for (var i : m.instructions) if (i instanceof MethodInsnNode l && l.owner.equals(otra.replace('.', '/'))) r.add(l.name);
        } catch (java.io.IOException | RuntimeException x) { /* sin ella no se sabe, y Horizon sigue como siempre */ }
        return r;
    }

    /** Los métodos que esa clase tenía antes de los mods, con los de las clases de arriba. */
    private static Set<String> deMinecraft(String clase) {
        Set<String> r = new HashSet<>();
        for (String c = clase.replace('.', '/'); c != null && !c.startsWith("java/"); ) {
            try (var in = Puente.cargador.getResourceAsStream(c + ".class")) {
                ClassNode n = new ClassNode();
                new ClassReader(in).accept(n, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
                for (var m : n.methods) r.add(m.name);
                c = n.superName;
            } catch (java.io.IOException | RuntimeException x) { break; }
        }
        return r;
    }
    /** Si un mod envuelve un método entero (@WrapMethod), lo que traía pasa a otro: removeEffect$mixinextras$wrapped$12. Sigue siendo suyo. */
    private static String deQuien(String metodo) { int i = metodo.indexOf("$mixinextras$wrapped"); return i < 0 ? metodo : metodo.substring(0, i); }
    /** Mixin llama así a lo que mete: qué hace, unas letras, el mod y el nombre. */
    private static final String METIDO = "[a-zA-Z]+\\$\\w+?\\$(?!fabric-|capa\\$).+";

    /** ¿Algún mod cambió ese método, de cualquier forma? Para los que sí corren aquí, pero solo si hace falta preguntarles. */
    public static boolean cambiado(String clase, String metodo) {
        try {
            if (Puente.cargador == null) return false;
            Puente.cargador.loadClass(clase);
            byte[] bytes = Puente.cargador.parchadas.get(clase);
            if (bytes == null) return false;
            ClassNode n = new ClassNode();
            new ClassReader(bytes).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (var m : n.methods) if (deQuien(m.name).equals(metodo)) for (var i : m.instructions)
                if (i instanceof MethodInsnNode l && l.owner.equals(n.name) && l.name.matches(METIDO)) return true;
        } catch (ClassNotFoundException x) { System.err.println("[rush] no se pudo ver si un mod cambió " + clase + '.' + metodo + ": " + x); }
        return false;
    }

    /**
     * @param quien  el objeto sobre el que corren; no se pide si todas son estáticas o si no hay ninguna
     * @param datos  con qué se habría llamado al método
     * @return si un mod dijo que el método no siguiera
     */
    public static boolean correr(Supplier<Object> quien, String clase, String metodo, Object... datos) { return correr(quien, clase, metodo, null, () -> { }, datos); }

    /**
     * @param menos    las que no hay que correr, por un pedazo de su nombre; null si se corren todas
     * @param enMedio  lo que haría el método: corre después de las que van al principio y antes de las demás
     */
    public static boolean correr(Supplier<Object> quien, String clase, String metodo, String menos, Runnable enMedio, Object... datos) { return correr(quien, clase, metodo, menos, enMedio, new Object[1], datos); }

    /** Lo mismo con un método que contesta algo. Los mods que corren al final ven la respuesta, y pueden dar otra. */
    @SuppressWarnings("unchecked")
    public static <T> T contestar(Supplier<Object> quien, String clase, String metodo, String menos, T respuesta, Object... datos) {
        Object[] r = {null};
        correr(quien, clase, metodo, menos, () -> r[0] = respuesta, r, datos);
        return (T) r[0];
    }

    /** Solo las que van al principio del método, cuando el resto pasa más tarde. Devuelve si un mod dijo que no siguiera. */
    public static boolean alPrincipio(Supplier<Object> quien, String clase, String metodo, String menos, Object respuesta, Object... datos) { return correr(lista(clase, metodo).stream().filter(Injerto::primero).toList(), quien, metodo, menos, () -> { }, new Object[]{respuesta}, datos); }
    /** Y solo las demás, cuando ya pasó. */
    public static void alFinal(Supplier<Object> quien, String clase, String metodo, String menos, Object respuesta, Object... datos) { correr(lista(clase, metodo).stream().filter(i -> !i.primero).toList(), quien, metodo, menos, () -> { }, new Object[]{respuesta}, datos); }
    /** Las que van antes de que Minecraft llame a "llamada" dentro de ese método. Devuelve si un mod dijo que no siguiera. */
    public static boolean antes(String llamada, Supplier<Object> quien, String clase, String metodo, Object respuesta, Object... datos) { return correr(lista(clase, metodo).stream().filter(i -> !i.pasados.contains(llamada)).toList(), quien, metodo, null, () -> { }, new Object[]{respuesta}, datos); }
    /** Y las que van después. */
    public static boolean despues(String llamada, Supplier<Object> quien, String clase, String metodo, Object respuesta, Object... datos) { return correr(lista(clase, metodo).stream().filter(i -> i.pasados.contains(llamada)).toList(), quien, metodo, null, () -> { }, new Object[]{respuesta}, datos); }

    /** Lo que comparten las que corren dentro del mismo método: sus variables, y las cajas donde un mod se deja cosas. */
    private record Rato(Map<String, Object> cajas, Object[] variables) { }
    private static final ThreadLocal<Rato> RATO = new ThreadLocal<>();
    /**
     * Todo lo que corra adentro cuenta como un mismo método de Minecraft.
     *
     * @param cajas     vacía al empezar; se guarda si el método se corre en dos pedazos
     * @param variables las del método que un mod podría pedir. Se le da la primera que sea del tipo que pide
     */
    public static <T> T juntos(Map<String, Object> cajas, Object[] variables, Supplier<T> que) {
        Rato antes = RATO.get();
        RATO.set(new Rato(cajas, variables));
        try { return que.get(); } finally { RATO.set(antes); }
    }
    private static Object variable(Class<?> t, Object[] datos) {
        Class<?> c = MethodType.methodType(t).wrap().returnType();
        Rato r = RATO.get();
        if (r != null) for (Object o : r.variables) if (c.isInstance(o)) return o;
        // Un mod también puede pedir así lo que recibió el método. Como en Mixin, sirve si hay uno solo de ese tipo.
        Object uno = null;
        for (Object o : datos) if (c.isInstance(o)) { if (uno != null) return vacio(t); uno = o; }
        return uno != null ? uno : vacio(t);
    }

    private static final Map<String, List<Injerto>> CAMBIOS = new ConcurrentHashMap<>();
    /** Si la última vez que se llamó a {@link #cambiar} un mod pidió además que el método no siguiera. */
    public static boolean corto;

    /**
     * Un número o una cosa que los mods cambian de paso, sin el resto del método: cuánto cura algo, qué flecha se usa.
     *
     * @param cuales cómo lo cambian: "localvar", "modifyReturnValue"... uno o varios, separados por |
     * @param valor  el que tiene ahora. Solo corren las que cambian algo de ese tipo
     */
    @SuppressWarnings("unchecked")
    public static <T> T cambiar(Supplier<Object> quien, String clase, String metodo, String cuales, T valor, Object... datos) {
        Rato rato = RATO.get();
        Map<String, Object> cajas = rato == null ? new HashMap<>() : rato.cajas;
        Object ahora = valor;
        corto = false;
        for (Injerto i : CAMBIOS.computeIfAbsent(clase + '.' + metodo, k -> buscarCambios(clase, metodo))) {
            Class<?> sale = MethodType.methodType(i.que.getReturnType()).wrap().returnType();
            if (!i.que.getName().matches("(" + cuales + ")\\$.*") || !sale.isInstance(ahora) || i.tipos.length == 0 || i.tipos[0] != i.que.getReturnType()) continue;
            CallbackInfo aviso = null;
            try {
                Object[] con = new Object[i.tipos.length];
                con[0] = ahora;
                for (int k = 1; k < con.length; k++) {
                    Class<?> t = i.tipos[k];
                    if (CallbackInfo.class.isAssignableFrom(t)) con[k] = aviso = t == CallbackInfo.class ? new CallbackInfo(metodo, true) : new CallbackInfoReturnable<>(metodo, true, ahora);
                    else if (t.getName().startsWith(CAJA)) con[k] = caja(i, t, cajas);
                    else con[k] = k - 1 < datos.length && MethodType.methodType(t).wrap().returnType().isInstance(datos[k - 1]) ? datos[k - 1] : variable(t, datos);
                }
                ahora = i.que.invoke(Modifier.isStatic(i.que.getModifiers()) ? null : quien.get(), con);
                if (aviso != null && aviso.isCancelled()) { corto = true; break; }
            } catch (InvocationTargetException x) {
                avisar(i, metodo, x.getCause());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError x) {
                avisar(i, metodo, x);
            }
        }
        return (T) ahora;
    }

    /**
     * Qué contestan los mods justo después de una llamada que hace un método: la vez número {@code vez}, desde 0, que llama a {@code llamada}.
     * Para lo que un mod cambia del valor de una expresión cuando el resto del método lo hace Horizon. Sin mods devuelve {@code original}.
     */
    public static boolean trasLlamada(String clase, String metodo, String llamada, int vez, boolean original) {
        boolean ahora = original;
        try {
            if (Puente.cargador == null) return original;
            Class<?> c = Puente.cargador.loadClass(clase);
            byte[] bytes = Puente.cargador.parchadas.get(clase);
            if (bytes == null) return original;
            ClassNode n = new ClassNode();
            new ClassReader(bytes).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (var m : n.methods) {
                if (!es(m, metodo)) continue;
                int van = -1;
                for (var i : m.instructions) {
                    if (!(i instanceof MethodInsnNode l)) continue;
                    if (l.name.equals(llamada)) { van++; continue; }
                    if (van != vez || !l.owner.equals(n.name) || !l.name.matches(METIDO) || !l.name.startsWith("modify")) {
                        // Otra llamada de Minecraft: lo que venga después ya no es de la nuestra.
                        if (van == vez && !l.name.matches(METIDO)) break;
                        continue;
                    }
                    Class<?>[] tipos = MethodType.fromMethodDescriptorString(l.desc, Puente.cargador).parameterArray();
                    if (tipos.length == 0 || tipos[0] != boolean.class) continue;
                    Method que = c.getDeclaredMethod(l.name, tipos);
                    que.setAccessible(true);
                    Object[] con = new Object[tipos.length];
                    con[0] = ahora;
                    for (int k = 1; k < con.length; k++) con[k] = vacio(tipos[k]);
                    ahora = (boolean) que.invoke(null, con);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError x) {
            System.err.println("[rush] no se pudo preguntar a un mod por " + clase + '.' + metodo + ": " + x);
        }
        return ahora;
    }

    /** ¿Algún mod reemplaza una de las llamadas que hace ese método? */
    public static boolean redirige(String clase, String metodo) { return CAMBIOS.computeIfAbsent(clase + '.' + metodo, k -> buscarCambios(clase, metodo)).stream().anyMatch(i -> i.que.getName().startsWith("redirect$")); }

    /**
     * Minecraft iba a llamar a otro método, y un mod puso el suyo en su lugar.
     *
     * @param datos sobre qué se iba a llamar, y con qué. Corre el que recibe justo eso
     * @return falso si ninguno: entonces sigue lo de siempre
     */
    public static boolean redirigir(Supplier<Object> quien, String clase, String metodo, Object... datos) {
        if (!redirige(clase, metodo)) return false;
        for (Injerto i : CAMBIOS.get(clase + '.' + metodo)) {
            if (!i.que.getName().startsWith("redirect$") || i.tipos.length != datos.length) continue;
            boolean son = true;
            for (int k = 0; k < datos.length; k++) son &= MethodType.methodType(i.tipos[k]).wrap().returnType().isInstance(datos[k]);
            if (!son) continue;
            try { i.que.invoke(Modifier.isStatic(i.que.getModifiers()) ? null : quien.get(), datos); return true; }
            catch (InvocationTargetException x) { avisar(i, metodo, x.getCause()); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError x) { avisar(i, metodo, x); }
        }
        return false;
    }

    /**
     * Minecraft iba a llamar a otro método, y uno o varios mods lo envolvieron: cada uno decide si llama al de adentro.
     *
     * @param original lo que contestaría Minecraft
     * @param datos    sobre qué se iba a llamar, y con qué. Corren los que reciben justo eso
     */
    @SuppressWarnings("unchecked")
    public static <T> T envolver(Supplier<Object> quien, String clase, String metodo, Supplier<T> original, Object... datos) {
        Supplier<T> r = original;
        for (Injerto i : CAMBIOS.computeIfAbsent(clase + '.' + metodo, k -> buscarCambios(clase, metodo))) {
            int n = datos.length;
            if (!i.que.getName().startsWith("wrapOperation$") || i.tipos.length != n + 1 || !i.tipos[n].getName().equals(ENVOLTURA)) continue;
            boolean son = true;
            for (int k = 0; k < n; k++) son &= MethodType.methodType(i.tipos[k]).wrap().returnType().isInstance(datos[k]);
            if (!son) continue;
            Supplier<T> adentro = r;
            r = () -> {
                Object[] con = java.util.Arrays.copyOf(datos, n + 1);
                con[n] = java.lang.reflect.Proxy.newProxyInstance(i.tipos[n].getClassLoader(), new Class<?>[]{i.tipos[n]}, (p, m, a) -> adentro.get());
                try { return (T) i.que.invoke(Modifier.isStatic(i.que.getModifiers()) ? null : quien.get(), con); }
                catch (InvocationTargetException x) { avisar(i, metodo, x.getCause()); }
                catch (ReflectiveOperationException | RuntimeException | LinkageError x) { avisar(i, metodo, x); }
                return adentro.get();
            };
        }
        return r.get();
    }
    private static final String ENVOLTURA = "com.llamalad7.mixinextras.injector.wrapoperation.Operation";

    private static List<Injerto> buscarCambios(String clase, String metodo) {
        List<Injerto> r = new ArrayList<>();
        try {
            if (Puente.cargador == null) return r;
            Class<?> c = Puente.cargador.loadClass(clase);
            byte[] bytes = Puente.cargador.parchadas.get(clase);
            if (bytes == null) return r;
            ClassNode n = new ClassNode();
            new ClassReader(bytes).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            Set<String> vistos = new HashSet<>();
            for (var m : n.methods) if (es(m, metodo)) for (var i : m.instructions) {
                if (!(i instanceof MethodInsnNode l) || !l.owner.equals(n.name) || !l.name.matches("(localvar|modify\\w*|redirect|wrapOperation)\\$.*") || l.name.matches(".*\\$(fabric-|capa\\$).*") || !vistos.add(l.name + l.desc)) continue;
                Class<?>[] tipos = MethodType.fromMethodDescriptorString(l.desc, Puente.cargador).parameterArray();
                Method que = c.getDeclaredMethod(l.name, tipos);
                que.setAccessible(true);
                r.add(new Injerto(que, tipos, -1, true, Set.of(), new boolean[1]));
            }
        } catch (ReflectiveOperationException | LinkageError x) { System.err.println("[rush] no se pudo ver qué cambian los mods en " + clase + '.' + metodo + ": " + x); }
        return r;
    }
    /** "drop" son todos los que se llaman así; "drop(Z)" es uno solo. */
    private static boolean es(org.objectweb.asm.tree.MethodNode m, String metodo) { return metodo.indexOf('(') < 0 ? deQuien(m.name).equals(metodo) : (deQuien(m.name) + m.desc).startsWith(metodo); }

    public static boolean hayAlFinal(String clase, String metodo) { return lista(clase, metodo).stream().anyMatch(i -> !i.primero && !i.nombre().startsWith("fabric-")); }

    private static boolean correr(Supplier<Object> quien, String clase, String metodo, String menos, Runnable enMedio, Object[] respuesta, Object[] datos) { return correr(lista(clase, metodo), quien, metodo, menos, enMedio, respuesta, datos); }

    private static boolean correr(List<Injerto> cuales, Supplier<Object> quien, String metodo, String menos, Runnable enMedio, Object[] respuesta, Object[] datos) {
        boolean falta = true;
        Rato rato = RATO.get();
        Map<String, Object> cajas = rato == null ? new HashMap<>() : rato.cajas;
        for (Injerto i : cuales) {
            if (falta && !i.primero) { falta = false; enMedio.run(); }
            if (menos != null && i.que.getName().contains(menos)) continue;
            try {
                CallbackInfo aviso = i.tipos[i.aviso] == CallbackInfo.class ? new CallbackInfo(metodo, true) : new CallbackInfoReturnable<>(metodo, true, respuesta[0]);
                Object[] con = new Object[i.tipos.length];
                for (int k = 0; k < con.length; k++) con[k] = k == i.aviso ? aviso : k < i.aviso && k < datos.length ? datos[k] : i.tipos[k].getName().startsWith(CAJA) ? caja(i, i.tipos[k], cajas) : k > i.aviso ? variable(i.tipos[k], datos) : vacio(i.tipos[k]);
                i.que.invoke(Modifier.isStatic(i.que.getModifiers()) ? null : quien.get(), con);
                if (aviso instanceof CallbackInfoReturnable<?> c) respuesta[0] = c.getReturnValue();
                if (aviso.isCancelled()) return true; // el mod dijo "hasta aquí", y las que siguen no correrían
            } catch (InvocationTargetException x) {
                avisar(i, metodo, x.getCause());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError x) {
                avisar(i, metodo, x);
            }
        }
        if (falta) enMedio.run();
        return false;
    }

    private static void avisar(Injerto i, String metodo, Throwable t) {
        if (i.fallo[0]) return; // en cada tic diría lo mismo
        i.fallo[0] = true;
        System.err.println("[rush] un mod quiso hacer algo " + switch (metodo) {
            case "<init>", "main" -> "al arrancar el juego";
            case "placeNewPlayer", "handleLogin" -> "cuando alguien entra";
            case "remove", "clearLevel", "handleDisconnection" -> "cuando alguien sale";
            case "tick" -> "en cada tic";
            default -> "en " + metodo;
        } + " y no se pudo (" + i.nombre() + "): " + t + donde(t));
    }

    /** El primer lugar del código de un mod por donde pasó el error: con los avisos de Fabric, quien falla no es quien avisa. */
    public static String donde(Throwable t) {
        for (var e : t.getStackTrace()) if (!e.getClassName().matches("(java|jdk|sun|org\\.lwjgl|net\\.minecraft|com\\.mojang|net\\.fabricmc|horizon)\\..*")) return ", en " + e.getClassName() + '.' + e.getMethodName();
        return "";
    }

    private static List<Injerto> lista(String clase, String metodo) { return LISTAS.computeIfAbsent(clase + '.' + metodo, k -> buscar(clase, metodo)); }

    private static List<Injerto> buscar(String clase, String metodo) {
        List<Injerto> r = new ArrayList<>();
        try {
            if (Puente.cargador == null) return r;
            Class<?> c = Puente.cargador.loadClass(clase);
            byte[] bytes = Puente.cargador.parchadas.get(clase);
            if (bytes == null) return r; // aquí no hay mods
            ClassNode n = new ClassNode();
            new ClassReader(bytes).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            Set<String> vistos = new HashSet<>();
            for (var m : n.methods) {
                if (!es(m, metodo)) continue;
                boolean primero = true;
                Set<String> ya = new HashSet<>();
                for (var i : m.instructions) {
                    if (!(i instanceof MethodInsnNode l) || l.owner.startsWith("org/spongepowered/asm/mixin/injection/callback/") || l.owner.startsWith("com/llamalad7/mixinextras/")) continue;
                    primero &= l.owner.equals(n.name) && l.name.matches("(handler|localvar|modify\\w*)\\$.*"); // cambiar un dato al entrar también es el principio
                    if (!l.name.matches(METIDO)) ya.add(l.name);
                    if (!l.owner.equals(n.name) || !vistos.add(l.name + l.desc)) continue;
                    if (l.name.matches("(redirect|modify|wrap)\\w*\\$.*") && !l.name.contains("$fabric-") && !CAMBIOS.containsKey(clase + '.' + metodo)) // los que sí corren aquí se buscan antes
                        System.err.println("[rush] un mod cambia por dentro " + clase.substring(clase.lastIndexOf('.') + 1) + '.' + metodo + ", que aquí lo hace Horizon: ese cambio no se va a notar (" + l.name + ")");
                    if (!l.name.startsWith("handler$") || l.name.contains("$capa$")) continue; // los nuestros no son de ningún mod
                    Class<?>[] tipos = MethodType.fromMethodDescriptorString(l.desc, Puente.cargador).parameterArray();
                    int aviso = 0;
                    while (aviso < tipos.length && !CallbackInfo.class.isAssignableFrom(tipos[aviso])) aviso++;
                    if (aviso == tipos.length) continue;
                    Method que = c.getDeclaredMethod(l.name, tipos);
                    que.setAccessible(true);
                    r.add(new Injerto(que, tipos, aviso, primero, Set.copyOf(ya), new boolean[1]));
                }
            }
        } catch (ReflectiveOperationException | LinkageError x) { System.err.println("[rush] no se pudo ver qué meten los mods en " + clase + '.' + metodo + ": " + x); }
        return r;
    }

    private static final String CAJA = "com.llamalad7.mixinextras.sugar.ref.";
    /** Un mod puede dejarle algo a otro pedazo suyo del mismo método, en una caja con "get" y "set". Aquí empieza vacía. */
    private static Object caja(Injerto i, Class<?> t, Map<String, Object> cajas) {
        return cajas.computeIfAbsent(i.nombre().replaceFirst("\\$.*", "") + ' ' + t.getName(), n -> {
            Object[] dentro = new Object[1];
            for (Method m : t.getMethods()) if (m.getName().equals("get")) dentro[0] = vacio(m.getReturnType());
            return Proxy.newProxyInstance(t.getClassLoader(), new Class<?>[]{t}, (yo, m, a) -> switch (m.getName()) {
                case "get" -> dentro[0];
                case "set" -> { dentro[0] = a[0]; yield null; }
                case "equals" -> yo == a[0];
                case "hashCode" -> System.identityHashCode(yo);
                default -> n;
            });
        });
    }

    private static Object vacio(Class<?> t) { return t.isPrimitive() ? java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(t, 1), 0) : null; }
}
