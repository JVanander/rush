package horizon.prueba;

import horizon.capa.MemoriaRust;
import horizon.capa.Puente;
import horizon.juego.CriaturasRust;
import horizon.juego.SeccionRust;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** El mundo de la prueba: los bloques y las criaturas son de Rust. */
public final class MundoRust {
    private MundoRust() { }

    private static CriaturasRust criaturas;
    static NivelConBloques nivel;

    public static void preparar(int lugares, long posRespuestas, long primera, long tamano, int mudada, int destino) {
        criaturas = new CriaturasRust(lugares, posRespuestas, primera, tamano, mudada, destino);
        nivel = new NivelConBloques(MundoPrueba.registros, SeccionRust::new, criaturas);
    }

    public static void nacer(int lugar, long pos, int id, long semilla) throws Exception {
        Muneco m = new Muneco(nivel, id, semilla);
        Puente.enlazar(m, pos);
        criaturas.poner(lugar, m);
    }

    public static void morir(int lugar) { criaturas.poner(lugar, null); }

    /** Un tick de las criaturas de la lista que dejó Rust. */
    public static void tick(long lista, int n) {
        // Primero se reciben todas: la primera puede preguntar por la última.
        for (int i = 0; i < n; i++) criaturas.recibir(MemoriaRust.leerInt(lista + 4L * i));
        for (int i = 0; i < n; i++) MundoPrueba.tickUno((LivingEntity) criaturas.recibir(MemoriaRust.leerInt(lista + 4L * i)));
    }

    public static int leerBloques() { return Medidas.leerBloques(nivel); }

    /** Busca alrededor de cada criatura de la lista. */
    public static int buscar(long lista, int n) {
        LivingEntity[] todas = new LivingEntity[n];
        for (int i = 0; i < n; i++) todas[i] = (LivingEntity) criaturas.recibir(MemoriaRust.leerInt(lista + 4L * i));
        return Medidas.buscar(nivel, todas);
    }

    /**
     * Pasa por todos los bloques que existen. Rust ya puso el número i de
     * Minecraft en x = i; aquí se comprueba y se escribe el siguiente.
     */
    public static int todosLosBloques(int y) {
        int n = Block.BLOCK_STATE_REGISTRY.size();
        for (int i = 0; i < n; i++) {
            BlockPos p = new BlockPos(i, y, 0);
            BlockState hay = nivel.getBlockState(p), otro = Block.stateById((i + 1) % n);
            if (hay != Block.stateById(i)) throw new IllegalStateException("en " + p + " hay " + hay + " y debía haber " + Block.stateById(i));
            if (nivel.getFluidState(p) != hay.getFluidState()) throw new IllegalStateException("líquido distinto en " + p);
            BlockState antes = nivel.getChunk(i >> 4, 0).getSection(nivel.getSectionIndex(y)).setBlockState(i & 15, y & 15, 0, otro, false);
            if (antes != hay || nivel.getBlockState(p) != otro) throw new IllegalStateException("no se escribió bien " + otro);
        }
        return n;
    }
}
