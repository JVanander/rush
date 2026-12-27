package horizon.juego;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Lo que un bloque hace del lado del cliente, solo para que se vea y se oiga: el vapor de
 * una olla, el chisporroteo de una sartén. En Minecraft eso no pasa por el servidor.
 *
 * Corre en el mismo mundo de mentira que {@link Prediccion}, donde solo están el bloque y
 * sus vecinos. Los sonidos y las partículas quedan anotados, y Horizon los reproduce.
 */
public final class Vista {
    private Vista() { }

    /** El cubo que manda Horizon: un bloque a cada lado, uno arriba y dos abajo. Primero x, después y, después z. */
    static final int LADO = 3, ALTO = 4, CUANTOS = LADO * ALTO * LADO;

    /** Las entidades de bloque, que recuerdan entre un tic y otro cosas que no se guardan. */
    private static final Long2ObjectOpenHashMap<BlockEntity> copias = new Long2ObjectOpenHashMap<>();
    private static ByteArrayOutputStream bytes;
    private static DataOutputStream apunte; // null si nadie está anotando
    private static BlockPos centro = BlockPos.ZERO;
    private static int[] luces; // por cada bloque del cubo: la de bloques, y la del cielo 16 bits más arriba
    static long hora;

    /** Hay que volver a contar los datos del bloque: aquí no están. */
    @SuppressWarnings("serial")
    public static final class SinDatos extends RuntimeException { SinDatos() { super(null, null, false, false); } }
    /** Lo que se contesta en ese caso. */
    public static final byte[] FALTAN = {-1};

    /** Dónde está parado y hacia dónde mira quien juega en este equipo. Hay que tener el candado de Prediccion. */
    public static void mirando(double x, double y, double z, float giro, float inclinacion) { Prediccion.alguien().mirar(x, y, z, giro, inclinacion, false); }

    static void olvidar() { synchronized (Prediccion.class) { copias.clear(); } }

