package horizon.juego;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Los comandos que agregan los mods.
 *
 * Un comando de Minecraft es un árbol: "/tarea" tiene ramas como "lista" o "borrar", y cada rama sabe
 * leer lo suyo, completarlo y hacer algo. Ese árbol se queda aquí, entero. Horizon solo aprende dónde
 * empieza cada uno; lo que se escribe después le llega a Java tal cual, y es el código del mod el que
 * lo lee, lo completa y contesta.
 */
public final class Comandos {
    private Comandos() { }

    private static volatile CommandDispatcher<CommandSourceStack> todos;
    private static volatile Set<CommandNode<?>> deMinecraft = Set.of();

    /** Minecraft ya puso los suyos y los mods todavía no: ver ComandosMixin. */
    public static void deMinecraft(CommandDispatcher<CommandSourceStack> d) {
        Set<CommandNode<?>> s = Collections.newSetFromMap(new IdentityHashMap<>());
        juntar(d.getRoot(), s);
        deMinecraft = s;
        todos = d;
    }
    private static void juntar(CommandNode<?> n, Set<CommandNode<?>> s) { if (s.add(n)) n.getChildren().forEach(h -> juntar(h, s)); }

    /**
     * Dónde empieza cada comando de los mods, uno por línea: "comando|tarea|0|1|1". Los números son qué
     * permiso pide (0 a 4), si vale escribirlo solo, y si puede llevar algo detrás. Se pregunta al
     * compilar, porque Horizon los registra antes de que Java esté listo.
     */
    public static String lista(MinecraftServer s) {
        List<String> r = new ArrayList<>();
        if (todos != null) buscar(todos.getRoot(), "", s.createCommandSourceStack(), r);
        return String.join("\n", r);
    }

    private static void buscar(CommandNode<CommandSourceStack> n, String camino, CommandSourceStack prueba, List<String> r) {
        for (CommandNode<CommandSourceStack> h : n.getChildren()) {
            String c = camino.isEmpty() ? h.getName() : camino + ' ' + h.getName();
            boolean nuevo = !deMinecraft.contains(h);
            if (nuevo && h instanceof LiteralCommandNode) r.add(linea("comando", c, nivel(h, prueba), h));
            else if (nuevo) System.err.println("[rush] un mod le agrega algo a un comando de Minecraft y todavía no se puede: /" + camino + " <" + h.getName() + ">");
            else if (h instanceof LiteralCommandNode) buscar(h, c, prueba, r); // un mod pudo agregarle una rama a uno de Minecraft
        }
    }

    static String linea(String clase, String camino, int nivel, CommandNode<?> n) {
        return clase + '|' + camino + '|' + nivel + '|' + (n.getCommand() != null ? 1 : 0) + '|' + (n.getChildren().isEmpty() && n.getRedirect() == null ? 0 : 1);
    }

    /** El menor permiso que lo deja usar. Si pide otra cosa, como que lo escriba un jugador, 0: ya le dirá el mod a quien no pueda. */
    private static int nivel(CommandNode<CommandSourceStack> n, CommandSourceStack prueba) {
        for (int i = 0; i <= 4; i++) {
            try { if (n.canUse(prueba.withPermission(permiso(i)))) return i; } catch (RuntimeException e) { return 0; }
        }
        return 0;
    }

    static PermissionSet permiso(int nivel) { return LevelBasedPermissionSet.forLevel(PermissionLevel.byId(Math.clamp(nivel, 0, 4))); }

    // ---- Correrlos ----

    /** Lo que contesta el comando que está corriendo. Se guarda hasta el final, porque la última línea puede ser por qué falló. */
    private static List<Component> dicho;

    /** Quien recibe lo que contesta un comando. Horizon decide a quién mostrárselo, según las reglas del mundo. */
    private record Oyente(JugadorRust j) implements CommandSource {
        @Override public void sendSystemMessage(Component c) {
            if (dicho != null) dicho.add(c);
            else if (j != null) j.sendSystemMessage(c); // contestó más tarde
        }
        @Override public boolean acceptsSuccess() { return true; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return true; }
    }
    private static final CommandSource NADIE = new Oyente(null);
    static CommandSource oyente(JugadorRust j) { return new Oyente(j); }

