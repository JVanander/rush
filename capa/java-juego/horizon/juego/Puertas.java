package horizon.juego;

import horizon.capa.Injertos;

/**
 * Cómo cierran las puertas los aldeanos y los animales que las usan. Lo hace Horizon; aquí solo se pregunta,
 * una vez, qué cambiarían los mods de dos decisiones de InteractWithDoor.
 */
final class Puertas {
    private Puertas() { }

    /** Van en el mismo número que Mesas.cuales(). */
    static final int APUNTA_SIEMPRE = 32, AL_REVES = 64;

    private static final String CLASE = "net.minecraft.world.entity.ai.behavior.InteractWithDoor", PASO = "lambda$create$2";

    static int cuales() {
        // La segunda vez que mira si una puerta está abierta es la del paso siguiente.
        boolean apunta = !Injertos.trasLlamada(CLASE, PASO, "isOpen", 1, true);
        // Si el punto del camino es el mismo que el de la vez anterior.
        boolean alReves = !Injertos.trasLlamada(CLASE, PASO, "equals", 0, true);
        return (apunta ? APUNTA_SIEMPRE : 0) | (alReves ? AL_REVES : 0);
    }
}
