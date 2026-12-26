package horizon.pantalla;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * Las teclas y los botones del ratón que el jugador tiene apretados. El teclado lo lee Horizon y avisa de
 * cada cambio; un mod lo pregunta desde un globo de ayuda, una pantalla o en cada tic.
 */
public final class Teclas {
    private Teclas() { }

    private static final int PRIMERA = InputConstants.KEY_LCONTROL, ULTIMA = PRIMERA + 7; // las ocho que se aprietan junto con otras

    private static final byte[] TECLAS = new byte[512]; // tantas como cuenta SDL, la librería que usa Minecraft
    private static volatile int juntas;  // 1 Mayúsculas, 2 Control, 4 Alt, 8 la del sistema
    private static volatile int botones; // como los cuenta SDL: 1 izquierdo, 2 medio, 4 derecho, 8 y 16 los del costado

    static void son(int cuales) { juntas = cuales; }

    /** @param nombre como la llama Minecraft: "key.keyboard.a" */
    static void tecla(String nombre, boolean abajo) {
        int n = InputConstants.getKey(nombre).getValue();
        if (n > 0 && n < TECLAS.length) TECLAS[n] = (byte) (abajo ? 1 : 0);
        juntas = juntas; // para que los demás hilos lo vean
    }

    /** @param cual 0 izquierdo, 1 derecho, 2 medio, y desde el 3 los del costado */
    static void boton(int cual, boolean abajo) {
        int bit = switch (cual) { case 0 -> 1; case 1 -> 4; case 2 -> 2; default -> cual < 8 ? 1 << cual : 0; };
        botones = abajo ? botones | bit : botones & ~bit;
    }

    public static int botones() { return botones; }

    /** @param cual el número que usa Minecraft. Mayúsculas, Control, Alt y la del sistema valen por las de los dos lados. */
    public static boolean apretada(int cual) {
        int j = juntas;
        if (cual < PRIMERA || cual > ULTIMA) return cual > 0 && cual < TECLAS.length && TECLAS[cual] != 0;
        int bit = switch ((cual - PRIMERA) % 4) { case 0 -> 2; case 1 -> 1; case 2 -> 4; default -> 8; };
        return (j & bit) != 0;
    }
}
