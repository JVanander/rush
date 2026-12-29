package horizon.juego;

import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundCooldownPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.stats.Stat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Un jugador del juego en Rust, visto desde Java. Es un jugador de Minecraft de
 * verdad, para que las criaturas y los mods lo reconozcan, pero no hace nada por
 * su cuenta: Rust dice dónde está, qué lleva y cómo está parado.
 */
public final class JugadorRust extends ServerPlayer implements Pica {
    private static final EquipmentSlot[] LUGARES = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private float pica = -1;
    @Override public float pica() { return pica; }
    @Override public void pica(float rapidez) { pica = rapidez; }

    public JugadorRust(NivelServidor n, UUID quien) { this(n, new GameProfile(quien, "jugador")); }

    private JugadorRust(NivelServidor n, GameProfile perfil) {
        super(n.getServer(), n, perfil, ClientInformation.createDefault());
        // Minecraft da por hecho que todo jugador tiene una conexión. Esta no lleva a ningún lado.
        tubo = new Tubo(PacketFlow.SERVERBOUND, this::correo);
        new ServerGamePacketListenerImpl(n.getServer(), tubo, this, CommonListenerCookie.createInitial(perfil, false)) {
            @Override public void teleport(PositionMoveRotation a, Set<Relative> relativo) {
                super.teleport(a, relativo);
                if (importa()) Testigo.teletransportar(getX(), getY(), getZ(), getYRot(), getXRot());
            }
        };
    }

    private final CommandSource oyente = Comandos.oyente(this);
    @Override public CommandSource commandSource() { return oyente; }
    @Override public CommandSourceStack createCommandSourceStack() { return super.createCommandSourceStack().withSource(oyente); }

    /** Por donde le llega todo lo que Minecraft o un mod le mandan. */
    final Tubo tubo;

    /** ¿Lo que le pase ahora es de verdad? No lo es mientras Rust le cuenta cómo está. */
    private boolean importa() { return !escucha && level() == Bloques.nivel && (Bloques.activo() || Testigo.puro); }
    private boolean escucha;

    /** Lo que Minecraft le mandaría por la red. Casi todo ya lo hace Horizon por su cuenta; esto no tendría cómo saberlo. */
    private void correo(Packet<?> p) {
        if (p instanceof ClientboundCustomPayloadPacket m) { Correo.alCliente(getUUID(), m); return; }
        if (p instanceof ClientboundBundlePacket varios) { varios.subPackets().forEach(this::correo); return; }
        if (!importa()) return;
        if (p instanceof ClientboundCooldownPacket c) Testigo.espera(c.cooldownGroup().toString(), c.duration());
        else if (p instanceof ClientboundSoundPacket s) Testigo.sonar(s.getSound().getRegisteredName(), s.getSource().ordinal(), s.getX(), s.getY(), s.getZ(), s.getVolume(), s.getPitch());
    }

    /** Busca su cama como lo haría Minecraft, con lo que Horizon sabe de ella. */
    @Override public TeleportTransition findRespawnPositionAndUseSpawnBlock(boolean gasta, TeleportTransition.PostTeleportTransition despues) {
        if (!importa()) return super.findRespawnPositionAndUseSpawnBlock(gasta, despues);
        if (Testigo.puro) {
            String[] t = Testigo.casa.split(" ");
            return new TeleportTransition(level(), new Vec3(Double.parseDouble(t[1]), Double.parseDouble(t[2]), Double.parseDouble(t[3])), Vec3.ZERO, Float.parseFloat(t[4]), Float.parseFloat(t[5]), despues);
        }
        String[] casa = Salidas.casa().split(";");
        Interno.poner(ServerPlayer.class, "respawnConfig", this, casa[0].equals("-") ? null : new RespawnConfig(punto(casa[0].split(" ")), casa[0].endsWith("true")));
        level().getServer().getWorldData().overworldData().setSpawn(punto(casa[1].split(" ")));
        TeleportTransition t = super.findRespawnPositionAndUseSpawnBlock(gasta, despues);
        Testigo.casa(t.position(), t.yRot(), t.xRot());
        return t;
    }
    /**
     * Sin cama, Minecraft sortea un lugar cerca del punto de inicio, y espera a que otro hilo cargue esos chunks. Aquí los
     * chunks son de Horizon, ese hilo no los puede tocar y el juego se quedaría congelado. Se usa el punto de inicio exacto,
     * a la altura en la que quepa el jugador.
     */
    @Override public BlockPos adjustSpawnLocation(ServerLevel n, BlockPos inicio) {
        if (!importa()) return super.adjustSpawnLocation(n, inicio);
        var p = inicio.mutable();
        while (p.getY() < n.getMaxY() && !cabe(n, p)) p.move(0, 1, 0);
        while (p.getY() > n.getMinY() && cabe(n, p.below())) p.move(0, -1, 0);
        return p.immutable();
    }
    private boolean cabe(ServerLevel n, BlockPos p) { return n.noCollision(getDimensions(Pose.STANDING).makeBoundingBox(Vec3.atBottomCenterOf(p))); }

