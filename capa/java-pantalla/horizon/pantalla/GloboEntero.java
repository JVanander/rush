package horizon.pantalla;

import horizon.capa.Injertos;
import horizon.juego.Cliente;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.List;

/**
 * El globo de un objeto cuando un mod cambió cómo se arman sus renglones por dentro: el nombre, los encantamientos o lo
 * que dice cada dato del objeto. A esos cambios no se llega retocando los renglones que ya armó Horizon, así que aquí
 * se le pide el globo entero a Minecraft, con los cambios puestos. Sin un mod así, esto no se usa.
 */
final class GloboEntero {
    private GloboEntero() { }

    private static Boolean hace;

    static boolean hace() {
        if (hace == null && System.getenv("RUSH_SIN_ENCANTOS") != null) hace = false; // el control de fase-22/encantos
        if (hace == null) {
            String pila = Injertos.PILA;
            hace = List.of("getHoverName", "getStyledHoverName", "addDetailsToTooltip", "addToTooltip", "addAttributeTooltips", "addUnitComponentToTooltip")
                            .stream().anyMatch(m -> Injertos.cambiado(pila, m))
                    || Injertos.cambiado("net.minecraft.world.item.enchantment.ItemEnchantments", "addToTooltip")
                    || Injertos.cambiado("net.minecraft.world.item.enchantment.Enchantment", "getFullname");
        }
        return hace;
    }

    /** Los renglones de Minecraft. Los que dicen lo mismo que uno de Horizon se quedan con el de Horizon, y con su color. */
    static List<Component> armar(ItemStack s, Item.TooltipContext contexto, TooltipFlag modo, List<Component> van) {
        List<Component> suyos = Cliente.enElMundo(() -> s.getTooltipLines(contexto, Cliente.quien(), modo));
        List<Component> libres = new ArrayList<>(van), r = new ArrayList<>(suyos.size());
        for (Component c : suyos) {
            String dice = c.getString();
            int i = 0;
            while (i < libres.size() && (libres.get(i) == null || !libres.get(i).getString().equals(dice))) i++;
            r.add(i < libres.size() ? libres.set(i, null) : c);
        }
        return r;
    }
}
