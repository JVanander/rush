package horizon.juego;

import com.mojang.blaze3d.vertex.PoseStack;
import horizon.capa.Injertos;
import horizon.capa.Otros;
import horizon.pantalla.ClienteMudo;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.client.renderer.fog.environment.LavaFogEnvironment;
import net.minecraft.client.renderer.fog.environment.PowderedSnowFogEnvironment;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.HashMap;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Lo que los mods cambian de lo que se ve y se oye fuera de las pantallas: la niebla, las manos, el contorno del bloque,
 * los sonidos, y empezar a picar o salir del mundo.
 *
 * Horizon dibuja y hace sonar; aquí corre solo lo que metieron los mods, con los mismos datos, y se devuelve en qué quedó.
 * Los dibujos que un mod haga por su cuenta dentro de esos métodos no llegan a la pantalla.
 */
public final class Mirada {
    private Mirada() { }

    // Los mismos números que en mirada.rs.
    private static final int NIEBLA = 0, MANOS = 1, CONTORNO = 2, SONIDO = 3, SONIDO_MUNDO = 4, SALIR = 5, PICAR = 6;
    private static final String VELO = "net.minecraft.client.renderer.fog.FogRenderer", MANO = "net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer",
            EXTRACTOR = "net.minecraft.client.renderer.extract.LevelExtractor", OIDO = "net.minecraft.client.sounds.SoundEngine",
            MODO = "net.minecraft.client.multiplayer.MultiPlayerGameMode";
    /** El sonido que un mod reemplaza antes de que suene en el mundo, en el método que recibe el lugar. */
    private static final String SUENA_AHI = "playSeededSound(Lnet/minecraft/world/entity/Entity;DDD";

    /** Un bit por punto, si algún mod metió algo ahí. Con RUSH_SIN_MIRADA ninguno: así se comprueba la prueba. */
    public static int cuales() {
        if (System.getenv("RUSH_SIN_MIRADA") != null) return 0;
        String[][] donde = {{VELO, "setupFog", VELO, "computeFogColor"}, {MANO, "submitArmWithItem", MANO, "submitHandsWithItems"}, {EXTRACTOR, "extractBlockOutline"},
                {OIDO, "play"}, {Injertos.MUNDO_CLIENTE, "playSeededSound"}, {Injertos.CLIENTE, "disconnect", Injertos.CLIENTE, "clearClientLevel"}, {MODO, "startDestroyBlock"}};
        int r = 0;
        for (int i = 0; i < donde.length; i++) for (int k = 0; k < donde[i].length; k += 2) if (Injertos.cambiado(donde[i][k], donde[i][k + 1])) r |= 1 << i;
        return r;
    }

    private static <T> T dentro(Supplier<T> f) {
        synchronized (Prediccion.class) {
            Thread.currentThread().setContextClassLoader(Mirada.class.getClassLoader());
            ClienteMudo.solo();
            return Cliente.enElMundo(f);
        }
    }

    private static FogRenderer velo;
    private static FirstPersonHandsAndItemsRenderer manos;
    private static LevelExtractor extractor;
    private static Object oido;

