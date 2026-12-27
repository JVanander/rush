package horizon.juego;

import horizon.capa.Injertos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.ticks.LevelChunkTicks;

import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Los mapas, con lo que los mods les cambian.
 *
 * Los mapas son de Horizon: él los guarda, los dibuja y se los manda a los demás. Aquí hay una copia de cada uno, y sobre
 * ella corre el código de Minecraft en tres momentos: al estrenar un mapa, al pintar lo que hay alrededor y al ubicar las
 * marcas. Lo que cambie vuelve a Horizon.
 *
 * Es lo único que hoy corre fuera de la superficie: un mapa solo lee el terreno, así que basta con un mundo que sepa leer.
 */
public final class Mapas {
    private Mapas() { }

    /** @param como "centroX,centroZ,escala,sigue,sinLimite,cerrado,dimension": lo que no cambia mientras el mapa sea el mismo */
    private record Copia(String como, MapItemSavedData datos) { }
    private static final Map<Integer, Copia> COPIAS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Suelo> SUELOS = new HashMap<>();

    static void olvidar() { COPIAS.clear(); SUELOS.clear(); }

    // ---- El terreno de cualquier dimensión, solo para leer ----

    static final class Suelo extends NivelBase {
        final String nombre;
        /** Lo que ya quedó escrito en el guion. */
        private final Map<Long, Integer> dichos = new HashMap<>(), alturas = new HashMap<>();
        private final Map<Long, Boolean> cargados = new HashMap<>();
        /** El número que le tocará al próximo mapa. */
        private int libre;

        private Suelo(MinecraftServer s, LevelStorageSource.LevelStorageAccess acceso, LevelStem dimension, ResourceKey<Level> cual) {
            super(s, acceso, dimension, cual);
            noSave = true;
            nombre = cual.identifier().toString();
        }

        @Override public MapItemSavedData getMapData(MapId id) { Copia c = COPIAS.get(id.id()); return c == null ? null : c.datos; }
        @Override public MapId getFreeMapId() { return new MapId(libre); }
        @Override public void setMapData(MapId id, MapItemSavedData m) { } // el de verdad lo hace Horizon
        @Override public boolean setBlock(BlockPos p, BlockState s, int banderas, int limite) { return false; }
    }

    /**
     * Un pedazo de ese terreno. No recuerda alturas, como sí hacen los de la superficie: las sabe Horizon, y calcularlas aquí
     * para todo lo que cabe en un mapa congelaría el juego más de un segundo.
     */
    static final class Trozo extends LevelChunk {
        private final Suelo suelo;

        Trozo(Suelo n, ChunkPos p, LevelChunkSection[] s) {
            super(n, p, UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(), 0L, s, null, null);
            suelo = n;
            setLoaded(true);
        }

        @Override public boolean isEmpty() {
            long k = getPos().pack();
            if (Testigo.puro) return !suelo.cargados.getOrDefault(k, false);
            boolean hay = Salidas.altura(getPos().getMinBlockX(), getPos().getMinBlockZ()) != Integer.MIN_VALUE;
            if (Testigo.anota() && !Boolean.valueOf(hay).equals(suelo.cargados.put(k, hay))) Testigo.supoSuelo("trozo", suelo.nombre, getPos().x(), getPos().z(), hay ? 1 : 0);
            return !hay;
        }

        @Override public int getHeight(Heightmap.Types t, int x, int z) {
            if (Testigo.puro || t != Heightmap.Types.WORLD_SURFACE) return super.getHeight(t, x, z);
            int bx = getPos().getBlockX(x & 15), bz = getPos().getBlockZ(z & 15), y = Salidas.altura(bx, bz) - 1;
            if (Testigo.anota() && !Integer.valueOf(y).equals(suelo.alturas.put(BlockPos.asLong(bx, 0, bz), y))) Testigo.supoSuelo("altura", suelo.nombre, bx, bz, y);
            return y;
        }

        @Override public BlockState getBlockState(BlockPos p) {
            BlockState s = super.getBlockState(p);
            if (Testigo.anota() && suelo != null && !suelo.isOutsideBuildHeight(p)) {
                int n = Block.getId(s);
                if (!Integer.valueOf(n).equals(suelo.dichos.put(p.asLong(), n))) Testigo.supoSuelo("suelo", suelo.nombre, p.getX(), p.getY(), p.getZ(), n);
            }
            return s;
        }
    }

