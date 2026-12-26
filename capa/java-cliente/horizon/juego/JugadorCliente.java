package horizon.juego;

import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.util.OptionalInt;

/** Quien juega en este equipo, visto por el lado del cliente. Horizon dice dónde está y qué lleva. */
public final class JugadorCliente extends LocalPlayer {
    private GameType modo = GameType.SURVIVAL;
    private boolean agachado, abrio, empezo;

    JugadorCliente(Minecraft mc, NivelCliente n, NivelCliente.Conexion c) {
        super(mc, n, c, new StatsCounter(), new ClientRecipeBook(), Input.EMPTY, false, null, null);
    }

    void mirar(double x, double y, double z, float giro, float inclinacion, boolean agachado) {
        snapTo(x, y, z, giro, inclinacion);
        setYHeadRot(giro);
        this.agachado = agachado;
    }

    /** Como está justo antes de hacer clic. */
    void estar(double x, double y, double z, float giro, float inclinacion, boolean agachado, String modo, int comida) {
        mirar(x, y, z, giro, inclinacion, agachado);
        this.modo = GameType.byName(modo);
        this.modo.updatePlayerAbilities(getAbilities());
        getFoodData().setFoodLevel(comida);
        stopUsingItem();
        removeAllEffects();
        abrio = empezo = false;
    }

    /** Ya está usando lo que tiene en esa mano, y le quedan esos tics. */
    void usando(InteractionHand m, int quedan) {
        startUsingItem(m);
        empezo = false;
        useItemRemaining = quedan;
    }

    /** Usa el objeto en el aire, con los pasos de MultiPlayerGameMode.useItem(). */
    InteractionResult usar(ItemStack s, InteractionHand m) {
        return getCooldowns().isOnCooldown(s) ? InteractionResult.PASS : s.use(level(), this, m);
    }

    boolean quiereAbrir() { return abrio; }
    boolean empezoAUsar() { return empezo; }

    @Override public void startUsingItem(InteractionHand m) { super.startUsingItem(m); empezo = isUsingItem(); }
    /** La pantalla la abre el servidor. Aquí solo se sabe que el mod quiso. */
    @Override public OptionalInt openMenu(MenuProvider m) { abrio = m != null; return OptionalInt.empty(); }
    @Override public GameType gameMode() { return modo; }
    @Override public boolean isShiftKeyDown() { return agachado; }
    @Override public boolean isCrouching() { return agachado; }
    @Override public void sendSystemMessage(Component c) { }
    @Override public void sendOverlayMessage(Component c) { }
}
