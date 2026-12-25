package horizon.prueba;

import net.minecraft.world.entity.LivingEntity;

/**
 * El mismo escenario en Minecraft puro: sin Rust, sin cascarón y sin mods.
 * Sus números deben ser iguales a los de "run.sh --sin-mods".
 * Se corre con: bash run.sh --minecraft-puro
 */
public final class Contraste {
    public static void main(String[] args) {
        MundoPrueba.preparar();
        Object[] entidades = MundoPrueba.crear(100);
        for (Object o : entidades) {
            ((LivingEntity) o).setHealth(6);
            ((LivingEntity) o).hurtTime = 10;
        }
        for (int i = 0; i < 8; i++) MundoPrueba.tick(entidades);
        LivingEntity e = (LivingEntity) entidades[0];
        System.out.println("Minecraft puro, entidad #0 después de 8 ticks:");
        System.out.println("  vida=" + e.getHealth() + " hurtTime=" + e.hurtTime + " tickCount=" + e.tickCount
                + " fallDistance=" + e.fallDistance);

        double[] ns = new double[7];
        for (int v = 0; v < 13; v++) {
            long t = System.nanoTime();
            MundoPrueba.sumarVidas(entidades, 20_000);
            if (v >= 6) ns[v - 6] = (System.nanoTime() - t) / 2e6;
        }
        java.util.Arrays.sort(ns);
        System.out.printf("  getHealth(): %.1f ns%n", ns[3]);
    }
}
