package horizon.juego;

import horizon.capa.Ligados;
import horizon.capa.MemoriaRust;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;

/**
 * Una lista de pilas de ítems cuyo contenido vive en casillas de Rust.
 *
 * Se mete dentro del NonNullList que ya usa cada inventario de Minecraft, así
 * que el inventario, y los mods que lo cambian, siguen usando su código.
 *
 * Rust sabe qué ítem hay y cuántos. Los detalles que no entiende (un nombre, un
 * encantamiento) se quedan en Java; Rust guarda una "ficha", un número que los
 * representa, y la mueve junto con el ítem.
 */
public final class InventarioRust extends AbstractList<ItemStack> implements RandomAccess {

    // ---- Partes privadas de Minecraft que hacen falta ----
    private static final VarHandle POS, VERSION, ITEM, DETALLES, POS_DETALLES, VERSION_DETALLES, PARCHE, LISTA;
    private static final MethodHandle NUEVA_PILA;

    static {
        try {
            var yo = MethodHandles.lookup();
            var pila = MethodHandles.privateLookupIn(ItemStack.class, yo);
            var mapa = MethodHandles.privateLookupIn(PatchedDataComponentMap.class, yo);
            POS = pila.findVarHandle(ItemStack.class, "horizon$pos", long.class);
            VERSION = pila.findVarHandle(ItemStack.class, "horizon$version", int.class);
            ITEM = pila.findVarHandle(ItemStack.class, "item", Holder.class);
            DETALLES = pila.findVarHandle(ItemStack.class, "components", PatchedDataComponentMap.class);
            POS_DETALLES = mapa.findVarHandle(PatchedDataComponentMap.class, "horizon$pos", long.class);
            VERSION_DETALLES = mapa.findVarHandle(PatchedDataComponentMap.class, "horizon$version", int.class);
            PARCHE = mapa.findVarHandle(PatchedDataComponentMap.class, "patch", Reference2ObjectMap.class);
            LISTA = MethodHandles.privateLookupIn(NonNullList.class, yo).findVarHandle(NonNullList.class, "list", List.class);
            NUEVA_PILA = pila.findConstructor(ItemStack.class,
                    MethodType.methodType(void.class, Holder.class, int.class, PatchedDataComponentMap.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
        Ligados.alCambiarLista = InventarioRust::reconectar;
        Ligados.alCambiar = (detalles, pos) -> anotarFicha((PatchedDataComponentMap) detalles, pos);
    }

    // ---- Fichas: detalles que Rust guarda sin entenderlos. La 0 es "sin detalles". ----
    // Cada ficha tiene su propia copia, así una pila vieja, de antes de que Rust moviera
    // el ítem, no puede cambiarlos. Minecraft no duplica nada hasta que alguien escribe.
    private static final List<PatchedDataComponentMap> FICHAS = new ArrayList<>(List.of(new PatchedDataComponentMap(net.minecraft.core.component.DataComponentMap.EMPTY)));
    private static final List<Integer> LIBRES = new ArrayList<>();

    private static int nuevaFicha(PatchedDataComponentMap original) {
        PatchedDataComponentMap d = original.copy();
        if (LIBRES.isEmpty()) { FICHAS.add(d); return FICHAS.size() - 1; }
        int f = LIBRES.removeLast();
        FICHAS.set(f, d);
        return f;
    }

    /** Rust la llama cuando destruye un ítem con detalles. */
    public static void liberarFicha(int f) {
        if (f <= 0) return;
        if (FICHAS.get(f) == null) throw new IllegalStateException("la ficha " + f + " ya estaba libre");
        FICHAS.set(f, null);
        LIBRES.add(f);
    }

    public static int fichasEnUso() { return FICHAS.size() - 1 - LIBRES.size(); }

    public static PatchedDataComponentMap detalles(int ficha) { return FICHAS.get(ficha); }

    /** Deja en la casilla la ficha que corresponde a esos detalles, o 0 si no tienen nada especial. */
    private static void anotarFicha(PatchedDataComponentMap d, long p) {
        int f = MemoriaRust.leerInt(p + Ligados.FICHA);
        boolean especial = !((Reference2ObjectMap<?, ?>) PARCHE.get(d)).isEmpty();
        if (especial && f == 0) MemoriaRust.escribirInt(p + Ligados.FICHA, nuevaFicha(d));
        if (especial && f != 0) FICHAS.set(f, d.copy());
        if (!especial && f != 0) { liberarFicha(f); MemoriaRust.escribirInt(p + Ligados.FICHA, 0); }
    }

    // ---- Enlazar ----

    private static final class Enlace {
        final Object dueno;
        final Field campo;
        final InventarioRust lista;
        NonNullList<?> actual; // el NonNullList que tiene ahora nuestra lista por dentro

        Enlace(Object dueno, Field campo, InventarioRust lista, NonNullList<?> actual) {
            this.dueno = dueno; this.campo = campo; this.lista = lista; this.actual = actual;
        }
    }

    /** dueño -> sus inventarios conectados. Compara por identidad: dos barriles iguales son dos barriles. */
    private static final Map<Object, List<Enlace>> ENLACES = new IdentityHashMap<>();

    /**
     * Conecta el inventario 'campo' de 'dueno' con n casillas de Rust. Si una
     * casilla ya tiene algo, manda Rust; si está vacía, se copia lo de Java.
     */
    public static void enlazar(Object dueno, String campo, long pos) throws ReflectiveOperationException {
        Field f = null;
        for (Class<?> c = dueno.getClass(); f == null && c != null; c = c.getSuperclass()) {
            for (Field x : c.getDeclaredFields()) if (x.getName().equals(campo)) f = x;
        }
        if (f == null) throw new NoSuchFieldException(dueno.getClass() + "." + campo);
        f.setAccessible(true);
        NonNullList<?> lista = (NonNullList<?>) f.get(dueno);
        List<?> antes = List.copyOf(lista);
        InventarioRust r = new InventarioRust(pos, antes.size());
        ponerLista(lista, r);
        for (int i = 0; i < antes.size(); i++) if (r.get(i) == ItemStack.EMPTY) r.set(i, (ItemStack) antes.get(i));
        ENLACES.computeIfAbsent(dueno, k -> new ArrayList<>()).add(new Enlace(dueno, f, r, lista));
    }

    private static final Field CAMPO_LISTA;

    static {
        try {
            CAMPO_LISTA = NonNullList.class.getDeclaredField("list"); // es final: un VarHandle no deja escribirlo
            CAMPO_LISTA.setAccessible(true);
        } catch (NoSuchFieldException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static void ponerLista(NonNullList<?> lista, List<?> interior) throws IllegalAccessException {
        CAMPO_LISTA.set(lista, interior);
    }

    /**
     * Minecraft cambió una lista entera por otra, por ejemplo al cargar un barril
     * del disco. Manda la nueva: su contenido pasa a las casillas de Rust. La
     * vieja se queda en Java con lo que tenía, por si alguien la guardó.
     */
    private static void reconectar(Object dueno, Object nueva) {
        List<Enlace> suyos = ENLACES.get(dueno);
        if (suyos == null) return;
        try {
            for (Enlace e : suyos) {
                if (e.campo.get(dueno) != nueva || e.actual == nueva) continue;
                InventarioRust r = e.lista;
                NonNullList<ItemStack> lista = (NonNullList<ItemStack>) nueva;
                if (lista == null || lista.size() != r.size() || LISTA.get(lista) instanceof InventarioRust)
                    throw new IllegalStateException("no se puede reconectar " + dueno + ": la lista nueva "
                            + (lista == null ? "es null" : lista.size() != r.size() ? "tiene otro tamaño" : "ya es de otro inventario"));
                ItemStack[] entran = lista.toArray(new ItemStack[0]);
                ItemStack[] salen = new ItemStack[entran.length];
                for (int i = 0; i < salen.length; i++) salen[i] = r.set(i, ItemStack.EMPTY);
                ponerLista(e.actual, Arrays.asList(salen));
                for (int i = 0; i < entran.length; i++) r.set(i, entran[i]);
                ponerLista(lista, r);
                e.actual = lista;
            }
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Hay que llamarla cuando el bloque deja de existir. Lo que tenía vuelve a Java. */
    public static void desenlazar(Object dueno) throws IllegalAccessException {
        List<Enlace> suyos = ENLACES.remove(dueno);
        if (suyos == null) return;
        for (Enlace e : suyos) {
            ItemStack[] salen = new ItemStack[e.lista.size()];
            for (int i = 0; i < salen.length; i++) salen[i] = e.lista.set(i, ItemStack.EMPTY);
            ponerLista(e.actual, Arrays.asList(salen));
        }
    }

    /**
     * Rust la llama al terminar su trabajo Java, antes de mirar las casillas.
     * Cierra los casos raros y avisa si un inventario dejó de estar conectado.
     */
    public static void sincronizar() throws IllegalAccessException {
        for (Alias a : List.copyOf(ALIAS)) {
            a.lista.get(a.i); // si Rust cambió esa casilla, deja de ser un alias
            if (ALIAS.contains(a)) a.lista.copiarAlias(a);
        }
        for (List<Enlace> suyos : ENLACES.values()) for (Enlace e : suyos) {
            if (LISTA.get((NonNullList<?>) e.campo.get(e.dueno)) != e.lista)
                throw new IllegalStateException("alguien cambió la lista entera de " + e.dueno + ": ya no está conectada a Rust");
        }
    }

    // ---- La misma pila en dos casillas ----
    // Pasa un instante en código normal: destino.setItem(j, pila); origen.setItem(i, EMPTY).
    // La pila queda ligada a una de las casillas, y las demás se anotan aquí.

    private record Alias(InventarioRust lista, int i, ItemStack pila) { }

    private static final List<Alias> ALIAS = new ArrayList<>();

    private Alias alias(int i) {
        for (Alias a : ALIAS) if (a.lista == this && a.i == i) return a;
        return null;
    }

    private void copiarAlias(Alias a) {
        long p = pos(a.i);
        PatchedDataComponentMap d = (PatchedDataComponentMap) DETALLES.get(a.pila);
        quitarFicha(p);
        MemoriaRust.escribirInt(p + Ligados.CANTIDAD, a.pila.getCount());
        // Rust ve dos casillas distintas. Si cambia una, debe separarlas.
        MemoriaRust.escribirInt(p + Ligados.REPETIDA, 1);
        MemoriaRust.escribirInt((long) POS.get(a.pila) + Ligados.REPETIDA, 1);
        if (!((Reference2ObjectMap<?, ?>) PARCHE.get(d)).isEmpty()) MemoriaRust.escribirInt(p + Ligados.FICHA, nuevaFicha(d));
    }

    // ---- La lista ----

    private final long base;
    private final ItemStack[] pilas; // null = casilla vacía
    private final int[] versiones;

    private InventarioRust(long base, int n) {
        this.base = base;
        this.pilas = new ItemStack[n];
        this.versiones = new int[n];
    }

    private long pos(int i) { return base + (long) i * Ligados.TAMANO; }

    @Override
    public int size() { return pilas.length; }

    @Override
    public ItemStack get(int i) {
        ItemStack s = pilas[i];
        long p = pos(i);
        int version = MemoriaRust.leerInt(p + Ligados.VERSION);
        if (s != null) {
            if (versiones[i] == version) {
                if (!ALIAS.isEmpty()) revisarLigada(s);
                return s;
            }
            // Rust puso otra cosa en esta casilla: la pila que teníamos ya no vale.
            olvidar(i, s, p);
        }
        int id = MemoriaRust.leerInt(p + Ligados.OBJETO);
        if (id == 0) return ItemStack.EMPTY;
        Holder<Item> item = BuiltInRegistries.ITEM.get(id).orElseThrow();
        int f = MemoriaRust.leerInt(p + Ligados.FICHA);
        PatchedDataComponentMap d = f == 0 ? new PatchedDataComponentMap(item.components()) : FICHAS.get(f).copy();
        try {
            s = (ItemStack) NUEVA_PILA.invokeExact(item, MemoriaRust.leerInt(p + Ligados.CANTIDAD), d);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
        apuntar(i, s, p, version);
        return s;
    }

    @Override
    public ItemStack set(int i, ItemStack nueva) {
        ItemStack vieja = get(i);
        if (vieja == nueva) return vieja;
        long p = pos(i);
        if (vieja != ItemStack.EMPTY) soltar(i, vieja, p);
        if (nueva == ItemStack.EMPTY) {
            escribir(p, 0, 0);
            return vieja;
        }
        if ((long) POS.get(nueva) != 0 && !vigente(nueva)) desligar(nueva); // la había perdido: vale 0
        escribir(p, BuiltInRegistries.ITEM.getId(((Holder<Item>) ITEM.get(nueva)).value()), nueva.getCount());
        if ((long) POS.get(nueva) != 0) { // ya está en otra casilla
            pilas[i] = nueva;
            versiones[i] = MemoriaRust.leerInt(p + Ligados.VERSION);
            ALIAS.add(new Alias(this, i, nueva));
        } else {
            ligar(i, nueva, p);
        }
        return vieja;
    }

    private static boolean vigente(ItemStack s) {
        return MemoriaRust.leerInt((long) POS.get(s) + Ligados.VERSION) == (int) VERSION.get(s);
    }

    /** Si Rust cambió la casilla principal de una pila repetida, la pila pasa a otra de sus casillas. */
    private static void revisarLigada(ItemStack s) {
        if ((long) POS.get(s) == 0 || vigente(s)) return;
        desligar(s);
        reubicar(s, true);
    }

    private static void escribir(long p, int objeto, int cantidad) {
        MemoriaRust.escribirInt(p + Ligados.OBJETO, objeto);
        MemoriaRust.escribirInt(p + Ligados.CANTIDAD, cantidad);
        MemoriaRust.escribirInt(p + Ligados.REPETIDA, 0);
    }

    private static void quitarFicha(long p) {
        liberarFicha(MemoriaRust.leerInt(p + Ligados.FICHA));
        MemoriaRust.escribirInt(p + Ligados.FICHA, 0);
    }

    private void ligar(int i, ItemStack s, long p) {
        apuntar(i, s, p, MemoriaRust.leerInt(p + Ligados.VERSION));
        anotarFicha((PatchedDataComponentMap) DETALLES.get(s), p);
    }

    private void apuntar(int i, ItemStack s, long p, int version) {
        pilas[i] = s;
        versiones[i] = version;
        POS.set(s, p);
        VERSION.set(s, version);
        PatchedDataComponentMap d = (PatchedDataComponentMap) DETALLES.get(s);
        POS_DETALLES.set(d, p);
        VERSION_DETALLES.set(d, version);
    }

    /** La pila sale de la casilla por orden de Java: se lleva su cantidad. */
    private void soltar(int i, ItemStack s, long p) {
        pilas[i] = null;
        quitarFicha(p);
        Alias a = alias(i);
        if (a != null) { ALIAS.remove(a); return; } // sigue ligada a su otra casilla
        int cantidad = s.getCount();
        desligar(s);
        s.setCount(cantidad);
        reubicar(s, false);
    }

    /** Rust cambió el contenido: lo que había ya no es de esta pila. */
    private void olvidar(int i, ItemStack s, long p) {
        pilas[i] = null;
        Alias a = alias(i);
        if (a != null) { ALIAS.remove(a); return; }
        if ((long) POS.get(s) != p) return;
        desligar(s);
        reubicar(s, true);
    }

    /** Si la pila seguía en otra casilla, ahora vive en esa. */
    private static void reubicar(ItemStack s, boolean cantidadDeRust) {
        for (Alias a : List.copyOf(ALIAS)) {
            if (a.pila != s) continue;
            ALIAS.remove(a);
            long p = a.lista.pos(a.i);
            if (MemoriaRust.leerInt(p + Ligados.VERSION) != a.lista.versiones[a.i]) continue; // Rust también cambió esta
            quitarFicha(p);
            if (cantidadDeRust) s.setCount(MemoriaRust.leerInt(p + Ligados.CANTIDAD));
            else MemoriaRust.escribirInt(p + Ligados.CANTIDAD, s.getCount());
            a.lista.ligar(a.i, s, p);
            return;
        }
    }

    private static void desligar(ItemStack s) {
        PatchedDataComponentMap d = (PatchedDataComponentMap) DETALLES.get(s);
        if ((long) POS_DETALLES.get(d) == (long) POS.get(s)) POS_DETALLES.set(d, 0L);
        POS.set(s, 0L);
        s.setCount(0);
    }
}
