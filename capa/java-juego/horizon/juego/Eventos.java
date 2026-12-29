package horizon.juego;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Los avisos de Fabric API: "alguien hizo clic en un bloque", "se va a soltar un botín". Un mod se
 * apunta a uno y su código corre cuando pasa. Fabric los dispara desde dentro de Minecraft; aquí el
 * clic lo recibe Horizon, así que los dispara la capa.
 *
 * Se buscan por su nombre porque Fabric API es un mod más: puede no estar.
 */
public final class Eventos {
    private Eventos() { }

    private record Evento(Object llama, Method que) { }
    private static final Map<String, Evento> conocidos = new HashMap<>();
    private static final Evento NINGUNO = new Evento(null, null);
    /** Mientras Minecraft arma algo por su cuenta, el aviso que no tiene que sonar: quien lo da es Horizon. */
    private static String callado;
    static void sin(String nombre, Runnable que) {
        String antes = callado;
        callado = hay(nombre) ? nombre : null;
        try { que.run(); } finally { callado = antes; }
    }

    /** El evento de esa clase, o de uno de sus campos: "...UseBlockCallback" o "...LootTableEvents.MODIFY_DROPS". */
    @SuppressWarnings("unchecked")
    private static synchronized Evento buscar(String nombre) {
        return conocidos.computeIfAbsent(nombre, n -> {
            try {
                int i = n.lastIndexOf('.');
                boolean conCampo = n.substring(i + 1).equals(n.substring(i + 1).toUpperCase());
                Class<?> c = Class.forName(conCampo ? n.substring(0, i) : n, true, Eventos.class.getClassLoader());
                Object e = c.getField(conCampo ? n.substring(i + 1) : "EVENT").get(null);
                Object[] apuntados = (Object[]) campo(e, "handlers");
                if (apuntados.length == 0) return NINGUNO; // los mods se apuntan al arrancar, y ya arrancaron
                Class<?> tipo = apuntados.getClass().getComponentType(); // la interfaz del aviso, con un solo método que llenar
                Method que = java.util.Arrays.stream(tipo.getMethods()).filter(m -> Modifier.isAbstract(m.getModifiers())).findFirst().orElseThrow();
                que.setAccessible(true);
                Object todos = aislar(n, tipo, que, apuntados, (Function<Object, Object>) campo(e, "invokerFactory"));
                // También para cuando lo dispara Fabric por su cuenta, desde sus mixins.
                for (Class<?> k = e.getClass(); k != null; k = k.getSuperclass()) for (var f : k.getDeclaredFields()) if (f.getName().equals("invoker")) { f.setAccessible(true); f.set(e, todos); }
                return new Evento(todos, que);
            } catch (ClassNotFoundException e) { return NINGUNO; } // Fabric API no está
            catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        });
    }

    /**
     * Fabric junta a todos los apuntados en uno solo que los llama en orden y decide qué contestar. Aquí se
     * junta igual, con su misma receta, pero cada uno va envuelto: si falla se avisa una vez y vale lo que se
     * contesta cuando no hay nadie apuntado. Así un mod roto no les corta el aviso a los demás.
     */
    private static Object aislar(String nombre, Class<?> tipo, Method que, Object[] apuntados, Function<Object, Object> juntar) {
        Object nadie = juntar.apply(java.lang.reflect.Array.newInstance(tipo, 0));
        Object[] envueltos = (Object[]) java.lang.reflect.Array.newInstance(tipo, apuntados.length);
        for (int i = 0; i < apuntados.length; i++) {
            Object mod = apuntados[i];
            boolean[] avisado = {false};
            envueltos[i] = Proxy.newProxyInstance(tipo.getClassLoader(), new Class<?>[] {tipo}, (yo, m, con) -> {
                if (!Modifier.isAbstract(m.getModifiers())) return m.getDeclaringClass() == Object.class ? m.invoke(mod, con) : InvocationHandler.invokeDefault(yo, m, con);
                if (nombre.equals(callado)) return que.invoke(nadie, con);
                try { return que.invoke(mod, con); }
                catch (InvocationTargetException x) {
                    if (!avisado[0]) System.err.println("[rush] un mod falla con el aviso " + nombre.substring(nombre.lastIndexOf('.', nombre.lastIndexOf('.') - 1) + 1)
                            + " y se sigue sin él (" + mod.getClass().getName().replaceFirst("\\$\\$Lambda.*", "") + "): " + x.getCause());
                    avisado[0] = true;
                    return que.invoke(nadie, con);
                }
            });
        }
        return juntar.apply(envueltos);
    }

