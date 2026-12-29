package horizon.pantalla;

import com.mojang.blaze3d.vertex.PoseStack;
import horizon.capa.Injertos;
import horizon.juego.Prediccion;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Cómo se dibujan las criaturas cuando un mod cambia su dibujante: una araña pegada a la pared, un animal teñido.
 *
 * Corre el dibujante de Minecraft, con los cambios de los mods, sobre la criatura que mueve Java, y no dibuja nada:
 * anota el color con el que habría pintado el modelo y en qué se aparta su postura de la de Minecraft. Se hace una
 * vez por tic; Rust (mod/rush/src/cuerpos.rs) guarda el resultado y Horizon lo usa al dibujar cada cuadro.
 */
public final class Criaturas {
    private Criaturas() { }

    private static final String VIVO = "net.minecraft.client.renderer.entity.LivingEntityRenderer", BASE = "net.minecraft.client.renderer.entity.EntityRenderer";
    private static final Map<EntityType<?>, Dibujo> DIBUJANTES = new HashMap<>();
    private static final Set<String> QUEJAS = new HashSet<>();
    private static final CameraRenderState CAMARA = new CameraRenderState();
    private static EntityRenderDispatcher reparto;
    private static Method escala;

    /** El dibujante de una clase de criatura, y cuáles de sus dos resultados se pueden usar. */
    private record Dibujo(LivingEntityRenderer<?, ?, ?> quien, boolean tinte, boolean postura) { }

    /** Si algún mod cambió algo del dibujo de las criaturas. Si no, Rust no vuelve a preguntar. */
    public static boolean hace() {
        for (String m : new String[]{"extractRenderState", "submit", "setupRotations", "getModelTint"}) if (Injertos.cambiado(VIVO, m)) return true;
        return Injertos.cambiado(BASE, "extractRenderState") || Injertos.cambiado(BASE, "submit");
    }

    /**
     * @param ids las criaturas que hay cerca de alguien, por su número en Horizon
     * @return de cada una que se aparta de Minecraft: su número, el color, un 1 si cambia la postura y en ese caso
     *         los 16 números de la matriz (por columnas)
     */
    public static byte[] mirar(int[] ids, double ojoX, double ojoY, double ojoZ) {
        synchronized (Prediccion.class) {
            return ClienteMudo.enElMundo(() -> {
                var bytes = new ByteArrayOutputStream();
                var salida = new DataOutputStream(bytes);
                try {
                    for (int id : ids) {
                        Entity e = horizon.juego.Cuerpos.criatura(id);
                        if (!(e instanceof LivingEntity viva)) continue;
                        try { una(salida, id, viva, new Vec3(ojoX, ojoY, ojoZ)); }
                        catch (Throwable x) { quejarse(viva.getType(), x); }
                    }
                } finally { horizon.juego.Cuerpos.soltar(); }
                return bytes.toByteArray();
            });
        }
    }

    private static void quejarse(EntityType<?> t, Throwable x) {
        String s = BuiltInRegistries.ENTITY_TYPE.getKey(t) + ": " + x;
        if (QUEJAS.add(s)) { System.out.println("[rush] no pude calcular cómo se dibuja " + s); x.printStackTrace(); }
    }

    private static void una(DataOutputStream salida, int id, LivingEntity e, Vec3 ojo) throws IOException, ReflectiveOperationException {
        Dibujo d = de(e.getType());
        if (d == null) return;
        var camara = Fuerza.leer(GameRenderer.class, "mainCamera", net.minecraft.client.Minecraft.getInstance().gameRenderer);
        Fuerza.poner(EntityRenderDispatcher.class, "camera", reparto, camara);
        CAMARA.pos = ojo;
        try (var como = new SinTocar(e)) { visto(salida, id, e, d, d.quien); }
    }

    /**
     * Minecraft dibuja la copia del cliente; aquí se mira a la criatura de verdad. Preguntarle un atributo que no
     * tenía se lo crea (el dibujo de los nombres lo hace siempre), y después se guardaría con ella. Mientras se la
     * mira usa listas prestadas, y luego recupera las suyas, en el mismo orden.
     */
    private static final class SinTocar implements AutoCloseable {
        private static final String[] LISTAS = {"attributesToSync", "attributesToUpdate"};
        private final AttributeMap suyos;
        private final Map<?, ?> mapa;
        private final Set<?>[] listas = new Set<?>[LISTAS.length];

