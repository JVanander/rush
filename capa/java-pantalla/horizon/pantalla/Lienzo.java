package horizon.pantalla;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import horizon.juego.Vista;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.AxisAngle4f;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lo que recibe un dibujante de Minecraft para dibujar. No dibuja: anota "este objeto, aquí,
 * girado así", y Horizon lo pone con sus propios modelos. Por eso los modelos que reparte
 * esta clase están vacíos: solo sirven para saber, cuando vuelven, de qué objeto eran.
 *
 * Cada trazo es un byte con su clase y después sus datos; los lee mod/rush/src/vista.rs:
 * 1 un objeto, 2 un bloque, 3 una cara con textura, 4 un modelo por su nombre.
 */
final class Lienzo implements SubmitNodeCollector {
    static final Set<String> FALTAN = Collections.synchronizedSet(new TreeSet<>());

    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final DataOutputStream d = new DataOutputStream(bytes);
    private final int luz;

    /** @param luz la del bloque; de lo que venga con esa misma se encarga Horizon */
    Lienzo(int luz) { this.luz = luz; bytes.write(0); }

    byte[] trazos() { return bytes.toByteArray(); }

    // ---- Los modelos vacíos que reparte ----

    private record Objeto(ItemStack cual, ItemDisplayContext como, int semilla) { }
    /** Cada lista vacía es de un solo objeto. Se vacía al llegar a mil: ninguna dura más que un dibujo. */
    private static final Map<ItemQuads, Objeto> DE = Collections.synchronizedMap(new IdentityHashMap<>());

    static final ItemModelResolver OBJETOS = new ItemModelResolver(null) {
        @Override public void appendItemLayers(ItemStackRenderState e, ItemStack s, ItemDisplayContext como, Level n, ItemOwner de, int semilla) {
            if (DE.size() > 1000) DE.clear();
            ItemQuads marca = new ItemQuads(List.of(), List.of(), List.of());
            DE.put(marca, new Objeto(s.copy(), como, semilla));
            var capa = e.newLayer();
            boolean bloque = conVolumen(s);
            capa.setQuads(marca);
            capa.setUsesBlockLight(bloque);
            Vector3fc[] caja = bloque ? CUBO : PLANO;
            capa.setExtents(() -> caja);
        }
    };
    private static final Vector3fc[] CUBO = {new Vector3f(0, 0, 0), new Vector3f(1, 1, 1)}, PLANO = {new Vector3f(0, 0, 7.5f / 16), new Vector3f(1, 1, 8.5f / 16)};

    private record ParteDeBloque(BlockState cual) implements BlockStateModelPart {
        @Override public List<BakedQuad> getQuads(Direction lado) { return List.of(); }
        @Override public boolean useAmbientOcclusion() { return false; }
        @Override public Material.Baked particleMaterial() { return null; }
        @Override public int materialFlags() { return 0; }
    }

    static final BlockModelResolver BLOQUES = new BlockModelResolver(null) {
        @Override public void update(BlockModelRenderState e, BlockState s, BlockDisplayContext como) {
            e.clear();
            e.setupModel(new Matrix4f(), false).add(new ParteDeBloque(s));
        }
    };

    /** Una textura que solo sabe cómo se llama. Las posiciones dentro de ella van de 0 a 1. */
    private static final class Textura extends TextureAtlasSprite {
        String nombre;
        private Textura() { super(null, (SpriteContents) null, 0, 0, 0, 0, 0); } // nunca corre
        @Override public float getU(float u) { return u; }
        @Override public float getV(float v) { return v; }
        @Override public float getU0() { return 0; }
        @Override public float getU1() { return 1; }
        @Override public float getV0() { return 0; }
        @Override public float getV1() { return 1; }
        @Override public VertexConsumer wrap(VertexConsumer c) { return c; }
    }
    private static final Map<Identifier, Textura> texturas = new ConcurrentHashMap<>();
    static final SpriteGetter TEXTURAS = id -> texturas.computeIfAbsent(id.texture(), k -> { Textura t = Fuerza.hueco(Textura.class); t.nombre = k.toString(); return t; });

    /** Una cara que nunca se pinta: solo lleva el nombre del modelo que hay que poner en su lugar. */
    private static final class Modelo extends TextureAtlasSprite {
        Identifier nombre;
        private Modelo() { super(null, (SpriteContents) null, 0, 0, 0, 0, 0); } // nunca corre
        @Override public Identifier atlasLocation() { return TextureAtlas.LOCATION_ITEMS; }
        @Override public SpriteContents contents() { return SIN_DIBUJO; }
    }
    private static final SpriteContents SIN_DIBUJO = Fuerza.hueco(SpriteContents.class);

    static QuadCollection marcaDe(Identifier modelo) {
        Modelo m = Fuerza.hueco(Modelo.class);
        m.nombre = modelo;
        var t = RenderTypes.itemCutout(TextureAtlas.LOCATION_ITEMS);
        Vector3fc cero = new Vector3f();
        return new QuadCollection.Builder().addUnculledFace(new BakedQuad(cero, cero, cero, cero, 0, 0, 0, 0, Direction.UP,
                new BakedQuad.MaterialInfo(m, ChunkSectionLayer.CUTOUT, t, t, t, -1, null, 0))).build();
    }

