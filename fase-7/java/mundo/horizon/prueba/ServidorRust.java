package horizon.prueba;

import horizon.capa.MemoriaRust;
import horizon.capa.Nacimientos;
import horizon.juego.ChunksPropios;
import horizon.juego.CriaturasRust;
import horizon.juego.NivelServidor;
import horizon.juego.SeccionRust;
import horizon.juego.Turnos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

/** El servidor de la prueba, visto desde Rust: los bloques y las criaturas son suyos. */
public final class ServidorRust {
    private ServidorRust() { }

    private static CriaturasRust criaturas;
    static NivelServidor nivel;

    public static void crear() throws Exception { nivel = Escena.crear(SeccionRust::new); }

    /** El hilo que llama hará los turnos (fase 9). */
    public static void adoptar() {
        ((ChunksPropios) nivel.getChunkSource()).adoptar();
        Azar.activar();
    }

    /** Todos los tipos de criatura, en el orden de Minecraft. */
    public static String tipos() {
        StringBuilder sb = new StringBuilder();
        for (var t : BuiltInRegistries.ENTITY_TYPE) sb.append(BuiltInRegistries.ENTITY_TYPE.getKey(t)).append('\n');
        return sb.toString();
    }

    /** Las especies que tienen vida: animales, monstruos, aldeanos... */
    public static String especies() {
        StringBuilder sb = new StringBuilder();
        for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) if (DefaultAttributes.hasSupplier(t) && t != EntityTypes.PLAYER) sb.append(BuiltInRegistries.ENTITY_TYPE.getKey(t)).append('\n');
        return sb.toString();
    }

    public static void conectar(int lugares, long posRespuestas, long primera, long tamano, int mudada, int destino) throws Exception {
        Nacimientos.preparar(lugares, primera, tamano);
        criaturas = new CriaturasRust(lugares, posRespuestas, primera, tamano, mudada, destino);
        nivel.criaturasDeRust(criaturas);
    }

    public static void llegar(String tipo, int id, int edad, double x, double y, double z) { Escena.llegar(nivel, tipo, id, edad, x, y, z); }

    public static void entrar(String quien, int id, double x, double y, double z) { Escena.entrar(nivel, quien, id, x, y, z); }
    public static void jugador(int id, String estado) { Escena.jugador(nivel, id, estado); }
    public static void golpe(int id, String tipo, int quien, boolean conLaMano, double x, double y, double z, int inmune, double cuanto, long hora) {
        Escena.golpe(nivel, id, tipo, quien, conLaMano, x, y, z, inmune, cuanto, hora);
    }
    /** Se llama justo después del turno de esa criatura. */
    public static String despues(int id) { return Escena.despues(nivel, nivel.getEntity(id)); }

    // Lo que sigue solo lo usa el mod nativo, desde la fase 15: ver Turnos.
    public static void encender(boolean anotar) { Turnos.encender(anotar); }
    public static void cargar(int id, byte[] datos) { Turnos.cargar(id, datos); }
    public static String despues(int id, boolean datos) { return Turnos.despues(id, datos); }
    public static void olvidarChunk(int x, int z) { nivel.olvidarChunk(x, z); }
    /** Se abrió otro mundo: Rust ya quitó a todas las criaturas del anterior. */
    public static void olvidarTodo() { Turnos.olvidarTodo(); nivel.olvidarTerreno(); }

    /** Hay un jugador cerca, aunque Java no lo vea (fase 8). */
    public static void acompañar(int id) { Escena.acompañar(nivel, id); }

    public static void nacer(String tipo, int semilla, double x, double y, double z) { Escena.nacer(nivel, tipo, semilla, x, y, z); }

    /**
     * Un tick. Rust dejó tres listas de números, una después de otra: las
     * criaturas que movió, los bloques que cambió y las criaturas con turno.
     */
    public static void tick(long lista, int movidas, int bloques, int turnos, long hora) {
        nivel.empezarTick(hora);
        long p = lista;
        for (int i = 0; i < movidas; i++, p += 4) criaturas.recibir(MemoriaRust.leerInt(p));
        for (int i = 0; i < bloques; i++, p += 20) {
            BlockPos b = new BlockPos(MemoriaRust.leerInt(p), MemoriaRust.leerInt(p + 4), MemoriaRust.leerInt(p + 8));
            nivel.cambioBloque(b, SeccionRust.deRust(MemoriaRust.leerInt(p + 12)), SeccionRust.deRust(MemoriaRust.leerInt(p + 16)));
        }
        // Se buscan todas antes de empezar: si una muere, su lugar en la lista ya no diría quién era.
        Entity[] todas = new Entity[turnos];
        for (int i = 0; i < turnos; i++, p += 4) todas[i] = criaturas.recibir(MemoriaRust.leerInt(p));
        for (Entity e : todas) Escena.turno(nivel, e, hora);
    }

    /** Rust la quita del mundo. */
    public static void quitar(int id) { Turnos.quitar(nivel, id); }

    /** Lo que Java recuerda del terreno, con el formato del guion. */
    public static String alturas(int lado) {
        StringBuilder sb = new StringBuilder();
        for (int x = -lado; x <= lado; x++) for (int z = -lado; z <= lado; z++) {
            sb.append("alturas ").append(x).append(' ').append(z);
            for (int a : nivel.alturas(x, z)) sb.append(' ').append(a);
            sb.append('\n');
        }
        return sb.toString();
    }

    public static int ocupados() { return Nacimientos.ocupados(); }
}
