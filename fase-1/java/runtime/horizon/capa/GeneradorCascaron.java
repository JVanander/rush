package horizon.capa;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.HashMap;
import java.util.Map;

/**
 * Convierte una clase vanilla en una clase "cascarón": mismo bytecode, pero sus
 * campos viven en la memoria de Rust.
 *
 * Qué hace, paso a paso, con la tabla de campos que le pasa Rust
 * (clase, campo, tipo, offset dentro del struct de Rust):
 *
 *  1. En TODOS los métodos (los de Mojang y los que metió un Mixin) cambia
 *       GETFIELD  Clase.campo   ->  INVOKESTATIC Clase.horizon$leer$campo(obj)
 *       PUTFIELD  Clase.campo   ->  INVOKESTATIC Clase.horizon$escribir$campo(obj, valor)
 *     La pila queda igual, así que el resto del método no cambia.
 *  2. Quita esos campos de la clase (si algo se nos escapa, falla en voz alta
 *     con NoSuchFieldError en vez de leer un valor viejo en silencio).
 *  3. Agrega un campo  long horizon$dir  con la dirección del struct en Rust.
 *  4. Agrega un constructor  (long dir)  que solo guarda esa dirección.
 *     No corre el constructor vanilla: el estado ya lo inicializó Rust.
 *  5. Agrega los métodos horizon$leer$X / horizon$escribir$X, que leen
 *     horizon$dir + offset con MemoriaRust.
 *
 * Todo esto pasa en memoria, en la computadora del usuario, al cargar la clase.
 */
public final class GeneradorCascaron {

    public record Campo(String nombre, String desc, long offset) { }

    public static final String CAMPO_DIR = "horizon$dir";
    private static final String MEMORIA = "horizon/capa/MemoriaRust";

    /** clase interna (con /) -> nombre del campo -> datos del campo */
    private final Map<String, Map<String, Campo>> tabla = new HashMap<>();

    /**
     * Lee la tabla que manda Rust. Una línea por campo:
     *   vanilla/simulado/FurnaceBlockEntity|litTime|I|0
     */
    public GeneradorCascaron(String tablaTexto) {
        for (String linea : tablaTexto.split("\n")) {
            linea = linea.strip();
            if (linea.isEmpty()) continue;
            String[] p = linea.split("\\|");
            tabla.computeIfAbsent(p[0], k -> new HashMap<>())
                 .put(p[1], new Campo(p[1], p[2], Long.parseLong(p[3])));
        }
    }

    public boolean esCascaron(String claseInterna) {
        return tabla.containsKey(claseInterna);
    }

    public byte[] transformar(byte[] bytes) {
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, 0);
        boolean cambio = reescribirAccesos(cn);

        Map<String, Campo> propios = tabla.get(cn.name);
        if (propios != null) {
            convertirEnCascaron(cn, propios);
            cambio = true;
        }
        if (!cambio) return bytes;

