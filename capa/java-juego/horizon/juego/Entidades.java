package horizon.juego;

import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.ByteBufOutputStream;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Los bloques que guardan algo: un cofre, una tabla de cortar, una olla.
 *
 * El objeto vive en Java, con la clase del mod. Sus datos guardados viven en
 * Rust, que es quien los escribe en el disco y se los manda a los jugadores.
 */
public final class Entidades {
    private final Level nivel;
    private final Map<BlockPos, BlockEntity> todas = new HashMap<>();
    /** Las que ya se compararon con Rust desde que Rust llamó. */
    private final Set<BlockPos> alDia = new HashSet<>();
    private final Set<BlockPos> cambiadas = new LinkedHashSet<>();
    private final Set<BlockPos> porAvisar = new HashSet<>();

    Entidades(Level nivel) { this.nivel = nivel; }

    void olvidarTodo() {
        todas.values().forEach(BlockEntity::setRemoved);
        todas.clear();
        ranuras.clear();
        cambiadas.clear();
        porAvisar.clear();
        atrasadas.clear();
        alDia.clear();
    }

    /** Las que avanzaron un poco y esperan a que se cumpla el segundo para guardarse. */
    private final Set<BlockPos> atrasadas = new HashSet<>();

    /** ¿Java sabe algo de ella que todavía no le contó a Rust? */
    boolean sinEntregar(BlockPos p) { return cambiadas.contains(p) || atrasadas.contains(p); }

    /** La que Java ya tiene, sin preguntarle nada a Rust, o null. */
    BlockEntity conocida(BlockPos p) { return todas.get(p); }

    BlockEntity en(BlockPos p, BlockState s) {
        BlockEntity e = todas.get(p);
        if (e != null && (e.isRemoved() || !e.isValidBlockState(s))) { olvidar(p); e = null; }
        if (e == null && !s.hasBlockEntity()) return null;
        if (e != null && e.getBlockState() != s) e.setBlockState(s);
        if (e != null && alDia.contains(p)) return e;
        p = p.immutable();
        alDia.add(p);
        byte[] datos = Salidas.entidad(p.getX(), p.getY(), p.getZ(), e == null);
        // Si los datos cambiaron sin que lo hiciera Java, es otra: alguien rompió el bloque y puso uno igual, o usó un comando.
        CompoundTag c = datos == null ? null : (CompoundTag) leer(datos);
        // Alguien movió algo en la pantalla del bloque: es la misma, con otras cosas en sus casillas.
        if (e != null && c != null && c.contains(SOLO_CASILLAS)) { ranuras(e).llenar(c.getListOrEmpty(CASILLAS)); return e; }
        if (e == null || c != null) {
            boolean habia = e != null;
            if (habia) e.setRemoved();
            e = crear(p, s, c, true);
            // Si no vinieron las casillas, se llenaron con los datos del mod. Horizon todavía no lo sabe.
            if (habia && e != null && c != null && !c.contains(CASILLAS)) cambiadas.add(p);
            if (e == null) todas.remove(p);
        }
        return e;
    }

    private static final java.util.Set<Object> rotos = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * El objeto que guarda los datos de ese bloque, recién hecho, o null si no lleva. Si el mod falla al
     * hacerlo se avisa una vez y ese bloque queda sin datos: un mod roto no puede tumbar a los demás.
     */
    public static BlockEntity nueva(BlockPos p, BlockState s) {
        if (!(s.getBlock() instanceof EntityBlock b)) return null;
        try {
            return b.newBlockEntity(p, s);
        } catch (RuntimeException | LinkageError e) {
            if (rotos.add(b)) System.err.println("[rush] un bloque queda sin sus datos porque su mod falla al crearlos: " + e);
            return null;
        }
    }

    /** Un objeto nuevo con esos datos, o con los de fábrica si no hay. */
    BlockEntity crear(BlockPos p, BlockState s, CompoundTag c) { return crear(p, s, c, false); }

    private BlockEntity crear(BlockPos p, BlockState s, CompoundTag c, boolean esLaDelMundo) {
        ranuras.remove(p);
        atrasadas.remove(p);
        BlockEntity e = nueva(p, s);
        if (e == null) return null;
        e.setLevel(nivel);
        if (esLaDelMundo) todas.put(p, e); // desde ya: al llenarla, un mod puede preguntar qué hay en ese lugar, y es ella
        if (c != null) {
            cargar(e, c, nivel);
            if (loEscribioOtro(e, c)) {
                // Leer las casillas abre su menú, y un mod puede calcular algo al abrirlo. Se hace ya, para que el árbitro lo haga en el mismo momento.
                ranuras(e);
                if (esLaDelMundo) cambiadas.add(p); // Horizon todavía no sabe qué hay en cada una
            }
            else if (c.contains(CASILLAS)) ranuras(e).llenar(c.getListOrEmpty(CASILLAS));
        }
        return e;
    }

