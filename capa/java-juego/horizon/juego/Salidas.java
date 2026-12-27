package horizon.juego;

/**
 * Lo que el código de un bloque le hace al mundo de verdad, que está en Rust.
 * Cada método es una función de Rust (mod/rush/src/bloques.rs), y solo se puede
 * llamar mientras Rust espera la respuesta de {@link Bloques}.
 *
 * El azar viaja en los dos sentidos: son 48 bits, y así Java y Rust sacan sus
 * números de la misma fila, en el orden de Minecraft.
 */
final class Salidas {
    private Salidas() { }

    /** Cambia un bloque, con todo lo que eso provoca alrededor. Devuelve el azar, y en el bit 48 si cambió. */
    static native long poner(int x, int y, int z, int estado, int banderas, long azar);
    /** 0 luz de bloques, 1 luz del cielo, 2 la mayor de las dos menos la oscuridad, 3 si ve el cielo, 4 si le llueve. */
    static native int luz(int cual, int x, int y, int z, int menos);
    /** El primer lugar libre encima del terreno en esa columna, o el menor entero si no está cargada. Solo mientras se pinta un mapa. */
    static native int altura(int x, int z);
    static native boolean programar(int x, int y, int z, int estado, String liquido, int demora);
    static native void avisarVecinos(int x, int y, int z, int estado);
    static native void sonar(String cual, int categoria, double x, double y, double z, float volumen, float tono);
    static native boolean evento(int cual, int x, int y, int z, int dato);
    static native void eventoBloque(int x, int y, int z, int estado, int a, int b);
    /** El bloque o el objeto del que son los pedacitos: 0 y null si no son de ninguno. */
    static native void particulas(String cual, int estado, byte[] item, double x, double y, double z, double ex, double ey, double ez, double rapidez, int cuantas);

    // Estas necesitan que Rust pueda tocarlo todo (ver Bloques.todo).
    /** Los datos guardados de ese bloque. Null si son los mismos de la última vez, salvo que sea "nueva" para Java. */
    static native byte[] entidad(int x, int y, int z, boolean nueva);
    static native void guardarEntidad(int x, int y, int z, byte[] datos);
    /** Solo los números que muestra su pantalla, como cuánto falta. Vale durante el turno de esa entidad. */
    static native void numeros(int x, int y, int z, int[] cuales);
    /** Lo mismo que entidad(), pero solo para mirar: no cuenta como que Java ya lo sabe. */
    static native byte[] leerEntidad(int x, int y, int z);
    static native void quitarEntidad(int x, int y, int z);
    static native void soltar(byte[] item, double x, double y, double z, double vx, double vy, double vz, int espera);
    /** Falso si Horizon no conoce esa clase de criatura o de cosa. */
    static native boolean nacer(String cual, double x, double y, double z, byte[] datos);
    static native void experiencia(double x, double y, double z, int cuanta);
    /** Cambia una casilla del jugador que está usando algo. Null la vacía. */
    static native void casilla(int cual, byte[] item);
    static native void comida(int nivel, float saturacion, float cansancio, float vida);
    /** El nivel de experiencia, y cuánto lleva del siguiente, de 0 a 1. */
    static native void nivel(int nivel, float avance);
    /** Ese objeto (o todos los de su grupo) no se puede volver a usar en esos tics. Con 0 ya se puede. */
    static native void espera(String grupo, int tics);
    static native void teletransportar(double x, double y, double z, float giro, float inclinacion);
    /** Dónde vuelve a aparecer: su cama ("x y z giro fijo", o "-") y el comienzo del mundo ("x y z giro"), separados por ";". Deja cargados esos lugares. */
    static native String casa();
    static native void efecto(String cual, int dura, int fuerza, boolean ambiente, boolean seVe, boolean icono);
    static native void quitarEfecto(String cual);
    /** Lo que queda en la mano al terminar de comer o de beber. */
    static native void queda(byte[] item);
    /** Cambió la señal que ese bloque le da a un comparador. */
    static native void avisarComparadores(int x, int y, int z, int estado);
    /** Un texto de Minecraft, en JSON, sobre la barra de ese jugador o en su chat. */
    static native void aviso(long alto, long bajo, String json, boolean sobreLaBarra);
    /** Lo que contesta el comando que está corriendo. "Falla" es por qué no se pudo. */
    static native void contestar(String json, boolean falla);

    /** Dónde está ese jugador (x, y, z, giro, inclinación), o null si no está en este mundo. */
    static native double[] donde(long alto, long bajo);

    // Las criaturas y las cosas del suelo: ver Huespedes. -1 es el jugador que está usando algo, y 0 nadie.
    /** Todos sus datos, o null si ya no está. */
    static native byte[] criatura(int id);
    static native int[] cerca(double x0, double y0, double z0, double x1, double y1, double z1, boolean soloCosas);
    static native void herir(int id, String tipo, float cuanto, int directo, int quien);
    static native void vida(int id, float cuanta);
    static native void empujar(int id, double x, double y, double z);
    /** Si dura 0, se le quita. */
    static native void efectoEn(int id, String cual, int dura, int fuerza, boolean ambiente, boolean seVe, boolean icono);
    /** Cambia solo esos datos, como /data merge. */
    static native void datosDe(int id, byte[] datos);
    static native void desaparecer(int id);
    /** Lo que queda de una cosa del suelo, o null si no queda nada. */
    static native void enElSuelo(int id, byte[] item);
    /** El jugador que está usando algo lanza un proyectil. */
    static native boolean lanzar(String clase, byte[] item, double vx, double vy, double vz);
    /** Lo que hace un efecto en su turno: 0 curar, 1 herir, 2 cansar, 3 alimentar. */
    static native void cambioDeEfecto(int que, String tipo, float a, float b);
}
