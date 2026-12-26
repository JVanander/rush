package horizon.pantalla;

import com.mojang.blaze3d.vertex.PoseStack;
import horizon.juego.Vista;
import horizon.prueba.Escena;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Arrays;

/** Qué dibuja encima un bloque de un mod con esos datos: "mod:bloque {datos}". Sin nada, dice cuáles dibujan. */
public final class PruebaDibujo {
    public static void correr(String que) throws Exception {
        Escena.crear((f, x, y, z) -> new LevelChunkSection(f));
        System.out.println("dibujan encima: " + Dibujante.cuales().replace('\n', ' '));
        if (que.isEmpty()) return;
        String[] p = que.split(" ", 2);
        CompoundTag c = TagParser.parseCompoundFully(p.length > 1 ? p[1] : "{}");
        var b = new ByteArrayOutputStream();
        NbtIo.writeAnyTag(c, new DataOutputStream(b));
        int[] cubo = new int[36], luces = new int[36];
        Arrays.fill(cubo, Block.getId(Blocks.AIR.defaultBlockState()));
        Arrays.fill(luces, 15 << 16);
        cubo[1 * 12 + 2 * 3 + 1] = Block.getId(BuiltInRegistries.BLOCK.getValue(Identifier.parse(p[0])).defaultBlockState());
        // Quien mira se para a cada lado del bloque: algunos dibujos giran para quedarle de frente.
        double[][] lados = {{0.5, -1.5}, {2.5, 0.5}, {0.5, 2.5}, {-1.5, 0.5}};
        int hora = 100;
        for (double[] l : lados) {
            byte[] r = null;
            for (int i = 0; i < 30; i++, hora++) {
                byte[] v = Vista.animar(0, 64, 0, cubo, b.toByteArray(), hora == 100, hora, 7, false, l[0], 64, l[1], 0, 0);
                if (v != null) System.out.println("su turno en el cliente: " + v.length + " bytes");
                r = Dibujante.dibujar(0, 64, 0, cubo, luces, b.toByteArray(), hora == 100, hora, 0.5f, l[0], 65.6, l[1], 0, 0);
            }
            System.out.println("desde " + l[0] + ", " + l[1] + ": " + r.length + " bytes, cambia solo: " + r[0] + ", " + Integer.toHexString(Arrays.hashCode(r)) + ", falta: [" + Dibujante.faltan() + "]");
        }
    }
}