        SinTocar(LivingEntity e) {
            suyos = e.getAttributes();
            mapa = Fuerza.leer(AttributeMap.class, "attributes", suyos);
            Fuerza.poner(AttributeMap.class, "attributes", suyos, new HashMap<>(mapa));
            for (int i = 0; i < LISTAS.length; i++) {
                listas[i] = Fuerza.leer(AttributeMap.class, LISTAS[i], suyos);
                Fuerza.poner(AttributeMap.class, LISTAS[i], suyos, new HashSet<>(listas[i]));
            }
        }
        @Override public void close() {
            Fuerza.poner(AttributeMap.class, "attributes", suyos, mapa);
            for (int i = 0; i < LISTAS.length; i++) Fuerza.poner(AttributeMap.class, LISTAS[i], suyos, listas[i]);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends LivingEntity, S extends LivingEntityRenderState> void visto(DataOutputStream salida, int id, LivingEntity e, Dibujo d,
            LivingEntityRenderer<?, ?, ?> cual) throws IOException, ReflectiveOperationException {
        var quien = (LivingEntityRenderer<T, S, ?>) cual;
        S s = quien.createRenderState();
        quien.extractRenderState((T) e, s, 1.0f);
        Matrix4f[] donde = {null};
        int[] color = {-1};
        var anota = (SubmitNodeCollector) Proxy.newProxyInstance(Criaturas.class.getClassLoader(), new Class<?>[]{SubmitNodeCollector.class}, (yo, m, a) -> {
            if (m.getName().equals("order")) return yo;
            if (m.getName().equals("submitModel") && donde[0] == null && a[0] == quien.getModel()) {
                for (Object x : a) if (x instanceof PoseStack p) donde[0] = new Matrix4f(p.last().pose());
                if (a.length == 9) color[0] = (int) a[6];
            }
            return null;
        });
        // Una capa puede pedir algo que aquí no hay. Si el modelo ya se anotó, no importa.
        try { quien.submit(s, new PoseStack(), anota, CAMARA); }
        catch (Throwable x) { if (donde[0] == null) throw x; }
        if (donde[0] == null) return; // invisible

        int tinte = d.tinte && !s.isInvisible ? color[0] : -1;
        Matrix4f aparte = d.postura && normal(e, s) ? donde[0].mul(deMinecraft(quien, s).invert()) : null;
        if (aparte != null && aparte.equals(new Matrix4f(), 1.0e-3f)) aparte = null;
        if (tinte == -1 && aparte == null) return;
        salida.writeInt(id);
        salida.writeInt(tinte);
        salida.writeByte(aparte == null ? 0 : 1);
        if (aparte != null) for (float f : aparte.get(new float[16])) salida.writeFloat(f);
    }

    /** De pie y viva: en las demás posturas Horizon hace sus propios giros y no hay con qué comparar. */
    private static boolean normal(LivingEntity e, LivingEntityRenderState s) {
        return e.getPose() != Pose.SLEEPING && e.deathTime == 0 && !e.isAutoSpinAttack() && !s.isUpsideDown && !s.isFullyFrozen;
    }

    /** Lo que Minecraft le haría al modelo sin ningún mod: la misma cuenta de LivingEntityRenderer.submit. */
    private static Matrix4f deMinecraft(LivingEntityRenderer<?, ?, ?> quien, LivingEntityRenderState s) throws ReflectiveOperationException {
        if (escala == null) {
            escala = LivingEntityRenderer.class.getDeclaredMethod("scale", LivingEntityRenderState.class, PoseStack.class);
            escala.setAccessible(true);
        }
        var p = new PoseStack();
        p.scale(s.scale, s.scale, s.scale);
        p.mulPose(new Matrix4f().rotationY((float) Math.toRadians(180 - s.bodyRot)));
        p.scale(-1, -1, 1);
        escala.invoke(quien, s, p);
        p.translate(0.0f, -1.501f, 0.0f);
        return new Matrix4f(p.last().pose());
    }

    private static Dibujo de(EntityType<?> t) {
        if (DIBUJANTES.containsKey(t)) return DIBUJANTES.get(t);
        Dibujo r = null;
        try {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(t);
            // Las criaturas que inventa un mod no las dibuja Horizon con un modelo de Minecraft.
            if (id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
                Class.forName("net.minecraft.client.renderer.entity.EntityRenderers", true, Criaturas.class.getClassLoader());
                EntityRendererProvider<?> q = BuiltInClientRegistries.ENTITY_RENDERER.getValue(id);
                if (q != null) {
                    if (reparto == null) reparto = Fuerza.hueco(EntityRenderDispatcher.class);
                    EntityRenderer<?, ?> x = q.create(new EntityRendererProvider.Context(reparto, Lienzo.BLOQUES, Lienzo.OBJETOS, null, null,
                            EntityModelSet.vanilla(), null, null, Letras.crear(), null, null));
                    // Lo que un dibujante de Minecraft ya hace distinto lo hace también Horizon: no se cuenta dos veces.
                    if (x instanceof LivingEntityRenderer<?, ?, ?> v) r = new Dibujo(v, !propio(v.getClass(), "getModelTint"),
                            !propio(v.getClass(), "setupRotations") && !propio(v.getClass(), "submit"));
                }
            }
        } catch (Throwable x) { quejarse(t, x); }
        DIBUJANTES.put(t, r);
        return r;
    }

    /** Si alguna clase de Minecraft por debajo de LivingEntityRenderer tiene su propia versión. */
    private static boolean propio(Class<?> c, String metodo) {
        for (; c != null && c != LivingEntityRenderer.class; c = c.getSuperclass())
            for (Method m : c.getDeclaredMethods()) if (m.getName().equals(metodo) && !m.isSynthetic() && !m.getName().contains("$")) return true;
        return false;
    }
}
