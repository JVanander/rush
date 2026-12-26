package horizon.pantalla;

import horizon.juego.JugadorRust;
import horizon.prueba.Escena;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.UUID;

/** Abre la pantalla de cualquier bloque de un mod (por defecto, la olla de Farmer's Delight) y dice qué dibuja. */
public final class PruebaOlla {
    public static void correr(String bloque) throws Exception {
        if (bloque.isEmpty()) bloque = "farmersdelight:cooking_pot";
        var nivel = Escena.crear((f, x, y, z) -> new LevelChunkSection(f));
        var pos = new BlockPos(0, 64, 0);
        nivel.setBlock(pos.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
        nivel.setBlock(pos, BuiltInRegistries.BLOCK.getValue(Identifier.parse(bloque)).defaultBlockState(), 2);
        var j = new JugadorRust(nivel, UUID.randomUUID());
        MenuProvider quien = nivel.getBlockState(pos).getMenuProvider(nivel, pos);
        if (quien == null) quien = (MenuProvider) nivel.getBlockEntity(pos);
        Pantalla p = new Pantalla(quien.createMenu(1, j.getInventory(), j), j, quien.getDisplayName(), 427, 240);
        int[] f = p.forma();
        System.out.printf("ventana %dx%d, mochila en %d,%d%n", f[0], f[1], f[2], f[3]);
        for (int i = 0; i < p.casillas().size(); i++) {
            Slot s = p.casillas().get(i);
            System.out.printf("  casilla %d en %d,%d (%s) acepta zanahoria: %s, tazón: %s%n", i, f[4 + i * 2], f[5 + i * 2], s.getClass().getSimpleName(),
                    s.mayPlace(new ItemStack(Items.CARROT)), s.mayPlace(new ItemStack(Items.BOWL)));
        }
        System.out.println("recién puesta:");
        System.out.print(Leer.todo(p.dibujar(5, 5)));
        p.dato(0, 100); p.dato(1, 200);
        p.casillas().get(0).set(new ItemStack(Items.CARROT, 5));
        System.out.println("a media cocción, con el ratón sobre el fuego:");
        System.out.print(Leer.todo(p.dibujar(50, 60)));
        System.out.println("en el bloque hay: " + ((net.minecraft.world.Container) p.casillas().get(0).container).getItem(0));
        System.out.println("faltan " + Apuntador.FALTAN);
    }
}