    /** El terreno de esa dimensión. Se arma la primera vez que alguien usa un mapa ahí. */
    private static Suelo suelo(ResourceKey<Level> cual) {
        return SUELOS.computeIfAbsent(cual, k -> {
            MinecraftServer s = Bloques.nivel.getServer();
            LevelStem d = s.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(ResourceKey.create(Registries.LEVEL_STEM, k.identifier()));
            if (d == null) throw new IllegalStateException("Java no conoce la dimensión " + k.identifier());
            LevelStorageSource.LevelStorageAccess acceso = Interno.leer(MinecraftServer.class, "storageSource", s);
            Suelo n = new Suelo(s, acceso, d, k);
            ChunksPropios.Secciones de = Testigo.puro ? (f, x, y, z) -> new LevelChunkSection(f) : SeccionRust::new;
            Interno.poner(ServerLevel.class, "chunkSource", n, new ChunksPropios(n, acceso, d.generator(), de, (p, t) -> new Trozo(n, p, t)));
            return n;
        });
    }
    private static ResourceKey<Level> llave(String cual) { return ResourceKey.create(Registries.DIMENSION, Identifier.parse(cual)); }

    /** En Minecraft puro: un pedacito del terreno que leyó Horizon, como quedó en el guion. */
    static void sabe(String[] c) {
        int[] n = java.util.Arrays.stream(c).skip(2).mapToInt(Integer::parseInt).toArray();
        Suelo s = suelo(llave(c[1]));
        if (c[0].equals("trozo")) { s.cargados.put(ChunkPos.pack(n[0], n[1]), n[2] == 1); return; }
        if (c[0].equals("suelo")) { deja(s, new BlockPos(n[0], n[1], n[2]), Block.stateById(n[3])); return; }
        // Quitaron lo de más arriba: Horizon ya no lo lee, pero aquí seguiría puesto.
        for (int y; (y = s.getChunk(n[0] >> 4, n[1] >> 4).getHeight(Heightmap.Types.WORLD_SURFACE, n[0], n[1])) > n[2]; ) deja(s, new BlockPos(n[0], y, n[1]), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
    }
    private static void deja(Suelo n, BlockPos p, BlockState s) {
        LevelChunk c = n.getChunk(p.getX() >> 4, p.getZ() >> 4);
        c.getSection(n.getSectionIndex(p.getY())).setBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15, s, false);
        c.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE).update(p.getX() & 15, p.getY(), p.getZ() & 15, s);
    }

    /** Corre algo con ese jugador parado en esa dimensión. Mientras tanto, el servidor también conoce la del mapa. */
    private static void en(JugadorRust j, String donde, String delMapa, Consumer<Suelo> que) {
        Map<ResourceKey<Level>, ServerLevel> todos = Interno.leer(MinecraftServer.class, "levels", Bloques.nivel.getServer());
        Set<ResourceKey<Level>> habia = Set.copyOf(todos.keySet());
        Level estaba = j.level();
        Suelo n = suelo(llave(donde));
        for (var k : List.of(llave(donde), llave(delMapa))) if (!habia.contains(k)) todos.put(k, suelo(k));
        Interno.poner(Entity.class, "level", j, n);
        try { que.accept(n); } finally { todos.keySet().retainAll(habia); Interno.poner(Entity.class, "level", j, estaba); }
    }

    // ---- Las copias ----

    private static Copia copia(int id, String como) {
        Copia hay = COPIAS.get(id);
        if (hay != null && hay.como.equals(como)) return hay;
        String[] t = como.split(",");
        Class<?>[] tipos = {int.class, int.class, byte.class, boolean.class, boolean.class, boolean.class, ResourceKey.class};
        MapItemSavedData m;
        try {
            var c = MapItemSavedData.class.getDeclaredConstructor(tipos);
            c.setAccessible(true);
            m = c.newInstance(Integer.parseInt(t[0]), Integer.parseInt(t[1]), Byte.parseByte(t[2]), t[3].equals("1"), t[4].equals("1"), t[5].equals("1"), llave(t[6]));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        if (hay != null) { m.colors = hay.datos.colors; marcas(m).putAll(marcas(hay.datos)); }
        Copia c = new Copia(como, m);
        COPIAS.put(id, c);
        return c;
    }
    private static String dimension(String como) { return como.substring(como.lastIndexOf(',') + 1); }
    private static Map<String, MapDecoration> marcas(MapItemSavedData m) { return Interno.leer(MapItemSavedData.class, "decorations", m); }
    private static String hex(byte[] b) { return b == null ? "-" : HexFormat.of().formatHex(b); }

    // ---- Los tres momentos ----

    /**
     * El jugador lleva el mapa en la mano: pinta lo que tiene alrededor (MapItem.update).
     *
     * @param colores los 128 por 128 puntos, o null si son los que ya tiene la copia
     * @return cada punto que cambió: x, y los 7 bits siguientes, y desde el 14 su color
     */
    public static int[] pintar(int id, String como, String donde, byte[] colores, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        JugadorRust j = Bloques.jugador();
        BlockPos p = j.blockPosition();
        Bloques.anotar(j, Bloques.SIN_AZAR, "pintar", p.getX(), p.getY(), p.getZ(), id, como, donde, hex(colores));
        try {
            MapItemSavedData m = copia(id, como).datos;
            if (colores != null) m.colors = colores.clone();
            byte[] eran = m.colors.clone();
            en(j, donde, dimension(como), n -> ((MapItem) Items.FILLED_MAP).update(n, j, m));
            int[] r = java.util.stream.IntStream.range(0, eran.length).filter(i -> m.colors[i] != eran[i]).map(i -> i | (m.colors[i] & 255) << 14).toArray();
            Bloques.contestar("pinta " + java.util.Arrays.toString(r).replace(" ", ""));
            return r;
        } finally { Bloques.salir(antes, 0); }
    }

    /**
     * El jugador lleva el mapa encima: dónde va cada marca (MapItemSavedData.tickCarriedBy). Las
     * de los demás jugadores las cuida Horizon.
     *
     * @param casilla dónde lo lleva
     * @param habia   las marcas que hay ahora, o null si son las que ya tiene la copia
     * @return cómo quedaron, o null si siguen iguales
     */
    public static byte[] llevar(int id, String como, String donde, int casilla, byte[] habia, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        JugadorRust j = Bloques.jugador();
        BlockPos p = j.blockPosition();
        Bloques.anotar(j, Bloques.SIN_AZAR, "llevar", p.getX(), p.getY(), p.getZ(), id, como, donde, casilla, hex(habia));
        try {
            MapItemSavedData m = copia(id, como).datos;
            Map<String, MapDecoration> d = marcas(m);
            if (habia != null) { d.clear(); d.putAll(leer(habia, j.getPlainTextName())); }
            var eran = d.entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue())).toList();
            // De los que lo llevan, aquí solo está quien tiene el turno.
            List<Object> llevan = Interno.leer(MapItemSavedData.class, "carriedBy", m);
            Map<Player, Object> porJugador = Interno.leer(MapItemSavedData.class, "carriedByPlayers", m);
            llevan.clear();
            if (porJugador.containsKey(j)) llevan.add(porJugador.get(j));
            en(j, donde, dimension(como), n -> m.tickCarriedBy(j, j.getInventory().getItem(casilla), null));
            Bloques.contestar("marcas " + d.toString().replace(' ', '_'));
            return eran.equals(List.copyOf(d.entrySet())) ? null : Entidades.escribir(escribir(d, j.getPlainTextName()));
        } finally { Bloques.salir(antes, 0); }
    }

    /**
     * El jugador estrena un mapa vacío (EmptyMapItem.use). Lo hace por él uno de mentira, parado en el mismo lugar: aquí solo
     * interesa cómo sale el mapa, y lo demás ya lo hace Horizon.
     *
     * @return el mapa que queda, o null si no salió ninguno
     */
    public static byte[] nuevo(int id, String donde, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        JugadorRust j = Bloques.jugador(), otro = JugadorRust.deMentira(Bloques.nivel);
        BlockPos p = j.blockPosition();
        Bloques.anotar(j, Bloques.SIN_AZAR, "nuevo", p.getX(), p.getY(), p.getZ(), id, donde);
        boolean callado = Bloques.callado;
        Bloques.callado = true;
        try {
            otro.mirar(j.getX(), j.getY(), j.getZ(), j.getYRot(), j.getXRot(), false);
            otro.getInventory().clearContent();
            otro.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MAP));
            ItemStack[] sale = {ItemStack.EMPTY};
            en(otro, donde, donde, n -> {
                n.libre = id;
                if (Items.MAP.use(n, otro, InteractionHand.MAIN_HAND) instanceof InteractionResult.Success s && s.heldItemTransformedTo() != null) sale[0] = s.heldItemTransformedTo();
            });
            for (int i = 0; sale[0].isEmpty() && i < JugadorRust.CASILLAS; i++) if (otro.getInventory().getItem(i).is(Items.FILLED_MAP)) sale[0] = otro.getInventory().getItem(i);
            otro.getInventory().clearContent();
            byte[] b = sale[0].isEmpty() ? null : Bloques.item(sale[0]);
            Bloques.contestar("mapa " + hex(b));
            return b;
        } finally { Bloques.callado = callado; Bloques.salir(antes, 0); }
    }

    // ---- Las marcas, de ida y de vuelta ----

    /** Cómo se llama para Horizon la marca de quien tiene el turno. Minecraft le pone el nombre del jugador. */
    private static final String YO = "jugador";

    private static CompoundTag escribir(Map<String, MapDecoration> d, String nombre) {
        ListTag l = new ListTag();
        var ops = Bloques.nivel.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        d.forEach((k, v) -> {
            CompoundTag t = new CompoundTag();
            t.putString("k", k.equals(nombre) ? YO : k);
            t.putString("t", v.type().getRegisteredName());
            t.putByte("x", v.x());
            t.putByte("y", v.y());
            t.putByte("r", v.rot());
            v.name().flatMap(n -> ComponentSerialization.CODEC.encodeStart(ops, n).result()).ifPresent(n -> t.put("n", n));
            l.add(t);
        });
        CompoundTag r = new CompoundTag();
        r.put("d", l);
        return r;
    }

    private static Map<String, MapDecoration> leer(byte[] b, String nombre) {
        Map<String, MapDecoration> r = new LinkedHashMap<>();
        var ops = Bloques.nivel.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (Tag x : ((CompoundTag) Entidades.leer(b)).getListOrEmpty("d")) {
            CompoundTag t = (CompoundTag) x;
            var tipo = BuiltInRegistries.MAP_DECORATION_TYPE.get(Identifier.parse(t.getStringOr("t", "")));
            if (tipo.isEmpty()) continue;
            Optional<Component> texto = Optional.ofNullable(t.get("n")).flatMap(n -> ComponentSerialization.CODEC.parse(ops, n).result());
            String k = t.getStringOr("k", "");
            r.put(k.equals(YO) ? nombre : k, new MapDecoration(tipo.get(), t.getByteOr("x", (byte) 0), t.getByteOr("y", (byte) 0), t.getByteOr("r", (byte) 0), texto));
        }
        return r;
    }

    // ---- Lo que se pregunta una sola vez, al arrancar ----

    /** Qué cambió algún mod: 1 cómo se pinta un mapa, 2 las marcas, 4 cómo se estrena. */
    static int cuales() {
        return (Injertos.cambiado(Injertos.MAPA, "update") ? 1 : 0) | (Injertos.cambiados(Injertos.MAPA_DATOS).isEmpty() ? 0 : 2)
                | (Injertos.cambiado(Injertos.MAPA_VACIO, "use") || Injertos.cambiado(Injertos.MAPA, "create") ? 4 : 0);
    }

    // ---- El árbitro ----

    static long repetir(String[] t, int[] n, long hora, long azar) {
        return switch (t[6]) {
            case "pintar" -> Toques.sinResultado(azar, () -> pintar(n[7], t[8], t[9], deHex(t[10]), hora));
            case "llevar" -> Toques.sinResultado(azar, () -> llevar(n[7], t[8], t[9], n[10], deHex(t[11]), hora));
            case "nuevo" -> Toques.sinResultado(azar, () -> nuevo(n[7], t[8], hora));
            default -> throw new IllegalArgumentException("el árbitro no sabe repetir " + t[6]);
        };
    }
    private static byte[] deHex(String s) { return s.equals("-") ? null : HexFormat.of().parseHex(s); }
}
