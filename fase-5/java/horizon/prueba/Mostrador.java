package horizon.prueba;

import horizon.capa.MemoriaRust;
import horizon.capa.Puente;
import horizon.juego.Detalles;
import net.minecraft.world.entity.LivingEntity;

/** El lado de Java del mostrador: las criaturas a las que Rust les presta sus datos. */
public final class Mostrador {
    private Mostrador() { }

    private static LivingEntity[] criaturas;

    public static void preparar(int lugares) {
        Escena.preparar();
        Detalles.preparar(MundoPrueba.registros);
        criaturas = new LivingEntity[lugares];
    }

    /** Una criatura nueva de Rust: su objeto de Java usará siempre el mismo lugar del mostrador. */
    public static void nacer(int lugar, long pos) throws Exception {
        LivingEntity e = (LivingEntity) MundoPrueba.crear(1)[0];
        e.setId(lugar + 1);
        Puente.enlazar(e, pos);
        criaturas[lugar] = e;
    }

    public static void morir(int lugar) { criaturas[lugar] = null; }

    /** Un tick de las criaturas de la lista que dejó Rust en el mostrador: n lugares seguidos. */
    public static void tick(long lista, int n) {
        for (int i = 0; i < n; i++) MundoPrueba.tickUno(criaturas[MemoriaRust.leerInt(lista + 4L * i)]);
    }
}
