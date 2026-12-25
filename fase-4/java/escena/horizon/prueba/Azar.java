package horizon.prueba;

import horizon.juego.Detalles;
import horizon.juego.InventarioRust;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Random;

/**
 * Dos inventarios iguales, uno normal y otro en Rust, reciben las mismas
 * operaciones al azar. Después de cada una deben verse idénticos.
 *
 * También se guardan referencias a pilas sacadas de los inventarios, y se
 * cambian o se vuelven a meter: ahí es donde más fácil sería equivocarse.
 */
public final class Azar {
    private static final int N = 9;
    private static final Item[] ITEMS = {Items.DIRT, Items.RAW_IRON, Items.DIAMOND_SWORD, Items.ENDER_PEARL};

    private final Random r;
    private final Cofre normal = new Cofre(), enRust = new Cofre();
    private final ItemStack[][] sueltas = new ItemStack[6][]; // {la del normal, la de Rust}
    private int hechas;
    private String ultima = "";

    /** Un inventario que, como un barril, puede cambiar su lista por otra. */
    private static final class Cofre extends SimpleContainer {
        private NonNullList<ItemStack> items = NonNullList.withSize(N, ItemStack.EMPTY);

        Cofre() { super(N); }

        @Override public NonNullList<ItemStack> getItems() { return items; }
        @Override public ItemStack getItem(int i) { return items.get(i); }
        @Override public ItemStack removeItem(int i, int n) { return ContainerHelper.removeItem(items, i, n); }
        @Override public ItemStack removeItemNoUpdate(int i) { return ContainerHelper.takeItem(items, i); }
        @Override public void setItem(int i, ItemStack s) { items.set(i, s); s.limitSize(getMaxStackSize(s)); }
        @Override public void clearContent() { items.clear(); }

        /** Lista nueva con lo mismo, corrido un lugar. A veces deja las mismas pilas y a veces copias. */
        void cambiarLista(boolean copias) {
            NonNullList<ItemStack> l = NonNullList.withSize(N, ItemStack.EMPTY);
            for (int i = 0; i < N; i++) l.set((i + 1) % N, copias ? items.get(i).copy() : items.get(i));
            items = l;
        }
    }

    private Azar(long semilla) { r = new Random(semilla); }

    public static Object crear(long semilla, long pos) throws ReflectiveOperationException {
        Azar a = new Azar(semilla);
        InventarioRust.enlazar(a.enRust, "items", pos);
        return a;
    }

    public static void tanda(Object azar, int operaciones) {
        Azar a = (Azar) azar;
        for (int i = 0; i < operaciones; i++) {
            a.operar();
            a.hechas++;
            a.comparar();
        }
    }

    private ItemStack nueva() {
        ItemStack s = new ItemStack(ITEMS[r.nextInt(ITEMS.length)], 1);
        s.setCount(1 + r.nextInt(s.getMaxStackSize()));
        if (r.nextInt(3) == 0) s.set(DataComponents.CUSTOM_NAME, Component.literal("n" + r.nextInt(3)));
        return s;
    }

    private void guardar(ItemStack a, ItemStack b) { sueltas[r.nextInt(sueltas.length)] = new ItemStack[]{a, b}; }

    private void operar() {
        int op = r.nextInt(14), i = r.nextInt(N), j = r.nextInt(N), n = 1 + r.nextInt(8);
        ItemStack a = normal.getItem(i), b = enRust.getItem(i);
        ItemStack[] s = sueltas[r.nextInt(sueltas.length)];
        ultima = "op " + op + " i=" + i + " j=" + j + " n=" + n;
        switch (op) {
            case 0 -> { ItemStack x = nueva(), y = x.copy(); normal.setItem(i, x); enRust.setItem(i, y); }
            case 1 -> { if (!a.isEmpty()) { a.shrink(n); b.shrink(n); } }
            case 2 -> { if (!a.isEmpty()) { a.grow(n); b.grow(n); } }
            case 3 -> guardar(normal.removeItem(i, n), enRust.removeItem(i, n));
            case 4 -> guardar(normal.removeItemNoUpdate(i), enRust.removeItemNoUpdate(i));
            case 5 -> { ItemStack x = nueva(), y = x.copy(); guardar(normal.addItem(x), enRust.addItem(y)); }
            case 6 -> { // intercambiar: un momento la misma pila está en dos casillas
                ItemStack a2 = normal.getItem(j), b2 = enRust.getItem(j);
                normal.setItem(j, a); normal.setItem(i, a2);
                enRust.setItem(j, b); enRust.setItem(i, b2);
            }
            case 7 -> { // mover
                normal.setItem(j, a); if (i != j) normal.setItem(i, ItemStack.EMPTY);
                enRust.setItem(j, b); if (i != j) enRust.setItem(i, ItemStack.EMPTY);
            }
            case 8 -> { if (!a.isEmpty()) { nombrar(a, n); nombrar(b, n); } }
            case 9 -> { guardar(a, b); }
            case 10 -> { if (s != null && s[0] != ItemStack.EMPTY) {
                if (n < 3) { nombrar(s[0], n); nombrar(s[1], n); } else { s[0].setCount(n); s[1].setCount(n); } } }
            case 13 -> { if (a.isDamageableItem()) { a.setDamageValue(n); b.setDamageValue(n); } }
            case 12 -> { if (r.nextInt(4) == 0) { boolean copias = r.nextBoolean(); normal.cambiarLista(copias); enRust.cambiarLista(copias); } }
            case 11 -> { if (s != null) { normal.setItem(i, s[0]); enRust.setItem(i, s[1]); } } // puede quedar repetida
        }
        if (r.nextInt(400) == 0) { normal.clearContent(); enRust.clearContent(); }
    }