    /**
     * ¿Esos objetos los puso un comando o una construcción, y no Horizon? Entonces "Items" está contado a la manera
     * del mod, y no por las casillas de su pantalla: en una mesa de crafteo, la primera casilla es el resultado.
     */
    private boolean loEscribioOtro(BlockEntity e, CompoundTag c) {
        if (!c.contains(CASILLAS) || c.contains(ITEMS_DEL_MOD) || c.getListOrEmpty(ITEMS).isEmpty()) return false;
        return !e.saveWithoutMetadata(nivel.registryAccess()).getListOrEmpty(ITEMS).isEmpty(); // si no, el mod usa otro nombre
    }

    /** Un mod puso su propia entidad en vez de la que crea el bloque. */
    void poner(BlockEntity e) {
        BlockPos p = e.getBlockPos().immutable();
        BlockEntity vieja = todas.put(p, e);
        ranuras.remove(p);
        if (vieja != null && vieja != e) vieja.setRemoved();
        e.setLevel(nivel);
        e.clearRemoved();
        alDia.add(p);
        cambiadas.add(p);
    }

    void olvidar(BlockPos p) {
        BlockEntity e = todas.remove(p);
        ranuras.remove(p);
        if (e != null) e.setRemoved();
        cambiadas.remove(p);
        porAvisar.remove(p);
        atrasadas.remove(p);
        alDia.remove(p);
    }

    void cambio(BlockPos p) { if (todas.containsKey(p)) cambiadas.add(p.immutable()); }

    /** El mod pidió además que los clientes vean el cambio (Level.sendBlockUpdated). */
    void cambioQueSeVe(BlockPos p) { cambio(p); if (todas.containsKey(p)) porAvisar.add(p.immutable()); }

    boolean hayCambios() { return !cambiadas.isEmpty(); }

    /** Le entrega a Rust los datos de las que cambiaron. */
    void guardar() {
        while (!cambiadas.isEmpty()) {
            BlockPos p = cambiadas.iterator().next();
            cambiadas.remove(p);
            atrasadas.remove(p);
            BlockEntity e = todas.get(p);
            if (e == null || e.isRemoved()) continue;
            CompoundTag c = todo(e);
            if (porAvisar.remove(p)) c.putBoolean(AVISAR, true);
            Salidas.guardarEntidad(p.getX(), p.getY(), p.getZ(), escribir(c));
        }
    }

    byte[] datos(BlockEntity e) { return escribir(todo(e)); }

    private CompoundTag todo(BlockEntity e) {
        CompoundTag c = e.saveWithoutMetadata(nivel.registryAccess());
        if (!Testigo.puro) {
            Tag suyos = c.get(ITEMS);
            ranuras(e).anotar(c);
            if (suyos != null && (seVe(e.getClass()) || !suyos.equals(c.get(CASILLAS)))) c.put(ITEMS_DEL_MOD, suyos);
        }
        return c;
    }

    // Muchos mods guardan sus objetos con el nombre "Items", igual que Minecraft. Horizon usa ese mismo nombre para
    // las casillas de la pantalla, que pueden ir en otro orden y no se le cuentan a quien dibuja. Lo del mod viaja aparte.
    private static final String ITEMS = "Items", ITEMS_DEL_MOD = "rush:items";
    private static final Map<Class<?>, Boolean> seVen = new java.util.concurrent.ConcurrentHashMap<>();

    /** ¿El mod le manda al cliente los datos de este bloque? Es lo que hace cuando va a dibujar algo con ellos. */
    private static boolean seVe(Class<?> c) {
        return seVen.computeIfAbsent(c, k -> {
            for (Class<?> x = k; x != BlockEntity.class; x = x.getSuperclass()) for (var m : x.getDeclaredMethods()) if (m.getName().equals("getUpdateTag")) return true;
            return false;
        });
    }

