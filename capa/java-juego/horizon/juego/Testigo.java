package horizon.juego;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Anota lo que pasa cada vez que Horizon entra a un bloque: cómo estaba todo
 * alrededor, qué se pidió y cómo quedó. Con eso, {@link Repetidor} hace lo mismo
 * en Minecraft puro y compara.
 *
 * También es el paso por donde los bloques hablan con {@link Salidas}: en
 * Minecraft puro no hay Horizon, así que ahí solo se anota.
 */
final class Testigo {
    private Testigo() { }

    /** Hasta dónde mira alrededor del bloque, para cada lado. */
    static final int RADIO = 4;
    static boolean puro; // corre sin Horizon: el mundo es el de Minecraft
    private static PrintWriter guion;
    /** Lo que se hizo en esta entrada, aparte de cambiar bloques: cosas soltadas, sonidos, tics. */
    static final List<String> hechos = new ArrayList<>();
    private static final Set<String> luces = new HashSet<>();
    /** En Minecraft puro, la luz que había en Horizon. */
    static final Map<String, Integer> luz = new java.util.HashMap<>();
    private static BlockPos centro;

    static {
        String ruta = System.getenv("RUSH_GUION_BLOQUES");
        if (ruta != null) try { guion = new PrintWriter(Files.newBufferedWriter(Path.of(ruta))); } catch (IOException e) { throw new IllegalStateException(e); }
    }

    static boolean anota() { return guion != null; }

    /** Los bloques de los mods, en el orden de sus números. Un mod puede agregarlos en otro orden cada vez que arranca, y el guion solo dice números. */
    static void orden() {
        if (!anota()) return;
        Set<String> l = new java.util.LinkedHashSet<>();
        for (BlockState s : Block.BLOCK_STATE_REGISTRY) {
            var id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
            if (!id.getNamespace().equals("minecraft")) l.add(id.toString());
        }
        guion.println("orden " + String.join(" ", l));
    }

    static void nuestro(String id) { if (anota()) guion.println("nuestro " + id); }

    /** Todo lo que hay en la caja, en orden, con los repetidos juntos. */
    static String caja(NivelServidor n, BlockPos c) {
        StringBuilder sb = new StringBuilder();
        int antes = -1, veces = 0;
        for (BlockPos p : lugares(c)) {
            int b = Block.getId(n.getBlockState(p));
            if (b == antes) { veces++; continue; }
            if (veces > 0) sb.append(' ').append(antes).append('*').append(veces);
            antes = b;
            veces = 1;
        }
        return sb.append(' ').append(antes).append('*').append(veces).toString();
    }

    static Iterable<BlockPos> lugares(BlockPos c) { return BlockPos.betweenClosed(c.offset(-RADIO, -RADIO, -RADIO), c.offset(RADIO, RADIO, RADIO)); }

    static void antes(NivelServidor n, Entidades en, BlockPos p, String orden, JugadorRust j, long hora, long azar) {
        if (guion == null) return;
        centro = p;
        hechos.clear();
        luces.clear();
        guion.println("entra " + hora + ' ' + azar + ' ' + p.getX() + ' ' + p.getY() + ' ' + p.getZ() + ' ' + orden);
        if (j != null) jugador(en, j);
        mundo(n, en);
        if (p.equals(BlockPos.ZERO)) mirando = Thread.currentThread();
    }

    static void despues(NivelServidor n, Entidades en, JugadorRust j, long resultado) {
        if (guion == null) return;
        mirando = null;
        for (String l : luces) guion.println(l);
        guion.println("sale " + (resultado >>> 48) + ' ' + (resultado & (1L << 48) - 1));
        if (j != null) jugador(en, j);
        mundo(n, en);
        for (String h : hechos) guion.println("hizo " + h);
        guion.println("fin");
        guion.flush();
    }

