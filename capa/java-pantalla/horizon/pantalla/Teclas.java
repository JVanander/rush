package horizon.pantalla;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Las teclas y los botones del ratón que el jugador tiene apretados. El teclado lo lee Horizon y avisa de
 * cada cambio; un mod lo pregunta desde un globo de ayuda, una pantalla o en cada tic.
 */
public final class Teclas {
    private Teclas() { }

    private static final int PRIMERA = InputConstants.KEY_LCONTROL, ULTIMA = PRIMERA + 7; // las ocho que se aprietan junto con otras

    private static final byte[] TECLAS = new byte[512]; // tantas como cuenta SDL, la librería que usa Minecraft
    private static volatile int juntas;  // 1 Mayúsculas, 2 Control, 4 Alt, 8 la del sistema
    private static volatile int botones; // como los cuenta SDL: 1 izquierdo, 2 medio, 4 derecho, 8 y 16 los del costado

    static void son(int cuales) { juntas = cuales; }

    /** @param nombre como la llama Minecraft: "key.keyboard.a" */
    static void tecla(String nombre, boolean abajo) {
        int n = InputConstants.getKey(nombre).getValue();
        if (n > 0 && n < TECLAS.length) TECLAS[n] = (byte) (abajo ? 1 : 0);
        juntas = juntas; // para que los demás hilos lo vean
    }

    /** @param cual 0 izquierdo, 1 derecho, 2 medio, y desde el 3 los del costado */
    static void boton(int cual, boolean abajo) {
        int bit = switch (cual) { case 0 -> 1; case 1 -> 4; case 2 -> 2; default -> cual < 8 ? 1 << cual : 0; };
        botones = abajo ? botones | bit : botones & ~bit;
    }

    // ---- Las teclas que agregan los mods ----

    /** Las que no trae Minecraft, por su nombre. Horizon las muestra en Controles y ahí se pueden cambiar. */
    private static Map<String, KeyMapping> propias() {
        if (propias == null) {
            Options o = ClienteMudo.solo().options;
            Set<Object> suyas = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Field f : Options.class.getDeclaredFields()) {
                if (f.getName().equals("keyMappings") || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() == KeyMapping.class) suyas.add(Fuerza.leer(Options.class, f.getName(), o));
                else if (f.getType() == KeyMapping[].class) suyas.addAll(List.of((KeyMapping[]) Fuerza.leer(Options.class, f.getName(), o)));
            }
            Map<String, KeyMapping> r = new TreeMap<>(Fuerza.<Map<String, KeyMapping>>leer(KeyMapping.class, "ALL", null));
            r.values().removeIf(suyas::contains);
            propias = r;
        }
        return propias;
    }
    private static Map<String, KeyMapping> propias;

    /** Una línea por tecla: "tecla|key.crawl|key.keyboard.left.alt|key.category.minecraft.movement". Se escribe al compilar, porque Horizon las pide antes de arrancar Java. */
    static String lista() {
        StringBuilder r = new StringBuilder();
        propias().forEach((n, k) -> r.append("tecla|").append(n).append('|').append(k.getDefaultKey().getName()).append('|')
                .append(k.getCategory().label().getContents() instanceof TranslatableContents c ? c.getKey() : "").append('\n'));
        return r.toString();
    }

    /** Lo que le pasó a una: si quedó apretada, y cuántas veces la apretaron. Así lo leen los mods con isDown() y consumeClick(). */
    static void propia(String nombre, boolean abajo, int veces) {
        KeyMapping k = propias().get(nombre);
        if (k == null) return;
        k.setDown(abajo);
        if (veces > 0) Fuerza.numero(KeyMapping.class, "clickCount", k, Fuerza.<Integer>leer(KeyMapping.class, "clickCount", k) + veces);
    }

    public static int botones() { return botones; }

    /** @param cual el número que usa Minecraft. Mayúsculas, Control, Alt y la del sistema valen por las de los dos lados. */
    public static boolean apretada(int cual) {
        int j = juntas;
        if (cual < PRIMERA || cual > ULTIMA) return cual > 0 && cual < TECLAS.length && TECLAS[cual] != 0;
        int bit = switch ((cual - PRIMERA) % 4) { case 0 -> 2; case 1 -> 1; case 2 -> 4; default -> 8; };
        return (j & bit) != 0;
    }
}
