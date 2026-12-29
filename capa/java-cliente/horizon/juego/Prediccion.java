package horizon.juego;

import com.mojang.authlib.GameProfile;
import horizon.capa.Injertos;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;


/**
 * Lo que el cliente adivina antes de que conteste el servidor.
 *
 * En Minecraft, un clic corre dos veces: primero en el cliente, con su copia del mundo,
 * y después en el servidor, que es el que vale. El cliente necesita saber si el bloque
 * aceptó el clic, porque si no lo aceptó prueba con la otra mano. Sin esto, poner algo
 * en una tabla de cortar lo pone con una mano y lo quita con la otra.
 *
 * Aquí corre ese primer paso: el mismo código del mod, en un mundo aparte que lee los bloques
 * del de Horizon ({@link NivelCliente#prestado}). Lo que cambie en él no llega a ningún lado.
 */
public final class Prediccion {
    private Prediccion() { }

    static NivelCliente nivel; // también lo usa Vista
    private static JugadorCliente jugador;
    static Entidades datos;
    /** Un jugador cualquiera del lado del cliente. */
    static JugadorCliente alguien() { deMentira(); return jugador; }

    /** La conexión de quien juega en este equipo. */
    public static synchronized ClientPacketListener conexion() { return Bloques.nivel == null ? null : deMentira().conexion(); }

    /** Lo arma el hilo del servidor, antes de que alguien pueda hacer clic. */
    public static synchronized void preparar() { nacer(NivelCliente.NADIE, 1); }

    /** Un mundo de cliente nuevo, con su jugador y su conexión, como cada vez que alguien entra a una partida. */
    static synchronized void nacer(GameProfile perfil, int id) {
        Sesion.salir();
        Vista.olvidar();
        nivel = NivelCliente.crear(Bloques.nivel.getServer(), perfil);
        jugador = nivel.jugador(id);
        datos = new Entidades(nivel);
    }

    /** El mundo del cliente, cuando todavía nadie entró a uno. */
    static synchronized NivelCliente deMentira() {
        if (nivel == null) nacer(NivelCliente.NADIE, 1);
        return nivel;
    }

    /**
     * Qué contestaría el mod. "Que" es lo mismo que en {@link Bloques#usar}. "Alrededor" es el
     * cubo de {@link Vista#CUANTOS} bloques que rodea al tocado. Devuelve lo mismo que usar().
     */
    public static synchronized int usar(int que, int x, int y, int z, int[] alrededor, byte[] guarda, byte[] item, byte[] otro, int cara, double hx, double hy, double hz,
                                        boolean adentro, boolean otraMano, double jx, double jy, double jz, float giro, float inclinacion, boolean agachado, String modo, int comida) {
        deMentira();
        Thread.currentThread().setContextClassLoader(Prediccion.class.getClassLoader());
        BlockPos p = new BlockPos(x, y, z);
        Vista.vecinos(p, alrededor);
        BlockState b = nivel.getBlockState(p);
        BlockEntity e = Entidades.nueva(p, b);
        if (e != null) {
            if (guarda != null) Entidades.cargar(e, (CompoundTag) Entidades.leer(guarda), nivel);
            nivel.setBlockEntity(e);
        }
        jugador.estar(jx, jy, jz, giro, inclinacion, agachado, modo, comida);
        InteractionHand mano = otraMano ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        jugador.setItemInHand(mano, datos.item(item));
        jugador.setItemInHand(otraMano ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, datos.item(otro));
        var donde = new BlockHitResult(new Vec3(hx, hy, hz), Direction.from3DDataValue(cara), p, adentro);
        Cliente.mudo().hitResult = donde; // a lo que apunta
        ItemStack s = jugador.getItemInHand(mano);
        int r = Bloques.numero(Cliente.prestado(() -> que == Bloques.OBJETO ? jugador.usar(s, mano) : antes(que, mano, donde, () -> Bloques.probar(nivel, jugador, que, b, s, mano, donde))));
        return jugador.quiereAbrir() ? 1 : jugador.empezoAUsar() ? Bloques.EMPEZAR : r;
    }