    // ---- ¿El objeto se ve como un bloque o como una lámina? ----

    private static final Map<Identifier, Boolean> volumen = new ConcurrentHashMap<>();

    /** Lo dice el "gui_light" de su modelo. Muchos dibujantes acuestan las láminas y dejan parados los bloques. */
    static boolean conVolumen(ItemStack s) {
        Identifier id = s.get(DataComponents.ITEM_MODEL);
        return id != null && volumen.computeIfAbsent(id, k -> {
            JsonElement m = leer(k, "items");
            String modelo = m == null ? null : primero(m.getAsJsonObject().get("model"));
            for (int i = 0; modelo != null && i < 32; i++) {
                JsonElement j = leer(Identifier.parse(modelo), "models");
                if (j == null) break;
                JsonObject o = j.getAsJsonObject();
                if (o.has("gui_light")) return !o.get("gui_light").getAsString().equals("front");
                modelo = o.has("parent") ? o.get("parent").getAsString() : null;
            }
            return modelo == null || !modelo.contains("builtin/generated");
        });
    }

    /** El primer modelo que nombra un "items/algo.json". Los que dependen de algo empiezan por su caso normal. */
    private static String primero(JsonElement e) {
        if (e instanceof JsonArray a) { for (JsonElement x : a) { String r = primero(x); if (r != null) return r; } return null; }
        if (!(e instanceof JsonObject o)) return null;
        if (o.get("model") instanceof JsonElement m && m.isJsonPrimitive()) return m.getAsString();
        if (o.get("base") instanceof JsonElement b && b.isJsonPrimitive()) return b.getAsString();
        for (String k : new String[]{"fallback", "on_false", "model", "models", "cases", "entries", "on_true"}) { String r = primero(o.get(k)); if (r != null) return r; }
        return null;
    }

