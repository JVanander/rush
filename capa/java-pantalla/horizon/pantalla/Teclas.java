package horizon.pantalla;

/**
 * Las teclas que el jugador tiene apretadas. El teclado lo lee Horizon; aquí llega lo que un mod suele
 * preguntar desde un globo de ayuda o una pantalla: Mayúsculas, Control, Alt y la tecla del sistema.
 */
public final class Teclas {
    private Teclas() { }

    private static volatile int ahora; // 1 Mayúsculas, 2 Control, 4 Alt, 8 la del sistema

    static void son(int cuales) { ahora = cuales; }

    /** @param cual el número que usa Minecraft: 224 a 227 son las de la izquierda y 228 a 231 las de la derecha */
    public static boolean apretada(int cual) {
        if (cual < 224 || cual > 231) return false;
        int bit = switch ((cual - 224) % 4) { case 0 -> 2; case 1 -> 1; case 2 -> 4; default -> 8; };
        return (ahora & bit) != 0;
    }
}
