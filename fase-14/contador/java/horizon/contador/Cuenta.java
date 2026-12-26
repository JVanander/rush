package horizon.contador;

/** Cuántas veces ha corrido cada pedazo de código. Nada más: esto se ejecuta millones de veces, desde el código de los mods. */
public final class Cuenta {
    private Cuenta() { }

    /** Uno por método. Si dos hilos suman a la vez se puede perder una vuelta, y no importa: interesa saber si corrió. */
    public static final int[] VECES = new int[1 << 19];
}
