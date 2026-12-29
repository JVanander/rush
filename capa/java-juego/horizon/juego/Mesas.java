package horizon.juego;

import horizon.capa.Injertos;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * El yunque, la mesa de encantar, los orbes que se juntan y lo que el jugador lanza, con lo que los mods les cambian.
 *
 * Las pantallas y las cosas son de Horizon. En cada momento, aquí se arma la misma mesa de Minecraft con los mismos
 * objetos, corre su código y se contesta cuánto cuesta, qué sale o cuánta experiencia queda.
 */
public final class Mesas {
    private Mesas() { }

    static final int YUNQUE = 1, SACA = 2, ENCANTA = 4, ORBES = 8, LANZA = 16;

    // ---- El yunque ----

    private static AnvilMenu yunque(Player j, byte[] a, byte[] b, String nombre) {
        // Sin lugar: no se gasta ni suena. Eso lo hace Horizon.
        AnvilMenu m = new AnvilMenu(1, j.getInventory(), ContainerLevelAccess.NULL);
        Interno.poner(AnvilMenu.class, "itemName", m, nombre);
        m.getSlot(0).set(Bloques.entidades().item(a));
        m.getSlot(1).set(b == null ? ItemStack.EMPTY : Bloques.entidades().item(b));
        return m;
    }

    /** Lo que sale de juntar esas dos cosas (AnvilMenu.createResult): cuántos niveles, cuántos materiales, y el objeto. */
    public static byte[] yunque(byte[] a, byte[] b, String nombre, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        JugadorRust j = Bloques.jugador();
        Bloques.anotar(j, Bloques.SIN_AZAR, "yunque", 0, 0, 0, Toques.hex(a), Toques.hex(b), letras(nombre));
        try {
            byte[] r = cuesta(j, a, b, nombre);
            Bloques.contestar("yunque " + Toques.hex(r));
            return r;
        } finally { Bloques.salir(antes, 0); }
    }

    /** También lo usa Prediccion, para el precio que se ve en la pantalla. La cuenta que vale es la de arriba. */
    static byte[] cuesta(Player j, byte[] a, byte[] b, String nombre) {
        AnvilMenu m = yunque(j, a, b, nombre);
        ItemStack s = m.getSlot(m.getResultSlot()).getItem();
        byte[] sale = s.isEmpty() ? new byte[0] : Bloques.item(s);
        return ByteBuffer.allocate(8 + sale.length).putInt(m.getCost()).putInt(Interno.<Integer>leer(AnvilMenu.class, "repairItemCountCost", m)).put(sale).array();
    }

    /** Sacó lo que hizo el yunque. Horizon ya cobró: aquí se le devuelven los niveles y cobra Minecraft, con los mods. */
    public static long sacaDelYunque(byte[] a, byte[] b, byte[] sale, int cuesta, long hora, long azar) {
        return Toques.conJugador(hora, azar, "sacaDelYunque", new Object[]{Toques.hex(a), Toques.hex(b), Toques.hex(sale), cuesta}, j -> {
            if (j.hasInfiniteMaterials()) return 0;
            j.experienceLevel += cuesta;
            AnvilMenu m = yunque(j, a, b, null);
            Interno.<DataSlot>leer(AnvilMenu.class, "cost", m).set(cuesta);
            Interno.llamar(AnvilMenu.class, "onTake", m, new Class<?>[]{Player.class, ItemStack.class}, j, Bloques.entidades().item(sale));
            return 1;
        });
    }

    // ---- La mesa de encantar ----

    /** Encantó algo, y Horizon ya cobró esos niveles. "Pedían" es lo que decía cada una de las tres opciones. */
    public static long encanta(byte[] que, int cobro, int pide1, int pide2, int pide3, long hora, long azar) {
        return Toques.conJugador(hora, azar, "encanta", new Object[]{Toques.hex(que), cobro, pide1, pide2, pide3}, j -> {
            if (j.hasInfiniteMaterials()) return 0;
            j.experienceLevel += cobro;
            EnchantmentMenu m = new EnchantmentMenu(1, j.getInventory());
            m.costs[0] = pide1; m.costs[1] = pide2; m.costs[2] = pide3;
            Injertos.alPrincipio(() -> m, Injertos.ENCANTAR, "clickMenuButton", null, false, j, cobro - 1);
            j.onEnchantmentPerformed(Bloques.entidades().item(que), cobro);
            return 1;
        });
    }

