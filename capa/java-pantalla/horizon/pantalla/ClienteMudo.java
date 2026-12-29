package horizon.pantalla;

import com.mojang.blaze3d.platform.TextInputManager;
import com.mojang.blaze3d.platform.Window;
import horizon.juego.Cliente;
import horizon.juego.JugadorCliente;
import horizon.juego.Prediccion;
import horizon.juego.Sesion;
import net.minecraft.client.Camera;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.InputType;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Options;
import net.minecraft.client.User;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.WritableRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Lo mínimo del cliente de Minecraft que una pantalla da por hecho: la letra, el
 * jugador, el sonido y a quién avisarle que se apretó un botón. No hay ventana, ni
 * tarjeta gráfica, ni conexión: el cliente de verdad es Horizon.
 */
public final class ClienteMudo {
    private ClienteMudo() { }

    static final int NADA = Integer.MIN_VALUE;
    static int boton = NADA; // el último botón del menú que apretó una pantalla

    private static Minecraft mc;
    static RatonMudo raton;

    /**
     * Las pantallas del juego. Del arranque del cliente solo se corre esta parte: el resto
     * prepara modelos y partículas, que aquí no se usan. Los mods agregan las suyas después,
     * y antes de que se abra la primera pantalla.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void pantallasDelJuego() {
        if (BuiltInClientRegistries.MENU_SCREEN.size() == 0) MenuScreens.bootstrap((WritableRegistry) BuiltInClientRegistries.MENU_SCREEN);
    }

    /** Sin jugador: para lo que solo pide la letra, como los globos de ayuda. */
    public static Minecraft solo() {
        // Lo piden el hilo que dibuja y el del servidor. Con el mismo candado que usa el cliente no se esperan el uno al otro.
        if (mc == null) synchronized (Prediccion.class) { if (mc == null) mc = armar(); }
        return mc;
    }
    private static Minecraft armar() {
        pantallasDelJuego();
        BuiltInClientRegistries.MENU_SCREEN.freeze(); // desde aquí ya no se registran más
        Minecraft m = Cliente.mudo();
        Fuerza.poner(Minecraft.class, "font", m, Letras.crear());
        Gui g = Fuerza.hueco(Gui.class);
        HudMudo h = Fuerza.hueco(HudMudo.class);
        h.charla = Fuerza.hueco(CharlaMuda.class);
        Fuerza.poner(Hud.class, "minecraft", h, m);
        Fuerza.poner(Hud.class, "healthExtractionRandom", h, RandomSource.create());
        Fuerza.poner(Hud.class, "lastToolHighlight", h, ItemStack.EMPTY);
        Fuerza.poner(Gui.class, "hud", g, h);
        Fuerza.poner(Gui.class, "chatListener", g, new OidoMudo(m));
        Fuerza.poner(Minecraft.class, "gui", m, g);
        Fuerza.poner(Minecraft.class, "lastInputType", m, InputType.MOUSE);
        Fuerza.poner(Minecraft.class, "soundManager", m, Fuerza.hueco(SonidoMudo.class));
        Fuerza.poner(Minecraft.class, "narrator", m, Fuerza.hueco(NarradorMudo.class));
        ModoMudo modo = Fuerza.hueco(ModoMudo.class);
        Fuerza.poner(MultiPlayerGameMode.class, "minecraft", modo, m);
        Fuerza.poner(Minecraft.class, "gameMode", m, modo);
        Fuerza.poner(Minecraft.class, "deltaTracker", m, new DeltaTracker.Timer(20, 0, x -> x));
        Fuerza.poner(Minecraft.class, "options", m, new Options(m, new File("no-existe"))); // las de fábrica: no hay archivo que leer
        Fuerza.poner(Minecraft.class, "mouseHandler", m, raton = Fuerza.hueco(RatonMudo.class));
        // Muchos mods preguntan en cada tic si la ventana está al frente, o si está abierto el F3. Si uno falla ahí, los que siguen no corren.
        Window w = Fuerza.hueco(Window.class);
        Fuerza.si(Window.class, "focused", w, true);
        Fuerza.poner(Window.class, "preferredFullscreenVideoMode", w, Optional.empty());
        Fuerza.poner(Minecraft.class, "window", m, w);
        Fuerza.poner(Minecraft.class, "textInputManager", m, Fuerza.hueco(EscrituraMuda.class));
        Fuerza.poner(Minecraft.class, "keyboardHandler", m, Fuerza.hueco(TecladoMudo.class));
        // La cámara: dónde está la pone Sesion en cada tic.
        GameRenderer dibujo = Fuerza.hueco(GameRenderer.class);
        Fuerza.poner(GameRenderer.class, "mainCamera", dibujo, camara = Fuerza.hueco(Camera.class));
        Fuerza.poner(Camera.class, "blockPosition", camara, new BlockPos.MutableBlockPos());
        Fuerza.poner(Camera.class, "rotation", camara, new org.joml.Quaternionf());
        for (String v : new String[]{"forwards", "panoramicForwards", "up", "left"}) Fuerza.poner(Camera.class, v, camara, new org.joml.Vector3f());
        mirar(Vec3.ZERO, 0, 0);
        Fuerza.poner(Minecraft.class, "gameRenderer", m, dibujo);
        Fuerza.poner(Minecraft.class, "entityRenderDispatcher", m, RepartoMudo.crear());
        // Los modelos de fábrica: la mesa de encantar arma con ellos su libro.
        ModelManager modelos = Fuerza.hueco(ModelManager.class);
        Fuerza.poner(ModelManager.class, "entityModelSet", modelos, EntityModelSet.vanilla());
        Fuerza.poner(Minecraft.class, "modelManager", m, modelos);
        // Quién juega. La cuenta de verdad es de Horizon, y un mod no la necesita: solo pregunta el nombre y el número.
        Fuerza.poner(Minecraft.class, "user", m, new User("Player", new UUID(0, 0), "", Optional.empty(), Optional.empty()));
        Fuerza.poner(Minecraft.class, "debugEntries", m, new DebugScreenEntryList(new File("no-existe"), DataFixers.getDataFixer()));
        return m;
    }