    private static JsonElement leer(Identifier id, String carpeta) {
        String donde = "assets/" + id.getNamespace() + "/" + carpeta + "/" + id.getPath() + ".json";
        try (var f = Lienzo.class.getClassLoader().getResourceAsStream(donde)) {
            return f == null ? null : JsonParser.parseReader(new InputStreamReader(f, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) { return null; }
    }

    // ---- Lo que se anota ----

    /** Dónde va: mover, girar y agrandar, en ese orden. */
    private void lugar(PoseStack p) throws IOException {
        Matrix4f m = p.last().pose();
        Vector3f t = m.getTranslation(new Vector3f()), s = m.getScale(new Vector3f());
        if (m.determinant3x3() < 0) s.x = -s.x;
        Matrix3f giro = new Matrix3f(m).scale(s.x == 0 ? 0 : 1 / s.x, s.y == 0 ? 0 : 1 / s.y, s.z == 0 ? 0 : 1 / s.z);
        if (Math.abs(giro.m00() * giro.m10() + giro.m01() * giro.m11() + giro.m02() * giro.m12()) > 0.01f) FALTAN.add("algo torcido");
        AxisAngle4f a = new AxisAngle4f(giro.getNormalizedRotation(new Quaternionf()));
        for (float f : new float[]{t.x, t.y, t.z, a.x, a.y, a.z, (float) Math.toDegrees(a.angle), s.x, s.y, s.z}) d.writeFloat(f);
    }

    private void luz(int cual) throws IOException { d.writeInt(cual == luz ? -1 : cual); }

    @Override public OrderedSubmitNodeCollector order(int cual) { return this; }

    @Override public void submitItem(PoseStack p, ItemDisplayContext como, int luz, int encima, int borde, int[] tintes, ItemQuads marca, ItemStackRenderState.FoilType brillo) {
        Objeto o = DE.get(marca);
        if (o == null) {
            if (!marca.all().isEmpty() && marca.all().get(0).materialInfo().sprite() instanceof Modelo m) modelo(p, m.nombre, luz, tintes);
            else FALTAN.add("un objeto con modelo propio");
            return;
        }
        byte[] item = Vista.item(o.cual);
        if (item == null) return;
        try {
            d.writeByte(1);
            // Minecraft corre el modelo medio bloque para centrarlo. Horizon lo hace él mismo: se le devuelve.
            p.pushPose();
            p.translate(0.5f, 0.5f, 0.5f);
            lugar(p);
            p.popPose();
            luz(luz);
            d.writeInt(item.length);
            d.write(item);
            d.writeByte(o.como.ordinal());
            d.writeInt(o.semilla);
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    private void modelo(PoseStack p, Identifier cual, int luz, int[] tintes) {
        try {
            d.writeByte(4);
            lugar(p);
            luz(luz);
            d.writeUTF(cual.toString());
            d.writeByte(tintes.length);
            for (int t : tintes) d.writeInt(t);
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    private void bloque(PoseStack p, BlockState s, int luz) {
        try {
            d.writeByte(2);
            lugar(p);
            luz(luz);
            d.writeInt(Block.getId(s));
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    @Override public void submitMovingBlock(PoseStack p, MovingBlockRenderState s, int borde) { bloque(p, s.blockState, luz); }

    @Override public void submitBlockModel(PoseStack p, RenderType t, List<BlockStateModelPart> partes, int[] tintes, int luz, int encima, int borde) {
        for (var x : partes) if (x instanceof ParteDeBloque b) bloque(p, b.cual, luz); else FALTAN.add("un bloque con modelo propio");
    }

    /** Un modelo hecho de cajas, como la tapa de un cofre. Se anota cara por cara. */
    @Override public <S> void submitModel(Model<? super S> m, S s, PoseStack p, RenderType t, int luz, int encima, int color, UvMapping uv, int borde) {
        m.setupAnim(s);
        m.root().render(p, new Caras(uv instanceof Textura x ? x.nombre : textura(t), luz), luz, encima, color);
    }

    @Override public void submitCustomGeometry(PoseStack p, RenderType t, CustomGeometryRenderer g) { g.render(p.last(), new Caras(textura(t), luz)); }

    /** La imagen que usa ese material, o null. */
    private static String textura(RenderType t) {
        RenderSetup s = Fuerza.leer(RenderType.class, "state", t);
        for (Object x : Fuerza.<Map<String, ?>>leer(RenderSetup.class, "textures", s).values()) {
            Identifier id = Fuerza.leer(x.getClass(), "location", x);
            return id.toString().replace("textures/", "").replace(".png", "");
        }
        return null;
    }

    /** Junta vértices de cuatro en cuatro. */
    private final class Caras implements VertexConsumer {
        private final String textura;
        private final int luz;
        private final float[] v = new float[20];
        private int n = -1, color = -1;

        Caras(String textura, int luz) { this.textura = textura; this.luz = luz; if (textura == null) FALTAN.add("caras sin textura"); }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            n = (n + 1) % 4;
            v[n * 5] = x; v[n * 5 + 1] = y; v[n * 5 + 2] = z;
            return this;
        }
        @Override public VertexConsumer setUv(float a, float b) {
            v[n * 5 + 3] = a; v[n * 5 + 4] = b;
            if (n == 3 && textura != null) cara();
            return this;
        }
        private void cara() {
            try {
                d.writeByte(3);
                luz(luz);
                d.writeUTF(textura);
                d.writeInt(color);
                // Las cajas de Minecraft empiezan por la esquina de arriba a la derecha, y Horizon por la de la izquierda.
                for (int k : new int[]{1, 2, 3, 0}) for (int j = 0; j < 3; j++) d.writeFloat(v[k * 5 + j]);
                d.writeFloat(v[8] * 16); d.writeFloat(v[9] * 16); d.writeFloat(v[18] * 16); d.writeFloat(v[19] * 16);
            } catch (IOException e) { throw new IllegalStateException(e); }
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { color = a << 24 | r << 16 | g << 8 | b; return this; }
        @Override public VertexConsumer setColor(int c) { color = c; return this; }
        @Override public VertexConsumer setUv1(int a, int b) { return this; }
        @Override public VertexConsumer setUv2(int a, int b) { return this; }
        @Override public VertexConsumer setUv3(float a, float b) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setLineWidth(float g) { return this; }
    }

    // ---- Lo que todavía no sabemos pasar. La sombra y el borde de selección los pone Horizon. ----

    @Override public void submitShadow(PoseStack p, float f, List<EntityRenderState.ShadowPiece> l) { }
    @Override public void submitShapeOutline(PoseStack p, VoxelShape s, RenderType t, int c, float g, boolean b) { }
    @Override public <S> void submitCrumblingOverlay(Model<? super S> m, S s, PoseStack p, RenderType t, int a, int b, int c, ModelFeatureRenderer.CrumblingOverlay o) { }
    @Override public void submitBreakingBlockModel(PoseStack p, List<BlockStateModelPart> l, int a, boolean b) { }
    @Override public void submitNameTag(PoseStack p, Vec3 v, int a, Component c, boolean b, int l, CameraRenderState e) { FALTAN.add("un nombre flotante"); }
    @Override public void submitText(PoseStack p, float x, float y, FormattedCharSequence t, boolean s, Font.DisplayMode m, int a, int b, int c, int e) { FALTAN.add("letras"); }
    @Override public void submitTextBackground(PoseStack p, float a, float b, float c, float e, int f, Font.DisplayMode m, int g) { FALTAN.add("letras"); }
    @Override public void submitFlame(PoseStack p, EntityRenderState s, Quaternionf q) { FALTAN.add("fuego"); }
    @Override public void submitLeash(PoseStack p, EntityRenderState.LeashState s) { FALTAN.add("una cuerda"); }
    @Override public void submitQuadParticleGroup(QuadParticleRenderState s) { FALTAN.add("partículas"); }
    @Override public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group g, CameraRenderState c, boolean b) { }
}
