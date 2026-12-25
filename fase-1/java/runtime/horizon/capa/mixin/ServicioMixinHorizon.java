package horizon.capa.mixin;

import horizon.capa.CargadorCascaron;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.ContainerHandleVirtual;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.*;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Collection;
import java.util.List;

/**
 * El "servicio" que Mixin necesita para funcionar fuera de Fabric.
 *
 * Mixin no sabe cargar clases por sí solo: le pregunta a un servicio cosas como
 * "dame el bytecode de esta clase" o "carga esta clase". En Fabric ese servicio
 * es MixinServiceKnot; en NeoForge viene de ModLauncher. Aquí escribimos el
 * nuestro, que contesta usando el CargadorCascaron.
 *
 * Mixin lo encuentra con ServiceLoader, gracias al archivo
 * META-INF/services/org.spongepowered.asm.service.IMixinService.
 */
public class ServicioMixinHorizon extends MixinServiceAbstract
        implements IClassProvider, IClassBytecodeProvider {

    /** Lo pone Puente.iniciar() antes de arrancar Mixin. */
    public static volatile CargadorCascaron cargador;

    /** Mixin nos "ofrece" su fábrica de transformadores durante el arranque. */
    public static volatile IMixinTransformerFactory fabrica;

    @Override public String getName() { return "Horizon (capa de prueba)"; }

    @Override public boolean isValid() { return true; }

    @Override
    public void offer(IMixinInternal internal) {
        if (internal instanceof IMixinTransformerFactory f) {
            fabrica = f;
        }
        super.offer(internal);
    }

    @Override public IClassProvider getClassProvider() { return this; }
    @Override public IClassBytecodeProvider getBytecodeProvider() { return this; }
    @Override public ITransformerProvider getTransformerProvider() { return null; }
    @Override public IClassTracker getClassTracker() { return null; }
    @Override public IMixinAuditTrail getAuditTrail() { return null; }
    // Nuevos desde Mixin 0.17: qué funciones se permiten y qué consejo dar en los
    // errores de compatibilidad. ALLOW_ALL es lo mismo que contesta Fabric Loader.
    @Override public IFeatureValidator getFeatureValidator() { return IFeatureValidator.ALLOW_ALL; }
    @Override public IAdviceProvider getAdviceProvider() { return IAdviceProvider.GENERIC; }

    @Override
    public Collection<String> getPlatformAgents() {
        return List.of("org.spongepowered.asm.launch.platform.MixinPlatformAgentDefault");
    }

    @Override
    public IContainerHandle getPrimaryContainer() {
        return new ContainerHandleVirtual(getName());
    }

    @Override
    public MixinEnvironment.CompatibilityLevel getMaxCompatibilityLevel() {
        return MixinEnvironment.CompatibilityLevel.JAVA_25;
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        return cargador.getResourceAsStream(name);
    }

    // ---- IClassProvider: cómo cargar clases ----

    @Override public URL[] getClassPath() { return new URL[0]; }

    @Override
    public Class<?> findClass(String name) throws ClassNotFoundException {
        return Class.forName(name, true, cargador);
    }

    @Override
    public Class<?> findClass(String name, boolean initialize) throws ClassNotFoundException {
        return Class.forName(name, initialize, cargador);
    }

    @Override
    public Class<?> findAgentClass(String name, boolean initialize) throws ClassNotFoundException {
        return Class.forName(name, initialize, ServicioMixinHorizon.class.getClassLoader());
    }

    // ---- IClassBytecodeProvider: cómo leer el bytecode ORIGINAL de una clase ----

    @Override
    public ClassNode getClassNode(String name) throws ClassNotFoundException, IOException {
        return getClassNode(name, true, 0);
    }

    @Override
    public ClassNode getClassNode(String name, boolean runTransformers) throws ClassNotFoundException, IOException {
        return getClassNode(name, runTransformers, 0);
    }

    @Override
    public ClassNode getClassNode(String name, boolean runTransformers, int readerFlags)
            throws ClassNotFoundException, IOException {
        String interno = name.replace('.', '/');
        byte[] bytes = cargador.bytesOriginales(interno);
        if (bytes == null) {
            // Clases del JDK o del propio runtime (por ejemplo java/lang/Object).
            try (InputStream in = ClassLoader.getSystemResourceAsStream(interno + ".class")) {
                if (in == null) throw new ClassNotFoundException(name);
                bytes = in.readAllBytes();
            }
        }
        ClassNode nodo = new ClassNode();
        new ClassReader(bytes).accept(nodo, readerFlags);
        return nodo;
    }
}
