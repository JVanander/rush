package horizon.prueba;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;

/** Lo que se cronometra, igual para el mundo de Rust y para uno normal. Cada uno se mide en su propio proceso. */
public final class Medidas {
    private Medidas() { }

    private static int basura; // para que Java no se salte el trabajo

    /** Mide un Minecraft sin nada nuestro. El archivo lo escribe Rust, con el mismo mundo. */
    public static void puro(String archivo) throws Exception {
        MundoPrueba.preparar();
        MundoNormal m = new MundoNormal();
        List<LivingEntity> criaturas = new ArrayList<>();
        try (var r = new Scanner(Path.of(archivo)).useLocale(Locale.ROOT)) {
            while (r.hasNext()) {
                if (r.next().equals("bloque")) { m.ponerBloque(r.nextInt(), r.nextInt(), r.nextInt(), r.nextInt()); continue; }
                int id = r.nextInt();
                Muneco c = new Muneco(m.nivel, id, id);
                c.setHealth(20);
                c.setPos(r.nextDouble(), r.nextDouble(), r.nextDouble());
                m.agregar(c);
                criaturas.add(c);
            }
        }
        LivingEntity[] todas = criaturas.toArray(LivingEntity[]::new);
        double[][] t = new double[3][600];
        for (int v = 0; v < 1600; v++) {
            long a = System.nanoTime(); for (LivingEntity e : todas) MundoPrueba.tickUno(e);
            long b = System.nanoTime(); int leidos = leerBloques(m.nivel);
            long c = System.nanoTime(); buscar(m.nivel, todas);
            long d = System.nanoTime();
            if (v < 1000) continue; // antes, Java todavía se está optimizando
            t[0][v - 1000] = (double) (b - a) / todas.length;
            t[1][v - 1000] = (double) (c - b) / leidos;
            t[2][v - 1000] = (double) (d - c) / todas.length;
        }
        String[] que = {"tick", "un bloque", "cercanas"};
        for (int i = 0; i < 3; i++) {
            Arrays.sort(t[i]);
            System.out.printf(Locale.ROOT, "medición: %s en Minecraft puro %.1f%n", que[i], t[i][300]);
        }
    }

    /** Lee una caja de bloques y devuelve cuántos leyó. */
    static int leerBloques(Level n) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int leidos = 0;
        for (int i = 0; i < 4 * 1024; i++) { // un chunk después de otro
            int chunk = i >> 10, x = (chunk & 1) * 16 - 16 + (i & 15), z = (chunk >> 1) * 16 - 16 + (i >> 4 & 15);
            if (n.getBlockState(p.set(x, 64 + (i >> 8 & 3), z)).isAir()) basura++;
            leidos++;
        }
        return leidos;
    }

    /** Pregunta por las criaturas que hay alrededor de cada una. */
    static int buscar(Level n, LivingEntity[] todas) {
        int halladas = 0;
        for (LivingEntity e : todas) halladas += n.getEntities((Entity) null, e.getBoundingBox().inflate(1), x -> true).size();
        return halladas;
    }
}
