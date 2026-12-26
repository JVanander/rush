package horizon.juego;

import horizon.prueba.Escena;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * El árbitro de los bloques. Toma lo que anotó {@link Testigo} en Horizon, pone
 * el mismo pedacito de mundo en Minecraft puro, hace lo mismo y compara cómo
 * quedó: los bloques, lo que guardan, el azar, la mochila del jugador, lo que
 * cayó al suelo, los sonidos y los tics programados.
 *
 * El mundo es el de Mojang: sus secciones, sus avisos a los vecinos y sus
 * entidades de bloque. Corre en su propio proceso, sin Horizon (ver {@link Juez}).
 */
public final class Repetidor {
    private Repetidor() { }

    /** Minecraft se queda con System.out para su registro. Esta va directo a la pantalla. */
    private static final PrintStream SALIDA = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);

    private static NivelServidor nivel;
    private static Entidades datos;
    private static final Set<String> nuestros = new HashSet<>();
    private static final Set<String> deMas = new HashSet<>();

    /**
     * Una entidad de bloque no guarda todo en sus datos: una campana cuenta en memoria cuánto le falta para sonar.
     * Por eso el mismo objeto sigue de una entrada a la siguiente mientras nadie le haya cambiado los datos.
     *
     * @param tic la última hora en que avanzó: si se saltó alguna, quitaron el bloque y pusieron otro igual
     */
    private record Viva(BlockEntity quien, CompoundTag datos, long tic) { }
    private static final Map<BlockPos, Viva> vivas = new HashMap<>();

    /** Cómo estaba todo en un momento. */
    private static final class Foto {
        String caja = "", jugador;
        final Map<BlockPos, CompoundTag> entidades = new HashMap<>();
        final Map<BlockPos, Integer> abren = new HashMap<>();
        final List<String[]> miran = new ArrayList<>();
        final byte[][] casillas = new byte[JugadorRust.CASILLAS][];
    }

    public static void repetir(String archivo) throws Exception {
        Testigo.puro = true;
        nivel = Escena.crear((f, x, y, z) -> new LevelChunkSection(f));
        datos = new Entidades(nivel);
        Map<String, int[]> cuenta = new TreeMap<>(); // orden -> veces, distintas
        int mostradas = 0;
        long comparados = 0;
        try (BufferedReader r = Files.newBufferedReader(Path.of(archivo))) {
            for (String l; (l = r.readLine()) != null; ) {
                if (l.startsWith("orden ")) { numerar(l.substring(6).split(" ")); continue; }
                if (l.startsWith("nuestro ")) { nuestros.add(l.substring(8)); continue; }
                if (!l.startsWith("entra ")) throw new IllegalStateException("no se entiende: " + l);
                String[] t = l.split(" ");
                Foto antes = new Foto(), despues = new Foto(), foto = antes;
                Map<String, Integer> luz = new HashMap<>();
                Testigo.criaturas.clear();
                Testigo.cercanas.clear();
                Testigo.jugadores.clear();
                Huespedes.olvidar();
                List<String> hechos = new ArrayList<>();
                String sale = null;
                while (!(l = r.readLine()).equals("fin")) {
                    String[] c = l.split(" ");
                    switch (c[0]) {
                        case "caja" -> foto.caja = l.substring(4);
                        case "entidad" -> foto.entidades.put(lugar(c, 1), (CompoundTag) Entidades.leer(HexFormat.of().parseHex(c[4])));
                        case "abren" -> foto.abren.put(lugar(c, 1), Integer.parseInt(c[4]));
                        case "mira" -> foto.miran.add(c);
                        case "jugador" -> foto.jugador = l.substring(8);
                        case "casilla" -> foto.casillas[Integer.parseInt(c[1])] = HexFormat.of().parseHex(c[2]);
                        case "criatura" -> Testigo.criaturas.put(Integer.parseInt(c[1]), HexFormat.of().parseHex(c[2]));
                        case "cerca" -> Testigo.cercanas.put(String.join(" ", Arrays.asList(c).subList(0, 8)), Arrays.stream(c).skip(8).mapToInt(Integer::parseInt).toArray());
                        case "luz" -> luz.put(l.substring(0, l.lastIndexOf(' ')), Integer.parseInt(c[6]));
                        case "esta" -> Testigo.jugadores.put(c[1], Arrays.stream(c).skip(2).mapToDouble(Double::parseDouble).toArray());
                        case "casa" -> Testigo.casa = l;
                        case "sale" -> { sale = l; foto = despues; }
                        case "hizo" -> hechos.add(l.substring(5));
                        default -> throw new IllegalStateException("no se entiende: " + l);
                    }
                }
                Testigo.luz = luz;
                List<String> fallas = new ArrayList<>();
                try { comparados += comparar(t, antes, despues, sale, hechos, fallas); }
                catch (Throwable x) { fallas.add("Minecraft puro falló: " + x); if (mostradas == 0) x.printStackTrace(); }
                int[] v = cuenta.computeIfAbsent(t[6], q -> new int[2]);
                v[0]++;
                if (fallas.isEmpty()) continue;
                v[1]++;
                if (mostradas++ < 8) SALIDA.println("DISTINTO " + String.join(" ", Arrays.asList(t).subList(1, Math.min(t.length, 14))) + "\n    " + String.join("\n    ", fallas));
            }
        }
        int total = 0, malas = 0;
        for (var e : cuenta.entrySet()) {
            SALIDA.println("  " + e.getKey() + ": " + e.getValue()[0] + " veces, " + e.getValue()[1] + " distintas");
            total += e.getValue()[0];
            malas += e.getValue()[1];
        }
        for (String s : deMas) SALIDA.println("  solo en Minecraft puro (lo hizo un bloque que mueve Horizon, o falta en la capa): " + s);
        for (String s : barajados) SALIDA.println("  un mensaje trae los mismos datos en otro orden: " + s);
        SALIDA.println(malas == 0 && total > 0 ? "ÁRBITRO DE BLOQUES " + total + " entradas, " + comparados + " cosas comparadas, todas iguales a Minecraft puro"
                : "ÁRBITRO DE BLOQUES " + malas + " de " + total + " entradas DISTINTAS");
        if (malas > 0 || total == 0) System.exit(2);
    }

    /** Le pone a cada bloque el número que tenía en Horizon: primero los de Minecraft, como están, y después los de los mods en ese orden. */
    private static void numerar(String[] orden) {
        var todos = Block.BLOCK_STATE_REGISTRY;
        List<BlockState> l = new ArrayList<>();
        for (BlockState s : todos) if (BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft")) l.add(s);
        for (String id : orden) if (!id.isEmpty()) l.addAll(BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)).getStateDefinition().getPossibleStates());
        if (l.size() != todos.size()) throw new IllegalStateException("aquí hay " + todos.size() + " estados de bloque y en Horizon " + l.size() + ": no son los mismos mods");
        for (int i = 0; i < l.size(); i++) todos.addMapping(l.get(i), i);
    }

    private static BlockPos lugar(String[] c, int i) { return new BlockPos(Integer.parseInt(c[i]), Integer.parseInt(c[i + 1]), Integer.parseInt(c[i + 2])); }

    private static int comparar(String[] t, Foto antes, Foto despues, String sale, List<String> hechos, List<String> fallas) {
        long hora = Long.parseLong(t[1]), azar = Long.parseLong(t[2]);
        BlockPos centro = lugar(t, 3);
        poner(centro, antes, hora);
        Testigo.hechos.clear();
        JugadorRust j = null;
        if (antes.jugador != null) {
            j = Bloques.jugadorAnotado(antes.jugador);
            for (int i = 0; i < JugadorRust.CASILLAS; i++) j.recibir(i, datos.item(antes.casillas[i]));
        }
        long r = Bloques.repetir(t, hora, azar);
        int n = 0;
        // El resultado y el azar.
        String debe = "sale " + (r >>> 48) + ' ' + (r & (1L << 48) - 1);
        if (azar < 0) { debe = debe.substring(0, debe.lastIndexOf(' ')); sale = sale.substring(0, sale.lastIndexOf(' ')); }
        if (!debe.equals(sale)) fallas.add("resultado y azar: Minecraft " + debe + ", Horizon " + sale);
        n += 2;
        // Los bloques.
        String caja = Testigo.caja(nivel, centro);
        // A quien cae o pasa por un bloque Horizon lo atiende a medio mover: lo que cambie en el mundo lo entrega después, y aquí solo cuenta la respuesta.
        boolean despuesDeRato = t[6].equals("dentro") || t[6].equals("caer");
        if (!despuesDeRato && !caja.equals(despues.caja)) fallas.add("bloques:" + diferencias(centro, despues.caja));
        n += (int) Math.pow(2 * Testigo.RADIO + 1, 3);
        // Lo que guardan.
        Map<BlockPos, CompoundTag> hay = new HashMap<>();
        for (BlockPos p : Testigo.lugares(centro)) {
            BlockEntity e = Testigo.seCompara(nivel.getBlockState(p)) ? nivel.getBlockEntity(p) : null;
            if (e == null) { vivas.remove(p); continue; }
            CompoundTag d = (CompoundTag) Entidades.leer(datos.datos(e));
            hay.put(p.immutable(), d);
            Viva v = vivas.get(p);
            vivas.put(p.immutable(), new Viva(e, d, v == null || v.quien != e || t[6].equals("ticEntidad") && p.equals(centro) ? hora : v.tic));
        }
        for (BlockPos p : hay.keySet()) {
            int abren = Contador.leer(nivel.getBlockEntity(p)), suyos = despues.abren.getOrDefault(p, 0);
            if (abren != suyos) fallas.add("cuántos tienen abierto " + p.toShortString() + ": Minecraft " + abren + ", Horizon " + suyos);
            // Se comparan dos objetos del mod: el que hizo Minecraft y el que saldría de lo que guardó Horizon.
            CompoundTag g = despues.entidades.get(p);
            BlockEntity otra = datos.crear(p, nivel.getBlockState(p), g);
            CompoundTag suyo = otra == null ? null : (CompoundTag) Entidades.leer(datos.datos(otra));
            if (!hay.get(p).equals(suyo)) fallas.add("datos de " + p.toShortString() + ": Minecraft " + hay.get(p) + ", Horizon " + suyo + " (guardado: " + g + ")");
        }
        n += 2 * hay.size();
        // El jugador.
        if (j != null && despues.jugador != null) {
            if (!j.anotar().equals(despues.jugador)) fallas.add("jugador: Minecraft " + j.anotar() + ", Horizon " + despues.jugador);
            for (int i = 0; i < JugadorRust.CASILLAS; i++) {
                ItemStack a = j.getInventory().getItem(i), b = datos.item(despues.casillas[i]);
                if (!ItemStack.matches(a, b)) fallas.add("casilla " + i + ": Minecraft " + a + ", Horizon " + b);
                n++;
            }
        }
        // Lo que hizo, en el mismo orden. Los bloques que en Horizon no pasan por Java solo aparecen de este lado.
        int k = 0;
        for (String h : Testigo.hechos) {
            if (k < hechos.size() && (comparable(hechos.get(k)).equals(comparable(h)) || revuelto(hechos.get(k), h))) { k++; continue; }
            String[] p = h.split(" ");
            if (p[0].equals("programa") && !nuestros.contains(p[4])) continue;
            deMas.add(p[0] + ' ' + (p[0].equals("suelta") ? datos.item(HexFormat.of().parseHex(p[1])) : p[0].equals("programa") ? p[4] : p[1]));
        }
        if (k < hechos.size()) fallas.add("Horizon hizo algo que Minecraft no: " + hechos.get(k) + "\n      Minecraft hizo: " + Testigo.hechos);
        return n + hechos.size();
    }

    /** Un mod puede mandar una lista sin orden fijo: en cada arranque salen los mismos datos, barajados. Se acepta, pero se cuenta aparte y se dice. */
    private static boolean revuelto(String a, String b) {
        String[] x = a.split(" "), y = b.split(" ");
        if (!x[0].equals("mensaje") || !y[0].equals("mensaje") || x.length != 3 || y.length != 3 || !x[1].equals(y[1]) || x[2].length() != y[2].length()) return false;
        byte[] p = HexFormat.of().parseHex(x[2]), q = HexFormat.of().parseHex(y[2]);
        Arrays.sort(p);
        Arrays.sort(q);
        if (!Arrays.equals(p, q)) return false;
        barajados.add(x[1]);
        return true;
    }
    private static final Set<String> barajados = new java.util.TreeSet<>();

    /** Hacia dónde sale volando una cosa lo sortea ella misma, con un azar que Minecraft no deja repetir. Lo demás sí se compara. */
    private static String comparable(String hecho) {
        String[] p = hecho.split(" ");
        if (p[0].equals("suelta")) p[5] = p[7] = "?";
        return String.join(" ", p);
    }

    private static void poner(BlockPos centro, Foto f, long hora) {
        var it = Testigo.lugares(centro).iterator();
        for (String par : f.caja.strip().split(" ")) {
            int m = par.indexOf('*');
            BlockState s = Block.stateById(Integer.parseInt(par.substring(0, m)));
            for (int i = Integer.parseInt(par.substring(m + 1)); i > 0; i--) {
                BlockPos p = it.next();
                var c = nivel.getChunkAt(p);
                if (sigue(p, s, f.entidades.get(p), hora)) vivas.get(p).quien.setBlockState(s); else { c.removeBlockEntity(p); vivas.remove(p); }
                c.getSection(nivel.getSectionIndex(p.getY())).setBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15, s, false);
            }
        }
        for (var e : f.entidades.entrySet()) {
            if (vivas.containsKey(e.getKey())) continue;
            BlockState s = nivel.getBlockState(e.getKey());
            BlockEntity b = datos.crear(e.getKey(), s, e.getValue());
            if (b != null) nivel.setBlockEntity(b);
        }
        JugadorRust.soltar();
        for (String[] c : f.miran) {
            BlockPos p = lugar(c, 1);
            JugadorRust j = JugadorRust.de(nivel, UUID.fromString(c[4]));
            j.snapTo(Double.parseDouble(c[5]), Double.parseDouble(c[6]), Double.parseDouble(c[7]));
            j.yaMiraba(p, nivel.getBlockEntity(p) instanceof MenuProvider m ? m : nivel.getBlockState(p).getMenuProvider(nivel, p));
        }
        f.entidades.keySet().forEach(p -> Contador.poner(nivel.getBlockEntity(p), f.abren.getOrDefault(p, 0)));
    }

    /** ¿Lo que hay ahora en ese lugar es el mismo objeto que dejó la entrada anterior? */
    private static boolean sigue(BlockPos p, BlockState s, CompoundTag d, long hora) {
        Viva v = vivas.get(p);
        if (v == null || d == null || v.quien.isRemoved() || nivel.getBlockEntity(p) != v.quien || !v.quien.isValidBlockState(s)) return false;
        if (s.getTicker(nivel, v.quien.getType()) != null && hora - v.tic > 1) return false;
        BlockEntity igual = datos.crear(p, s, d);
        return igual != null && v.datos.equals(Entidades.leer(datos.datos(igual)));
    }

    private static String diferencias(BlockPos centro, String horizon) {
        StringBuilder sb = new StringBuilder();
        var it = Testigo.lugares(centro).iterator();
        int n = 0;
        for (String par : horizon.strip().split(" ")) {
            int m = par.indexOf('*'), b = Integer.parseInt(par.substring(0, m));
            for (int i = Integer.parseInt(par.substring(m + 1)); i > 0; i--) {
                BlockPos p = it.next();
                BlockState s = nivel.getBlockState(p);
                if (Block.getId(s) != b && n++ < 6) sb.append("\n      ").append(p.toShortString()).append(": Minecraft ").append(s).append(", Horizon ").append(Block.stateById(b));
            }
        }
        return sb.toString();
    }
}