    private static Camera camara;
    /** Dónde está el ojo de quien juega, y hacia dónde mira. */
    public static Camera mirar(Vec3 donde, float giro, float inclinacion) {
        Fuerza.poner(Camera.class, "position", camara, donde);
        ((BlockPos.MutableBlockPos) camara.blockPosition()).set(donde.x, donde.y, donde.z);
        camara.rotation().rotationYXZ((float) Math.PI - giro * Mth.DEG_TO_RAD, -inclinacion * Mth.DEG_TO_RAD, 0);
        String[] ejes = {"forwards", "up", "left"};
        float[][] hacia = {{0, 0, -1}, {0, 1, 0}, {-1, 0, 0}};
        for (int k = 0; k < 3; k++) Fuerza.<org.joml.Vector3f>leer(Camera.class, ejes[k], camara).set(hacia[k]).rotate(camara.rotation());
        return camara;
    }

    /** El tamaño de la ventana de Horizon, en los cuadritos con los que se dibuja: cada uno mide "escala" puntos de la pantalla. */
    static void ventana(int ancho, int alto, int escala) {
        Window w = solo().getWindow();
        Object[][] medidas = {{"guiScaledWidth", ancho}, {"guiScaledHeight", alto}, {"guiScale", escala}, {"width", ancho * escala}, {"height", alto * escala},
                {"framebufferWidth", ancho * escala}, {"framebufferHeight", alto * escala}};
        for (Object[] m : medidas) Fuerza.numero(Window.class, (String) m[0], w, (int) m[1]);
    }

    static Minecraft con(Player jugador) {
        solo();
        if (jugador instanceof LocalPlayer l) { mc.player = l; return mc; }
        JugadorLocal j = Fuerza.hueco(JugadorLocal.class);
        j.verdadero = jugador;
        j.recetas = new ClientRecipeBook();
        j.containerMenu = jugador.containerMenu;
        Fuerza.poner(Player.class, "abilities", j, jugador.getAbilities());
        j.conEfectos();
        Fuerza.poner(LocalPlayer.class, "connection", j, Prediccion.conexion()); // los botones de un mod le mandan mensajes a su servidor
        mc.player = j;
        return mc;
    }

