package horizon.pantalla;

import com.mojang.blaze3d.platform.Window;
import horizon.juego.Cliente;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Options;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.WritableRegistry;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.Level;

import java.io.File;
import java.util.function.Supplier;

/**
 * Lo mínimo del cliente de Minecraft que una pantalla da por hecho: la letra, el
 * jugador, el sonido y a quién avisarle que se apretó un botón. No hay ventana, ni
 * tarjeta gráfica, ni conexión: el cliente de verdad es Horizon.
 */
final class ClienteMudo {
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
    static Minecraft solo() {
        if (mc == null) {
            pantallasDelJuego();
            BuiltInClientRegistries.MENU_SCREEN.freeze(); // desde aquí ya no se registran más
            Minecraft m = Cliente.mudo();
            Fuerza.poner(Minecraft.class, "font", m, Letras.crear());
            Gui g = Fuerza.hueco(Gui.class);
            Fuerza.poner(Gui.class, "hud", g, Fuerza.hueco(HudMudo.class));
            Fuerza.poner(Minecraft.class, "gui", m, g);
            Fuerza.poner(Minecraft.class, "lastInputType", m, InputType.MOUSE);
            Fuerza.poner(Minecraft.class, "soundManager", m, Fuerza.hueco(SonidoMudo.class));
            Fuerza.poner(Minecraft.class, "narrator", m, Fuerza.hueco(NarradorMudo.class));
            Fuerza.poner(Minecraft.class, "gameMode", m, Fuerza.hueco(ModoMudo.class));
            Fuerza.poner(Minecraft.class, "deltaTracker", m, new DeltaTracker.Timer(20, 0, x -> x));
            Fuerza.poner(Minecraft.class, "options", m, new Options(m, new File("no-existe"))); // las de fábrica: no hay archivo que leer
            Fuerza.poner(Minecraft.class, "mouseHandler", m, raton = Fuerza.hueco(RatonMudo.class));
            mc = m;
        }
        return mc;
    }

    static Minecraft con(Player jugador) {
        solo();
        if (jugador instanceof LocalPlayer l) { mc.player = l; return mc; }
        JugadorLocal j = Fuerza.hueco(JugadorLocal.class);
        j.verdadero = jugador;
        j.recetas = new ClientRecipeBook();
        j.containerMenu = jugador.containerMenu;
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
        private JugadorLocal() { super(null, null, null, null, null, null, false, null, null); }
        @Override public ClientRecipeBook getRecipeBook() { return recetas; }
        @Override public Inventory getInventory() { return verdadero.getInventory(); }
        @Override public Level level() { return verdadero.level(); }
        @Override public int getUseItemRemainingTicks() { return verdadero.getUseItemRemainingTicks(); }
        @Override public boolean isSpectator() { return verdadero.isSpectator(); }
        @Override public boolean isAlive() { return true; } // si muere, la pantalla la cierra Horizon
    }

    static final class HudMudo extends Hud {
        private HudMudo() { super(null); }
        @Override public void extractDeferredSubtitles() { }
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
    }

    static final class NarradorMudo extends GameNarrator {
        private NarradorMudo() { super(null); }
        @Override public boolean isActive() { return false; }
    }

    static final class ModoMudo extends MultiPlayerGameMode {
        private ModoMudo() { super(null, null); }
        @Override public void handleInventoryButtonClick(int menu, int cual) { boton = cual; }
        @Override public void handleContainerInput(int menu, int casilla, int tecla, ContainerInput que, Player p) { }
    }
}