    private static Object campo(Object e, String nombre) throws ReflectiveOperationException {
        // Está en una clase de más arriba: Fabric tiene varias formas de guardar un evento.
        for (Class<?> c = e.getClass(); c != null; c = c.getSuperclass()) for (var f : c.getDeclaredFields()) if (f.getName().equals(nombre)) {
            f.setAccessible(true);
            return f.get(e);
        }
        throw new NoSuchFieldException(nombre + " en " + e.getClass());
    }

    /** ¿Algún mod se apuntó? */
    public static boolean hay(String nombre) { return buscar(nombre) != NINGUNO; }

    /** Lo dispara, si alguien se apuntó. Devuelve lo que contesten. */
    @SuppressWarnings("unchecked")
    public static <T> T disparar(String nombre, T siNadie, Object... con) {
        Evento e = buscar(nombre);
        if (e == NINGUNO) return siNadie;
        try { return (T) e.que.invoke(e.llama, con); }
        catch (java.lang.reflect.InvocationTargetException x) { throw x.getCause() instanceof RuntimeException r ? r : new IllegalStateException(x.getCause()); }
        catch (ReflectiveOperationException x) { throw new IllegalStateException(x); }
    }

    private static final String VIDA = "net.fabricmc.fabric.api.event.lifecycle.v1.";
    static final String EMPIEZA = VIDA + "ServerLifecycleEvents.SERVER_STARTING", EMPEZO = VIDA + "ServerLifecycleEvents.SERVER_STARTED", MUNDO = VIDA + "ServerLevelEvents.LOAD";
    static final String BLOQUE = "net.fabricmc.fabric.api.event.player.UseBlockCallback";
    static final String CRIATURA = "net.fabricmc.fabric.api.event.player.UseEntityCallback";
    static final String OBJETO = "net.fabricmc.fabric.api.event.player.UseItemCallback";
    private static final String ROMPER = "net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.";
    static final String ANTES_DE_ROMPER = ROMPER + "BEFORE", ROTO = ROMPER + "AFTER", NO_ROTO = ROMPER + "CANCELED";
    static final String GOLPE_BLOQUE = "net.fabricmc.fabric.api.event.player.AttackBlockCallback", GOLPE_CRIATURA = "net.fabricmc.fabric.api.event.player.AttackEntityCallback";
    /** En el orden en que pasan: empieza el servidor, empieza el mundo, termina el mundo, termina el servidor. */
    static final List<String> TICS = List.of(VIDA + "ServerTickEvents.START_SERVER_TICK", VIDA + "ServerTickEvents.START_LEVEL_TICK", VIDA + "ServerTickEvents.END_LEVEL_TICK", VIDA + "ServerTickEvents.END_SERVER_TICK");
    private static final String JUGADOR = "net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.";
    private static final String RED = "net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.";
    /** Los de quien entra y quien sale. Los dispara Fabric API desde lo que mete en Minecraft: ver Injertos. */
    static final List<String> PARTIDA = List.of(JUGADOR + "JOIN", JUGADOR + "LEAVE", RED + "JOIN", RED + "DISCONNECT");
    static final String BOTIN = "net.fabricmc.fabric.api.loot.v3.LootTableEvents.MODIFY_DROPS";
    public static final String AYUDA = "net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback";
}
