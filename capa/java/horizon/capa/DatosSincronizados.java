package horizon.capa;

/**
 * Datos sincronizados: los valores que Minecraft guarda en SynchedEntityData y
 * manda a los clientes cuando cambian. La vida es uno de ellos.
 *
 * No son campos normales. Cada entidad tiene una lista de celdas (DataItem) y
 * getHealth() busca la suya con la llave DATA_HEALTH_ID. El GeneradorCascaron
 * cambia los accesos a DataItem.value para que pasen por aquí:
 *   - celda sin enlazar (pos == 0): se comporta como siempre;
 *   - celda enlazada: el valor vive en Rust, y el campo de Java queda en null.
 */
public final class DatosSincronizados {
    private DatosSincronizados() { }

    public static Object leer(Object valorJava, long pos, int tipo) {
        if (pos == 0) return valorJava;
        return switch (tipo) {
            case 'F' -> MemoriaRust.leerFloat(pos);
            case 'I' -> MemoriaRust.leerInt(pos);
            default -> throw new IllegalStateException("tipo de dato sincronizado sin soporte: " + (char) tipo);
        };
    }

    /** Devuelve lo que debe quedar guardado en el campo de Java. */
    public static Object escribir(Object valor, long pos, int tipo) {
        if (pos == 0) return valor;
        switch (tipo) {
            case 'F' -> MemoriaRust.escribirFloat(pos, (Float) valor);
            case 'I' -> MemoriaRust.escribirInt(pos, (Integer) valor);
            default -> throw new IllegalStateException("tipo de dato sincronizado sin soporte: " + (char) tipo);
        }
        return null;
    }
}
