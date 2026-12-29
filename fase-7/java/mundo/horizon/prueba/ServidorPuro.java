package horizon.prueba;

import horizon.juego.NivelServidor;
import horizon.juego.Turnos;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

import net.minecraft.world.phys.Vec3;

import java.io.BufferedReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.StringTokenizer;

/**
 * El árbitro: repite en Minecraft puro todo lo que pasó en la corrida con Rust,
 * y comprueba que cada número sea idéntico. Los bloques están en las secciones de
 * Mojang y las criaturas las guarda el gestor de Mojang.
 *
 * Corre en su propio proceso (ver Arbitro), sin Rust.
 */
public final class ServidorPuro {
    private ServidorPuro() { }

    static NivelServidor nivel;

    static void crear() throws Exception { nivel = Escena.crear((f, x, y, z) -> new LevelChunkSection(f)); }

    static BlockState ponerBloque(BlockPos p, BlockState b) {
        return nivel.getChunkAt(p).getSection(nivel.getSectionIndex(p.getY())).setBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15, b, false);
    }

    /** El terreno de Rust ya estaba puesto cuando Java lo vio por primera vez. */
    static void terrenoListo(Iterable<BlockPos> puestos) {
        for (BlockPos p : puestos) {
            var c = nivel.getChunkAt(p);
            for (var t : c.getHeightmaps()) t.getValue().update(p.getX() & 15, p.getY(), p.getZ() & 15, nivel.getBlockState(p));
        }
    }

    private record Cambio(BlockPos p, BlockState b) { }

    /** Cambiar un bloque sin efectos sobre los vecinos, como lo hace Rust. */
    private static final int CALLADO = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;

    private static double[] costos; // lo que tardó cada turno, en nanosegundos, si se está midiendo

    /** Repite el guion sin comparar nada y dice cuánto tarda el turno de una criatura. */
    public static void medir(String archivo) throws Exception {
        costos = new double[0];
        repetir(archivo);
        double[] v = Arrays.copyOfRange(costos, costos.length / 2, costos.length); // antes, Java todavía se está optimizando
        Arrays.sort(v);
        System.out.printf(java.util.Locale.ROOT, "medición: turno en Minecraft puro %.1f%n", v[v.length / 2] / 1000);
    }

    public static void repetir(String archivo) throws Exception {
        crear();
        long tick = 0, comparados = 0, barajados = 0;
        List<BlockPos> terreno = new ArrayList<>();
        List<Cambio> cambios = new ArrayList<>();
        try (BufferedReader r = Files.newBufferedReader(Path.of(archivo))) {
            for (String linea; (linea = r.readLine()) != null; ) {
                StringTokenizer t = new StringTokenizer(linea);
                switch (t.nextToken()) {
                    case "bloque" -> {
                        BlockPos p = lugar(t);
                        BlockState b = Block.stateById(entero(t));
                        if (terreno != null) { ponerBloque(p, b); terreno.add(p); } else cambios.add(new Cambio(p, b));
                    }
                    case "listo" -> { terrenoListo(terreno); terreno = null; }
                    case "nace" -> Escena.nacer(nivel, t.nextToken(), entero(t), decimal(t), decimal(t), decimal(t));
                    // Lo que sigue solo lo usa Horizon, desde la fase 8.
                    case "llega" -> Escena.llegar(nivel, t.nextToken(), entero(t), entero(t), decimal(t), decimal(t), decimal(t));
                    case "presta" -> prestar(nivel.getEntity(entero(t)), t);
                    case "acompaña" -> Escena.acompañar(nivel, entero(t));
                    case "entra" -> Escena.entrar(nivel, t.nextToken(), entero(t), decimal(t), decimal(t), decimal(t));
                    case "jugador" -> Escena.jugador(nivel, entero(t), t.nextToken("").strip());
                    case "golpe" -> Escena.golpe(nivel, entero(t), t.nextToken(), entero(t), entero(t) == 1, decimal(t), decimal(t), decimal(t), entero(t), decimal(t), entero(t));
                    // Cuántas líneas siguen: los sonidos del turno, y si algo la hirió.
                    case "despues" -> {
                        int id = entero(t), lineas = entero(t);
                        String debe = t.hasMoreTokens() ? Turnos.despues(id, entero(t) == 1) : Escena.despues(nivel, nivel.getEntity(id));
                        StringBuilder hay = new StringBuilder();
                        for (int i = lineas; i > 0; i--) hay.append(r.readLine()).append('\n');
                        if (!debe.contentEquals(hay)) {
                            if (!Turnos.efectosEnOrden(debe).equals(Turnos.efectosEnOrden(hay.toString()))) throw new IllegalStateException("tick " + tick + "\n  Minecraft: " + debe + "\n  con Rust:  " + hay);
                            barajados++;
                        }
                        comparados += debe.lines().count();
                    }
                    // Y esto, desde la fase 15, donde el turno puede ser de cualquier especie.
                    case "completo" -> Turnos.encenderPuro();
                    case "ambiente" -> nivel.ambiente(t.nextToken("").strip());
                    case "carga" -> Turnos.cargar(entero(t), HexFormat.of().parseHex(t.nextToken()));
                    case "supo" -> Turnos.supo(t.nextToken("").strip());
                    case "hora" -> tick = entero(t) - 1;
                    case "quita" -> Turnos.quitar(nivel, entero(t));
                    case "muda" -> nivel.getEntity(entero(t)).setPos(decimal(t), decimal(t), decimal(t));
                    case "empuja" -> nivel.getEntity(entero(t)).setDeltaMovement(decimal(t), decimal(t), decimal(t));
                    case "vida" -> ((LivingEntity) nivel.getEntity(entero(t))).setHealth((float) decimal(t));
                    case "tick" -> {
                        int turnos = t.countTokens();
                        long antes = System.nanoTime();
                        nivel.empezarTick(++tick);
                        // Con el código de Mojang, para que también compruebe nuestro NivelServidor.cambioBloque.
                        for (Cambio c : cambios) nivel.setBlock(c.p, c.b, CALLADO);
                        cambios.clear();
                        List<Entity> todas = new ArrayList<>();
                        while (t.hasMoreTokens()) todas.add(nivel.getEntity(entero(t)));
                        for (Entity e : todas) Escena.turno(nivel, e, tick);
                        if (costos != null) {
                            costos = Arrays.copyOf(costos, costos.length + 1);
                            costos[costos.length - 1] = (double) (System.nanoTime() - antes) / turnos;
                        }
                    }
                    case "criaturas" -> {
                        List<Integer> debe = new ArrayList<>(), hay = new ArrayList<>();
                        nivel.getAllEntities().forEach(e -> debe.add(e.getId()));
                        while (t.hasMoreTokens()) hay.add(entero(t));
                        if (!debe.equals(hay)) throw new IllegalStateException("tick " + tick + ": no son las mismas criaturas\n  Minecraft: " + nombres(debe) + "\n  con Rust:  " + nombres(hay));
                    }
                    case "criatura" -> {
                        Entity e = nivel.getEntity(entero(t));
                        double[] debe = datos(e), hay = new double[debe.length];
                        for (int i = 0; i < hay.length; i++) hay[i] = decimal(t);
                        // Bit a bit: ni siquiera se perdona la última cifra.
                        if (!Arrays.equals(debe, hay)) throw new IllegalStateException("tick " + tick + ", " + e
                                + "\n  Minecraft: " + Arrays.toString(debe) + "\n  con Rust:  " + Arrays.toString(hay));
                        comparados += hay.length;
                    }
                    case "hay" -> {
                        BlockPos p = lugar(t);
                        BlockState debe = nivel.getBlockState(p), hay = Block.stateById(entero(t));
                        if (debe != hay) throw new IllegalStateException("tick " + tick + ", " + p + ": Minecraft tiene " + debe + " y Rust " + hay);
                        comparados++;
                    }
                    case "alturas" -> {
                        int x = entero(t), z = entero(t);
                        for (int debe : nivel.alturas(x, z)) {
                            int hay = entero(t);
                            if (debe != hay) throw new IllegalStateException("la altura del terreno en " + x + ", " + z + " es " + debe + " y con Rust quedó en " + hay);
                            comparados++;
                        }
                    }
                    default -> throw new IllegalArgumentException(linea);
                }
            }
        }
        if (costos == null) System.out.println("ARBITRO " + tick + " ticks, " + comparados + " números iguales a los de Minecraft puro"
                + (barajados == 0 ? "" : " (" + barajados + " veces, los mismos efectos en otro orden)"));
    }

    private static String nombres(List<Integer> ids) {
        StringBuilder s = new StringBuilder();
        for (int i : ids) s.append(i).append(nivel.getEntity(i) == null ? "(no existe)" : "").append(' ');
        return s.toString();
    }

    /** Lo contrario de 'datos', salvo la caja: esa la calcula Minecraft al mover la criatura. */
    private static void prestar(Entity e, StringTokenizer t) {
        double[] d = new double[24];
        for (int i = 0; i < d.length; i++) d[i] = decimal(t);
        if (e instanceof LivingEntity l) {
            l.setHealth((float) d[0]);
            l.hurtTime = (int) d[1];
            l.deathTime = (int) d[2];
            l.yHeadRot = (float) d[9];
            l.yBodyRot = (float) d[10];
        }
        e.tickCount = (int) d[3];
        e.fallDistance = d[4];
        e.setOnGround(d[5] != 0);
        e.setRemainingFireTicks((int) d[6]);
        e.setYRot((float) d[7]);
        e.setXRot((float) d[8]);
        if (e instanceof AgeableMob a) a.setAge((int) d[11]);
        if (!e.position().equals(new Vec3(d[12], d[13], d[14]))) e.setPos(d[12], d[13], d[14]);
        e.setDeltaMovement(d[15], d[16], d[17]);
    }

    /** La edad con la que Horizon marca a un bebé que nunca crece, como el del zombi. Minecraft solo guarda que lo es. */
    private static final int BEBE_SIEMPRE = Integer.MIN_VALUE / 2;

    /** En el mismo orden en que los escribe Rust. */
    static double[] datos(Entity e) {
        var p = e.position(); var v = e.getDeltaMovement(); var c = e.getBoundingBox();
        LivingEntity l = e instanceof LivingEntity x ? x : null;
        return new double[]{l == null ? 0 : l.getHealth(), l == null ? 0 : l.hurtTime, l == null ? 0 : l.deathTime, e.tickCount, e.fallDistance, e.onGround() ? 1 : 0,
                e.getRemainingFireTicks(), e.getYRot(), e.getXRot(), l == null ? 0 : l.yHeadRot, l == null ? 0 : l.yBodyRot,
                e instanceof AgeableMob a ? a.getAge() : l != null && l.isBaby() ? BEBE_SIEMPRE : 0,
                p.x, p.y, p.z, v.x, v.y, v.z, c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ};
    }

    private static BlockPos lugar(StringTokenizer t) { return new BlockPos(entero(t), entero(t), entero(t)); }
    private static int entero(StringTokenizer t) { return Integer.parseInt(t.nextToken()); }
    private static double decimal(StringTokenizer t) { return Double.longBitsToDouble(Long.parseUnsignedLong(t.nextToken(), 16)); }
}
