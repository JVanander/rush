package horizon.juego;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import horizon.capa.Injertos;
import horizon.pantalla.Tablero;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * La partida, vista por la parte de cliente de los mods: entrar, recibir mensajes, un tic cada vez, salir.
 *
 * Horizon avisa en cada tic de su ventana. Primero se reparten los mensajes que mandó el servidor, como
 * hace Minecraft, y después corre lo que los mods meten en el tic del cliente.
 */
public final class Sesion {
    private Sesion() { }

    private static final String VIDA = "net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.", RED = "net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.";
    /** En el orden en que Minecraft los dispara: empieza el tic, empieza el mundo, termina el mundo, termina el tic. */
    private static final List<String> TICS = List.of(VIDA + "START_CLIENT_TICK", VIDA + "START_LEVEL_TICK", VIDA + "END_LEVEL_TICK", VIDA + "END_CLIENT_TICK");
    private static final List<String> PARTIDA = List.of(RED + "INIT", RED + "JOIN", RED + "DISCONNECT");

    private static boolean adentro, yaCargo;

    /** ¿Algún mod hace algo en cada tic del cliente? Si ninguno, solo hay que repartir mensajes. */
    public static boolean hayTics() {
        for (String e : PARTIDA) Eventos.hay(e); // que un mod roto no les corte el aviso a los demás
        boolean si = cambiaLaLluvia() || JugadorCliente.seMueve() || Tablero.hayTic() || Injertos.hay(Injertos.CLIENTE, "tick") || Injertos.hay(Injertos.MUNDO_CLIENTE, "tick") || Injertos.hay(Injertos.MUNDO_CLIENTE, CLIMA);
        for (String e : TICS) si |= Eventos.hay(e);
        return si;
    }

    /** ¿Hay algo para el cliente, o de él para Horizon? Se puede preguntar en cualquier momento. */
    public static boolean hayMensajes() { return Correo.hayParaElCliente() || !DICHO.isEmpty(); }

    /** Un tic del cliente, con el jugador donde lo tiene Horizon. Devuelve lo mismo que {@link #sacar}. */
    public static String tic(double x, double y, double z, float giro, float inclinacion, boolean agachado, String modo, int comida, float saturacion, float vida, byte[] mano, byte[] otra, String efectos, float llueve, float truena, boolean conTics, long hora) {
        synchronized (Prediccion.class) {
            Cliente.hilo = Thread.currentThread();
            Cliente.hilo.setContextClassLoader(Sesion.class.getClassLoader());
            Vista.hora = hora;
            hablando = true;
            try {
                suena = Vista.anotando(() -> {
                    repartir();
                    if (!conTics || !adentro) return;
                    Prediccion.alguien().efectos(efectos);
                    Prediccion.nivel.setRainLevel(llueve);
                    Prediccion.nivel.setThunderLevel(truena);
                    avanzar(x, y, z, giro, inclinacion, agachado, modo, comida, saturacion, vida, mano, otra);
                });
            }
            finally { hablando = false; }
            return sacar();
        }
    }

    private static void repartir() {
        for (Correo.Carta c : Correo.paraElCliente()) {
            if (c.entra() != null) { entrar(c.entra()); continue; }
            Cliente.prestado(() -> {
                try { Prediccion.nivel.conexion().handleCustomPayload(Correo.delServidor(c)); }
                catch (RuntimeException e) { Bloques.avisar("un mod falló al recibir un mensaje en el cliente: " + e); }
                return null;
            });
        }
    }

    private static void avanzar(double x, double y, double z, float giro, float inclinacion, boolean agachado, String modo, int comida, float saturacion, float vida, byte[] mano, byte[] otra) {
        JugadorCliente j = Prediccion.alguien();
        j.estar(x, y, z, giro, inclinacion, agachado, modo, comida);
        j.getFoodData().setSaturation(saturacion);
        j.setHealth(vida);
        j.getInventory().setItem(j.getInventory().getSelectedSlot(), Prediccion.datos.item(mano));
        j.getInventory().setItem(40, Prediccion.datos.item(otra));
        Cliente.prestado(() -> {
            horizon.pantalla.ClienteMudo.mirar(j.getEyePosition(), giro, inclinacion);
            Injertos.correr(Cliente::mudo, Injertos.CLIENTE, "tick", null, () -> { Tablero.tic(); Injertos.correr(() -> Prediccion.nivel, Injertos.MUNDO_CLIENTE, "tick"); clima(); if (JugadorCliente.seMueve()) cuerpo = j.moverse(); });
            return null;
        });
    }

    private static byte[] suena;
    /** Lo que los mods hicieron sonar y volar en el último tic, como lo escribe Vista; null si nada. */
    public static byte[] suena() { return suena; }

    private static final String CLIMA = "tickWeatherEffects";
    private record Gota(BlockPos donde, boolean arriba) { }
    private static final Queue<Gota> GOTAS = new ConcurrentLinkedQueue<>();
    /** ¿Algún mod cambia cómo suena la lluvia? */
    public static boolean cambiaLaLluvia() { return Injertos.redirige(Injertos.MUNDO_CLIENTE, CLIMA); }
    /** Horizon iba a hacer sonar la lluvia ahí. "arriba" es que cae en el techo de quien la oye. */
    public static void gota(int x, int y, int z, boolean arriba) { GOTAS.add(new Gota(new BlockPos(x, y, z), arriba)); }

