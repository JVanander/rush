package horizon.juego;

import horizon.capa.Injertos;
import horizon.capa.Otros;
import horizon.pantalla.ClienteMudo;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.function.Supplier;

/**
 * Lo que pasa del lado de quien juega y hace Horizon: un clic al aire, una línea en el chat, volver a aparecer, la cámara.
 *
 * Es lo mismo que {@link Momentos}, que cuenta lo que pasa en el servidor: corre solo lo que metieron los mods.
 */
public final class Avisos {
    private Avisos() { }

    // Los mismos números que en avisos.rs.
    private static final int PEGA_AL_AIRE = 0, USA_AL_AIRE = 1, REAPARECE = 2, RECETAS = 3, CHAT = 4, CAMARA = 5, VISTA = 6;
    private static final String OIDO = "net.minecraft.client.multiplayer.chat.ChatListener", OJO = "net.minecraft.client.Camera", CUERPO = "net.minecraft.client.player.AbstractClientPlayer";

    /** Un bit por aviso, si algún mod metió algo ahí. */
    public static int cuales() {
        String[][] donde = {{Injertos.CLIENTE, "startAttack"}, {Injertos.CLIENTE, "startUseItem"}, {Injertos.RED_CLIENTE, "handleRespawn"}, {Injertos.RED_CLIENTE, "handleUpdateRecipes"},
                {OIDO, "handleSystemMessage"}, {OJO, "alignWithEntity", OJO, "update", OJO, "setRotation"}, {CUERPO, "getFieldOfViewModifier", OJO, "modifyFovBasedOnDeathOrFluid"}};
        int r = 0;
        for (int i = 0; i < donde.length; i++) for (int k = 0; k < donde[i].length; k += 2) if (Injertos.cambiado(donde[i][k], donde[i][k + 1])) r |= 1 << i;
        return r;
    }

    private static <T> T dentro(Supplier<T> f) {
        synchronized (Prediccion.class) {
            Thread.currentThread().setContextClassLoader(Avisos.class.getClassLoader());
            ClienteMudo.solo();
            return Cliente.enElMundo(f);
        }
    }

    /** Pasó eso. "Otra" es que fue con la mano de la zurda. */
    public static void pasa(int cual, boolean otra) {
        dentro(() -> {
            Supplier<Object> red = () -> Prediccion.nivel.conexion();
            switch (cual) {
                case PEGA_AL_AIRE -> Injertos.correr(Cliente::mudo, Injertos.CLIENTE, "startAttack", "fabric-", () -> { });
                case USA_AL_AIRE -> {
                    InteractionHand mano = otra ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                    Object[] variables = {InteractionHand.values(), 2, otra ? 1 : 0, mano, Prediccion.alguien().getItemInHand(mano)};
                    Injertos.juntos(new HashMap<>(), variables, () -> Injertos.correr(Cliente::mudo, Injertos.CLIENTE, "startUseItem", "fabric-", () -> { }));
                }
                case REAPARECE -> Injertos.juntos(new HashMap<>(), new Object[]{Prediccion.alguien()}, () -> Injertos.correr(red, Injertos.RED_CLIENTE, "handleRespawn", "fabric-", () -> { }));
                case RECETAS -> Injertos.correr(red, Injertos.RED_CLIENTE, "handleUpdateRecipes", "fabric-", () -> { });
                default -> throw new IllegalArgumentException("aviso " + cual);
            }
            return null;
        });
    }

    /** El servidor va a poner una línea en el chat. Devuelve null si queda igual, "" si un mod la calla, o la nueva. */
    public static String chat(String texto, boolean sobreLaBarra) {
        return dentro(() -> {
            Supplier<Object> oido = () -> Cliente.mudo().gui.chatListener();
            Component era = Component.literal(texto);
            Component es = Injertos.cambiar(oido, OIDO, "handleSystemMessage", "localvar", era, sobreLaBarra);
            if (Injertos.corto || Injertos.correr(oido, OIDO, "handleSystemMessage", "fabric-", () -> { }, es, sobreLaBarra)) return "";
            return es.equals(era) ? null : Comandos.json(es);
        });
    }

    /** Para comprobar las pruebas: sin lo que los mods cambian de la vista (ver {@link Mirada}). */
    private static final boolean QUITADA = System.getenv("RUSH_SIN_MIRADA") != null;

    /** Dónde va la cámara en este cuadro y hacia dónde mira: x, y, z, giro, inclinación y ladeo. Null si ningún mod la cambió. */
    public static double[] camara(double x, double y, double z, float giro, float inclinacion, float parcial) {
        return dentro(() -> {
            Vec3 era = new Vec3(x, y, z);
            Camera c = ClienteMudo.mirar(era, giro, inclinacion);
            Interno.poner(Camera.class, "entity", c, Prediccion.alguien());
            Interno.poner(Camera.class, "level", c, Prediccion.nivel);
            Interno.poner(Camera.class, "yRot", c, giro);
            Interno.poner(Camera.class, "xRot", c, inclinacion);
            Injertos.correr(() -> c, OJO, "alignWithEntity", "fabric-", () -> { }, parcial);
            Injertos.correr(() -> c, OJO, "update", "fabric-", () -> { }, DeltaTracker.ZERO);
            Vec3 es = c.position();
            float gira = giro, inclina = inclinacion, ladeo = 0;
            if (!QUITADA) {
                // Los mods que dan otro giro y otra inclinación reemplazan los dos datos de setRotation.
                Object[] ejes = {gira, inclina};
                Otros.args(() -> c, OJO, "alignWithEntity", ejes, parcial);
                gira = (Float) ejes[0];
                inclina = (Float) ejes[1];
                // Y el ladeo lo meten como tercer ángulo del giro de la cámara: en radianes y al revés.
                ladeo = -Injertos.cambiar(() -> c, OJO, "setRotation", "modify\\w*", 0F, gira, inclina) * Mth.RAD_TO_DEG;
            }
            if (es.equals(era) && gira == giro && inclina == inclinacion && ladeo == 0) return null;
            return new double[]{es.x, es.y, es.z, gira, inclina, ladeo};
        });
    }

    private static float delJugador(float era) {
        float r = Injertos.cambiar(Prediccion::alguien, CUERPO, "getFieldOfViewModifier", "modify\\w*", era, true, 1F);
        if (QUITADA) return r;
        // Los mods que entran al final ven cuánto quedó, y pueden contestar otra cosa.
        return Injertos.juntos(new HashMap<>(), new Object[]{r},
                () -> Injertos.contestar(Prediccion::alguien, CUERPO, "getFieldOfViewModifier", "fabric-", r, true, 1F));
    }

    /** Cuánto se abre la vista: con "delJugador", lo que cambia por correr o tensar un arco; si no, los grados de este cuadro. */
    public static float vista(boolean delJugador, float era, float parcial) {
        return dentro(() -> delJugador
                ? delJugador(era)
                : Injertos.cambiar(() -> Minecraft.getInstance().gameRenderer.mainCamera(), OJO, "modifyFovBasedOnDeathOrFluid", "modifyReturnValue", era, parcial));
    }
}
