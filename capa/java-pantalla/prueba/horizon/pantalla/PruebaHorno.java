package horizon.pantalla;

import horizon.juego.JugadorRust;
import horizon.prueba.Escena;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Arrays;
import java.util.UUID;

/** La pantalla del horno de Minecraft, corriendo sin ventana ni tarjeta gráfica. */
public final class PruebaHorno {
    public static void correr(String nada) throws Exception {
        var nivel = Escena.crear((f, x, y, z) -> new LevelChunkSection(f));
        System.out.println("registro de pantallas: " + BuiltInClientRegistries.MENU_SCREEN.size());
        var horno = new FurnaceBlockEntity(new BlockPos(0, 64, 0), Blocks.FURNACE.defaultBlockState());
        horno.setLevel(nivel);
        horno.setItem(0, new ItemStack(Items.BEEF, 3));
        var j = new JugadorRust(nivel, UUID.randomUUID());
        Pantalla p = new Pantalla(horno.createMenu(1, j.getInventory(), j), j, horno.getDisplayName(), 427, 240);
        System.out.println("forma " + Arrays.toString(p.forma()));
        p.dato(0, 50); p.dato(1, 100); p.dato(2, 100); p.dato(3, 200);
        System.out.print(Leer.todo(p.dibujar(5, 5)));
        System.out.println("faltan " + Apuntador.FALTAN);
        long t = System.nanoTime(); int n = 20000, b = 0;
        for (int i = 0; i < n; i++) { if (i == n / 2) t = System.nanoTime(); b += p.dibujar(i % 170, 5).length; }
        System.out.printf("cada cuadro %.1f µs, %d bytes%n", (System.nanoTime() - t) / 1e3 / (n / 2), b / n);
    }
}