    /** Le devuelve al mod lo que guardó. */
    static void cargar(BlockEntity e, CompoundTag c, Level nivel) {
        if (c.contains(ITEMS_DEL_MOD)) { c = c.copy(); c.put(ITEMS, c.get(ITEMS_DEL_MOD)); c.remove(ITEMS_DEL_MOD); }
        e.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, nivel.registryAccess(), c));
    }

    /**
     * Su turno terminó. Los números de su pantalla, como la flecha que avanza, cambian en casi todos los tics
     * y viajan solos. Todo lo demás se entrega una vez por segundo, y no todas en el mismo tic.
     */
    void despuesDelTic(BlockEntity e, long hora) {
        BlockPos p = e.getBlockPos();
        if (cambiadas.contains(p)) return;
        if (Math.floorMod(hora + p.hashCode(), 20) == 0) { cambio(p); return; }
        int[] n = ranuras(e).numerosNuevos();
        if (n != null) Salidas.numeros(p.getX(), p.getY(), p.getZ(), n);
        atrasadas.add(p);
    }

    // ---- Las casillas de su pantalla ----
    // Una olla guarda sus ingredientes donde quiso su autor. Lo que todas tienen igual es el menú: la lista de
    // casillas y de números que ve el jugador. Horizon guarda esas mismas casillas, en el mismo orden.

    static final String CASILLAS = "rush:casillas", NUMEROS = "rush:numeros", SOLO_CASILLAS = "rush:solo_casillas", AVISAR = "rush:avisar";
    private final Map<BlockPos, Ranuras> ranuras = new HashMap<>();
    private JugadorRust miron;

    private Ranuras ranuras(BlockEntity e) {
        Ranuras r = ranuras.get(e.getBlockPos());
        if (r != null) return r;
        ranuras.put(e.getBlockPos(), r = new Ranuras()); // primero se anota: abrir el menú puede hacer que el mod avise de un cambio en su bloque
        r.abrir(e);
        return r;
    }

    private final class Ranuras {
        private final List<Slot> casillas = new ArrayList<>();
        private List<DataSlot> numeros = List.of();
        private int[] vistos = {};

        void abrir(BlockEntity e) {
            if (miron == null) miron = JugadorRust.miron(Bloques.nivel);
            MenuProvider m = e instanceof MenuProvider x ? x : e.getBlockState().getMenuProvider(nivel, e.getBlockPos());
            AbstractContainerMenu menu = null;
            try { if (m != null) menu = m.createMenu(0, miron.getInventory(), miron); }
            catch (RuntimeException x) { Bloques.avisar("no se pudo leer el menú de " + e.getBlockState().getBlock() + ": " + x); }
            if (menu == null) return;
            for (Slot s : menu.slots) if (s.container != miron.getInventory()) casillas.add(s);
            numeros = Interno.leer(AbstractContainerMenu.class, "dataSlots", menu);
        }

        void llenar(ListTag l) {
            ItemStack[] hay = new ItemStack[casillas.size()];
            Arrays.fill(hay, ItemStack.EMPTY);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag c = l.getCompoundOrEmpty(i);
                int cual = c.getByteOr("Slot", (byte) 0) & 255;
                if (cual < hay.length) hay[cual] = item(c);
            }
            for (int i = 0; i < hay.length; i++) if (!ItemStack.matches(casillas.get(i).getItem(), hay[i])) casillas.get(i).set(hay[i]);
        }

        void anotar(CompoundTag c) {
            if (casillas.isEmpty() && numeros.isEmpty()) return;
            ListTag l = new ListTag();
            for (int i = 0; i < casillas.size(); i++) {
                if (casillas.get(i).getItem().isEmpty()) continue;
                CompoundTag t = (CompoundTag) aTag(casillas.get(i).getItem());
                t.putByte("Slot", (byte) i);
                l.add(t);
            }
            c.put(CASILLAS, l);
            vistos = numeros.stream().mapToInt(DataSlot::get).toArray();
            c.putIntArray(NUMEROS, vistos);
        }

        /** Null si son los mismos que ya tiene Rust. */
        int[] numerosNuevos() {
            boolean iguales = vistos.length == numeros.size();
            for (int i = 0; iguales && i < vistos.length; i++) iguales = vistos[i] == numeros.get(i).get();
            return iguales ? null : (vistos = numeros.stream().mapToInt(DataSlot::get).toArray());
        }
    }

    /** Rust ya no espera: la próxima vez hay que volver a comparar, porque Rust pudo cambiarlas. */
    void terminar() { alDia.clear(); }

    int cuantas() { return todas.size(); }

    // ---- Los datos viajan en el formato NBT de red, que los dos lados ya conocen ----

    static Tag leer(byte[] b) {
        try (var in = new ByteBufInputStream(Unpooled.wrappedBuffer(b))) { return NbtIo.readAnyTag(in, NbtAccounter.unlimitedHeap()); }
        catch (IOException x) { throw new IllegalStateException(x); }
    }

    static byte[] escribir(Tag t) {
        var b = Unpooled.buffer();
        try (var out = new ByteBufOutputStream(b)) { NbtIo.writeAnyTag(t, out); } catch (IOException x) { throw new IllegalStateException(x); }
        byte[] r = new byte[b.readableBytes()];
        b.readBytes(r);
        return r;
    }

    ItemStack item(byte[] b) {
        if (b == null) return ItemStack.EMPTY;
        return item(leer(b));
    }

    private ItemStack item(Tag t) { return ItemStack.CODEC.parse(nivel.registryAccess().createSerializationContext(NbtOps.INSTANCE), t).getOrThrow(); }
    private Tag aTag(ItemStack s) { return ItemStack.CODEC.encodeStart(nivel.registryAccess().createSerializationContext(NbtOps.INSTANCE), s).getOrThrow(); }

    byte[] item(ItemStack s) {
        if (s.isEmpty()) return null;
        return escribir(aTag(s));
    }
}