    // ---- Los orbes de experiencia ----

    /** Los que un mod juntó a su manera: puede guardar adentro algo que Horizon no conoce. */
    private static final Map<Integer, ExperienceOrb> JUNTOS = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, ExperienceOrb> e) { return size() > 512; }
    };
    static void olvidar() { JUNTOS.clear(); }

    /** El orbe con ese número. Si aquí hay uno y todavía vale lo que dice Horizon, es ese. */
    static ExperienceOrb orbe(int id, int valor, int cuenta, double x, double y, double z) {
        ExperienceOrb o = JUNTOS.remove(id);
        if (o == null || o.getValue() != valor || cuenta != 1) {
            o = new ExperienceOrb(Bloques.nivel, x, y, z, valor);
            o.setId(id);
            Interno.poner(ExperienceOrb.class, "count", o, cuenta);
        }
        o.snapTo(x, y, z);
        return o;
    }

    /** ¿Se juntan? "Otro" es 0 si todavía no ha nacido. (ExperienceOrb.canMerge) */
    public static boolean seJuntan(int id, int otro, int valor, int suyo, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        Bloques.anotar(null, Bloques.SIN_AZAR, "seJuntan", 0, 0, 0, id, otro, valor, suyo);
        try {
            ExperienceOrb a = new ExperienceOrb(Bloques.nivel, 0, 0, 0, valor);
            a.setId(id);
            boolean r;
            if (otro == 0) r = Interno.<Boolean>llamar(ExperienceOrb.class, "canMerge", null, new Class<?>[]{ExperienceOrb.class, int.class, int.class}, a, id, suyo); // el sorteo de a cuál se une ya lo hizo Horizon
            else {
                ExperienceOrb b = new ExperienceOrb(Bloques.nivel, 0, 0, 0, suyo);
                b.setId(otro);
                r = Interno.<Boolean>llamar(ExperienceOrb.class, "canMerge", a, new Class<?>[]{ExperienceOrb.class}, b);
            }
            Bloques.contestar("juntan " + r);
            return r;
        } finally { Bloques.salir(antes, 0); }
    }

    /**
     * Un orbe se come a otro (ExperienceOrb.merge). Un mod puede juntar los que valen distinto, y Horizon solo sabe de un
     * valor y cuántos hay: en ese caso queda uno solo que vale por todos.
     *
     * @return su valor y su cuenta, o null si no cabe
     */
    public static int[] junta(int id, int valor, int cuenta, int otro, int suyo, int suyos, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        Bloques.anotar(null, Bloques.SIN_AZAR, "junta", 0, 0, 0, id, valor, cuenta, otro, suyo, suyos);
        try {
            ExperienceOrb a = orbe(id, valor, cuenta, 0, 0, 0), b = orbe(otro, suyo, suyos, 0, 0, 0);
            Interno.llamar(ExperienceOrb.class, "merge", a, new Class<?>[]{ExperienceOrb.class}, b);
            int queda = Interno.<Integer>leer(ExperienceOrb.class, "count", a);
            long todo = (long) valor * cuenta + (long) suyo * suyos;
            int[] r = a.getValue() == valor && valor == suyo ? new int[]{valor, queda} : todo > Short.MAX_VALUE ? null : new int[]{(int) todo, 1};
            if (r != null && a.getValue() == r[0] && r[1] == 1) JUNTOS.put(id, a);
            Bloques.contestar("junta " + java.util.Arrays.toString(r).replace(" ", ""));
            return r;
        } finally { Bloques.salir(antes, 0); }
    }

    // ---- Lo que lanza el jugador ----

    /**
     * Lanzó algo, y ya está en el aire. Corre el drop de Minecraft con una copia, para saber cómo saldría con los mods.
     *
     * @return su impulso, cuánto hay que esperar para recogerlo y cuántos son, o null si un mod no lo deja salir
     */
    public static double[] lanza(byte[] que, boolean suyo, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        JugadorRust j = Bloques.jugador();
        Bloques.anotar(j, Bloques.SIN_AZAR, "lanza", 0, 0, 0, Toques.hex(que), suyo);
        try {
            // El de la tecla de soltar: ahí un mod puede impedirlo antes de que salga de la mano.
            if (suyo && Injertos.alPrincipio(() -> j, Injertos.JUGADOR_SERVIDOR, "drop(Z)", "fabric-", null, false)) { Bloques.contestar("lanza null"); return null; }
            j.getRandom().setSeed(hora);
            ItemEntity[] sale = {null};
            List<ItemEntity> todas = Golpes.recogiendo(() -> sale[0] = j.drop(Bloques.entidades().item(que), suyo, net.minecraft.util.Prediction.SERVER_ONLY));
            ItemEntity e = sale[0];
            if (e == null && !todas.isEmpty()) e = todas.getFirst();
            double[] r = e == null || e.isRemoved() ? null : new double[]{e.getDeltaMovement().x, e.getDeltaMovement().y, e.getDeltaMovement().z,
                    Interno.<Integer>leer(ItemEntity.class, "pickupDelay", e), e.getItem().getCount()};
            Bloques.contestar("lanza " + java.util.Arrays.toString(r).replace(" ", ""));
            return r;
        } finally { Bloques.salir(antes, 0); }
    }

    // ---- Lo que se pregunta una sola vez, al arrancar ----

    static int cuales() {
        return (Injertos.cambiado(Injertos.YUNQUE, "createResult") ? YUNQUE : 0) | (Injertos.cambiado(Injertos.YUNQUE, "onTake") ? SACA : 0)
                | (Injertos.cambiado(Injertos.ENCANTAR, "clickMenuButton") || Injertos.cambiado(Injertos.JUGADOR, "onEnchantmentPerformed") ? ENCANTA : 0)
                | (Injertos.cambiado(Injertos.ORBE, "canMerge") || Injertos.cambiado(Injertos.ORBE, "merge") ? ORBES : 0)
                | (Injertos.cambiado(Injertos.JUGADOR_SERVIDOR, "drop") || Injertos.cambiado(Injertos.JUGADOR, "drop") || Injertos.cambiado(Injertos.VIVA, "createItemStackToDrop") ? LANZA : 0)
                | Puertas.cuales();
    }

    // ---- El árbitro ----

    private static String letras(String s) { return s == null ? "-" : java.util.HexFormat.of().formatHex(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "."; }
    private static String deLetras(String s) { return s.equals("-") ? null : new String(java.util.HexFormat.of().parseHex(s.substring(0, s.length() - 1)), java.nio.charset.StandardCharsets.UTF_8); }
    private static byte[] b(String s) { return s.equals("-") ? null : java.util.HexFormat.of().parseHex(s); }

    static long repetir(String[] t, int[] n, long hora, long azar) {
        return switch (t[6]) {
            case "yunque" -> Toques.sinResultado(azar, () -> yunque(b(t[7]), b(t[8]), deLetras(t[9]), hora));
            case "sacaDelYunque" -> sacaDelYunque(b(t[7]), b(t[8]), b(t[9]), n[10], hora, azar);
            case "encanta" -> encanta(b(t[7]), n[8], n[9], n[10], n[11], hora, azar);
            case "seJuntan" -> Toques.sinResultado(azar, () -> seJuntan(n[7], n[8], n[9], n[10], hora));
            case "junta" -> Toques.sinResultado(azar, () -> junta(n[7], n[8], n[9], n[10], n[11], n[12], hora));
            case "lanza" -> Toques.sinResultado(azar, () -> lanza(b(t[7]), n[8] == 1, hora));
            default -> throw new IllegalArgumentException("el árbitro no sabe repetir " + t[6]);
        };
    }
}
