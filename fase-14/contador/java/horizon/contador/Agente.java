package horizon.contador;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Anota qué código de cada mod se ejecuta, y cuándo.
 *
 * Es un agente de Java: se enchufa desde fuera, con -javaagent, y ve cada clase justo antes de que
 * exista. Por eso sirve igual en Horizon y en Minecraft, y no hay que cambiar nada en ninguno.
 *
 * Les pone un contador a dos cosas:
 *   - los métodos de las clases del mod ("propio");
 *   - lo que el mod mete dentro del código de Minecraft con Mixin ("cambio"). Mixin deja escrito en
 *     cada método de quién es, con la anotación @MixinMerged.
 *
 * Variables: CONTADOR_MODS, los jars separados por ';', y CONTADOR_SALIDA, el archivo donde se anota:
 *   = número mod|tipo|clase|método|clase de Mixin      la primera vez que se ve un método
 *   @ milisegundos número:veces número:veces ...       cada décima de segundo, lo que corrió
 */
public final class Agente implements ClassFileTransformer {
    private static final String MEZCLADO = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    /** Mixin les pone a los métodos unas letras que cambian en cada arranque. Sin quitarlas no se podría comparar. */
    private static final Pattern LETRAS = Pattern.compile("^([a-zA-Z]+\\$)[a-z]{3}\\d{3}\\$"), UNICO = Pattern.compile("^md[0-9a-f]{6}\\$(.+)\\$\\d+$");

    /** clase (con barras) -> el mod que la trae */
    private final Map<String, String> duenos = new HashMap<>();
    private final StringBuilder nuevos = new StringBuilder();
    private int total;

    public static void premain(String argumentos, Instrumentation in) throws Exception {
        String mods = System.getenv("CONTADOR_MODS"), salida = System.getenv("CONTADOR_SALIDA");
        if (mods == null || salida == null) return;
        // Cuenta la usan los mods, que tienen su propio cargador de clases: tiene que verse desde todos.
        in.appendToBootstrapClassLoaderSearch(new JarFile(argumentos));
        Agente a = new Agente();
        for (String jar : mods.split(";")) if (!jar.isBlank()) a.abrir(Files.newInputStream(Path.of(jar)), null);
        in.addTransformer(a);
        Thread t = new Thread(() -> a.anotar(Path.of(salida)), "contador");
        t.setDaemon(true);
        t.start();
    }

    /** Un mod puede traer otros adentro. Los de adentro cuentan con su propio nombre. */
    private void abrir(InputStream jar, String padre) throws IOException {
        Map<String, byte[]> dentro = new HashMap<>();
        java.util.List<String> clases = new java.util.ArrayList<>();
        String id = padre;
        try (ZipInputStream z = new ZipInputStream(jar)) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                if (n.endsWith(".class")) clases.add(n.substring(0, n.length() - 6));
                else if (n.endsWith(".jar")) dentro.put(n, z.readAllBytes());
                else if (n.equals("fabric.mod.json")) {
                    Matcher m = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"").matcher(new String(z.readAllBytes(), StandardCharsets.UTF_8));
                    if (m.find()) id = m.group(1);
                }
            }
        }
        if (id == null || id.equals("fabric-api") || id.startsWith("fabric-")) return; // Fabric API está siempre, y no es lo que se prueba
        for (String c : clases) duenos.putIfAbsent(c, id);
        for (byte[] b : dentro.values()) abrir(new ByteArrayInputStream(b), id);
    }

    @Override
    public byte[] transform(ClassLoader cargador, String nombre, Class<?> antes, ProtectionDomain d, byte[] bytes) {
        if (nombre == null || cargador == null || nombre.startsWith("horizon/")) return null;
        String propio = duenos.get(nombre);
        // Casi ninguna clase tiene nada que contar: se busca el nombre de la anotación antes de abrirla.
        if (propio == null && !contiene(bytes, "MixinMerged")) return null;
        try {
            ClassReader r = new ClassReader(bytes);
            Map<String, String> metidos = new HashMap<>(); // método -> clase de Mixin de donde salió
            r.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public MethodVisitor visitMethod(int a, String m, String desc, String f, String[] x) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override public AnnotationVisitor visitAnnotation(String tipo, boolean v) {
                            return !tipo.equals(MEZCLADO) ? null : new AnnotationVisitor(Opcodes.ASM9) {
                                @Override public void visit(String k, Object valor) { if (k.equals("mixin")) metidos.put(m + desc, ((String) valor).replace('.', '/')); }
                            };
                        }
                    };
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            ClassWriter w = new ClassWriter(r, ClassWriter.COMPUTE_MAXS);
            int[] puestos = {0};
            r.accept(new ClassVisitor(Opcodes.ASM9, w) {
                @Override public MethodVisitor visitMethod(int a, String m, String desc, String f, String[] x) {
                    MethodVisitor v = super.visitMethod(a, m, desc, f, x);
                    String mixin = metidos.get(m + desc), mod = mixin != null ? duenos.get(mixin) : propio;
                    if (mod == null || (a & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0 || m.equals("<clinit>")) return v;
                    int n = numero(mod + '|' + (mixin != null ? "cambio" : "propio") + '|' + nombre + '|' + limpio(m) + desc + '|' + (mixin != null ? mixin : ""));
                    if (n < 0) return v;
                    puestos[0]++;
                    return new MethodVisitor(Opcodes.ASM9, v) {
                        @Override public void visitCode() { // Cuenta.VECES[n]++
                            super.visitCode();
                            super.visitFieldInsn(Opcodes.GETSTATIC, "horizon/contador/Cuenta", "VECES", "[I");
                            super.visitLdcInsn(n);
                            super.visitInsn(Opcodes.DUP2);
                            super.visitInsn(Opcodes.IALOAD);
                            super.visitInsn(Opcodes.ICONST_1);
                            super.visitInsn(Opcodes.IADD);
                            super.visitInsn(Opcodes.IASTORE);
                        }
                    };
                }
            }, 0);
            return puestos[0] == 0 ? null : w.toByteArray();
        } catch (Throwable t) { // un agente que falla se calla: sin esto no habría forma de saberlo
            System.err.println("[contador] no se pudo contar " + nombre + ": " + t);
            return null;
        }
    }

    private static String limpio(String m) {
        Matcher u = UNICO.matcher(m);
        return LETRAS.matcher(u.matches() ? u.group(1) : m).replaceFirst("$1");
    }

    private static boolean contiene(byte[] b, String que) {
        byte[] q = que.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0, k = 0; i < b.length; i++) { if (b[i] == q[k]) { if (++k == q.length) return true; } else { i -= k; k = 0; } }
        return false;
    }

    private synchronized int numero(String clave) {
        if (total == Cuenta.VECES.length) return -1;
        nuevos.append("= ").append(total).append(' ').append(clave).append('\n');
        return total++;
    }

    private void anotar(Path salida) {
        int[] antes = new int[Cuenta.VECES.length];
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(salida))) {
            while (true) {
                int hay;
                synchronized (this) { hay = total; w.print(nuevos); nuevos.setLength(0); }
                StringBuilder s = new StringBuilder();
                for (int i = 0; i < hay; i++) {
                    int v = Cuenta.VECES[i];
                    if (v != antes[i]) { s.append(' ').append(i).append(':').append(v - antes[i]); antes[i] = v; }
                }
                if (!s.isEmpty()) w.println("@ " + System.currentTimeMillis() + s);
                w.flush();
                Thread.sleep(100);
            }
        } catch (IOException | InterruptedException x) { System.err.println("[contador] ya no anota: " + x); }
    }
}