    /** Pone el bloque y sus vecinos en el mundo del cliente. */
    static void vecinos(BlockPos p, int[] cubo) {
        int i = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -2; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) Prediccion.poner(p.offset(dx, dy, dz), Block.stateById(cubo[i++]));
    }

    /**
     * El bloque como lo ve el cliente, con su entidad si tiene. Hay que tener el candado de Prediccion.
     *
     * @param datos  lo que guarda el bloque
     * @param nuevos si cambiaron desde la última vez
     */
    public static BlockEntity preparar(int x, int y, int z, int[] cubo, int[] luces, byte[] datos, boolean nuevos, long hora) {
        NivelCliente nivel = Prediccion.nivel;
        Thread.currentThread().setContextClassLoader(Vista.class.getClassLoader());
        BlockPos p = new BlockPos(x, y, z);
        Vista.hora = hora;
        Vista.luces = luces;
        centro = p;
        vecinos(p, cubo);
        BlockState b = nivel.getBlockState(p);
        if (!(b.getBlock() instanceof EntityBlock)) return null;
        BlockEntity e = copias.get(p.asLong());
        if (e == null || !e.getType().isValid(b)) {
            if (!nuevos) throw new SinDatos();
            if (copias.size() > 4096) copias.clear(); // quedaron de lugares que ya no se ven
            if ((e = Entidades.nueva(p, b)) == null) return null;
            copias.put(p.asLong(), e);
        }
        e.setLevel(nivel);
        if (e.getBlockState() != b) e.setBlockState(b);
        if (nuevos && datos != null) Entidades.cargar(e, (CompoundTag) Entidades.leer(datos), nivel);
        nivel.getChunkAt(p).getBlockEntities().put(p, e);
        return e;
    }

    /**
     * Un tic del bloque en el cliente. Devuelve lo que sonó y lo que voló, o null si nada.
     *
     * @param adorno si es uno de esos momentos al azar en que Minecraft deja que un bloque eche humo o suene
     *               (Block.animateTick); si no, es el turno de su entidad
     */
    public static byte[] animar(int x, int y, int z, int[] cubo, byte[] datos, boolean nuevos, long hora, long azar, boolean adorno,
                                double jx, double jy, double jz, float giro, float inclinacion) throws IOException {
        synchronized (Prediccion.class) {
            if (Prediccion.nivel == null) return null;
            mirando(jx, jy, jz, giro, inclinacion);
            BlockEntity e;
            try { e = preparar(x, y, z, cubo, null, datos, nuevos, hora); } catch (SinDatos s) { return FALTAN; }
            BlockState b = Prediccion.nivel.getBlockState(centro);
            apunte = new DataOutputStream(bytes = new ByteArrayOutputStream());
            try {
                if (adorno) b.getBlock().animateTick(b, Prediccion.nivel, centro, RandomSource.create(azar));
                else if (e != null) avanzar(e, b);
                return bytes.size() == 0 ? null : bytes.toByteArray();
            } finally { apunte = null; }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> void avanzar(T e, BlockState b) {
        BlockEntityTicker<T> t = b.getTicker(Prediccion.nivel, (BlockEntityType<T>) e.getType());
        if (t != null) t.tick(Prediccion.nivel, centro, b, e);
    }

    /** ¿Tiene un turno del lado del cliente? */
    static boolean tieneTurno(Block b) {
        for (BlockState s : b.getStateDefinition().getPossibleStates()) {
            BlockEntity e = Entidades.nueva(BlockPos.ZERO, s);
            if (e != null && s.getTicker(Prediccion.deMentira(), e.getType()) != null) return true;
        }
        return false;
    }

    // ---- Los objetos, del lado del cliente ----

    /** Todo lo que toca el mundo del cliente se turna con esto: Horizon dibuja y juega en hilos distintos. */
    public static final Object CANDADO = Prediccion.class;
    public static net.minecraft.world.level.Level mundo() { return Prediccion.deMentira(); }
    public static ItemStack leerItem(byte[] b) { Prediccion.deMentira(); return Prediccion.datos.item(b); }

    /** Cuántos tics se tarda en usar ese objeto. No depende de quién. */
    public static int cuantoDura(byte[] item) {
        synchronized (CANDADO) { ItemStack s = leerItem(item); return s.getUseDuration(Prediccion.alguien()); }
    }

    /** Un jugador que está usando ese objeto, o ninguno si no le quedan tics. */
    public static net.minecraft.client.player.LocalPlayer usando(ItemStack s, int quedan) {
        JugadorCliente j = Prediccion.alguien();
        j.stopUsingItem();
        j.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s);
        if (quedan > 0) j.usando(net.minecraft.world.InteractionHand.MAIN_HAND, quedan);
        return j;
    }

    /** Un tic más usándolo, para lo que se ve y se oye. Contesta como {@link #animar}. */
    public static byte[] usoTic(byte[] item, boolean otra, int quedan, double x, double y, double z, float giro, float inclinacion, long hora) {
        synchronized (CANDADO) {
            ItemStack s = leerItem(item);
            JugadorCliente j = Prediccion.alguien();
            var mano = otra ? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND;
            Vista.hora = hora;
            j.mirar(x, y, z, giro, inclinacion, false);
            j.setItemInHand(mano, s);
            j.usando(mano, quedan);
            apunte = new DataOutputStream(bytes = new ByteArrayOutputStream());
            try {
                s.onUseTick(Prediccion.nivel, j, quedan);
                return bytes.size() == 0 ? null : bytes.toByteArray();
            } finally { apunte = null; j.stopUsingItem(); }
        }
    }

    private static final Map<String, net.minecraft.world.item.crafting.CraftingRecipe> recetas = new HashMap<>();

    /**
     * Una receta de la mesa de trabajo que el mod resuelve con código, no con una lista de ingredientes.
     *
     * @param que      0: ¿sirve lo que hay en la mesa? (contesta algo o null); 1: qué sale; 2: qué queda en cada casilla
     * @param casillas los objetos de la mesa, uno tras otro: cuántos bytes ocupa y sus datos
     */
    public static byte[] receta(int que, String json, int ancho, int alto, byte[] casillas) throws IOException {
        synchronized (CANDADO) {
            var r = recetas.computeIfAbsent(json, j -> (net.minecraft.world.item.crafting.CraftingRecipe) net.minecraft.world.item.crafting.Recipe.DIRECT_CODEC
                    .parse(mundo().registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), com.google.gson.JsonParser.parseString(j)).getOrThrow());
            var hay = new java.util.ArrayList<ItemStack>();
            var in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(casillas));
            for (int i = 0; i < ancho * alto; i++) { byte[] b = in.readNBytes(in.readInt()); hay.add(b.length == 0 ? ItemStack.EMPTY : leerItem(b)); }
            var mesa = net.minecraft.world.item.crafting.CraftingInput.ofPositioned(ancho, alto, hay); // sin las filas y columnas vacías
            if (!r.matches(mesa.input(), mundo())) return null;
            if (que == 0) return new byte[]{1};
            if (que == 1) { ItemStack s = r.assemble(mesa.input()); return s.isEmpty() ? null : Prediccion.datos.item(s); }
            var quedan = r.getRemainingItems(mesa.input());
            var todas = net.minecraft.core.NonNullList.withSize(ancho * alto, ItemStack.EMPTY);
            for (int y = 0; y < mesa.input().height(); y++) for (int x = 0; x < mesa.input().width(); x++) todas.set(x + mesa.left() + (y + mesa.top()) * ancho, quedan.get(x + y * mesa.input().width()));
            var out = new ByteArrayOutputStream();
            var d = new DataOutputStream(out);
            for (ItemStack s : todas) { byte[] b = s.isEmpty() ? new byte[0] : Prediccion.datos.item(s); d.writeInt(b.length); d.write(b); }
            return out.toByteArray();
        }
    }

    /** ¿Puede comer? Los efectos van separados por espacios. Lo cambian los mods que dejan comer sin hambre. */
    public static boolean puedeComer(String efectos, boolean siempre) {
        synchronized (CANDADO) {
            JugadorCliente j = Prediccion.alguien();
            j.removeAllEffects();
            j.getFoodData().setFoodLevel(20);
            for (String e : efectos.split(" ")) BuiltInRegistries.MOB_EFFECT.get(net.minecraft.resources.Identifier.parse(e)).ifPresent(k -> j.addEffect(new net.minecraft.world.effect.MobEffectInstance(k, 100)));
            return j.canEat(siempre);
        }
    }

    /** Un objeto como lo entiende Horizon, o null si no hay nada. */
    public static byte[] item(ItemStack s) { return Prediccion.datos.item(s); }

    /** Para ver si algo cambia con la hora. */
    public static void reloj(long h) { hora = h; }

    /** La luz que dijo Horizon. Lejos del bloque, la de él. */
    static int luz(LightLayer capa, BlockPos p) {
        if (luces == null) return capa == LightLayer.SKY ? 15 : 0;
        int dx = p.getX() - centro.getX() + 1, dy = p.getY() - centro.getY() + 2, dz = p.getZ() - centro.getZ() + 1;
        boolean cerca = dx >= 0 && dx < LADO && dy >= 0 && dy < ALTO && dz >= 0 && dz < LADO;
        int l = luces[cerca ? (dx * ALTO + dy) * LADO + dz : (ALTO + 2) * LADO + 1];
        return capa == LightLayer.SKY ? l >> 16 : l & 0xffff;
    }

    // ---- Lo que hace el bloque (llega desde NivelCliente) ----

    /** Corre eso anotando lo que suene y vuele. Devuelve la nota, o null si no hubo nada. */
    static byte[] anotando(Runnable que) {
        DataOutputStream antes = apunte;
        var nota = new ByteArrayOutputStream();
        apunte = new DataOutputStream(nota);
        try { que.run(); } finally { apunte = antes; }
        return nota.size() == 0 ? null : nota.toByteArray();
    }

    static void sonar(SoundEvent cual, SoundSource de, double x, double y, double z, float volumen, float tono) {
        if (apunte == null) return;
        try {
            apunte.writeByte(1);
            apunte.writeUTF(cual.location().toString());
            apunte.writeByte(de.ordinal());
            tres(x, y, z);
            apunte.writeFloat(volumen);
            apunte.writeFloat(tono);
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    static void particula(ParticleOptions t, double x, double y, double z, double vx, double vy, double vz) {
        if (apunte == null) return;
        try {
            apunte.writeByte(2);
            apunte.writeUTF(BuiltInRegistries.PARTICLE_TYPE.getKey(t.getType()).toString());
            apunte.writeInt(t instanceof BlockParticleOption b ? Block.getId(b.getState()) : 0);
            byte[] item = Bloques.pedacitos(t);
            apunte.writeInt(item == null ? 0 : item.length);
            if (item != null) apunte.write(item);
            for (float f : color(t)) apunte.writeFloat(f);
            tres(x, y, z);
            tres(vx, vy, vz);
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    /** Rojo, verde, azul, opacidad y tamaño, en las que se pueden teñir. */
    static float[] color(ParticleOptions t) {
        if (t instanceof DustParticleOptions d) return new float[]{d.getColor().x, d.getColor().y, d.getColor().z, 1, d.getScale()};
        if (t instanceof ColorParticleOption c) return new float[]{c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha(), 1};
        return new float[]{1, 1, 1, 1, 1};
    }

    private static void tres(double x, double y, double z) throws IOException { apunte.writeDouble(x); apunte.writeDouble(y); apunte.writeDouble(z); }
}
