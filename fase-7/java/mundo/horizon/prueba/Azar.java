package horizon.prueba;

/**
 * El azar de la prueba. Minecraft tira dados sin parar: hacia dónde caminar,
 * cuándo atacar, qué soltar. Para comparar dos corridas, los dados tienen que
 * salir iguales en las dos, así que cada turno empieza con una semilla conocida.
 */
public final class Azar {
    private Azar() { }

    private static Thread hilo;
    private static long estado;

    /** Desde aquí, los dados nuevos que pida este hilo son repetibles. */
    public static void activar() { hilo = Thread.currentThread(); sembrar(1); horizon.juego.Bloques.dado = Azar::sembrar; }
    public static boolean activo() { return Thread.currentThread() == hilo; }
    public static void sembrar(long semilla) { estado = semilla * 0x9E3779B97F4A7C15L; }

    /** SplitMix64. */
    public static long siguiente() {
        long z = estado += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