        // COMPUTE_MAXS recalcula el tamaño de pila; no tocamos saltos, así que
        // los "stack map frames" originales siguen siendo válidos.
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }

    private boolean reescribirAccesos(ClassNode cn) {
        boolean cambio = false;
        for (MethodNode m : cn.methods) {
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; ) {
                AbstractInsnNode siguiente = insn.getNext();
                if (insn instanceof FieldInsnNode f
                        && (f.getOpcode() == Opcodes.GETFIELD || f.getOpcode() == Opcodes.PUTFIELD)) {
                    Map<String, Campo> campos = tabla.get(f.owner);
                    // Nota: solo se reconoce el dueño exacto. Un acceso a través de
                    // una subclase (owner = subclase) quedaría para la fase 2.
                    if (campos != null && campos.containsKey(f.name)) {
                        boolean leer = f.getOpcode() == Opcodes.GETFIELD;
                        String desc = leer
                                ? "(L" + f.owner + ";)" + f.desc
                                : "(L" + f.owner + ";" + f.desc + ")V";
                        String nombre = (leer ? "horizon$leer$" : "horizon$escribir$") + f.name;
                        m.instructions.set(insn,
                                new MethodInsnNode(Opcodes.INVOKESTATIC, f.owner, nombre, desc, false));
                        cambio = true;
                    }
                }
                insn = siguiente;
            }
        }
        return cambio;
    }

    private void convertirEnCascaron(ClassNode cn, Map<String, Campo> propios) {
        // (Atajo de la prueba) Si tiene tick(), que implemente Tickeable.
        boolean tieneTick = cn.methods.stream()
                .anyMatch(m -> m.name.equals("tick") && m.desc.equals("()V"));
        if (tieneTick && !cn.interfaces.contains("horizon/capa/Tickeable")) {
            cn.interfaces.add("horizon/capa/Tickeable");
        }

        // 2. Quitar los campos que ahora viven en Rust.
        cn.fields.removeIf(fn -> propios.containsKey(fn.name));

        // 3. El campo con la dirección del struct de Rust.
        cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, CAMPO_DIR, "J", null, null));

        // 4. Constructor (long dir). Llama al constructor sin argumentos del padre.
        //    En la prueba el padre es Object; con las clases reales de Minecraft
        //    (Entity, BlockEntity...) esto es más delicado: ver fase 2 en el README.
        MethodNode ctor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "(J)V", null, null);
        InsnList c = ctor.instructions;
        c.add(new VarInsnNode(Opcodes.ALOAD, 0));
        c.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, cn.superName, "<init>", "()V", false));
        c.add(new VarInsnNode(Opcodes.ALOAD, 0));
        c.add(new VarInsnNode(Opcodes.LLOAD, 1));
        c.add(new FieldInsnNode(Opcodes.PUTFIELD, cn.name, CAMPO_DIR, "J"));
        c.add(new InsnNode(Opcodes.RETURN));
        cn.methods.add(ctor);

        // 5. Un par de métodos estáticos por campo.
        for (Campo campo : propios.values()) {
            Type tipo = Type.getType(campo.desc());
            String sufijo = switch (tipo.getSort()) {
                case Type.INT -> "Int";
                case Type.FLOAT -> "Float";
                case Type.LONG -> "Long";
                case Type.DOUBLE -> "Double";
                default -> throw new IllegalArgumentException(
                        "Tipo no soportado en la prueba: " + campo.desc() + " (" + campo.nombre() + ")");
            };
            int acceso = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC;

            MethodNode leer = new MethodNode(acceso, "horizon$leer$" + campo.nombre(),
                    "(L" + cn.name + ";)" + campo.desc(), null, null);
            dir(leer.instructions, cn.name, campo.offset());
            leer.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MEMORIA,
                    "leer" + sufijo, "(J)" + campo.desc(), false));
            leer.instructions.add(new InsnNode(tipo.getOpcode(Opcodes.IRETURN)));
            cn.methods.add(leer);

            MethodNode escribir = new MethodNode(acceso, "horizon$escribir$" + campo.nombre(),
                    "(L" + cn.name + ";" + campo.desc() + ")V", null, null);
            dir(escribir.instructions, cn.name, campo.offset());
            escribir.instructions.add(new VarInsnNode(tipo.getOpcode(Opcodes.ILOAD), 1));
            escribir.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, MEMORIA,
                    "escribir" + sufijo, "(J" + campo.desc() + ")V", false));
            escribir.instructions.add(new InsnNode(Opcodes.RETURN));
            cn.methods.add(escribir);
        }
    }

    /** Deja en la pila: obj.horizon$dir + offset */
    private static void dir(InsnList il, String clase, long offset) {
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new FieldInsnNode(Opcodes.GETFIELD, clase, CAMPO_DIR, "J"));
        il.add(new LdcInsnNode(offset));
        il.add(new InsnNode(Opcodes.LADD));
    }
}
