package horizon.prueba;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;

import java.io.BufferedReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.StringTokenizer;

/**
 * El árbitro: repite en un Minecraft sin nada nuestro todo lo que pasó en la
 * corrida con Rust, y comprueba que cada número sea idéntico.
 *
 * Corre en su propio proceso (ver Arbitro), sin Rust y sin cambiar ninguna clase de Minecraft
 * salvo lo que cambie el mod.
 */
public final class Guion {
    private Guion() { }

    public static void repetir(String archivo) throws Exception {
        MundoPrueba.preparar();
        MundoNormal m = new MundoNormal();
        Map<Integer, LivingEntity> criaturas = new HashMap<>();
        int tick = 0;
        long comparados = 0;
        try (BufferedReader r = Files.newBufferedReader(Path.of(archivo))) {
            for (String linea; (linea = r.readLine()) != null; ) {
                StringTokenizer t = new StringTokenizer(linea);
                switch (t.nextToken()) {
                    case "bloque" -> m.ponerBloque(entero(t), entero(t), entero(t), entero(t));
                    case "nace" -> {
                        int id = entero(t);
                        LivingEntity e = new Muneco(m.nivel, id, entero(t));
                        e.setHealth((float) decimal(t));
                        e.setPos(decimal(t), decimal(t), decimal(t));
                        m.agregar(e);
                        criaturas.put(id, e);
                    }
                    case "muda" -> criaturas.get(entero(t)).setPos(decimal(t), decimal(t), decimal(t));
                    case "empuja" -> criaturas.get(entero(t)).setDeltaMovement(decimal(t), decimal(t), decimal(t));
                    case "vida" -> criaturas.get(entero(t)).setHealth((float) decimal(t));
                    case "quita" -> m.quitar(criaturas.remove(entero(t)));
                    case "tick" -> {
                        tick++;
                        while (t.hasMoreTokens()) MundoPrueba.tickUno(criaturas.get(entero(t)));
                    }
                    case "criatura" -> {
                        int id = entero(t);
                        double[] debe = datos(criaturas.get(id)), hay = new double[debe.length];
                        for (int i = 0; i < hay.length; i++) hay[i] = decimal(t);
                        // Bit a bit: ni siquiera se perdona la última cifra.
                        if (!Arrays.equals(debe, hay)) throw new IllegalStateException("tick " + tick + ", criatura " + id
                                + "\n  Minecraft: " + Arrays.toString(debe) + "\n  con Rust:  " + Arrays.toString(hay));
                        comparados += hay.length;
                    }
                    case "hay" -> {
                        BlockPos p = new BlockPos(entero(t), entero(t), entero(t));
                        int debe = Block.getId(m.nivel.getBlockState(p)), hay = entero(t);
                        if (debe != hay) throw new IllegalStateException("tick " + tick + ", " + p + ": Minecraft tiene "
                                + Block.stateById(debe) + " y Rust " + Block.stateById(hay));
                        comparados++;
                    }
                    default -> throw new IllegalArgumentException(linea);
                }
            }
        }
        System.out.println("ARBITRO " + tick + " ticks, " + comparados + " números iguales a los de Minecraft puro");
    }

    /** En el mismo orden en que los escribe Rust. */
    static double[] datos(LivingEntity e) {
        var p = e.position(); var v = e.getDeltaMovement(); var c = e.getBoundingBox();
        return new double[]{e.getHealth(), e.tickCount, e.fallDistance, e.onGround() ? 1 : 0, e.deathTime,
                p.x, p.y, p.z, v.x, v.y, v.z, c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ};
    }

    private static int entero(StringTokenizer t) { return Integer.parseInt(t.nextToken()); }
    private static double decimal(StringTokenizer t) { return Double.longBitsToDouble(Long.parseUnsignedLong(t.nextToken(), 16)); }
}
