package prueba;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;

import java.util.stream.Collectors;

/** Anota el globo de cada espada, una vez por cada texto distinto. */
public final class PruebaCliente implements ClientModInitializer {
    private String antes;

    @Override public void onInitializeClient() {
        ItemTooltipCallback.EVENT.register((pila, contexto, modo, renglones) -> {
            String dice = renglones.stream().map(c -> c.getString()).collect(Collectors.joining(" | "));
            if (!dice.equals(antes)) System.out.println("[prueba] globo: " + (antes = dice));
        });
    }
}