    /**
     * La niebla de este cuadro, ya calculada por Horizon.
     *
     * @param d color (4), y dónde empieza y termina: la del ambiente, la de la distancia, el cielo y las nubes
     * @return la misma lista con lo que hayan cambiado los mods
     */
    public static float[] niebla(float parcial, double x, double y, double z, int tipo, float[] d) {
        return dentro(() -> {
            if (velo == null) velo = Interno.hueco(FogRenderer.class);
            Supplier<Object> quien = () -> velo;
            Camera c = ClienteMudo.mirar(new Vec3(x, y, z), 0, 0);
            Interno.poner(Camera.class, "entity", c, Prediccion.alguien());
            Interno.poner(Camera.class, "level", c, Prediccion.nivel);
            FogData niebla = new FogData();
            niebla.color = new Vector4f(d[0], d[1], d[2], d[3]);
            niebla.environmentalStart = d[4];
            niebla.environmentalEnd = d[5];
            niebla.renderDistanceStart = d[6];
            niebla.renderDistanceEnd = d[7];
            niebla.skyEnd = d[8];
            niebla.cloudEnd = d[9];
            FogType en = switch (tipo) { case 1 -> FogType.WATER; case 2 -> FogType.LAVA; case 3 -> FogType.POWDER_SNOW; default -> FogType.ATMOSPHERIC; };
            FogEnvironment ambiente = switch (tipo) { case 1 -> new WaterFogEnvironment(); case 2 -> new LavaFogEnvironment(); case 3 -> new PowderedSnowFogEnvironment(); default -> new AtmosphericFogEnvironment(); };
            int lejos = Math.max(2, Math.round(d[7] / 16));
            Injertos.correr(quien, VELO, "computeFogColor", c, parcial, Prediccion.nivel, lejos, 0F, niebla.color);
            DeltaTracker tiempo = new DeltaTracker() {
                @Override public float getGameTimeDeltaTicks() { return 0; }
                @Override public float getGameTimeDeltaPartialTick(boolean aunEnPausa) { return parcial; }
                @Override public float getRealtimeDeltaTicks() { return 0; }
            };
            Injertos.juntos(new HashMap<>(), new Object[]{ambiente, en, niebla}, () -> Injertos.correr(quien, VELO, "setupFog", c, lejos, tiempo, 0F, Prediccion.nivel, false));
            return new float[]{niebla.color.x, niebla.color.y, niebla.color.z, niebla.color.w, niebla.environmentalStart, niebla.environmentalEnd,
                    niebla.renderDistanceStart, niebla.renderDistanceEnd, niebla.skyEnd, niebla.cloudEnd};
        });
    }