    private static void mundo(NivelServidor n, Entidades en) {
        guion.println("caja" + caja(n, centro));
        for (BlockPos p : lugares(centro)) {
            BlockState s = n.getBlockState(p);
            if (!seCompara(s)) continue;
            // Si Java todavía no pudo entregar sus datos, los que valen son los suyos.
            byte[] d = en.sinEntregar(p) ? en.datos(en.en(p, s)) : Salidas.leerEntidad(p.getX(), p.getY(), p.getZ());
            if (d != null) guion.println("entidad " + p.getX() + ' ' + p.getY() + ' ' + p.getZ() + ' ' + HexFormat.of().formatHex(d));
            int abren = Contador.leer(en.conocida(p));
            if (abren != 0) guion.println("abren " + p.getX() + ' ' + p.getY() + ' ' + p.getZ() + ' ' + abren);
        }
        for (JugadorRust j : JugadorRust.mirando()) if (j.mira.distChessboard(centro) <= RADIO)
            guion.println("mira " + j.mira.getX() + ' ' + j.mira.getY() + ' ' + j.mira.getZ() + ' ' + j.getUUID() + ' ' + j.getX() + ' ' + j.getY() + ' ' + j.getZ());
    }

    /** ¿Guarda algo que deba quedar igual? En los bloques de comandos, Horizon anota por su cuenta lo que contestó el último. */
    static boolean seCompara(BlockState s) { return s.hasBlockEntity() && !(s.getBlock() instanceof CommandBlock); }

    private static void jugador(Entidades en, JugadorRust j) {
        guion.println("jugador " + j.anotar());
        for (int i = 0; i < JugadorRust.CASILLAS; i++) {
            ItemStack s = j.getInventory().getItem(i);
            if (!s.isEmpty()) guion.println("casilla " + i + ' ' + HexFormat.of().formatHex(en.item(s)));
        }
    }

    // ---- Lo que los bloques le piden a Horizon ----

    private static boolean atento() { return guion != null || Turnos.anota; }
    private static void hizo(String que) { if (atento() || puro) hechos.add(que); }

    static void pone(BlockPos p, int estado) { hizo("pone " + p.getX() + ' ' + p.getY() + ' ' + p.getZ() + ' ' + estado); }

    // El turno de una criatura no va en el guion de los bloques: lo escribe Rust en el suyo (ver Turnos).
    static void empiezaTurno() { if (Turnos.anota) { hechos.clear(); luces.clear(); } }

    /** Agrega lo que hizo, y lo que Java le preguntó a Horizon mientras tanto. */
    static String terminaTurno(StringBuilder sb, boolean conLoQueSupo) {
        if (!Turnos.anota) return sb.toString();
        for (String h : hechos) sb.append("hizo ").append(h).append('\n');
        if (conLoQueSupo) for (String l : luces) sb.append("supo ").append(l).append('\n');
        return sb.toString();
    }

    /** En medio de una entrada pasa otra cosa que no es suya, como un golpe: lo de una no se mezcla con lo de la otra. */
    record Aparte(List<String> hechos, Set<String> luces) { }
    static Aparte aparte() { var a = new Aparte(List.copyOf(hechos), Set.copyOf(luces)); hechos.clear(); luces.clear(); return a; }
    static void volver(Aparte a) { hechos.clear(); luces.clear(); hechos.addAll(a.hechos); luces.addAll(a.luces); }

    static void ambiente(String s) { if (anota()) guion.println("ambiente " + s); }

    /** Un mensaje de un mod para el cliente, con sus bytes. */
    static void mensaje(String cual, byte[] b) { if (Turnos.dentro()) return; /* el árbitro repite los turnos sin nadie conectado */ if (atento() || puro) hizo("mensaje " + cual + ' ' + Correo.hex(b)); }

    static void contesto(String que) { hizo("contesta " + que); }

    private static String numero(double d) { return Long.toHexString(Double.doubleToLongBits(d)); }

    static void soltar(byte[] item, double x, double y, double z, double vx, double vy, double vz, int espera) {
        hizo("suelta " + HexFormat.of().formatHex(item) + ' ' + numero(x) + ' ' + numero(y) + ' ' + numero(z) + ' ' + numero(vx) + ' ' + numero(vy) + ' ' + numero(vz) + ' ' + espera);
    }

