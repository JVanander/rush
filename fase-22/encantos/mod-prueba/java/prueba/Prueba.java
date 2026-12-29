package prueba;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/** Anota en el registro cuando termina un /reload. */
public final class Prueba implements ModInitializer {
    @Override public void onInitialize() {
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((servidor, datos, bien) -> System.out.println("[prueba] recarga " + bien));
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((jugador, entra) -> { if (!entra) System.out.println("[prueba] datos para un jugador"); });
    }
}
