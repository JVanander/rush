package horizon.juego;

import net.minecraft.world.entity.Entity;

/** La criatura que mueve Java, para quien calcula cómo se dibuja ({@code horizon.pantalla.Criaturas}). */
public final class Cuerpos {
    private Cuerpos() { }

    /** La que mueve Java o, si está quieta (NoAI) y la lleva Horizon, una copia que dura hasta {@link #soltar}. */
    public static Entity criatura(int id) {
        Entity e = Bloques.nivel.getEntity(id);
        return e != null ? e : Huespedes.traer(id);
    }

    /** Se terminó de mirar: las copias se van sin contarle nada a Horizon. Si se quedaran, lo próximo que corra vería a la criatura como estaba antes. */
    public static void soltar() { if (!Bloques.activo()) Huespedes.olvidar(); }
}
