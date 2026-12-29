package horizon.juego;

import horizon.capa.Nacimientos;
import horizon.capa.PreguntasRust;
import horizon.capa.Puente;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.LevelCallback;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Quien guarda las criaturas en un servidor. Aquí no guarda nada: cuando
 * Minecraft agrega o quita una, se lo dice a Rust.
 */
final class GestorRust extends PersistentEntitySectionManager<Entity> {
    private final LevelCallback<Entity> avisos; // los de ServerLevel: "apareció", "se fue"...
    private final CriaturasRust criaturas;
    private final Set<UUID> conocidas = new HashSet<>();

    GestorRust(PersistentEntitySectionManager<Entity> original, CriaturasRust criaturas) {
        this(Interno.<LevelCallback<Entity>>leer(PersistentEntitySectionManager.class, "callbacks", original), original, criaturas);
    }

    private GestorRust(LevelCallback<Entity> avisos, PersistentEntitySectionManager<Entity> original, CriaturasRust criaturas) {
        super(Entity.class, avisos, Interno.leer(PersistentEntitySectionManager.class, "permanentStorage", original));
        this.avisos = avisos;
        this.criaturas = criaturas;
    }

    @Override public boolean addNewEntity(Entity e) {
        if (!conocidas.add(e.getUUID())) return false;
        int lugar = Nacimientos.lugar(e);
        try { Puente.conectar(e); } catch (Exception x) { throw new IllegalStateException(x); }
        PreguntasRust.nacio(lugar, e.getId(), BuiltInRegistries.ENTITY_TYPE.getId(e.getType()));
        // El mismo orden que en el código original.
        criaturas.poner(lugar, e, () -> avisos.onSectionChange(e), razon -> {
            PreguntasRust.murio(lugar);
            avisos.onTickingEnd(e);
            Eventos.sin(Presencia.DESCARGA, () -> avisos.onTrackingEnd(e));
            if (razon.shouldDestroy()) avisos.onDestroyed(e);
            conocidas.remove(e.getUUID());
            e.setLevelCallback(EntityInLevelCallback.NULL);
            criaturas.poner(lugar, null);
        });
        avisos.onCreated(e);
        Eventos.sin(Presencia.CARGA, () -> avisos.onTrackingStart(e)); // a los mods les avisa Presencia, una sola vez y para todas
        avisos.onTickingStart(e);
        return true;
    }

    void cambioDeNumero(UUID antes, UUID ahora) { conocidas.remove(antes); conocidas.add(ahora); }

    @Override public LevelEntityGetter<Entity> getEntityGetter() { return criaturas; }
    @Override public boolean isLoaded(UUID id) { return conocidas.contains(id); }
}