    static void nace(String cual, double x, double y, double z, byte[] datos) {
        hizo("nace " + cual + ' ' + numero(x) + ' ' + numero(y) + ' ' + numero(z) + ' ' + HexFormat.of().formatHex(datos));
    }

    static void experiencia(double x, double y, double z, int cuanta) { hizo("experiencia " + numero(x) + ' ' + numero(y) + ' ' + numero(z) + ' ' + cuanta); }

    static void sonar(String cual, int categoria, double x, double y, double z, float volumen, float tono) {
        hizo("suena " + cual + ' ' + categoria + ' ' + numero(x) + ' ' + numero(y) + ' ' + numero(z) + ' ' + numero(volumen) + ' ' + numero(tono));
        if (!puro) Salidas.sonar(cual, categoria, x, y, z, volumen, tono);
    }

    static void particulas(ParticleOptions t, double x, double y, double z, double ex, double ey, double ez, double rapidez, int cuantas) {
        String cual = BuiltInRegistries.PARTICLE_TYPE.getKey(t.getType()).toString();
        int bloque = t instanceof BlockParticleOption b ? Block.getId(b.getState()) : 0;
        byte[] item = Bloques.pedacitos(t);
        hizo("particulas " + cual + ' ' + bloque + ' ' + (item == null ? "-" : HexFormat.of().formatHex(item)) + ' ' + numero(x) + ' ' + numero(y) + ' ' + numero(z) + ' '
            + numero(ex) + ' ' + numero(ey) + ' ' + numero(ez) + ' ' + numero(rapidez) + ' ' + cuantas);
        if (puro) return;
        Runnable r = () -> Salidas.particulas(cual, bloque, item, x, y, z, ex, ey, ez, rapidez, cuantas);
        if (item == null) r.run(); else Bloques.todo(r); // los pedacitos de un objeto piden todos los permisos
    }

    /** {@code yaLoOyo}: quien rompe un bloque lo oye y lo ve romperse sin que nadie le avise, y Horizon ya hace eso. */
    static void evento(int cual, BlockPos p, int dato, boolean yaLoOyo) {
        hizo("evento " + cual + ' ' + p.getX() + ' ' + p.getY() + ' ' + p.getZ() + ' ' + dato);
        if (puro || cual == LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK && yaLoOyo) return;
        if (Salidas.evento(cual, p.getX(), p.getY(), p.getZ(), dato) || cual != LevelEvent.PARTICLES_AND_SOUND_DESTROY_BLOCK) return;
        // A mitad de un cambio de forma Horizon no sabe romper por nosotros: suena aquí, como en LevelEventHandler.
        Segun.sonarRoto(Block.stateById(dato), Bloques.nivel, p);
    }

    static void programar(BlockPos p, Block b, String liquido, int demora) {
        hizo("programa " + p.getX() + ' ' + p.getY() + ' ' + p.getZ() + ' ' + (b == null ? liquido : BuiltInRegistries.BLOCK.getKey(b)) + ' ' + demora);
    }

    // ---- Las criaturas ----
    // Horizon presta las suyas; en Minecraft puro son las que quedaron anotadas.

    static final Map<Integer, byte[]> criaturas = new java.util.HashMap<>();
    static final Map<String, int[]> cercanas = new java.util.HashMap<>();

    static byte[] criatura(int id) {
        if (puro) return criaturas.get(id);
        byte[] d = Salidas.criatura(id);
        if (atento() && d != null) luces.add("criatura " + id + ' ' + HexFormat.of().formatHex(d));
        return d;
    }

    static int[] cerca(net.minecraft.world.phys.AABB c, boolean soloCosas) {
        String que = "cerca " + numero(c.minX) + ' ' + numero(c.minY) + ' ' + numero(c.minZ) + ' ' + numero(c.maxX) + ' ' + numero(c.maxY) + ' ' + numero(c.maxZ) + ' ' + soloCosas;
        if (puro) return cercanas.getOrDefault(que, new int[0]);
        int[] v = Salidas.cerca(c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ, soloCosas);
        if (atento()) luces.add(que + java.util.Arrays.stream(v).mapToObj(i -> " " + i).collect(java.util.stream.Collectors.joining()));
        return v;
    }

