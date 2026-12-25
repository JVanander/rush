package horizon.prueba;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

import java.util.List;

/**
 * Lo que la prueba necesita hacer con clases de Minecraft. Se carga con el
 * mismo cargador que el juego, así que usa las clases ya transformadas.
 */
public final class MundoPrueba {
    private MundoPrueba() { }

    private static NivelVacio nivel;
    /** Los registros ya cargados, para las pruebas que arman su propio mundo. */
    static RegistryAccess registros;

    /** Arranca los registros reales de Minecraft (sin ventana ni servidor) y crea el mundo vacío. */
    public static void preparar() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Los mismos pasos que sigue un servidor al abrir un mundo, sin el servidor.
        var datos = new MultiPackResourceManager(PackType.SERVER_DATA,
                List.of(ServerPacksSource.createVanillaPackSource().fullResources()));
        var capas = RegistryLayer.createRegistryAccess();
        var etiquetas = TagLoader.loadTagsForExistingRegistries(datos, capas.getLayer(RegistryLayer.STATIC));
        var base = TagLoader.buildUpdatedLookups(capas.getAccessForLoading(RegistryLayer.WORLD), etiquetas);
        var mundo = RegistryDataLoader.load(datos, base, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
        capas = capas.replaceFrom(RegistryLayer.WORLD, mundo);
        etiquetas.forEach(Registry.PendingTags::apply);
        registros = capas.compositeAccess();
        nivel = new NivelVacio(registros);
    }

    /**
     * Crea n soportes para armadura de verdad, con su constructor de Mojang.
     * Son LivingEntity con vida y gravedad, pero sin inteligencia: la de los
     * animales y monstruos exige un ServerLevel completo.
     */
    public static Object[] crear(int n) {
        Object[] r = new Object[n];
        for (int i = 0; i < n; i++) {
            ArmorStand soporte = new ArmorStand(EntityTypes.ARMOR_STAND, nivel);
            soporte.setId(i + 1); // normalmente lo asigna el servidor
            soporte.setPos(0.5, 200, 0.5);
            r[i] = soporte;
        }
        return r;
    }

    /** Un tick de todas las entidades, en una sola llamada desde Rust. */
    public static void tick(Object[] entidades) {
        for (Object o : entidades) tickUno((LivingEntity) o);
    }

    static void tickUno(LivingEntity e) {
        e.setOldPosAndRot(); // estas dos líneas las hace ServerLevel antes de cada tick()
        e.tickCount++;
        e.tick();
    }

    public static float vida(Object e) { return ((LivingEntity) e).getHealth(); }

    public static void ponerVida(Object e, float v) { ((LivingEntity) e).setHealth(v); }

    public static double altura(Object e) { return ((LivingEntity) e).getY(); }

    /** La vida que Minecraft mandaría por la red ahora mismo, o -1 si no hay nada que mandar. */
    public static float vidaPorEnviar(Object e) {
        var cambios = ((LivingEntity) e).getEntityData().packDirty();
        if (cambios == null) return -1;
        for (SynchedEntityData.DataValue<?> c : cambios) {
            if (c.value() instanceof Float f) return f; // la vida es el único float sincronizado de esta entidad
        }
        return -1;
    }

    /** Suma la vida de todas las entidades 'rondas' veces: para medir getHealth(). */
    public static double sumarVidas(Object[] entidades, int rondas) {
        double s = 0;
        for (int r = 0; r < rondas; r++) {
            for (Object o : entidades) s += ((LivingEntity) o).getHealth();
        }
        return s;
    }
}
