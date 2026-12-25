package horizon.capa;

import java.util.function.BiConsumer;

/**
 * Objetos ligados: objetos de Java que a veces tienen un dato en Rust.
 *
 * Una pila de ítems nace suelta, pasa por varios inventarios y vuelve a quedar
 * suelta. Mientras está en un inventario compartido, su cantidad vive en la
 * casilla de Rust; el resto del tiempo, en su campo de Java. El
 * GeneradorCascaron cambia los accesos al campo para que pasen por aquí.
 *
 * Cada casilla tiene una versión. Rust la sube cuando cambia el contenido por
 * otro. Si la versión no coincide, este objeto ya no es el que está en la
 * casilla: se comporta como una pila vacía y sus escrituras se ignoran. Así una
 * referencia vieja de Java nunca duplica ni estropea lo que puso Rust.
 */
public final class Ligados {
    private Ligados() { }

    /** Forma de una casilla. Debe coincidir con el struct Casilla de Rust. */
    public static final int OBJETO = 0, CANTIDAD = 4, FICHA = 8, VERSION = 12, REPETIDA = 16, TAMANO = 20;

    /** Lo pone InventarioRust: qué hacer cuando un objeto ligado avisa que cambió por dentro. */
    public static BiConsumer<Object, Long> alCambiar = (o, pos) -> { };

    /** Lo pone InventarioRust: qué hacer cuando un objeto cambia una de sus listas por otra. */
    public static BiConsumer<Object, Object> alCambiarLista = (dueno, lista) -> { };

    public static void listaCambiada(Object dueno, Object lista) { alCambiarLista.accept(dueno, lista); }

    public static int leer(int valorJava, long pos, int version) {
        if (pos == 0) return valorJava;
        return MemoriaRust.leerInt(pos + VERSION) == version ? MemoriaRust.leerInt(pos + CANTIDAD) : 0;
    }

    /** Devuelve lo que debe quedar en el campo de Java. */
    public static int escribir(int valor, long pos, int version) {
        if (pos != 0 && MemoriaRust.leerInt(pos + VERSION) == version) MemoriaRust.escribirInt(pos + CANTIDAD, valor);
        return valor;
    }

    public static void cambio(Object objeto, long pos, int version) {
        if (pos != 0 && MemoriaRust.leerInt(pos + VERSION) == version) alCambiar.accept(objeto, pos);
    }
}