    private static final String MODO = "net.minecraft.client.multiplayer.MultiPlayerGameMode", CLIC = "startUseItem";

    /** Lo que los mods meten en ese clic. Lo demás ya lo hace Horizon. */
    private static InteractionResult antes(int que, InteractionHand mano, BlockHitResult donde, java.util.function.Supplier<InteractionResult> eventos) {
        var modo = Cliente.mudo().gameMode;
        if (que == Bloques.EVENTO) return Injertos.envolver(Cliente::mudo, Injertos.CLIENTE, CLIC, () -> {
            InteractionResult r = Injertos.contestar(() -> modo, MODO, "useItemOn", "fabric-", InteractionResult.PASS, jugador, mano, donde);
            return r == InteractionResult.PASS ? eventos.get() : r;
        }, modo, jugador, mano, donde);
        if (que == Bloques.EVENTO_OBJETO) return Injertos.envolver(Cliente::mudo, Injertos.CLIENTE, CLIC, eventos, modo, jugador, mano);
        return eventos.get();
    }

    /** Quien juega tocó una criatura: los mods que escuchan ese clic lo oyen también de este lado. "Datos" es lo que el cliente sabe de ella. */
    public static synchronized int criatura(byte[] datos, int id, boolean otraMano, byte[] item, byte[] otro, double jx, double jy, double jz, float giro, float inclinacion, boolean agachado, String modo, int comida) {
        deMentira();
        Thread.currentThread().setContextClassLoader(Prediccion.class.getClassLoader());
        Entity e = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, nivel.registryAccess(), (CompoundTag) Entidades.leer(datos)), nivel, EntitySpawnReason.LOAD, EntityProcessor.NOP);
        if (e == null) return Bloques.numero(InteractionResult.PASS);
        e.setId(id);
        jugador.estar(jx, jy, jz, giro, inclinacion, agachado, modo, comida);
        InteractionHand mano = otraMano ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        jugador.setItemInHand(mano, Prediccion.datos.item(item));
        jugador.setItemInHand(otraMano ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, Prediccion.datos.item(otro));
        var donde = new EntityHitResult(e);
        Cliente.mudo().hitResult = donde;
        return Bloques.numero(Cliente.prestado(() -> Eventos.<InteractionResult>disparar(Eventos.CRIATURA, InteractionResult.PASS, jugador, nivel, mano, e, donde)));
    }

    /**
     * Qué tan rápido pica quien juega. En Minecraft lo calculan los dos lados, cada uno por su cuenta: el cliente
     * decide cuándo terminó, y el servidor revisa que no sea antes de tiempo. Lo demás, como {@link Toques#velocidad}.
     */
    public static synchronized float velocidad(int x, int y, int z, int estado, float rapidez, byte[] item, double jx, double jy, double jz, float giro, float inclinacion, boolean agachado, String modo, int comida) {
        deMentira();
        Thread.currentThread().setContextClassLoader(Prediccion.class.getClassLoader());
        jugador.estar(jx, jy, jz, giro, inclinacion, agachado, modo, comida);
        jugador.setItemInHand(InteractionHand.MAIN_HAND, datos.item(item));
        return Cliente.prestado(() -> Pica.rapidez(jugador, nivel, new BlockPos(x, y, z), Block.stateById(estado), rapidez));
    }

    static void poner(BlockPos p, BlockState s) {
        var c = nivel.getChunkAt(p);
        c.getBlockEntities().remove(p); // sin avisarle: puede ser una de las que guarda Vista
        c.getSection(nivel.getSectionIndex(p.getY())).setBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15, s, false);
    }

    /** El precio que muestra el yunque: lo calcula quien juega, por su lado. */
    public static byte[] yunque(byte[] a, byte[] b, String nombre, int niveles, boolean creativo) {
        JugadorCliente j = alguien();
        int antes = j.experienceLevel;
        boolean era = j.getAbilities().instabuild;
        j.experienceLevel = niveles;
        j.getAbilities().instabuild = creativo;
        try { return Mesas.cuesta(j, a, b, nombre); } finally { j.experienceLevel = antes; j.getAbilities().instabuild = era; }
    }
}
