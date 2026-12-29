package horizon.juego;

import net.minecraft.world.entity.Entity;

/** La criatura que mueve Java, para quien calcula cómo se dibuja ({@code horizon.pantalla.Criaturas}). */
public final class Cuerpos {
    private Cuerpos() { }

    public static Entity criatura(int id) { return Bloques.nivel.getEntity(id); }
}
