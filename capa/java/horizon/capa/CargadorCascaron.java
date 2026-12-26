package horizon.capa;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.util.Textifier;
import org.objectweb.asm.util.TraceMethodVisitor;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.io.*;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/**
 * El cargador de clases del cascarón.
 *
 * Carga las clases del jar "vanilla" y de los jars de los mods, y a cada clase
 * le aplica, en este orden:
 *   1. Mixin (los parches de los mods), sobre el bytecode vanilla real.
 *   2. El GeneradorCascaron, que manda los campos a la memoria de Rust.
 * El orden importa: si el cascarón fuera primero, los @Shadow de los mods no
 * encontrarían los campos que buscan. Yendo después, también reescribe los
 * accesos a campos que metieron los propios mods.
 *
 * Además arma la "tabla de ganchos": compara cada método antes y después de
 * Mixin, y anota los métodos vanilla que algún mod cambió.
 */
public final class CargadorCascaron extends ClassLoader {
    static { registerAsParallelCapable(); }

    private final List<JarFile> jars = new ArrayList<>();
    final GeneradorCascaron cascaron;
    private volatile IMixinTransformer mixin;   // null si no hay mods
    private final Path exportar;                // dónde guardar las clases finales (puede ser null)

    /** clase (con puntos) -> métodos vanilla que cambió algún Mixin */
    final Map<String, List<String>> ganchos = new ConcurrentHashMap<>();

    /** Cómo quedaron, después de Mixin, las clases que arrancan el juego. Las usa Arranque, de java-fabric. */
    final Map<String, byte[]> arranque = new ConcurrentHashMap<>();

    public CargadorCascaron(List<String> rutasJars, String tablaCampos, Path exportar,
                            ClassLoader padre) throws IOException {
        super("cascaron", padre);
        for (String r : rutasJars) {
            // false: no revisar la firma de cada archivo; ya son jars locales y tarda mucho.
            jars.add(new JarFile(new File(r), false));
        }
        this.cascaron = new GeneradorCascaron(tablaCampos, this::bytesOriginales);
        this.exportar = exportar;
    }

    void ponerMixin(IMixinTransformer t) { this.mixin = t; }

    /** Bytecode original (sin tocar) de una clase de los jars, o null. */
    public byte[] bytesOriginales(String claseInterna) {
        String entrada = claseInterna + ".class";
        for (JarFile jar : jars) {
            ZipEntry e = jar.getEntry(entrada);
            if (e != null) {
                try (InputStream in = jar.getInputStream(e)) {
                    return in.readAllBytes();
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            }
        }
        return null;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> c = findLoadedClass(name);
            if (c == null) {
                byte[] original = bytesOriginales(name.replace('.', '/'));
                if (original == null) {
                    // JDK, Mixin, ASM y el propio runtime: los carga el cargador padre.
                    return super.loadClass(name, resolve);
                }
                byte[] finales = transformar(name, original);
                c = defineClass(name, finales, 0, finales.length);
            }
            if (resolve) resolveClass(c);
            return c;
        }
    }

    private byte[] transformar(String name, byte[] original) {
        byte[] bytes = original;
        if (mixin != null) {
            bytes = mixin.transformClassBytes(name, name, bytes);
            if (bytes != original) anotarGanchos(name, original, bytes);
            if (name.equals("net.minecraft.client.Minecraft") || name.equals("net.minecraft.server.Main")) arranque.put(name, bytes);
        }
        bytes = cascaron.transformar(bytes);
        if (exportar != null && bytes != original) {
            try {
                Path p = exportar.resolve(name.replace('.', '/') + ".class");
                Files.createDirectories(p.getParent());
                Files.write(p, bytes);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return bytes;
    }

    /** Compara método por método: los vanilla cuyo código cambió tienen gancho. */
    private void anotarGanchos(String name, byte[] antes, byte[] despues) {
        Map<String, String> huellaAntes = huellas(antes);
        Map<String, String> huellaDespues = huellas(despues);
        List<String> cambiados = new ArrayList<>();
        for (var e : huellaAntes.entrySet()) {
            String d = huellaDespues.get(e.getKey());
            if (d != null && !d.equals(e.getValue())) cambiados.add(e.getKey());
        }
        ganchos.put(name, cambiados);
    }

    /** "nombre+descriptor" -> texto del bytecode del método */
    private static Map<String, String> huellas(byte[] bytes) {
        ClassNode cn = new ClassNode();
        // Mixin vuelve a calcular los "frames" y los tamaños de pila de TODA la clase.
        // Eso no cambia lo que hace el código, así que no cuenta como gancho.
        new ClassReader(bytes).accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Map<String, String> r = new HashMap<>();
        for (MethodNode m : cn.methods) {
            m.maxStack = 0;
            m.maxLocals = 0;
            Textifier t = new Textifier();
            m.accept(new TraceMethodVisitor(t));
            StringWriter sw = new StringWriter();
            t.print(new PrintWriter(sw));
            r.put(m.name + m.desc, sw.toString());
        }
        return r;
    }

    // ---- Recursos: primero los jars, luego el padre ----
    // Minecraft busca aquí sus propios datos (registros, etiquetas, idioma).

    @Override
    public URL getResource(String name) {
        URL u = findResource(name);
        return u != null ? u : getParent().getResource(name);
    }

    @Override
    protected URL findResource(String name) {
        for (JarFile jar : jars) {
            if (jar.getEntry(name) != null) return urlDe(jar, name);
        }
        return null;
    }

    @Override
    protected Enumeration<URL> findResources(String name) {
        List<URL> r = new ArrayList<>();
        for (JarFile jar : jars) {
            if (jar.getEntry(name) != null) r.add(urlDe(jar, name));
        }
        return Collections.enumeration(r);
    }

    private static URL urlDe(JarFile jar, String name) {
        try {
            return URI.create("jar:" + new File(jar.getName()).toURI() + "!/" + name).toURL();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        for (JarFile jar : jars) {
            ZipEntry e = jar.getEntry(name);
            if (e != null) {
                try {
                    return jar.getInputStream(e);
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            }
        }
        return getParent().getResourceAsStream(name);
    }
}
