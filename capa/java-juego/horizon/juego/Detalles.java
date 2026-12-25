package horizon.juego;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Traduce los detalles de un ítem (nombre, encantamientos...) entre los objetos
 * de Java y el texto que usa Minecraft al guardar, para un Rust que sí los
 * entiende, como Horizon. El daño va aparte porque Horizon lo guarda aparte.
 *
 * Es lo más lento de todo el préstamo, así que solo se hace cuando cambian.
 */
public final class Detalles {
    private Detalles() { }

    private static RegistryOps<Tag> ops;

    public static void preparar(HolderLookup.Provider registros) {
        ops = registros.createSerializationContext(NbtOps.INSTANCE);
    }

    /** Todos los ítems por su nombre; el lugar en la lista es su número. */
    public static String nombres() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < BuiltInRegistries.ITEM.size(); i++)
            sb.append(BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(i))).append('\n');
        return sb.toString();
    }

    public static int crearFicha(int objeto, int dano, String datos) {
        return InventarioRust.crearFicha(mapa(BuiltInRegistries.ITEM.get(objeto).orElseThrow(), dano, datos));
    }

    /** "daño texto" de una ficha. */
    public static String leerFicha(int f) { return texto(InventarioRust.detalles(f)); }

    public static ItemStack crear(int objeto, int cantidad, int dano, String datos) {
        if (objeto == 0) return ItemStack.EMPTY;
        Holder<Item> item = BuiltInRegistries.ITEM.get(objeto).orElseThrow();
        return new ItemStack(item, cantidad, mapa(item, dano, datos).asPatch());
    }

    /** "cantidad nombre daño texto", o vacío. */
    public static String escribir(ItemStack s) {
        if (s.isEmpty()) return "";
        PatchedDataComponentMap d = PatchedDataComponentMap.fromPatch(s.getItem().components(), s.getComponentsPatch());
        return s.getCount() + " " + BuiltInRegistries.ITEM.getKey(s.getItem()) + " " + texto(d);
    }

    private static PatchedDataComponentMap mapa(Holder<Item> item, int dano, String datos) {
        try {
            DataComponentPatch parche = datos.isEmpty() ? DataComponentPatch.EMPTY
                    : DataComponentPatch.CODEC.parse(ops, TagParser.parseCompoundFully(datos)).getOrThrow();
            PatchedDataComponentMap d = PatchedDataComponentMap.fromPatch(item.components(), parche);
            if (dano != 0) d.set(DataComponents.DAMAGE, dano);
            return d;
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("detalles ilegibles: " + datos, e);
        }
    }

    private static String texto(PatchedDataComponentMap d) {
        Integer dano = d.get(DataComponents.DAMAGE);
        DataComponentPatch resto = d.asPatch().forget(t -> t == DataComponents.DAMAGE);
        return (dano == null ? 0 : dano) + " "
                + (resto.isEmpty() ? "" : DataComponentPatch.CODEC.encodeStart(ops, resto).getOrThrow().toString());
    }
}
