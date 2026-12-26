package horizon.capa;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.impl.FabricLoaderImpl;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * La puerta de entrada cuando hay mods de Fabric. Hace lo mismo que
 * {@link Puente#iniciar}, y después de llamarla el resto de Puente funciona igual.
 *
 * <pre>
 *   PuenteFabric.iniciar(...);   // busca los mods y deja listo el cargador de clases
 *   PuenteFabric.arrancar();     // arranca Minecraft y corre el código de los mods
 *   Puente.clase("...");         // desde aquí, como siempre
 * </pre>
 */
public final class PuenteFabric {
    private PuenteFabric() { }

    private static EnvType entorno;

    /**
     * Las listas van separadas por ';'.
     *
     * @param minecraft el jar de Minecraft
     * @param nuestros  jars nuestros que usan clases de Minecraft (el mundo de la capa, por ejemplo)
     * @param configs   configs de Mixin que vienen en esos jars nuestros
     * @param mods      jars de mods de Fabric, tal como se descargan; los que traen dentro se abren solos
     * @param carpeta   carpeta de juego: ahí quedan los config/ de los mods y la copia de los jars de adentro
     * @param cliente   true para cargar también la parte de cliente de los mods (pantallas, dibujos)
     * @param tabla     la tabla de campos que genera Rust ("" = ninguno)
     * @param exportar  carpeta para revisar las clases transformadas, o ""
     * @param base      dirección del bloque de Rust, y su tamaño en bytes (0 y 0 si no hay tabla)
     */
    public static void iniciar(String minecraft, String nuestros, String configs, String mods, String carpeta,
                               boolean cliente, String tabla, String exportar, long base, long bytes) throws Exception {
        MemoriaRust.Region.base = base;
        MemoriaRust.Region.bytes = bytes;
        entorno = cliente ? EnvType.CLIENT : EnvType.SERVER;
        Path dir = Path.of(carpeta).toAbsolutePath();
        Files.createDirectories(dir.resolve("mods"));
        System.setProperty("fabric.log.file", dir.resolve("fabricloader.log").toString()); // si no, lo deja donde se abrió el programa
        System.setProperty("fabric.addMods", String.join(File.pathSeparator, partir(mods)));
        Puente.cargador = new LanzadorFabric(entorno, tabla, exportar.isEmpty() ? null : Path.of(exportar))
                .preparar(Path.of(minecraft).toAbsolutePath(), partir(nuestros).stream().map(j -> Path.of(j).toAbsolutePath()).toList(),
                        partir(configs), dir);
    }

    /**
     * Arranca Minecraft y corre los mods, en el orden de Fabric: Minecraft crea sus
     * bloques y objetos, los mods agregan los suyos, y ahí se cierran las listas.
     */
    public static void arrancar() throws Exception {
        FabricLoaderImpl fabric = FabricLoaderImpl.INSTANCE;
        juego("net.minecraft.SharedConstants", "tryDetectVersion");
        juego("net.minecraft.server.Bootstrap", "bootStrap");
        if (entorno == EnvType.CLIENT) juego("net.minecraft.client.ClientBootstrap", "bootstrap");
        fabric.prepareModInit(fabric.getGameDir(), null);
        fabric.invokeEntrypoints("main", ModInitializer.class, ModInitializer::onInitialize);
        if (entorno == EnvType.CLIENT) {
            // En Minecraft los mods arrancan cuando el cliente ya existe, pero sin sus opciones: así todavía pueden agregar teclas.
            juego("horizon.juego.Cliente", "mudo");
            fabric.invokeEntrypoints("client", ClientModInitializer.class, ClientModInitializer::onInitializeClient);
        } else fabric.invokeEntrypoints("server", DedicatedServerModInitializer.class, DedicatedServerModInitializer::onInitializeServer);
        // Fabric API deja abiertas las listas de Minecraft hasta la segunda llamada.
        if (fabric.isModLoaded("fabric-registry-sync-v0")) {
            juego("net.minecraft.core.registries.BuiltInRegistries", "bootStrap");
            if (entorno == EnvType.CLIENT) juego("net.minecraft.client.core.registries.BuiltInClientRegistries", "bootStrap");
        }
        // Algunos mods terminan de prepararse cuando Minecraft acaba de arrancar. Aquí ese arranque nunca corre: no hay
        // ventana que preparar. Lo de registry-sync cierra las listas de Minecraft, y eso ya se hizo.
        if (entorno == EnvType.CLIENT) Injertos.correr(PuenteFabric::clienteMudo, Injertos.CLIENTE, "<init>", "$fabric-registry-sync-v0$", () -> { });
        else Injertos.correr(() -> null, Injertos.SERVIDOR, "main", "$fabric-registry-sync-v0$", () -> { });
    }

    /** El cliente sin ventana de java-pantalla. */
    private static Object clienteMudo() {
        try {
            var m = Class.forName("horizon.pantalla.ClienteMudo", true, Puente.cargador).getDeclaredMethod("solo");
            m.setAccessible(true);
            return m.invoke(null);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** Los mods cargados: "id|versión|nombre", uno por línea. */
    public static String mods() {
        return FabricLoaderImpl.INSTANCE.getAllMods().stream().map(m -> m.getMetadata())
                .map(m -> m.getId() + "|" + m.getVersion().getFriendlyString() + "|" + m.getName()).sorted().collect(Collectors.joining("\n"));
    }

    private static void juego(String clase, String metodo) throws Exception {
        Class.forName(clase, true, Puente.cargador).getMethod(metodo).invoke(null);
    }

    private static List<String> partir(String s) {
        return Arrays.stream(s.split(";")).filter(x -> !x.isBlank()).toList();
    }
}