    private static void clima() {
        NivelCliente n = Prediccion.nivel;
        for (Gota g; (g = GOTAS.poll()) != null; ) {
            SoundEvent s = g.arriba ? SoundEvents.WEATHER_RAIN_ABOVE : SoundEvents.WEATHER_RAIN;
            float volumen = g.arriba ? 0.1F : 0.2F, tono = g.arriba ? 0.5F : 1;
            if (!Injertos.redirigir(() -> n, Injertos.MUNDO_CLIENTE, CLIMA, n, g.donde, s, SoundSource.WEATHER, volumen, tono, false)) n.playLocalSound(g.donde, s, SoundSource.WEATHER, volumen, tono, false);
        }
        Injertos.correr(() -> n, Injertos.MUNDO_CLIENTE, CLIMA);
    }

    private static volatile int cuerpo;
    /** Lo que los mods no lo dejaron hacer en el último tic. Ver {@link JugadorCliente#moverse}. */
    public static int cuerpo() { return cuerpo; }

    // ---- Lo que el mod le dice a quien juega, y lo que manda en su nombre ----

    private static final int CHAT = 0, BARRA = 1, MANDAR = 2;
    private static final Queue<String> DICHO = new ConcurrentLinkedQueue<>();

    /** En el chat de este equipo, o sobre la barra. */
    public static void decir(Component c, boolean sobreLaBarra) { DICHO.add((sobreLaBarra ? BARRA : CHAT) + Comandos.json(c)); }
    /** Solo mientras corre algo suyo: cuando se adivina un clic, lo que diga el mod ya lo va a decir el servidor. */
    static boolean habla() { return hablando; }
    private static boolean hablando;
    /** Como si lo hubiera escrito en el chat. Los comandos llevan su barra. */
    static void mandar(String linea) { DICHO.add(MANDAR + linea.replace('\n', ' ')); }

    /** Una línea por cosa, con su número delante; null si no hay nada. */
    private static String sacar() {
        if (DICHO.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (String s; (s = DICHO.poll()) != null; ) sb.append(s).append('\n');
        return sb.toString();
    }

    // ---- Los comandos que el cliente contesta sin preguntarle al servidor ----

    private static final String COMANDOS = "net.fabricmc.fabric.api.client.command.v2.";

    /** Los que agregan los mods, escritos como en {@link Comandos#lista}. */
    public static String comandos(MinecraftServer s) {
        var d = new CommandDispatcher<Object>();
        Eventos.disparar(COMANDOS + "ClientCommandRegistrationCallback", null, d, CommandBuildContext.simple(s.getWorldData().enabledFeatures()));
        return d.getRoot().getChildren().stream().map(n -> Comandos.linea("comandoCliente", n.getName(), 0, n)).collect(Collectors.joining("\n"));
    }

    /** Quien juega escribió un comando. Devuelve null si no es de ningún mod del cliente; si lo es, lo mismo que {@link #sacar}, aunque no diga nada. */
    public static String comando(String linea) {
        synchronized (Prediccion.class) {
            if (!adentro) return null;
            Thread.currentThread().setContextClassLoader(Sesion.class.getClassLoader());
            hablando = true;
            try { if (!Cliente.enElMundo(() -> propio(linea))) return null; } finally { hablando = false; }
            String dicho = sacar();
            return dicho == null ? "" : dicho;
        }
    }
    /** Los mods los atrapan al salir hacia el servidor. */
    static boolean propio(String linea) { return Injertos.correr(() -> Prediccion.nivel.conexion(), Injertos.RED_CLIENTE, "sendCommand", linea); }

    /** Cómo podría seguir uno de esos comandos. Lo mismo que {@link Comandos#completar}. */
    @SuppressWarnings("unchecked")
    public static String completar(String texto) {
        synchronized (Prediccion.class) {
            if (!adentro) return "";
            Thread.currentThread().setContextClassLoader(Sesion.class.getClassLoader());
            return Cliente.enElMundo(() -> Comandos.opciones(() -> {
                var d = (CommandDispatcher<Object>) Class.forName(COMANDOS + "ClientCommands").getMethod("getActiveDispatcher").invoke(null);
                return d.getCompletionSuggestions(d.parse(texto, Prediccion.nivel.conexion().getSuggestionsProvider())).get(300, TimeUnit.MILLISECONDS);
            }));
        }
    }

    // ---- Entrar y salir ----

    /** El servidor avisó que ya estamos adentro. */
    private static void entrar(Correo.Quien q) {
        horizon.pantalla.ClienteMudo.solo(); // la letra, el chat, las opciones: un mod puede pedirlos desde ya
        Prediccion.nacer(new GameProfile(q.uuid(), q.nombre()), q.id());
        adentro = true;
        Cliente.enElMundo(() -> {
            var c = Prediccion.nivel.conexion();
            var saludo = Correo.presentacionDelServidor(); // qué mensajes entiende el servidor, antes de que un mod quiera mandarle uno
            if (saludo != null) c.handleCustomPayload(saludo);
            if (!yaCargo) { yaCargo = true; Injertos.correr(Cliente::mudo, Injertos.CLIENTE, "onGameLoadFinished"); } // en Minecraft es al llegar al menú; aquí Java despierta después
            Injertos.correr(Cliente::mudo, Injertos.CLIENTE, "setLevel", Prediccion.nivel);
            Injertos.correr(() -> c, Injertos.RED_CLIENTE, "handleLogin");
            return null;
        });
    }

    /** Se acabó la partida, o empieza otra. */
    static void salir() {
        if (!adentro) return;
        adentro = false;
        DICHO.clear();
        Cliente.enElMundo(() -> {
            var c = Prediccion.nivel.conexion();
            Injertos.correr(() -> c.tubo, Injertos.CABLE, "handleDisconnection");
            Injertos.correr(() -> c, Injertos.RED_CLIENTE, "clearLevel");
            Injertos.correr(Cliente::mudo, Injertos.CLIENTE, "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)", null, false, false);
            return null;
        });
    }
}