    /** Lo corre un jugador, desde ese lugar. "Nivel" es el permiso con que corre: puede no ser el suyo. */
    public static long comando(String linea, int nivel, double x, double y, double z, float giro, float inclinacion, long hora, long azar) {
        return Toques.conJugador(hora, azar, "comando", new Object[]{Correo.hex(linea.getBytes(StandardCharsets.UTF_8)), nivel, x, y, z, giro, inclinacion}, j -> {
            correr(j.createCommandSourceStack().withPermission(permiso(nivel)), linea, new Vec3(x, y, z), new Vec2(inclinacion, giro));
            return 0;
        });
    }

    /** Lo corre un bloque de comandos, una función, la consola... "Como" es la criatura que lo hace, si alguna. */
    public static long comandoDeNadie(String linea, int nivel, int como, double x, double y, double z, float giro, float inclinacion, long hora, long azar) {
        int antes = Bloques.entrar(Bloques.TODO, hora, azar);
        Bloques.anotar(null, azar, "comandoDeNadie", (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), Correo.hex(linea.getBytes(StandardCharsets.UTF_8)), nivel, como, x, y, z, giro, inclinacion);
        try {
            CommandSourceStack s = Bloques.nivel.getServer().createCommandSourceStack().withSource(NADIE).withLevel(Bloques.nivel).withPermission(permiso(nivel));
            Entity e = como > 0 ? Huespedes.traer(como) : null;
            correr(e == null ? s : s.withEntity(e), linea, new Vec3(x, y, z), new Vec2(inclinacion, giro));
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, 0); }
        return azar;
    }

    private static void correr(CommandSourceStack s, String linea, Vec3 donde, Vec2 giro) {
        List<Component> antes = dicho, mio = dicho = new ArrayList<>();
        boolean[] bien = {false};
        try {
            s.getServer().getCommands().performPrefixedCommand(s.withPosition(donde).withRotation(giro).withCallback((salio, cuanto) -> bien[0] |= salio), linea);
        } finally { dicho = antes; }
        for (int i = 0; i < mio.size(); i++) {
            String texto = json(mio.get(i));
            boolean falla = !bien[0] && i == mio.size() - 1;
            Bloques.contestar(falla + " " + Correo.hex(texto.getBytes(StandardCharsets.UTF_8)));
            if (!Testigo.puro) Salidas.contestar(texto, falla);
        }
    }

    /** Un texto como lo escribe Minecraft. */
    static String json(Component c) {
        return net.minecraft.network.chat.ComponentSerialization.CODEC.encodeStart(Bloques.nivel.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), c).getOrThrow().toString();
    }

    // ---- Completarlos ----

    /**
     * Cómo podría seguir lo que un jugador está escribiendo. Lo llama la caja del chat, desde cualquier
     * hilo. Una línea por cada opción: desde qué letra reemplaza, qué pone y qué dice su ayuda, separadas
     * por una tabulación.
     */
    public static String completar(long alto, long bajo, String texto) {
        if (Bloques.nivel == null) return "";
        Thread.currentThread().setContextClassLoader(Comandos.class.getClassLoader());
        var j = Bloques.nivel.getServer().getPlayerList().getPlayer(new UUID(alto, bajo));
        return j == null ? "" : opciones(() -> Segun.completar(j, texto).get(300, TimeUnit.MILLISECONDS));
    }

    /** También lo usa Sesion, para los comandos del cliente. */
    static String opciones(java.util.concurrent.Callable<Suggestions> f) {
        try {
            StringBuilder sb = new StringBuilder();
            for (Suggestion s : f.call().getList()) {
                String ayuda = s.getTooltip() == null ? "" : s.getTooltip().getString();
                sb.append(s.getRange().getStart()).append('\t').append(s.getText()).append('\t').append(ayuda.replace('\n', ' ').replace('\t', ' ')).append('\n');
            }
            return sb.toString();
        } catch (Exception e) { return ""; } // a medio escribir, un mod puede tropezar con casi cualquier cosa
    }
}