    /** Dónde está cada jugador: x, y, z, giro e inclinación. */
    static final Map<String, double[]> jugadores = new java.util.HashMap<>();
    static double[] donde(java.util.UUID quien) {
        if (puro) return jugadores.get(quien.toString());
        double[] d = Salidas.donde(quien.getMostSignificantBits(), quien.getLeastSignificantBits());
        if (atento() && d != null) luces.add("esta " + quien + java.util.Arrays.stream(d).mapToObj(x -> " " + x).collect(java.util.stream.Collectors.joining()));
        return d;
    }

    /** Quién está viendo a esa criatura, por su conexión. */
    static final Map<Integer, String> vistas = new java.util.HashMap<>();
    static java.util.Set<Object> ven(int id, java.util.Set<Object> ahora) {
        if (puro) return JugadorRust.presentes().stream().filter(j -> vistas.getOrDefault(id, "").contains(j.getStringUUID())).map(j -> (Object) j.connection).collect(java.util.stream.Collectors.toSet());
        if (atento()) luces.add("ven " + id + JugadorRust.presentes().stream().filter(j -> ahora.contains(j.connection)).map(j -> " " + j.getStringUUID()).collect(java.util.stream.Collectors.joining()));
        return ahora;
    }

    static void herir(int id, String tipo, float cuanto, int directo, int quien) {
        hizo("hiere " + id + ' ' + tipo + ' ' + numero(cuanto) + ' ' + directo + ' ' + quien);
        if (!puro) Bloques.todo(() -> Salidas.herir(id, tipo, cuanto, directo, quien));
    }
    static void vida(int id, float cuanta) { hizo("vida " + id + ' ' + numero(cuanta)); if (!puro) Bloques.todo(() -> Salidas.vida(id, cuanta)); }
    static void espera(String grupo, int tics) { hizo("espera " + grupo + ' ' + tics); if (!puro) Bloques.todo(() -> Salidas.espera(grupo, tics)); }
    static void teletransportar(double x, double y, double z, float giro, float inclinacion) {
        hizo("lleva " + numero(x) + ' ' + numero(y) + ' ' + numero(z) + ' ' + giro + ' ' + inclinacion);
        if (!puro) Bloques.todo(() -> Salidas.teletransportar(x, y, z, giro, inclinacion));
    }
    /** A dónde volvió el jugador. Su cama puede quedar lejos de lo que se anota, así que el árbitro usa la misma respuesta. */
    static String casa;
    static void casa(net.minecraft.world.phys.Vec3 p, float giro, float inclinacion) { if (atento()) luces.add("casa " + p.x + ' ' + p.y + ' ' + p.z + ' ' + giro + ' ' + inclinacion); }
    /** Algo del terreno que se leyó para un mapa. A diferencia de lo demás, el árbitro no lo olvida: solo se anota si cambió. */
    static void supoSuelo(String que, String dimension, int... n) { luces.add(que + ' ' + dimension + java.util.Arrays.stream(n).mapToObj(x -> " " + x).collect(java.util.stream.Collectors.joining())); }
    static void empujar(int id, double x, double y, double z) { hizo("empuja " + id + ' ' + numero(x) + ' ' + numero(y) + ' ' + numero(z)); if (!puro) Bloques.todo(() -> Salidas.empujar(id, x, y, z)); }
    static void efectoEn(int id, net.minecraft.world.effect.MobEffectInstance e) {
        String cual = e.getEffect().getRegisteredName();
        int dura = e.getDuration(), fuerza = e.getAmplifier();
        boolean ambiente = e.isAmbient(), seVe = e.isVisible(), icono = e.showIcon();
        hizo("efecto " + id + ' ' + cual + ' ' + dura + ' ' + fuerza + ' ' + ambiente + ' ' + seVe + ' ' + icono);
        if (!puro) Bloques.todo(() -> Salidas.efectoEn(id, cual, dura, fuerza, ambiente, seVe, icono));
    }
    static void sinEfecto(int id, String cual) { hizo("sinefecto " + id + ' ' + cual); if (!puro) Bloques.todo(() -> Salidas.efectoEn(id, cual, 0, 0, false, false, false)); }
    static void datosDe(int id, byte[] d) { hizo("datos " + id + ' ' + HexFormat.of().formatHex(d)); if (!puro) Bloques.todo(() -> Salidas.datosDe(id, d)); }
    static void desaparecer(int id) { hizo("desaparece " + id); if (!puro) Bloques.todo(() -> Salidas.desaparecer(id)); }
    static void enElSuelo(int id, byte[] item) { hizo("suelo " + id + ' ' + (item == null ? "-" : HexFormat.of().formatHex(item))); if (!puro) Bloques.todo(() -> Salidas.enElSuelo(id, item)); }
    static void lanzar(String clase, byte[] item, double x, double y, double z) {
        hizo("lanza " + clase + ' ' + HexFormat.of().formatHex(item));
        if (!puro) Bloques.todo(() -> { if (!Salidas.lanzar(clase, item, x, y, z)) Bloques.avisar("Horizon no pudo lanzar " + clase); });
    }

