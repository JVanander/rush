package horizon.capa;

import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.impl.game.GameProvider;
import net.fabricmc.loader.impl.game.minecraft.McVersion;
import net.fabricmc.loader.impl.game.minecraft.McVersionLookup;
import net.fabricmc.loader.impl.game.minecraft.MinecraftGameProvider;
import net.fabricmc.loader.impl.game.patch.GameTransformer;
import net.fabricmc.loader.impl.launch.FabricLauncher;
import net.fabricmc.loader.impl.metadata.BuiltinModMetadata;
import net.fabricmc.loader.impl.metadata.ModDependencyImpl;
import net.fabricmc.loader.impl.util.Arguments;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Le cuenta a Fabric Loader a qué juego está cargando mods: Minecraft, qué
 * versión y en qué carpeta.
 *
 * El que trae Fabric busca el juego por su cuenta y lo abre. Aquí el juego lo
 * mueve Horizon, así que nadie "abre" nada: solo hace falta contestar preguntas.
 */
final class ProveedorMinecraft implements GameProvider {
    private final Path jar;
    private final Path carpeta;
    private final McVersion version;
    /** Solo para preguntarle qué se le hace a cada clase; es la misma respuesta que en Fabric. */
    private final MinecraftGameProvider original = new MinecraftGameProvider();

    ProveedorMinecraft(Path jar, Path carpeta) {
        this.jar = jar;
        this.carpeta = carpeta;
        this.version = McVersionLookup.getVersion(List.of(jar), "net.minecraft.server.Main", null);
    }

    @Override public String getGameId() { return "minecraft"; }
    @Override public String getGameName() { return "Minecraft"; }
    @Override public String getRawGameVersion() { return version.getRaw(); }
    @Override public String getNormalizedGameVersion() { return version.getNormalized(); }

    @Override
    public Collection<BuiltinMod> getBuiltinMods() {
        var ficha = new BuiltinModMetadata.Builder(getGameId(), getNormalizedGameVersion()).setName(getGameName());
        version.getClassVersion().ifPresent(v -> {
            try {
                ficha.addDependency(new ModDependencyImpl(ModDependency.Kind.DEPENDS, "java", List.of(">=" + (v - 44))));
            } catch (net.fabricmc.loader.api.VersionParsingException e) {
                throw new IllegalStateException(e);
            }
        });
        return List.of(new BuiltinMod(List.of(jar), ficha.build()));
    }

    @Override public Set<BuiltinTransform> getBuiltinTransforms(String clase) { return original.getBuiltinTransforms(clase); }
    @Override public Path getLaunchDirectory() { return carpeta; }
    @Override public boolean isEnabled() { return true; }
    @Override public boolean requiresUrlClassLoader() { return false; }
    @Override public Arguments getArguments() { return new Arguments(); }
    @Override public String[] getLaunchArguments(boolean sinSecretos) { return new String[0]; }
    @Override public boolean canOpenErrorGui() { return false; }
    @Override public boolean hasAwtSupport() { return false; }

    // Lo que sigue solo sirve para abrir el juego.
    @Override public String getEntrypoint() { return ""; }
    @Override public boolean locateGame(FabricLauncher l, String[] args) { return true; }
    @Override public void initialize(FabricLauncher l) { }
    @Override public GameTransformer getEntrypointTransformer() { return new GameTransformer(); }
    @Override public void unlockClassPath(FabricLauncher l) { }
    @Override public void launch(ClassLoader c) { throw new UnsupportedOperationException("el juego lo mueve Horizon"); }
}
