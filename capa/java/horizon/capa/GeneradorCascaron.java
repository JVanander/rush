package horizon.capa;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.*;
import java.util.function.Function;

/**
 * Convierte las clases de entidades de Minecraft en "cascarones": el mismo
 * bytecode, pero con los campos de la tabla guardados en la memoria de Rust.
 *
 * Lo nuevo respecto a la fase 1:
 *  - Campos heredados. javac escribe "Zombie.hurtTime" aunque el campo sea de
 *    LivingEntity, así que hay que subir por las clases padre para saber de
 *    quién es de verdad.
 *  - Una sola posición por objeto. La guarda la clase raíz (Entity) y la usan
 *    todas sus hijas.
 *  - El constructor original sí corre (ver POS_BORRADOR).
 *  - Datos sincronizados, como la vida (ver DatosSincronizados).
 *
 * Desde la fase 4 también prepara objetos ligados (ver Ligados).
 */
public final class GeneradorCascaron {

    /** Un campo normal de Java que vive en Rust. */
    public record Campo(String clase, String nombre, String desc, long offset) { }

    /** Un dato sincronizado: 'llave' es el campo estático con su EntityDataAccessor. */
    public record Sincronizado(String clase, String llave, char tipo, long offset) { }

    public static final String CAMPO_POS = "horizon$pos";
    public static final String CAMPO_TIPO = "horizon$tipo";
    public static final String CAMPO_VERSION = "horizon$version";

    /**
     * Mientras corre el constructor de una entidad, sus campos se escriben en
     * el primer struct del bloque, que no pertenece a nadie. Al terminar, Puente
     * apunta el proxy al struct verdadero. Así el constructor de Mojang prepara
     * sus objetos de Java sin pisar los datos de Rust.
     */
    public static final long POS_BORRADOR = 0;

    private static final String CELDA = "net/minecraft/network/syncher/SynchedEntityData$DataItem";
    private static final String MEMORIA = "horizon/capa/MemoriaRust";
    private static final String DATOS = "horizon/capa/DatosSincronizados";
    private static final String LIGADOS = "horizon/capa/Ligados";

    private final String raiz;
    private boolean cuna; // cada criatura recibe su propio lugar al nacer (ver Nacimientos)
    private final Map<String, Map<String, Campo>> tabla = new HashMap<>();
    private final Set<String> nombres = new HashSet<>();
    public final List<Sincronizado> sincronizados = new ArrayList<>();
    private final Map<String, String> ligados = new HashMap<>();     // clase -> su campo int que puede vivir en Rust
    private final Map<String, Set<String>> avisos = new HashMap<>(); // clase -> métodos que la modifican por dentro

    private final Set<String> listas = new HashSet<>();              // tipos de campo que hay que vigilar

    private final Function<String, byte[]> bytesDe;
    private final Map<String, Optional<Campo>> resueltos = new HashMap<>();

    /**
     * Lee la tabla que manda Rust, una línea por dato:
     *   raiz|net/minecraft/world/entity/Entity
     *   campo|net/minecraft/world/entity/LivingEntity|hurtTime|I|4
     *   sinc|net/minecraft/world/entity/LivingEntity|DATA_HEALTH_ID|F|0
     *   ligado|net/minecraft/world/item/ItemStack|count
     *   aviso|net/minecraft/core/component/PatchedDataComponentMap|set,remove
     *   lista|net/minecraft/core/NonNullList
     *   cuna
     */
    public GeneradorCascaron(String tablaTexto, Function<String, byte[]> bytesDe) {
        this.bytesDe = bytesDe;
        String r = null;
        for (String linea : tablaTexto.split("\n")) {
            String[] p = linea.strip().split("\\|");
            switch (p[0]) {
                case "" -> { }
                case "raiz" -> r = p[1];
                case "cuna" -> cuna = true;
                case "campo" -> {
                    tabla.computeIfAbsent(p[1], k -> new HashMap<>())
                            .put(p[2], new Campo(p[1], p[2], p[3], Long.parseLong(p[4])));
                    nombres.add(p[2]);
                }
                case "sinc" -> sincronizados.add(
                        new Sincronizado(p[1], p[2], p[3].charAt(0), Long.parseLong(p[4])));
                case "ligado" -> ligados.put(p[1], p[2]);
                case "aviso" -> avisos.put(p[1], Set.of(p[2].split(",")));
                case "lista" -> listas.add("L" + p[1] + ";");
                default -> throw new IllegalArgumentException("línea desconocida en la tabla: " + linea);
            }
        }
        if (r == null && !tabla.isEmpty()) throw new IllegalArgumentException("la tabla no dice cuál es la clase raíz");
        this.raiz = r;
    }

