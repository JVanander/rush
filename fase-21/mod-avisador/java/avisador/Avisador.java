package avisador;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Escribe cada aviso que le da Fabric sobre las criaturas de la plataforma de prueba. */
public class Avisador implements ModInitializer {
    private static void anotar(String aviso, Entity e, Object mas) {
        if (e.getY() >= 195 && e.getY() < 206 || e instanceof Player)
            System.err.println("[avisador] " + aviso + " " + e.getUUID() + " " + e.getType().getDescriptionId() + " " + mas);
    }

    @Override public void onInitialize() {
        ServerEntityEvents.ENTITY_LOAD.register((e, nivel) -> anotar("aparece", e, "lo ven " + PlayerLookup.tracking(e).size()));
        ServerEntityEvents.ENTITY_UNLOAD.register((e, nivel) -> anotar("sale", e, e.getRemovalReason()));
        EntityTrackingEvents.START_TRACKING.register((e, jugador) -> anotar("ve", e, jugador.getName().getString()));
        EntityTrackingEvents.STOP_TRACKING.register((e, jugador) -> anotar("pierde", e, jugador.getName().getString()));
        ServerLivingEntityEvents.AFTER_DEATH.register((e, causa) -> anotar("muerte", e, causa.getMsgId()));
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((servidor, recursos, bien) -> System.err.println("[avisador] recarga " + bien));
    }
}
