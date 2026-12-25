package horizon.prueba;

import horizon.capa.Ligados;
import horizon.juego.InventarioRust;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

/**
 * Un barril, una tolva debajo y otro barril abajo, con las clases de Minecraft.
 * La tolva pasa los ítems de uno en uno, como en el juego.
 */
public final class Escena {
    public static final int CASILLAS = 27 + 5 + 27;

    private static final BlockPos ARRIBA = new BlockPos(0, 66, 0), MEDIO = ARRIBA.below(), ABAJO = MEDIO.below();

    private final NivelConBloques nivel = new NivelConBloques(MundoPrueba.registros);
    private final BarrelBlockEntity arriba = nivel.poner(new BarrelBlockEntity(ARRIBA, Blocks.BARREL.defaultBlockState()));
    private final HopperBlockEntity tolva = nivel.poner(new HopperBlockEntity(MEDIO, Blocks.HOPPER.defaultBlockState()));
    private final BarrelBlockEntity abajo = nivel.poner(new BarrelBlockEntity(ABAJO, Blocks.BARREL.defaultBlockState()));

    public static void preparar() {
        MundoPrueba.preparar();
        // Cuánto cabe en una pila, cuánto daño hace una espada... El servidor lo hace al abrir el mundo.
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(MundoPrueba.registros)
                .forEach(DataComponentInitializers.PendingComponents::apply);
    }

    /** @param pos dónde empiezan sus casillas en la memoria de Rust, o 0 para dejarla toda en Java */
    public static Object crear(long pos) throws ReflectiveOperationException {
        Escena e = new Escena();
        e.arriba.setItem(0, new ItemStack(Items.RAW_IRON, 5));
        ItemStack espada = new ItemStack(Items.DIAMOND_SWORD);
        espada.set(DataComponents.CUSTOM_NAME, Component.literal("Excalibur"));
        e.arriba.setItem(1, espada);
        e.arriba.setItem(2, new ItemStack(Items.DIRT, 3));
        if (pos != 0) {
            InventarioRust.enlazar(e.arriba, "items", pos);
            InventarioRust.enlazar(e.tolva, "items", pos + 27 * Ligados.TAMANO);
            InventarioRust.enlazar(e.abajo, "items", pos + 32 * Ligados.TAMANO);
        }
        return e;
    }

    /** Un tick de la tolva, con el método de Minecraft que usa el juego. */
    public static void tick(Object escena) {
        Escena e = (Escena) escena;
        HopperBlockEntity.pushItemsTick(e.nivel, MEDIO, e.tolva.getBlockState(), e.tolva);
    }

    /** Todo el contenido, escrito siempre igual, para poder comparar. */
    public static String describir(Object escena) {
        Escena e = (Escena) escena;
        return "arriba" + describir(e.arriba) + " tolva" + describir(e.tolva) + " abajo" + describir(e.abajo);
    }

    static String describir(Container c) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty()) sb.append(sb.length() > 1 ? ", " : "").append(i).append(':').append(describir(s));
        }
        return sb.append('}').toString();
    }

    static String describir(ItemStack s) {
        if (s.isEmpty()) return "nada";
        return s.getCount() + " " + BuiltInRegistries.ITEM.getKey(s.getItem()).getPath()
                + (s.getComponentsPatch().isEmpty() ? "" : " " + s.getComponentsPatch());
    }

    public static int idDe(String nombre) {
        return BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(nombre)));
    }

    public static String nombreDe(int id) { return BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(id)).getPath(); }

    /** El nombre propio que guarda una ficha: algo que Rust no sabe leer. */
    public static String nombreEnFicha(int ficha) {
        Component c = InventarioRust.detalles(ficha).get(DataComponents.CUSTOM_NAME);
        return c == null ? "" : c.getString();
    }

    public static Object pilaDeAbajo(Object escena, int i) { return ((Escena) escena).abajo.getItem(i); }

    /** Lo que haría un mod que guardó una pila y Rust ya la movió. Devuelve la cantidad que ve. */
    public static int estropear(Object pila) {
        ItemStack s = (ItemStack) pila;
        s.remove(DataComponents.CUSTOM_NAME);
        s.setCount(64);
        return s.getCount();
    }

    /** Para medir: recorre el barril de arriba sumando cantidades. */
    public static long sumar(Object escena, int rondas) {
        Container c = ((Escena) escena).arriba;
        long t = 0;
        for (int r = 0; r < rondas; r++) for (int i = 0; i < 27; i++) t += c.getItem(i).getCount();
        return t;
    }

    public static void llenar(Object escena) {
        for (int i = 0; i < 27; i++) ((Escena) escena).arriba.setItem(i, new ItemStack(Items.DIRT, i + 1));
    }

    /** La misma escena en Minecraft puro: sin Rust, sin cascarón y sin mods. */
    public static void main(String[] args) throws Exception {
        preparar();
        Object e = crear(0);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 120; i++) { tick(e); sb.append(describir(e)).append('\n'); }
        System.err.println("HISTORIA " + Integer.toHexString(sb.toString().hashCode()) + " " + describir(e));
        llenar(e);
        double[] ns = new double[7];
        for (int v = 0; v < 13; v++) {
            long t = System.nanoTime();
            sumar(e, 50_000);
            if (v >= 6) ns[v - 6] = (System.nanoTime() - t) / (27 * 50_000.0);
        }
        java.util.Arrays.sort(ns);
        System.err.printf("getItem(i).getCount(): %.1f ns%n", ns[3]);
    }
}
