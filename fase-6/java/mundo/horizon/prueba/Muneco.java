package horizon.prueba;

import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * Una criatura con el tick() completo de LivingEntity y nada más: cae, choca,
 * nada, se pega a la miel y empuja a las demás. No tiene inteligencia, porque
 * la de los animales y monstruos exige un ServerLevel.
 */
public final class Muneco extends LivingEntity {
    public Muneco(Level nivel, int id, long semilla) {
        super(EntityTypes.ZOMBIE, nivel); // solo por el tamaño y los atributos
        setId(id);
        random.setSeed(semilla);          // para que dos corridas sean iguales
        setYRot(0);
        setYHeadRot(0);
        setYBodyRot(0);
    }

    @Override public HumanoidArm getMainArm() { return HumanoidArm.RIGHT; }
}