    private static void nombrar(ItemStack s, int n) {
        if (n % 2 == 0) s.remove(DataComponents.CUSTOM_NAME);
        else s.set(DataComponents.CUSTOM_NAME, Component.literal("n" + n));
    }

    private void comparar() {
        for (int i = 0; i < N; i++) igual("casilla " + i, normal.getItem(i), enRust.getItem(i));
        for (int i = 0; i < sueltas.length; i++) if (sueltas[i] != null) igual("suelta " + i, sueltas[i][0], sueltas[i][1]);
    }

    private void igual(String donde, ItemStack a, ItemStack b) {
        if (!ItemStack.matches(a, b)) throw new IllegalStateException("operación " + hechas + " (" + ultima + "), " + donde
                + ": normal = " + Escena.describir(a) + ", en Rust = " + Escena.describir(b));
    }

    /** Lo que debería haber en cada casilla: ítem, cantidad y si tiene detalles. Rust lo compara con su memoria. */
    public static int[] esperado(Object azar) {
        Azar a = (Azar) azar;
        int[] v = new int[N * 3];
        for (int i = 0; i < N; i++) {
            ItemStack s = a.normal.getItem(i);
            if (s.isEmpty()) continue;
            v[i * 3] = BuiltInRegistries.ITEM.getId(s.getItem());
            v[i * 3 + 1] = s.getCount();
            v[i * 3 + 2] = s.getComponentsPatch().isEmpty() ? 0 : 1;
        }
        return v;
    }

    /** Lo que hay en el inventario normal, una línea por casilla, con los ítems por su nombre. */
    public static String contenido(Object azar) {
        StringBuilder sb = new StringBuilder();
        for (ItemStack s : ((Azar) azar).normal.getItems()) sb.append(Detalles.escribir(s)).append('\n');
        return sb.toString();
    }

    /** Pone en el inventario normal lo mismo que Rust acaba de poner en el suyo. */
    public static void ponerNormal(Object azar, int i, int objeto, int cantidad, int dano, String datos) {
        Azar a = (Azar) azar;
        java.util.Arrays.fill(a.sueltas, null); // ver imitarRust
        a.normal.getItems().set(i, Detalles.crear(objeto, cantidad, dano, datos));
    }

    public static void revisar(Object azar) {
        ((Azar) azar).ultima = "Rust";
        ((Azar) azar).comparar();
    }

    /** Repite en el inventario normal lo que Rust acaba de hacer en el suyo. */
    public static void imitarRust(Object azar, int op, int i, int j, int n) {
        Azar a = (Azar) azar;
        // Las referencias viejas dejan de valer cuando Rust cambia el contenido: no se comparan más.
        java.util.Arrays.fill(a.sueltas, null);
        a.ultima = "Rust " + op + " i=" + i + " j=" + j + " n=" + n;
        var casillas = a.normal.getItems(); // sin setItem, que además recorta las pilas demasiado grandes
        switch (op) {
            case 0 -> { ItemStack s = casillas.get(i).copy(); casillas.set(i, ItemStack.EMPTY); casillas.set(j, s); }
            case 1 -> { ItemStack s = casillas.get(i).copy(); s.shrink(n); casillas.set(i, s.isEmpty() ? ItemStack.EMPTY : s); }
            case 2 -> casillas.set(i, new ItemStack(BuiltInRegistries.ITEM.byId(j), n));
            default -> throw new IllegalArgumentException();
        }
        a.comparar();
    }
}
