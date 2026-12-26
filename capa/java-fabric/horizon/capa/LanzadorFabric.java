package horizon.capa;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.FabricLoaderImpl;
import net.fabricmc.loader.impl.launch.FabricLauncherBase;
import net.fabricmc.loader.impl.launch.FabricMixinBootstrap;
import net.fabricmc.loader.impl.transformer.FabricTransformer;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.IExtensionRegistry;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * El sitio de Fabric Loader donde normalmente está "Knot", el que prepara y
 * carga las clases. Todo lo demás de Fabric Loader se usa sin tocar: buscar los
 * mods, abrir los que vienen dentro de otros, revisar sus dependencias, leer sus
 * fichas y correr sus puntos de entrada.
 *
 * Aquí las clases las carga el CargadorCascaron, y cada una pasa por:
 *   1. lo que Fabric les hace antes de Mixin (abrir accesos, agregar valores a
 *      enums, quitar lo que es solo del cliente o solo del servidor);
 *   2. Mixin;
 *   3. el GeneradorCascaron, que manda los campos a la memoria de Rust.
 */
final class LanzadorFabric extends FabricLauncherBase {
    private final EnvType entorno;
    private final List<Path> jars = new ArrayList<>();
    private final String tabla;
    private final Path exportar;
    private final Set<String> cargadas = ConcurrentHashMap.newKeySet();
    private final ClasesInventadas inventadas = new ClasesInventadas(LanzadorFabric.class.getClassLoader());
    private CargadorCascaron cargador;

    LanzadorFabric(EnvType entorno, String tabla, Path exportar) {
        this.entorno = entorno;
        this.tabla = tabla;
        this.exportar = exportar;
        setProperties(new HashMap<>());
    }

    /** Los mismos pasos que da Knot.init(), en el mismo orden. */
    CargadorCascaron preparar(Path minecraft, List<Path> nuestros, List<String> mixinsNuestros, Path carpeta) throws Exception {
        FabricLoaderImpl fabric = FabricLoaderImpl.INSTANCE;
        fabric.setGameProvider(new ProveedorMinecraft(minecraft, carpeta));
        jars.add(minecraft);
        jars.addAll(nuestros);
        jars.addAll(libreriasDelJuego());
        fabric.load();
        fabric.freeze();              // aquí llegan los jars de los mods, por addToClassPath
        fabric.loadClassTweakers();
        FabricMixinBootstrap.init(entorno, fabric);
        for (String m : mixinsNuestros) Mixins.addConfiguration(m);
        finishMixinBootstrapping();
        var pedir = Class.forName("net.fabricmc.loader.impl.launch.knot.MixinServiceKnot").getDeclaredMethod("getTransformer");
        pedir.setAccessible(true);
        IMixinTransformer mixin = new FabricYMixin((IMixinTransformer) pedir.invoke(null));
        cargador().ponerMixin(mixin);
        inventadas.mixin = mixin;
        return cargador();
    }

    /**
     * Las librerías que Mojang hace para Minecraft. Los mods también las cambian (Fabric
     * API toca la que convierte mundos viejos), así que tienen que pasar por el cargador.
     * Y también la del teclado y el ratón, que aquí contesta Horizon (RatonMixin).
     * Las demás se quedan en el classpath de siempre.
     */
    private static List<Path> libreriasDelJuego() {
        return Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator)).map(Path::of)
                .filter(p -> p.toString().replace('\\', '/').matches(".*/(com/mojang|org/lwjgl/lwjgl-sdl)/.*")).toList();
    }

    /** Se crea la primera vez que alguien lo pide: para entonces ya se sabe cuáles son los mods. */
    private synchronized CargadorCascaron cargador() {
        if (cargador == null) {
            try {
                cargador = new CargadorCascaron(jars.stream().map(Path::toString).toList(), tabla, exportar, inventadas);
                inventadas.cargador = cargador;
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            Thread.currentThread().setContextClassLoader(cargador);
        }
        return cargador;
    }

    @Override
    public synchronized void addToClassPath(Path p, String... prefijos) {
        if (jars.contains(p)) return;
        if (cargador != null) throw new IllegalStateException("tarde para agregar " + p.getFileName());
        jars.add(p);
    }

    private byte[] antesDeMixin(String clase, byte[] original) {
        return FabricTransformer.transform(false, entorno, clase, original);
    }

    /** Lo que lee Mixin: la clase como estaba justo antes de sus parches. */
    @Override
    public byte[] getClassByteArray(String nombre, boolean preparar) throws IOException {
        String interno = nombre.replace('.', '/');
        byte[] b = cargador().bytesOriginales(interno);
        if (b != null) return preparar ? antesDeMixin(nombre.replace('/', '.'), b) : b;
        try (InputStream in = LanzadorFabric.class.getClassLoader().getResourceAsStream(interno + ".class")) {
            return in == null ? null : in.readAllBytes();
        }
    }

    @Override public Class<?> loadIntoTarget(String nombre) throws ClassNotFoundException { return cargador().loadClass(nombre); }
    @Override public InputStream getResourceAsStream(String nombre) { return cargador().getResourceAsStream(nombre); }
    @Override public ClassLoader getTargetClassLoader() { return cargador(); }
    @Override public boolean isClassLoaded(String nombre) { return cargadas.contains(nombre); }
    @Override public EnvType getEnvironmentType() { return entorno; }
    @Override public String getEntrypoint() { return ""; }
    @Override public List<Path> getClassPath() { return List.copyOf(jars); }
    @Override public void setAllowedPrefixes(Path p, String... prefijos) { }
    @Override public void setValidParentClassPath(Collection<Path> p) { }

    @Override
    public Manifest getManifest(Path p) {
        if (Files.isDirectory(p)) return null;
        try (JarFile j = new JarFile(p.toFile())) {
            return j.getManifest();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Los pasos 1 y 2 juntos: el CargadorCascaron no necesita saber que hay Fabric. */
    private final class FabricYMixin implements IMixinTransformer {
        private final IMixinTransformer mixin;
        FabricYMixin(IMixinTransformer mixin) { this.mixin = mixin; }

        @Override
        public byte[] transformClassBytes(String nombre, String nombreFinal, byte[] bytes) {
            if (bytes != null) cargadas.add(nombreFinal);
            return mixin.transformClassBytes(nombre, nombreFinal, bytes == null ? null : antesDeMixin(nombreFinal, bytes));
        }

        @Override public void audit(MixinEnvironment e) { mixin.audit(e); }
        @Override public List<String> reload(String m, ClassNode c) { return mixin.reload(m, c); }
        @Override public boolean computeFramesForClass(MixinEnvironment e, String n, ClassNode c) { return mixin.computeFramesForClass(e, n, c); }
        @Override public byte[] transformClass(MixinEnvironment e, String n, byte[] b) { return mixin.transformClass(e, n, b); }
        @Override public boolean transformClass(MixinEnvironment e, String n, ClassNode c) { return mixin.transformClass(e, n, c); }
        @Override public boolean couldTransformClass(MixinEnvironment e, String n) { return mixin.couldTransformClass(e, n); }
        @Override public byte[] generateClass(MixinEnvironment e, String n) { return mixin.generateClass(e, n); }
        @Override public boolean generateClass(MixinEnvironment e, String n, ClassNode c) { return mixin.generateClass(e, n, c); }
        @Override public IExtensionRegistry getExtensions() { return mixin.getExtensions(); }
    }
}