    public byte[] transformar(byte[] bytes) {
        ClassReader lector = new ClassReader(bytes);
        String clase = lector.getClassName();
        boolean esRaiz = clase.equals(raiz);
        boolean esObjeto = ligados.containsKey(clase) || avisos.containsKey(clase);
        boolean esCelda = clase.equals(CELDA) && !sincronizados.isEmpty();
        Map<String, Campo> propios = tabla.getOrDefault(clase, Map.of());
        // Casi ninguna clase toca estos campos: se descarta sin analizarla entera.
        if (!esRaiz && !esCelda && !esObjeto && propios.isEmpty() && !mencionaCampos(lector)) return bytes;

        ClassNode cn = new ClassNode();
        lector.accept(cn, 0);
        revisarTabla(cn, propios);
        boolean cambio = reescribirAccesos(cn);
        if (vigilarListas(cn)) cambio = true;
        if (esRaiz) { prepararRaiz(cn); cambio = true; }
        if (esCelda) { enlazarCelda(cn); cambio = true; }
        if (esObjeto) { prepararLigado(cn, ligados.get(clase), avisos.getOrDefault(clase, Set.of())); cambio = true; }
        if (!propios.isEmpty()) { moverCampos(cn, propios); cambio = true; }
        if (!cambio) return bytes;

        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }

    /** Revisa solo la lista de constantes de la clase, que es muy rápido. */
    private boolean mencionaCampos(ClassReader r) {
        char[] buf = new char[r.getMaxStringLength()];
        for (int i = 1; i < r.getItemCount(); i++) {
            int pos = r.getItem(i);
            if (pos == 0 || r.readByte(pos - 1) != 9) continue; // 9 = Fieldref
            int nombreYTipo = r.getItem(r.readUnsignedShort(pos + 2));
            if (nombres.contains(r.readUTF8(nombreYTipo, buf))) return true;
            if (listas.contains(r.readUTF8(nombreYTipo + 2, buf))) return true;
        }
        return false;
    }

    /** Si Mojang renombra un campo o le cambia el tipo, fallar aquí y no en silencio. */
    private void revisarTabla(ClassNode cn, Map<String, Campo> propios) {
        for (Campo c : propios.values()) {
            boolean esta = cn.fields.stream().anyMatch(f -> f.name.equals(c.nombre()) && f.desc.equals(c.desc())
                    && (f.access & Opcodes.ACC_STATIC) == 0);
            if (!esta) throw new IllegalStateException(
                    "la tabla pide " + cn.name + "." + c.nombre() + ":" + c.desc() + " y esa clase no lo tiene");
        }
    }