    /** En Minecraft puro: una respuesta que dio Horizon, como quedó en el guion. Falso si no es eso. */
    static boolean supo(String l) {
        String[] c = l.split(" ");
        switch (c[0]) {
            case "criatura" -> criaturas.put(Integer.parseInt(c[1]), HexFormat.of().parseHex(c[2]));
            case "cerca" -> cercanas.put(String.join(" ", java.util.Arrays.asList(c).subList(0, 8)), java.util.Arrays.stream(c).skip(8).mapToInt(Integer::parseInt).toArray());
            case "bloque" -> lejos.putIfAbsent(new BlockPos(Integer.parseInt(c[1]), Integer.parseInt(c[2]), Integer.parseInt(c[3])), Block.stateById(Integer.parseInt(c[4])));
            case "ven" -> vistas.put(Integer.parseInt(c[1]), l);
            case "luz" -> luz.put(l.substring(0, l.lastIndexOf(' ')), Integer.parseInt(c[6]));
            case "esta" -> jugadores.put(c[1], java.util.Arrays.stream(c).skip(2).mapToDouble(Double::parseDouble).toArray());
            case "casa" -> casa = l;
            case "trozo", "altura", "suelo" -> Mapas.sabe(c);
            default -> { return false; }
        }
        return true;
    }
    /**
     * Las entradas que tratan de una criatura no tienen lugar: su caja está en 0 0 0. Si ahí un mod mira
     * bloques, como el que busca agua cerca del que murió, se anota cuáles vio.
     */
    private static volatile Thread mirando;
    static final Map<BlockPos, BlockState> lejos = new java.util.HashMap<>();
    static boolean anotaVistos() { return mirando != null || !lejos.isEmpty(); }
    static BlockState vio(BlockPos p, BlockState s) {
        if (puro) return lejos.isEmpty() ? s : lejos.getOrDefault(p, s);
        if (mirando != null && mirando == Thread.currentThread() && p.distChessboard(BlockPos.ZERO) > RADIO)
            luces.add("bloque " + p.getX() + ' ' + p.getY() + ' ' + p.getZ() + ' ' + Block.getId(s));
        return s;
    }

    static void olvidarLoQueSupo() { lejos.clear(); criaturas.clear(); cercanas.clear(); luz.clear(); jugadores.clear(); vistas.clear(); }

    static int luz(int cual, BlockPos p, int menos) {
        String que = "luz " + cual + ' ' + p.getX() + ' ' + p.getY() + ' ' + p.getZ() + ' ' + menos;
        if (puro) return luz.getOrDefault(que, cual == 0 ? 0 : cual == 1 ? 15 : cual == 2 ? 15 - menos : cual == 3 ? 1 : 0);
        int v = Salidas.luz(cual, p.getX(), p.getY(), p.getZ(), menos);
        if (atento()) luces.add(que + ' ' + v);
        return v;
    }
}
