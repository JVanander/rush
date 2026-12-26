package horizon.pantalla;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.JsonOps;
import horizon.juego.Vista;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperties;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.MaterialBaker;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.Map;

/**
 * Los objetos que un mod dibuja con código, como la sartén con la carne adentro.
 *
 * En Minecraft, "assets/mod/items/objeto.json" puede nombrar dos cosas que solo existen en el
 * código del mod: una pregunta ("¿se está cocinando algo?") y un modelo que se arma solo. Aquí
 * corre ese código, y lo que dibuja se anota en un {@link Lienzo}. Lo llama Rust, desde
 * mod/rush/src/vista.rs.
 */
public final class ModeloDeObjeto {
    private ModeloDeObjeto() { }

    private static final Map<String, ItemModel> modelos = new HashMap<>();
    private static final Map<String, ConditionalItemModelProperty> preguntas = new HashMap<>();

    /** La respuesta del mod a una pregunta de sí o no. */
    public static boolean pregunta(String cual, byte[] item) {
        synchronized (Vista.CANDADO) {
            ItemStack s = Vista.leerItem(item);
            ClienteMudo.solo();
            var p = preguntas.computeIfAbsent(cual, k -> {
                JsonObject j = new JsonObject();
                j.addProperty("property", k);
                return ConditionalItemModelProperties.MAP_CODEC.codec().parse(JsonOps.INSTANCE, j).getOrThrow();
            });
            return p.get(s, null, null, 0, ItemDisplayContext.NONE);
        }
    }

    /**
     * Lo que dibuja el modelo, medido desde la esquina del objeto.
     *
     * @param json el pedazo de "items/objeto.json" que Horizon no entiende
     */
    public static byte[] dibujar(String json, byte[] item, long hora) {
        synchronized (Vista.CANDADO) {
            ItemStack s = Vista.leerItem(item);
            Vista.reloj(hora);
            return ClienteMudo.enElMundo(() -> {
                ItemModel m = modelos.computeIfAbsent(json, ModeloDeObjeto::hornear);
                var e = new ItemStackRenderState();
                m.update(e, s, Lienzo.OBJETOS, ItemDisplayContext.NONE, null, null, 0);
                var l = new Lienzo(0);
                var p = new PoseStack();
                p.translate(0.5f, 0.5f, 0.5f); // Minecraft mide desde el centro
                e.submit(p, l, 0, 0, 0);
                return l.trazos();
            });
        }
    }

    private static ItemModel hornear(String json) {
        return ItemModels.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow()
                .bake(new ItemModel.BakingContext(HORNO, EntityModelSet.vanilla(), Lienzo.TEXTURAS, null, null, null), new Matrix4f());
    }

    /** Las formas las tiene Horizon: de cada modelo se guarda nada más cómo se llama. */
    private static final ModelBaker HORNO = new ModelBaker() {
        @Override public ResolvedModel getModel(Identifier id) { return new Nombre(id); }
        @Override public BlockStateModelPart missingBlockModelPart() { return null; }
        @Override public MaterialBaker materials() { return null; }
        @Override public Interner interner() { return null; }
        @Override public <T> T compute(SharedOperationKey<T> k) { return k.compute(this); }
    };

    private record Nombre(Identifier id) implements ResolvedModel {
        @Override public UnbakedModel wrapped() { return null; }
        @Override public ResolvedModel parent() { return null; }
        @Override public String debugName() { return id.toString(); }
        @Override public TextureSlots getTopTextureSlots() { return TextureSlots.EMPTY; }
        @Override public boolean getTopAmbientOcclusion() { return false; }
        @Override public UnbakedModel.GuiLight getTopGuiLight() { return UnbakedModel.GuiLight.SIDE; }
        @Override public ItemTransforms getTopTransforms() { return ItemTransforms.NO_TRANSFORMS; } // la mano, el suelo o la mochila: lo acomoda Horizon
        @Override public QuadCollection bakeTopGeometry(TextureSlots t, ModelBaker b, ModelState s) { return Lienzo.marcaDe(id); }
        @Override public Material.Baked resolveParticleMaterial(TextureSlots t, ModelBaker b) { return null; }
    }
}