    /** ¿De qué campo de la tabla habla "dueño.nombre"? Sube por las clases padre. */
    private Optional<Campo> resolver(String dueno, String nombre, String desc) {
        String clave = dueno + "." + nombre + ":" + desc;
        Optional<Campo> r = resueltos.get(clave);
        if (r != null) return r;
        r = Optional.empty();
        for (String c = dueno; c != null; ) {
            Campo campo = tabla.getOrDefault(c, Map.of()).get(nombre);
            if (campo != null) { r = campo.desc().equals(desc) ? Optional.of(campo) : r; break; }
            byte[] b = bytesDe.apply(c);
            if (b == null) break; // salió de Minecraft (Object, una librería...)
            ClassNode padre = new ClassNode();
            ClassReader lector = new ClassReader(b);
            lector.accept(padre, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            // Una clase hija puede tener otro campo con el mismo nombre: es ese, no el heredado.
            if (padre.fields.stream().anyMatch(f -> f.name.equals(nombre) && f.desc.equals(desc))) break;
            c = padre.superName;
        }
        resueltos.put(clave, r);
        return r;
    }

    private boolean reescribirAccesos(ClassNode cn) {
        boolean cambio = false;
        for (MethodNode m : cn.methods) {
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (!(insn instanceof FieldInsnNode f)) continue;
                boolean leer = f.getOpcode() == Opcodes.GETFIELD;
                if (!leer && f.getOpcode() != Opcodes.PUTFIELD) continue;
                if (!nombres.contains(f.name)) continue;
                Campo c = resolver(f.owner, f.name, f.desc).orElse(null);
                if (c == null) continue;
                m.instructions.set(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, c.clase(),
                        (leer ? "horizon$leer$" : "horizon$escribir$") + c.nombre(),
                        leer ? "(L" + c.clase() + ";)" + c.desc() : "(L" + c.clase() + ";" + c.desc() + ")V", false));
                cambio = true;
            }
        }
        return cambio;
    }

    /**
     * Avisa cada vez que un objeto cambia una lista entera por otra, como al cargar
     * un barril del disco. Vale para cualquier clase, también las de los mods.
     * Los constructores no hacen falta: nadie pudo conectar todavía ese objeto.
     */
    private boolean vigilarListas(ClassNode cn) {
        boolean cambio = false;
        for (MethodNode m : cn.methods) {
            if (m.name.equals("<init>")) continue;
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (insn.getOpcode() != Opcodes.PUTFIELD || !listas.contains(((FieldInsnNode) insn).desc)) continue;
                m.instructions.insertBefore(insn, new InsnNode(Opcodes.DUP2));
                m.instructions.insert(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, LIGADOS, "listaCambiada",
                        "(Ljava/lang/Object;Ljava/lang/Object;)V", false));
                cambio = true;
            }
        }
        return cambio;
    }

    /**
     * La clase raíz guarda la posición. Empieza en 0, que es POS_BORRADOR, salvo que
     * la tabla pida "cuna": entonces lo primero que hace el constructor es pedir su lugar.
     */
    private void prepararRaiz(ClassNode cn) {
        cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, CAMPO_POS, "J", null, null));
        if (!cuna) return;
        int puestos = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("<init>")) continue;
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (!(insn instanceof MethodInsnNode s) || !s.name.equals("<init>") || !s.owner.equals(cn.superName)) continue;
                InsnList il = new InsnList();
                il.add(new VarInsnNode(Opcodes.ALOAD, 0));
                il.add(new InsnNode(Opcodes.DUP));
                il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "horizon/capa/Nacimientos", "nuevo", "(Ljava/lang/Object;)J", false));
                il.add(new FieldInsnNode(Opcodes.PUTFIELD, cn.name, CAMPO_POS, "J"));
                m.instructions.insert(insn, il);
                puestos++;
                break;
            }
        }
        if (puestos == 0) throw new IllegalStateException("no encontré el constructor de " + cn.name);
    }

    /** Quita los campos de Java y agrega un par de métodos (leer, escribir) por cada uno. */
    private void moverCampos(ClassNode cn, Map<String, Campo> propios) {
        cn.fields.removeIf(f -> propios.containsKey(f.name));
        for (Campo c : propios.values()) {
            if (PARTES.containsKey(c.desc())) { moverPartes(cn, c); continue; }
            Type tipo = Type.getType(c.desc());
            String sufijo = switch (tipo.getSort()) {
                case Type.INT, Type.BOOLEAN -> "Int"; // un boolean ocupa un int: 0 o 1
                case Type.FLOAT -> "Float";
                case Type.DOUBLE -> "Double";
                default -> throw new IllegalArgumentException("tipo sin soporte: " + c);
            };
            String primitivo = tipo.getSort() == Type.BOOLEAN ? "I" : c.desc();
            int acceso = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC;

            MethodNode leer = new MethodNode(acceso, "horizon$leer$" + c.nombre(),
                    "(L" + cn.name + ";)" + c.desc(), null, null);
            posicion(leer.instructions, c.offset());
            leer.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MEMORIA, "leer" + sufijo, "(J)" + primitivo, false));
            leer.instructions.add(new InsnNode(tipo.getOpcode(Opcodes.IRETURN)));
            cn.methods.add(leer);

            MethodNode escribir = new MethodNode(acceso, "horizon$escribir$" + c.nombre(),
                    "(L" + cn.name + ";" + c.desc() + ")V", null, null);
            posicion(escribir.instructions, c.offset());
            escribir.instructions.add(new VarInsnNode(tipo.getOpcode(Opcodes.ILOAD), 1));
            escribir.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MEMORIA, "escribir" + sufijo, "(J" + primitivo + ")V", false));
            escribir.instructions.add(new InsnNode(Opcodes.RETURN));
            cn.methods.add(escribir);
        }
    }

    /**
     * Objetos de Minecraft que son solo un grupo de decimales y nunca cambian por
     * dentro. En Rust se guardan los decimales seguidos; al leer se crea el objeto.
     */
    private static final Map<String, List<String>> PARTES = Map.of(
            "Lnet/minecraft/world/phys/Vec3;", List.of("x", "y", "z"),
            "Lnet/minecraft/world/phys/AABB;", List.of("minX", "minY", "minZ", "maxX", "maxY", "maxZ"));

    private void moverPartes(ClassNode cn, Campo c) {
        List<String> partes = PARTES.get(c.desc());
        String clase = Type.getType(c.desc()).getInternalName();
        int acceso = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC;

        MethodNode leer = new MethodNode(acceso, "horizon$leer$" + c.nombre(), "(L" + cn.name + ";)" + c.desc(), null, null);
        leer.instructions.add(new TypeInsnNode(Opcodes.NEW, clase));
        leer.instructions.add(new InsnNode(Opcodes.DUP));
        for (int i = 0; i < partes.size(); i++) {
            posicion(leer.instructions, c.offset() + 8L * i);
            leer.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MEMORIA, "leerDouble", "(J)D", false));
        }
        leer.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, clase, "<init>", "(" + "D".repeat(partes.size()) + ")V", false));
        leer.instructions.add(new InsnNode(Opcodes.ARETURN));
        cn.methods.add(leer);

        MethodNode escribir = new MethodNode(acceso, "horizon$escribir$" + c.nombre(), "(L" + cn.name + ";" + c.desc() + ")V", null, null);
        for (int i = 0; i < partes.size(); i++) {
            posicion(escribir.instructions, c.offset() + 8L * i);
            escribir.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
            escribir.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, clase, partes.get(i), "D"));
            escribir.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MEMORIA, "escribirDouble", "(JD)V", false));
        }
        escribir.instructions.add(new InsnNode(Opcodes.RETURN));
        cn.methods.add(escribir);
    }

    /** Deja en la pila: obj.horizon$pos + offset */
    private void posicion(InsnList il, long offset) {
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.GETFIELD, raiz, CAMPO_POS, "J"));
        il.add(new LdcInsnNode(offset));
        il.add(new InsnNode(Opcodes.LADD));
    }

    /** Hace que DataItem.value pase por DatosSincronizados. */
    private void enlazarCelda(ClassNode cn) {
        String obj = "Ljava/lang/Object;";
        int tocados = 0;
        for (MethodNode m : cn.methods) {
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (!(insn instanceof FieldInsnNode f) || !f.owner.equals(CELDA) || !f.name.equals("value")) continue;
                boolean leer = f.getOpcode() == Opcodes.GETFIELD;
                m.instructions.set(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, CELDA,
                        leer ? "horizon$leerValor" : "horizon$escribirValor",
                        leer ? "(L" + CELDA + ";)" + obj : "(L" + CELDA + ";" + obj + ")V", false));
                tocados++;
            }
        }
        if (tocados == 0) throw new IllegalStateException("DataItem ya no usa el campo 'value'");

        cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, CAMPO_POS, "J", null, null));
        cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, CAMPO_TIPO, "I", null, null));
        int acceso = Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC;

        MethodNode leer = new MethodNode(acceso, "horizon$leerValor", "(L" + CELDA + ";)" + obj, null, null);
        InsnList il = leer.instructions;
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.GETFIELD, CELDA, "value", obj));
        enlace(il);
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, DATOS, "leer", "(" + obj + "JI)" + obj, false));
        il.add(new InsnNode(Opcodes.ARETURN));
        cn.methods.add(leer);

        MethodNode escribir = new MethodNode(acceso, "horizon$escribirValor", "(L" + CELDA + ";" + obj + ")V", null, null);
        il = escribir.instructions;
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new VarInsnNode(Opcodes.ALOAD, 1));
        enlace(il);
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, DATOS, "escribir", "(" + obj + "JI)" + obj, false));
        il.add(new FieldInsnNode(Opcodes.PUTFIELD, CELDA, "value", obj));
        il.add(new InsnNode(Opcodes.RETURN));
        cn.methods.add(escribir);
    }

    /**
     * Prepara una clase cuyos objetos se pueden ligar a una casilla de Rust.
     * El campo de Java se conserva: es donde vive el dato cuando están sueltos.
     */
    private void prepararLigado(ClassNode cn, String campo, Set<String> metodosAviso) {
        cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, CAMPO_POS, "J", null, null));
        cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, CAMPO_VERSION, "I", null, null));

        Set<String> encontrados = new HashSet<>();
        for (MethodNode m : cn.methods) {
            if (!metodosAviso.contains(m.name)) continue;
            encontrados.add(m.name);
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (insn.getOpcode() < Opcodes.IRETURN || insn.getOpcode() > Opcodes.RETURN) continue;
                InsnList il = new InsnList();
                il.add(new VarInsnNode(Opcodes.ALOAD, 0));
                casilla(il, cn.name);
                il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, LIGADOS, "cambio", "(Ljava/lang/Object;JI)V", false));
                m.instructions.insertBefore(insn, il);
            }
        }
        if (!encontrados.equals(metodosAviso)) throw new IllegalStateException(
                "la tabla pide avisos de " + metodosAviso + " en " + cn.name + " y solo existen " + encontrados);
        if (campo == null) return;

        int tocados = 0;
        for (MethodNode m : cn.methods) {
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (!(insn instanceof FieldInsnNode f) || !f.owner.equals(cn.name) || !f.name.equals(campo)) continue;
                boolean leer = f.getOpcode() == Opcodes.GETFIELD;
                m.instructions.set(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, cn.name,
                        leer ? "horizon$leerLigado" : "horizon$escribirLigado",
                        leer ? "(L" + cn.name + ";)I" : "(L" + cn.name + ";I)V", false));
                tocados++;
            }
        }
        if (tocados == 0) throw new IllegalStateException(cn.name + " no usa el campo " + campo);

        int acceso = Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC;
        MethodNode leer = new MethodNode(acceso, "horizon$leerLigado", "(L" + cn.name + ";)I", null, null);
        InsnList il = leer.instructions;
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.GETFIELD, cn.name, campo, "I"));
        casilla(il, cn.name);
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, LIGADOS, "leer", "(IJI)I", false));
        il.add(new InsnNode(Opcodes.IRETURN));
        cn.methods.add(leer);

        MethodNode escribir = new MethodNode(acceso, "horizon$escribirLigado", "(L" + cn.name + ";I)V", null, null);
        il = escribir.instructions;
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new VarInsnNode(Opcodes.ILOAD, 1));
        casilla(il, cn.name);
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, LIGADOS, "escribir", "(IJI)I", false));
        il.add(new FieldInsnNode(Opcodes.PUTFIELD, cn.name, campo, "I"));
        il.add(new InsnNode(Opcodes.RETURN));
        cn.methods.add(escribir);
    }

    private static void casilla(InsnList il, String clase) {
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.GETFIELD, clase, CAMPO_POS, "J"));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.GETFIELD, clase, CAMPO_VERSION, "I"));
    }

    private static void enlace(InsnList il) {
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.GETFIELD, CELDA, CAMPO_POS, "J"));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.GETFIELD, CELDA, CAMPO_TIPO, "I"));
    }
}