    /** Lo mismo que {@link Cliente#enElMundo}, con todo lo que puede pedir un dibujo. */
    static <T> T enElMundo(Supplier<T> f) { solo(); return Cliente.enElMundo(f); }

    static void mostrar(Screen s) { Fuerza.poner(Gui.class, "screen", mc.gui, s); }

    /** El jugador que ven las pantallas: su mochila es la del jugador de verdad. */
    static final class JugadorLocal extends LocalPlayer {
        Player verdadero;
        ClientRecipeBook recetas;
        Inventory mochila; // si no es null, una copia: la del jugador no se toca (ver Espejo)
        private JugadorLocal() { super(null, null, null, null, null, null, false, null, null); }
        /** Sus efectos son los del jugador de verdad, siempre al día: la mochila los muestra al lado. */
        void conEfectos() {
            var suyos = verdadero == null ? null : verdadero.getActiveEffectsMap();
            Fuerza.poner(LivingEntity.class, "activeEffects", this, suyos != null ? suyos : new java.util.HashMap<>());
        }
        @Override public ClientRecipeBook getRecipeBook() { return recetas; }
        @Override public Inventory getInventory() { return mochila != null ? mochila : verdadero.getInventory(); }
        @Override public Level level() { return verdadero.level(); }
        @Override public int getUseItemRemainingTicks() { return verdadero.getUseItemRemainingTicks(); }
        @Override public boolean isSpectator() { return verdadero.isSpectator(); }
        @Override public PermissionSet permissions() { return verdadero == null ? PermissionSet.NO_PERMISSIONS : verdadero.permissions(); }
        @Override public void sendSystemMessage(Component c) { Sesion.decir(c, false); }
        @Override public void sendOverlayMessage(Component c) { Sesion.decir(c, true); }
        @Override public boolean isAlive() { return true; } // si muere, la pantalla la cierra Horizon
        // Es para el tutorial, que aquí no hay: sin esto, un clic en una pantalla se corta a la mitad.
        @Override public void updateTutorialInventoryAction(net.minecraft.world.item.ItemStack llevado, net.minecraft.world.item.ItemStack casilla, net.minecraft.world.inventory.ClickAction clic) { }
    }

    static final class HudMudo extends Hud {
        private HudMudo() { super(null); }
        ChatComponent charla;
        @Override public void extractDeferredSubtitles() { }
        @Override public ChatComponent getChat() { return charla; }
        @Override public void setOverlayMessage(Component c, boolean colores) { Sesion.decir(c, true); }
    }

    /** El chat lo muestra Horizon. */
    static final class CharlaMuda extends ChatComponent {
        private CharlaMuda() { super(null); }
        @Override public void addClientSystemMessage(Component c) { Sesion.decir(c, false); }
        @Override public void addServerSystemMessage(Component c) { Sesion.decir(c, false); }
        @Override public void addPlayerMessage(Component c, MessageSignature firma, GuiMessageTag marca) { Sesion.decir(c, false); }
        @Override public void addRecentChat(String s) { }
        @Override public void clearMessages(boolean todo) { }
    }
    static final class OidoMudo extends ChatListener {
        private OidoMudo(Minecraft m) { super(m); }
        @Override public void handleSystemMessage(Component c, boolean remoto) { Sesion.decir(c, false); }
        @Override public void handleOverlay(Component c) { Sesion.decir(c, true); }
    }

    /** El retrato de quien juega, en su mochila y en las pantallas de los mods: lo pinta Horizon. Aquí sale vacío, y lo demás de la pantalla se dibuja. */
    static final class RepartoMudo extends EntityRenderDispatcher {
        private EntityRenderer<Entity, LivingEntityRenderState> nadie;
        private RepartoMudo() { super(null, null, null, null, null, null, null, null, null, null, null); }
        static RepartoMudo crear() {
            RepartoMudo r = Fuerza.hueco(RepartoMudo.class);
            r.nadie = Fuerza.hueco(DibujanteMudo.class);
            return r;
        }
        @Override @SuppressWarnings("unchecked") public <T extends Entity> EntityRenderer<? super T, ?> getRenderer(T e) { return (EntityRenderer<? super T, ?>) (EntityRenderer<?, ?>) nadie; }
    }
    private static final class DibujanteMudo extends EntityRenderer<Entity, LivingEntityRenderState> {
        private DibujanteMudo() { super(null); }
        @Override public LivingEntityRenderState createRenderState() { return new LivingEntityRenderState(); }
        @Override public void extractRenderState(Entity e, LivingEntityRenderState s, float parte) { s.entityType = e.getType(); s.scale = 1; }
        @Override protected void finalizeRenderState(Entity e, LivingEntityRenderState s) { }
    }