    /** Quien dibuja en un método de mod no tiene dónde: se le da uno que no hace nada. */
    private static final SubmitNodeCollector SIN_DIBUJO = (SubmitNodeCollector) java.lang.reflect.Proxy.newProxyInstance(SubmitNodeCollector.class.getClassLoader(),
            new Class<?>[]{SubmitNodeCollector.class}, (yo, m, a) -> m.getReturnType().isInstance(yo) ? yo : switch (m.getName()) {
                case "equals" -> yo == a[0];
                case "hashCode" -> 0;
                case "toString" -> "sin dibujo";
                default -> m.getReturnType().isPrimitive() && m.getReturnType() != void.class ? java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(m.getReturnType(), 1), 0) : null;
            });

    /**
     * Una mano en primera persona, antes de dibujarla.
     *
     * @return null si queda como estaba; si no, si hay que esconderla (1) y cuánto moverla, girarla (en grados) y agrandarla
     */
    public static float[] mano(float parcial, float inclinacion, boolean zurda, float golpe, float equipo, int luz, byte[] objeto) {
        return dentro(() -> {
            if (manos == null) {
                manos = Interno.hueco(FirstPersonHandsAndItemsRenderer.class);
                Interno.poner(FirstPersonHandsAndItemsRenderer.class, "minecraft", manos, Cliente.mudo());
            }
            Supplier<Object> quien = () -> manos;
            ItemStack lleva = objeto == null ? ItemStack.EMPTY : Vista.leerItem(objeto);
            InteractionHand cual = zurda ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            PoseStack pose = new PoseStack();
            PlayerRenderState jugador = new PlayerRenderState();
            FirstPersonHandsAndItemsRenderState estado = new FirstPersonHandsAndItemsRenderState();
            boolean fuera = Injertos.correr(quien, MANO, "submitHandsWithItems", parcial, pose, SIN_DIBUJO, jugador, estado)
                    || Injertos.correr(quien, MANO, "submitArmWithItem", jugador, estado, parcial, inclinacion, cual, golpe, lleva, equipo, pose, SIN_DIBUJO, luz);
            Matrix4f m = pose.last().pose();
            if (!fuera && (m.properties() & Matrix4f.PROPERTY_IDENTITY) != 0) return null;
            Vector3f mueve = m.getTranslation(new Vector3f()), grande = m.getScale(new Vector3f());
            Vector3f gira = m.getNormalizedRotation(new Quaternionf()).getEulerAnglesXYZ(new Vector3f()).mul((float) (180 / Math.PI));
            return new float[]{fuera ? 1 : 0, mueve.x, mueve.y, mueve.z, gira.x, gira.y, gira.z, grande.x};
        });
    }

    /** Horizon va a marcar el contorno de ese bloque. Devuelve si un mod no quiere. */
    public static boolean contorno(int x, int y, int z) {
        return dentro(() -> {
            if (extractor == null) {
                extractor = Interno.hueco(LevelExtractor.class);
                Interno.poner(LevelExtractor.class, "minecraft", extractor, Cliente.mudo());
            }
            BlockPos donde = new BlockPos(x, y, z);
            LevelRenderState estado = new LevelRenderState();
            estado.blockOutlineRenderState = new BlockOutlineRenderState(donde, false, false, Shapes.block());
            Minecraft mc = Cliente.mudo();
            var antes = mc.hitResult;
            mc.hitResult = new BlockHitResult(Vec3.atCenterOf(donde), Direction.UP, donde, false);
            try {
                boolean corta = Injertos.correr(() -> extractor, EXTRACTOR, "extractBlockOutline", "fabric-", () -> { }, ClienteMudo.mirar(Vec3.atCenterOf(donde), 0, 0), estado);
                return corta || estado.blockOutlineRenderState == null;
            } finally { mc.hitResult = antes; }
        });
    }

    /** Va a empezar un sonido. Devuelve si un mod lo calla. */
    public static boolean callado(String id, String fuente, float volumen, float tono, double x, double y, double z, boolean alOido) {
        return dentro(() -> {
            if (oido == null) oido = Interno.hueco(clase(OIDO));
            SoundInstance s = new SimpleSoundInstance(Identifier.parse(id), fuente(fuente), volumen, tono, RandomSource.create(0), false, 0, SoundInstance.Attenuation.LINEAR, x, y, z, alOido);
            return Injertos.correr(() -> oido, OIDO, "play", "fabric-", () -> { }, s);
        });
    }

    private static SoundSource fuente(String nombre) {
        for (SoundSource f : SoundSource.values()) if (f.getName().replaceAll("s$", "").equalsIgnoreCase(nombre.replaceAll("s$", ""))) return f;
        return SoundSource.MASTER;
    }

    private static Class<?> clase(String nombre) {
        try { return Mirada.class.getClassLoader().loadClass(nombre); } catch (ClassNotFoundException x) { throw new IllegalStateException(x); }
    }

    /**
     * Un sonido que va a sonar en un punto del mundo.
     *
     * @return null si un mod lo cancela; si no, el nombre, el volumen y el tono con los que queda
     */
    public static String enElMundo(String id, String fuente, float volumen, float tono, double x, double y, double z) {
        return dentro(() -> {
            Object[] datos = {x, y, z, SoundEvent.createVariableRangeEvent(Identifier.parse(id)), fuente(fuente), volumen, tono, false, 0L};
            if (Otros.args(() -> Prediccion.nivel, Injertos.MUNDO_CLIENTE, SUENA_AHI, datos)) return null;
            return ((SoundEvent) datos[3]).location().toString().toLowerCase(Locale.ROOT) + ' ' + datos[5] + ' ' + datos[6];
        });
    }

    /** Se sale del mundo. */
    public static void sale() {
        dentro(() -> {
            Injertos.correr(Cliente::mudo, Injertos.CLIENTE, "clearClientLevel", "fabric-", () -> { }, (Object) null);
            Injertos.correr(Cliente::mudo, Injertos.CLIENTE, "disconnect", "fabric-", () -> { }, null, false, false);
            return null;
        });
    }

    /**
     * El jugador va a picar un bloque, antes de avisarle al servidor. Devuelve si un mod no quiere.
     *
     * Los mods se cuelgan de la llamada que avisa, y Minecraft tiene una para el modo creativo (la primera) y otra para
     * los demás: corren las de la que toque.
     */
    public static boolean noPica(int x, int y, int z, int cara) {
        return dentro(() -> {
            Supplier<Object> modo = () -> Cliente.mudo().gameMode;
            BlockPos donde = new BlockPos(x, y, z);
            Direction lado = Direction.from3DDataValue(cara);
            if (Prediccion.alguien().hasInfiniteMaterials()) return Injertos.antes("startPrediction", modo, MODO, "startDestroyBlock", true, donde, lado);
            return Injertos.alPrincipio(modo, MODO, "startDestroyBlock", "fabric-", true, donde, lado)
                    || Injertos.despues("startPrediction", modo, MODO, "startDestroyBlock", true, donde, lado);
        });
    }
}
