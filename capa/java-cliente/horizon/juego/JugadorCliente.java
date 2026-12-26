package horizon.juego;

import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.stats.StatsCounter;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.material.Fluid;

import java.util.List;
import java.util.OptionalInt;

/** Quien juega en este equipo, visto por el lado del cliente. Horizon dice dónde está y qué lleva. */
public final class JugadorCliente extends LocalPlayer implements Pica {
    private GameType modo = GameType.SURVIVAL;
    private boolean agachado, abrio, empezo;
    private float pica = -1;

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

    // ---- Cómo se ve en las barras ----

    private static final List<Holder<MobEffect>> SE_NOTAN = List.of(MobEffects.POISON, MobEffects.WITHER, MobEffects.REGENERATION, MobEffects.HUNGER);
    private Montura monta;
    private boolean bajoElAgua;

    /**
     * Lo que dice Horizon justo antes de dibujar las barras.
     *
     * @param monta cuántos corazones tiene lo que monta, o 0
     * @param como  un bit por cosa: veneno, marchitamiento, regeneración, hambre, congelado, extremo, recién golpeado, con los ojos bajo el agua
     */
    public void seVe(float vida, float maxima, float absorbe, int armadura, int comida, float saturacion, int aire, int monta, int como) {
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxima);
        getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(absorbe);
        getAttribute(Attributes.ARMOR).setBaseValue(armadura);
        setHealth(vida);
        setAbsorptionAmount(absorbe);
        getFoodData().setFoodLevel(comida);
        getFoodData().setSaturation(saturacion);
        setAirSupply(aire);
        for (int i = 0; i < SE_NOTAN.size(); i++) {
            Holder<MobEffect> e = SE_NOTAN.get(i);
            if ((como & 1 << i) == 0) getActiveEffectsMap().remove(e); else getActiveEffectsMap().putIfAbsent(e, new MobEffectInstance(e, 200));
        }
        setTicksFrozen((como & 16) != 0 ? getTicksRequiredToFreeze() : 0);
        Interno.poner(ClientLevel.ClientLevelData.class, "hardcore", level().getLevelData(), (como & 32) != 0);
        damageCooldownTime = (como & 64) != 0 ? 10 : 0;
        bajoElAgua = (como & 128) != 0;
        this.monta = monta == 0 ? null : Montura.de(monta);
    }
    /** Fuera de las barras, nadie sabe todavía qué monta. */
    public void seVioYa() { monta = null; bajoElAgua = false; }

    /** Solo se le puede preguntar cuánta vida le cabe. */
    private static final class Montura extends LivingEntity {
        private Montura() { super(null, null); }
        private int corazones;
        static Montura de(int corazones) { Montura m = Interno.hueco(Montura.class); m.corazones = corazones; return m; }
        @Override public boolean showVehicleHealth() { return true; }
        @Override public double getAttributeValue(Holder<Attribute> a) { return a == Attributes.MAX_HEALTH ? corazones * 2 : 0; }
        @Override public HumanoidArm getMainArm() { return HumanoidArm.RIGHT; }
    }

    @Override public Entity getVehicle() { return monta != null ? monta : super.getVehicle(); }
    @Override public boolean isEyeInFluid(TagKey<Fluid> f) { return bajoElAgua && f == FluidTags.WATER || super.isEyeInFluid(f); }

    @Override public float pica() { return pica; }
    @Override public void pica(float rapidez) { pica = rapidez; }

    boolean quiereAbrir() { return abrio; }
    boolean empezoAUsar() { return empezo; }

    @Override public void startUsingItem(InteractionHand m) { super.startUsingItem(m); empezo = isUsingItem(); }
    /** La pantalla la abre el servidor. Aquí solo se sabe que el mod quiso. */
    @Override public OptionalInt openMenu(MenuProvider m) { abrio = m != null; return OptionalInt.empty(); }
    @Override public GameType gameMode() { return modo; }
    @Override public boolean isShiftKeyDown() { return agachado; }
    @Override public boolean isCrouching() { return agachado; }
    // Al adivinar un clic no dice nada: eso mismo lo va a decir el servidor.
    @Override public void sendSystemMessage(Component c) { if (Sesion.habla()) Sesion.decir(c, false); }
    @Override public void sendOverlayMessage(Component c) { if (Sesion.habla()) Sesion.decir(c, true); }
}
