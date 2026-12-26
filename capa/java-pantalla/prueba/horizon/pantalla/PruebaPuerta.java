package horizon.pantalla;

import java.util.Arrays;

/** Todo lo que llama Rust, en el mismo orden en que lo llama. */
public final class PruebaPuerta {
    public static void correr(String nada) throws Exception {
        long t = System.nanoTime();
        Pantallas.conectar(System.getenv("CARPETA_MUNDO"));
        System.out.printf("conectar: %.0f ms%n", (System.nanoTime() - t) / 1e6);
        String olla = "farmersdelight:cooking_pot";
        System.out.println("menús del mod:\n" + Pantallas.menus());
        System.out.println("forma " + Arrays.toString(Pantallas.forma(olla)));
        System.out.println("piedra no tiene: " + Pantallas.forma("minecraft:stone").length);
        for (String o : new String[]{"minecraft:carrot", "minecraft:bowl"}) {
            StringBuilder s = new StringBuilder(o);
            for (int i = 0; i < 9; i++) s.append(' ').append(Pantallas.acepta(olla, i, o));
            System.out.println("cuántos acepta cada casilla: " + s);
        }
        // En Horizon las preguntas llegan de un hilo y el dibujo de otro.
        String[] otro = {"no contestó"};
        Thread h = new Thread(() -> otro[0] = Arrays.toString(Pantallas.forma("farmersdelight:oak_cabinet")) + " y acepta " + Pantallas.acepta(olla, 0, "minecraft:carrot"));
        h.start(); h.join();
        System.out.println("desde otro hilo: " + otro[0]);
        String nadie = "\n".repeat(8);
        System.out.println("shift con 5 zanahorias -> " + Pantallas.guardar(olla, nadie, "minecraft:carrot 5").replace("\n", "|"));
        System.out.println("shift con 3 tazones    -> " + Pantallas.guardar(olla, "minecraft:carrot 5" + nadie, "minecraft:bowl 3").replace("\n", "|"));
        System.out.println("y no quedó nada        -> " + Pantallas.guardar(olla, nadie, "minecraft:bowl 1").replace("\n", "|"));
        String cerca = "0 0 0 farmersdelight:cooking_pot[support=none,waterlogged=false,facing=north]\n0 -1 0 minecraft:campfire[lit=true]\n";
        System.out.print("con fuego:\n" + Leer.todo(Pantallas.cuadro(5, 70, 5, 427, 240, cerca, new int[]{50, 200, 0, 0}, nadie, 50, 60)));
        System.out.print("se apaga, y hay tazones:\n" + Leer.todo(Pantallas.cuadro(5, 70, 5, 427, 240, "0 -1 0 minecraft:campfire[lit=false]\n", new int[]{50, 200, 0, 0}, "\n\n\n\n\n\n\nminecraft:bowl 3\n", 50, 60)));
        System.out.println("clic en el fondo: " + Pantallas.clic(3, 3, 0) + ", faltan: [" + Pantallas.faltan() + "]");
        int n = 20000; int[] d = {50, 200, 0, 0};
        for (int i = 0; i < n; i++) { if (i == n / 2) t = System.nanoTime(); Pantallas.cuadro(5, 70, 5, 427, 240, "", d, nadie, i % 170, 5); }
        System.out.printf("cada cuadro %.1f µs%n", (System.nanoTime() - t) / 1e3 / (n / 2));
    }
}
