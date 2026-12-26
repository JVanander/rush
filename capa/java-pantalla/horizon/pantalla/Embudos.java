package horizon.pantalla;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * A qué casillas de un bloque llega un embudo por cada cara. Cada mod lo decide a su manera, así que
 * en vez de leerlo se prueba: se le pone un embudo de verdad al lado y se mira dónde cayeron las cosas.
 */
final class Embudos {
    private Embudos() { }

    /** Una que no se amontona, para llegar a todas las casillas, y otras por si el mod es exigente. */
    private static final List<Item> COSAS = List.of(Items.WOODEN_SWORD, Items.APPLE, Items.COAL, Items.BOWL);

    /**
     * @param nuevas pone un bloque recién hecho en ese lugar y da sus casillas
     * @return las casillas de cada cara, separadas por ";", en el orden de Minecraft: abajo, arriba, norte, sur,
     *         oeste y este. Por abajo es lo que un embudo se lleva; por las otras, lo que puede meter.
     */
    static String caras(MundoCliente mundo, BlockPos p, Supplier<List<Slot>> nuevas) throws ReflectiveOperationException {
        Method meter = HopperBlockEntity.class.getDeclaredMethod("ejectItems", Level.class, BlockPos.class, HopperBlockEntity.class);
        meter.setAccessible(true);
        List<String> r = new ArrayList<>();
        for (Direction d : Direction.values()) {
            Set<Integer> llega = new TreeSet<>();
            BlockPos lugar = p.relative(d);
            Direction hacia = d == Direction.DOWN ? Direction.DOWN : d.getOpposite();
            for (Item cosa : COSAS) {
                List<Slot> l = nuevas.get();
                if (d == Direction.DOWN) l.forEach(s -> s.set(new ItemStack(cosa)));
                mundo.poner(lugar, "minecraft:hopper[facing=" + hacia.getName() + "]");
                var embudo = (HopperBlockEntity) mundo.nivel.getBlockEntity(lugar);
                for (int i = l.size() * cosa.getDefaultMaxStackSize() + 1; i > 0; i--) {
                    embudo.clearContent();
                    if (d != Direction.DOWN) embudo.setItem(0, new ItemStack(cosa));
                    boolean movio = d == Direction.DOWN ? HopperBlockEntity.suckInItems(mundo.nivel, embudo) : (boolean) meter.invoke(null, mundo.nivel, lugar, embudo);
                    if (!movio) break;
                }
                for (int i = 0; i < l.size(); i++) if (l.get(i).hasItem() == (d != Direction.DOWN)) llega.add(i);
                mundo.poner(lugar, "minecraft:air");
            }
            r.add(llega.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }
        return String.join(";", r);
    }
}