    static final class SonidoMudo extends SoundManager {
        private SonidoMudo() { super(null); }
        @Override public SoundEngine.PlayResult play(SoundInstance s) { return SoundEngine.PlayResult.NOT_STARTED; }
    }

    /** El ratón está donde diga Horizon. */
    static final class RatonMudo extends MouseHandler {
        double x, y;
        private RatonMudo() { super(null); }
        @Override public double getScaledXPos(Window w) { return x; }
        @Override public double getScaledYPos(Window w) { return y; }
        // Gui.setScreen suelta y toma el ratón: eso lo maneja Horizon.
        @Override public void releaseMouse() { }
        @Override public void grabMouse() { }
        @Override public void resyncMousePosition() { }
    }

    /** Escribir en una casilla de texto: las letras llegan por Horizon, y no hay ventana a la que avisarle. */
    static final class EscrituraMuda extends TextInputManager {
        private EscrituraMuda() { super(null); }
        @Override public void setTextInputArea(int x, int y, int ancho, int alto) { }
        @Override public void startTextInput(Object quien) { }
        @Override public void stopTextInput(Object quien) { }
        @Override public void stopTextInput() { }
        @Override public void onTextInputFocusChange(Object quien, boolean si) { }
    }
    /** Lo que un mod copia solo lo ven los mods: el portapapeles de la computadora no se toca. */
    static final class TecladoMudo extends KeyboardHandler {
        String copiado;
        private TecladoMudo() { super(null); }
        @Override public String getClipboard() { return copiado == null ? "" : copiado; }
        @Override public void setClipboard(String s) { copiado = s; }
    }

    static final class NarradorMudo extends GameNarrator {
        private NarradorMudo() { super(null); }
        @Override public boolean isActive() { return false; }
        @Override public void sayChatQueued(Component c) { }
        @Override public void saySystemChatQueued(Component c) { }
        @Override public void saySystemQueued(Component c) { }
        @Override public void saySystemNow(Component c) { }
        @Override public void saySystemNow(String s) { }
    }

    static final class ModoMudo extends MultiPlayerGameMode {
        private ModoMudo() { super(null, null); }
        // Creativo, supervivencia… lo sabe el jugador, que lo recibe de Horizon.
        @Override public GameType getPlayerMode() { JugadorCliente j = Cliente.quien(); return j == null ? GameType.SURVIVAL : j.gameMode(); }
        @Override public boolean canHurtPlayer() { return getPlayerMode().isSurvival(); }
        @Override public boolean hasExperience() { return getPlayerMode().isSurvival(); }
        @Override public boolean isSpectator() { return getPlayerMode() == GameType.SPECTATOR; }
        @Override public void handleInventoryButtonClick(int menu, int cual) { boton = cual; }
        // Solo la pantalla copiada del juego hace clics de verdad. Un mod puede pedirlos desde un hilo suyo
        // mientras tiene algo tomado que el hilo del juego también quiere: ese hilo no espera a nadie, deja
        // el clic anotado y el juego lo hace en su turno, como hace Minecraft con lo que llega de otro hilo.
        @Override public void handleContainerInput(int menu, int casilla, int tecla, ContainerInput que, Player p) {
            boolean enSuTurno = Thread.holdsLock(Prediccion.class);
            if (enSuTurno && !Espejo.es(p)) return; // fuera del turno, el jugador de ahora no es el de la pantalla
            Espejo.pedir(menu, casilla, tecla, que);
            if (enSuTurno) Espejo.atender();
        }

        /** El cuerpo original, con lo que los mods le hayan metido. */
        void hacer(int menu, int casilla, int tecla, ContainerInput que, Player p) {
            try { super.handleContainerInput(menu, casilla, tecla, que, p); }
            catch (RuntimeException sinConexion) { } // al final le avisa al servidor, y aquí no hay por dónde
        }
    }
}