    private static LevelData.RespawnData punto(String[] t) {
        return LevelData.RespawnData.of(Level.OVERWORLD, new BlockPos(Integer.parseInt(t[0]), Integer.parseInt(t[1]), Integer.parseInt(t[2])), Float.parseFloat(t[3]), 0);
    }

    /** El modo de juego, la postura, si se agacha, corre o es invisible, y los seis ítems que se le ven ("-" si no hay). */
    public void estado(String texto) {
        String[] t = texto.split(" ");
        GameType modo = GameType.byName(t[0]);
        if (gameMode.getGameModeForPlayer() != modo) gameMode.changeGameModeForPlayer(modo);
        setPose(Pose.valueOf(t[1]));
        setShiftKeyDown(t[2].equals("1"));
        setSprinting(t[3].equals("1"));
        setInvisible(t[4].equals("1"));
        // Se escribe directo: setItemSlot() haría sonar la armadura, y ese sonido ya lo hizo Rust.
        for (int i = 0; i < LUGARES.length; i++) {
            String id = t[5 + i];
            ItemStack ahora = id.equals("-") ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id)));
            if (!ItemStack.isSameItem(equipment.get(LUGARES[i]), ahora)) equipment.set(LUGARES[i], ahora);
        }
    }

    // ---- Cuando usa algo (ver Bloques). Aquí sí importa todo lo que lleva, con sus detalles. ----

    /** Las casillas de Horizon son las mismas de Minecraft: 0 a 35 la mochila, 36 a 39 la armadura, 40 la otra mano. */
    static final int CASILLAS = 41;
    private static final Map<UUID, JugadorRust> USAN = new HashMap<>();
    private static JugadorRust deMentira;

    /** Cómo estaba cada casilla cuando Rust la contó. Lo que sea distinto al final, lo cambió el mod. */
    private final ItemStack[] visto = new ItemStack[CASILLAS];
    private int comida;
    private float saturacion, cansancio, vida;
    private Map<Holder<MobEffect>, MobEffectInstance> efectos = Map.of();

    /** No está en la lista de criaturas del mundo: esa la lleva el turno de las criaturas. */
    static JugadorRust de(NivelServidor n, UUID quien) { return USAN.computeIfAbsent(quien, q -> nuevo(n, q)); }

    /** Para las preguntas en las que Horizon no dice quién es, solo hacia dónde mira. */
    static JugadorRust deMentira(NivelServidor n) { return deMentira != null ? deMentira : (deMentira = nuevo(n, new UUID(0, 0))); }

    static JugadorRust nuevo(NivelServidor n, UUID quien) {
        JugadorRust j = new JugadorRust(n, quien);
        Arrays.fill(j.visto, ItemStack.EMPTY);
        return j;
    }

    void mirar(double x, double y, double z, float giro, float inclinacion, boolean agachado) {
        snapTo(x, y, z, giro, inclinacion);
        setYHeadRot(giro);
        setShiftKeyDown(agachado);
        setPose(agachado ? Pose.CROUCHING : Pose.STANDING); // de esto depende la altura de los ojos, y es lo que miran muchos mods
    }

    /** Decide su postura como Minecraft, con los mods. Ver Cuerpo.postura. */
    Pose seAcomoda(int como) {
        mojado = (como & 1) != 0;
        setSwimming((como & 2) != 0);
        if ((como & 4) != 0) startFallFlying(); else stopFallFlying();
        getAbilities().flying = (como & 8) != 0;
        sentado = (como & 16) != 0;
        try { updatePlayerPose(); return getPose(); }
        finally { sentado = false; setSwimming(false); stopFallFlying(); mojado = false; setPose(isShiftKeyDown() ? Pose.CROUCHING : Pose.STANDING); }
    }
    /** Esté o no aquí el agua o el caballo: lo dice Horizon. */
    private boolean sentado, mojado;
    @Override public boolean isInWater() { return mojado || super.isInWater(); }
    /** Dónde estaba en el tic anterior, y si pisa el suelo: con eso un mod sabe hacia dónde camina. */
    void camina(boolean pisa) {
        Vec3 ahora = position(), iba = antes == null || antes.distanceToSqr(ahora) > 100 ? ahora : antes;
        xo = xOld = iba.x; yo = yOld = iba.y; zo = zOld = iba.z;
        setKnownMovement(ahora.subtract(iba));
        setOnGround(pisa);
        antes = ahora;
    }
    private Vec3 antes;
    @Override public boolean isPassenger() { return sentado || super.isPassenger(); }
    /** Horizon dice que va montado, pero no siempre en qué: entonces lo de más abajo es él mismo. */
    @Override public Entity getRootVehicle() { return getVehicle() == null ? this : super.getRootVehicle(); }

    void estar(double x, double y, double z, float giro, float inclinacion, boolean agachado, String modo, int ranura,
               int comida, float saturacion, float cansancio, float vida) {
        mirar(x, y, z, giro, inclinacion, agachado);
        GameType m = GameType.byName(modo);
        if (gameMode.getGameModeForPlayer() != m) gameMode.changeGameModeForPlayer(m);
        getInventory().setSelectedSlot(ranura);
        getFoodData().setFoodLevel(this.comida = comida);
        getFoodData().setSaturation(this.saturacion = saturacion);
        Interno.poner(FoodData.class, "exhaustionLevel", getFoodData(), this.cansancio = cansancio);
        setHealth(this.vida = vida);
        stopUsingItem();
        empezo = false;
        removeAllEffects();
        efectos = new HashMap<>();
        Interno.<Map<?, ?>>leer(ItemCooldowns.class, "cooldowns", getCooldowns()).clear();
    }

    private float avance;
    private int nivel;
    void sabe(int nivel, float avance, int total) {
        experienceLevel = this.nivel = nivel;
        experienceProgress = this.avance = avance;
        totalExperience = total;
    }

    void descansa(String grupo, int tics) {
        escucha = true;
        try { getCooldowns().addCooldown(Identifier.parse(grupo), tics); } finally { escucha = false; }
    }

    /** "grupo,tics;..." */
    private String descansan() {
        Object c = getCooldowns();
        int ahora = Interno.<Integer>leer(ItemCooldowns.class, "tickCount", c);
        return Interno.<Map<Identifier, ?>>leer(ItemCooldowns.class, "cooldowns", c).entrySet().stream()
                .map(e -> e.getKey() + "," + (Interno.<Integer>leer(e.getValue().getClass(), "endTime", e.getValue()) - ahora)).sorted().collect(Collectors.joining(";"));
    }

    /** Un efecto que ya tenía. */
    void tenia(MobEffectInstance e) { addEffect(e); efectos.put(e.getEffect(), new MobEffectInstance(e)); }

    /** El mod empezó a usarlo poco a poco, como quien tensa un arco. El reloj lo lleva Horizon. */
    private boolean empezo;
    boolean empezoAUsar() { boolean si = empezo; empezo = false; return si; }
    @Override public void startUsingItem(InteractionHand m) { super.startUsingItem(m); empezo = isUsingItem(); }

    /** Ya lo está usando, y le quedan esos tics. */
    void usando(InteractionHand m, int quedan) {
        startUsingItem(m);
        empezo = false;
        useItemRemaining = quedan;
    }

    @Override public boolean hurtServer(ServerLevel n, DamageSource d, float cuanto) {
        return Bloques.activo() || Testigo.puro ? Huespedes.golpe(this, d, cuanto) : super.hurtServer(n, d, cuanto);
    }

    // En medio de un golpe (Golpes.duele) solo importa cuánto quita: si le entra, lo que cansa y las estadísticas son de Horizon.
    @Override public boolean isInvulnerableTo(ServerLevel n, DamageSource d) { return !Golpes.entra(this) && super.isInvulnerableTo(n, d); }
    @Override public void causeFoodExhaustion(float cuanto) { if (!Golpes.entra(this)) super.causeFoodExhaustion(cuanto); }
    @Override public void awardStat(Stat<?> cual, int cuanto) { if (!Golpes.entra(this)) super.awardStat(cual, cuanto); }

    @Override public void sendOverlayMessage(Component c) { aviso(c, true); }
    @Override public void sendSystemMessage(Component c) { aviso(c, false); }
    @Override public void sendSystemMessage(Component c, boolean sobreLaBarra) { aviso(c, sobreLaBarra); }
    private void aviso(Component c, boolean sobreLaBarra) {
        if (!Bloques.activo() || level() != Bloques.nivel) return;
        String json = Comandos.json(c);
        UUID u = getUUID(); // puede no ser quien está haciendo algo: un mod les habla a todos los que juegan
        Bloques.todo(() -> Salidas.aviso(u.getMostSignificantBits(), u.getLeastSignificantBits(), json, sobreLaBarra));
    }

    /** El mod quiso abrir una pantalla. La abre Horizon, que es quien tiene al jugador delante. */
    private boolean abrio;
    /** El bloque cuya pantalla tiene abierta, o null. */
    BlockPos mira;

    /** Aquí también queda abierta: un armario pregunta quién lo está mirando para saber si cierra la puerta. */
    @Override public OptionalInt openMenu(MenuProvider m) {
        abrio = false;
        if (m == null) return OptionalInt.empty();
        if (!level().isClientSide()) {
            cerrar();
            var menu = m.createMenu(1, getInventory(), this);
            if (menu == null) return OptionalInt.empty();
            containerMenu = menu;
            abridor = m;
        }
        abrio = true;
        return OptionalInt.of(1);
    }

    /** Quien le abrió la pantalla que tiene. */
    MenuProvider abridor;

    /** Cerró la pantalla. Es lo que hace ServerPlayer, y ahí el mod se entera. */
    void cerrar() { if (containerMenu != inventoryMenu) doCloseContainer(); mira = null; }

    /** Los que tienen una pantalla abierta, con el bloque de cada uno en {@link #mira}. */
    static List<JugadorRust> mirando() { return USAN.values().stream().filter(j -> j.mira != null).toList(); }

    /** Para el árbitro: nadie mira nada, sin avisarle a ningún mod. */
    static void soltar() { for (JugadorRust j : USAN.values()) { j.containerMenu = j.inventoryMenu; j.mira = null; } }

    /** Para el árbitro: ya la tenía abierta antes de empezar. */
    void yaMiraba(BlockPos p, MenuProvider m) { openMenu(m); quiereAbrir(); mira = p; }

    /** Los que miran una pantalla cuentan como presentes, aunque a estos jugadores los lleve Horizon. */
    static List<Entity> conPantalla(List<Entity> hay, Entity menos, AABB caja, Predicate<? super Entity> cual) {
        List<Entity> l = null;
        for (JugadorRust j : USAN.values()) {
            if (j.mira == null || j == menos || !j.getBoundingBox().intersects(caja) || hay.stream().anyMatch(e -> e.getUUID().equals(j.getUUID())) || !cual.test(j)) continue;
            if (l == null) l = new ArrayList<>(hay);
            l.add(j);
        }
        return l == null ? hay : l;
    }

    boolean quiereAbrir() { boolean si = abrio; abrio = false; return si; }

    /** El mod quiso que el jugador escriba en un cartel. El editor y el turno de quien escribe los lleva Horizon. */
    private boolean escribe;
    @Override public void openTextEdit(SignBlockEntity cartel, SignTextSlot lado) { cartel.setAllowedPlayerEditor(null); escribe = true; }
    boolean quiereEscribir() { boolean si = escribe; escribe = false; return si; }

    /** Cómo está, sin contar lo que lleva. */
    String anotar() {
        FoodData f = getFoodData();
        return String.join(" ", getUUID().toString(), "" + getX(), "" + getY(), "" + getZ(), "" + getYRot(), "" + getXRot(), isShiftKeyDown() ? "1" : "0",
                gameMode.getGameModeForPlayer().getName(), "" + getInventory().getSelectedSlot(), "" + f.getFoodLevel(), "" + f.getSaturationLevel(),
                "" + Interno.<Float>leer(FoodData.class, "exhaustionLevel", f), "" + getHealth(), getActiveEffects().isEmpty() ? "-" : getActiveEffects().stream()
                        .map(e -> e.getEffect().getRegisteredName() + ',' + e.getDuration() + ',' + e.getAmplifier() + ',' + e.isAmbient() + ',' + e.isVisible() + ',' + e.showIcon())
                        .sorted().collect(Collectors.joining(";")),
                "" + experienceLevel, "" + experienceProgress, "" + totalExperience, descansan().isEmpty() ? "-" : descansan(), "" + permiso);
    }

    // ---- La partida ----

    /** Ya está en la partida: los mods lo encuentran al preguntar quiénes juegan. */
    void entrar(String nombre, int id) {
        setId(id); // el que tiene en Horizon: hay mods que se lo mandan al cliente
        Interno.poner(net.minecraft.world.entity.player.Player.class, "gameProfile", this, new GameProfile(getUUID(), nombre));
        Interno.poner(net.minecraft.network.Connection.class, "packetListener", tubo, connection);
        lista().add(this);
        porNombre().put(getUUID(), this);
    }
    void salir() {
        lista().remove(this);
        porNombre().remove(getUUID());
    }
    /** El que tiene ese número en Horizon, o null. */
    static JugadorRust conNumero(int id) { for (ServerPlayer p : lista()) if (p.getId() == id && p instanceof JugadorRust j) return j; return null; }
    private static List<ServerPlayer> lista() { return Interno.leer(PlayerList.class, "players", Bloques.nivel.getServer().getPlayerList()); }
    private static Map<UUID, ServerPlayer> porNombre() { return Interno.leer(PlayerList.class, "playersByUUID", Bloques.nivel.getServer().getPlayerList()); }

    /** Quiénes juegan, cada uno donde está ahora. */
    static List<ServerPlayer> presentes() {
        List<ServerPlayer> l = lista();
        for (ServerPlayer p : l) if (p != Bloques.actua && p instanceof JugadorRust j) {
            double[] d = Testigo.donde(j.getUUID());
            if (d != null) j.snapTo(d[0], d[1], d[2], (float) d[3], (float) d[4]);
        }
        return Collections.unmodifiableList(l);
    }

    /** Lo que Horizon le deja hacer con comandos: 0 a 4, como en Minecraft. */
    int permiso;
    @Override public PermissionSet permissions() { return Comandos.permiso(permiso); }

    static void olvidar() { USAN.clear(); lista().clear(); porNombre().clear(); }
    /** El que salió de la partida, si alguna vez hizo algo. */
    static JugadorRust despedir(UUID quien) { return USAN.remove(quien); }

    /** Uno que solo mira: abre los menús sin que suene la tapa de un cofre. */
    static JugadorRust miron(NivelServidor n) {
        JugadorRust j = nuevo(n, new UUID(0, 1));
        j.gameMode.changeGameModeForPlayer(GameType.SPECTATOR);
        return j;
    }

    void recibir(int cual, ItemStack s) {
        getInventory().setItem(cual, s);
        visto[cual] = s.copy();
    }

    private record Cuerpo(int comida, float saturacion, float cansancio, float vida, Map<Holder<MobEffect>, MobEffectInstance> efectos) { }

    private Cuerpo cuerpo() {
        FoodData f = getFoodData();
        Map<Holder<MobEffect>, MobEffectInstance> m = new HashMap<>();
        for (MobEffectInstance e : getActiveEffects()) m.put(e.getEffect(), new MobEffectInstance(e));
        return new Cuerpo(f.getFoodLevel(), f.getSaturationLevel(), Interno.leer(FoodData.class, "exhaustionLevel", f), getHealth(), m);
    }

    private void cuerpo(Cuerpo c) {
        FoodData f = getFoodData();
        f.setFoodLevel(c.comida);
        f.setSaturation(c.saturacion);
        Interno.poner(FoodData.class, "exhaustionLevel", f, c.cansancio);
        setHealth(c.vida);
        removeAllEffects();
        for (MobEffectInstance e : c.efectos.values()) addEffect(new MobEffectInstance(e));
    }

    /**
     * Termina de usar un objeto dos veces: como lo haría un objeto cualquiera de Minecraft y como lo
     * hace el del mod. El jugador queda con la diferencia, y devuelve lo que queda en la mano.
     */
    ItemStack diferencia(ItemStack s, int ranura) {
        Cuerpo ahora = cuerpo();
        ItemStack enLaMano = getInventory().getItem(ranura), copia = s.copy();
        long suerte = level().getGameTime();
        getRandom().setSeed(suerte);
        var c = copia.get(DataComponents.CONSUMABLE);
        if (c != null) c.onConsume(level(), this, copia);
        Cuerpo sinMod = cuerpo();
        cuerpo(ahora);
        getRandom().setSeed(suerte);
        getInventory().setItem(ranura, s);
        usando(ranura == 40 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, 0);
        ItemStack queda = s.finishUsingItem(level(), this);
        stopUsingItem();
        getInventory().setItem(ranura, enLaMano);
        Cuerpo conMod = cuerpo();
        Map<Holder<MobEffect>, MobEffectInstance> m = new HashMap<>(ahora.efectos);
        conMod.efectos.forEach((k, e) -> { if (!e.equals(sinMod.efectos.get(k))) m.put(k, e); });
        for (var k : sinMod.efectos.keySet()) if (!conMod.efectos.containsKey(k)) m.remove(k);
        cuerpo(new Cuerpo(ahora.comida + conMod.comida - sinMod.comida, ahora.saturacion + conMod.saturacion - sinMod.saturacion,
                ahora.cansancio + conMod.cansancio - sinMod.cansancio, ahora.vida + conMod.vida - sinMod.vida, m));
        return queda;
    }

    /** Le cuenta a Rust lo que cambió en el jugador. */
    void entregar(Entidades datos) {
        if (Testigo.puro) return;
        for (int i = 0; i < CASILLAS; i++) {
            ItemStack s = getInventory().getItem(i);
            if (ItemStack.matches(s, visto[i])) continue;
            visto[i] = s.copy();
            Salidas.casilla(i, datos.item(s));
        }
        FoodData f = getFoodData();
        float c = Interno.<Float>leer(FoodData.class, "exhaustionLevel", f);
        if (f.getFoodLevel() != comida || f.getSaturationLevel() != saturacion || c != cansancio || getHealth() != vida)
            Salidas.comida(comida = f.getFoodLevel(), saturacion = f.getSaturationLevel(), cansancio = c, vida = getHealth());
        if (experienceLevel != nivel || experienceProgress != avance) Salidas.nivel(nivel = experienceLevel, avance = experienceProgress);
        for (MobEffectInstance e : getActiveEffects()) if (!e.equals(efectos.get(e.getEffect())))
            Salidas.efecto(e.getEffect().getRegisteredName(), e.getDuration(), e.getAmplifier(), e.isAmbient(), e.isVisible(), e.showIcon());
        for (Holder<MobEffect> e : efectos.keySet()) if (!hasEffect(e)) Salidas.quitarEfecto(e.getRegisteredName());
        efectos = new HashMap<>();
        for (MobEffectInstance e : getActiveEffects()) efectos.put(e.getEffect(), new MobEffectInstance(e));
    }
}
