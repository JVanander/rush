package horizon.pantalla;

import com.mojang.blaze3d.vertex.PoseStack;
import horizon.juego.Vista;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lo que un mod dibuja encima de sus bloques: la carne en la sartén, la verdura en la tabla.
 *
 * Corre el dibujante original del mod (un BlockEntityRenderer) y anota lo que pone y dónde;
 * ver {@link Lienzo}. Horizon lo dibuja con sus propios modelos. Rust llama a esta clase
 * desde mod/rush/src/vista.rs.
 */
public final class Dibujante {
    private Dibujante() { }

    private static final Map<BlockEntityType<?>, BlockEntityRenderer<?, ?>> dibujantes = new HashMap<>();
    private static final CameraRenderState camara = new CameraRenderState();

    private static BlockEntityRendererProvider<?, ?> quien(BlockEntityType<?> t) {
        Identifier id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(t);
        // Los de Minecraft (un cofre, un letrero) los dibuja Horizon.
        if (id == null || id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) return null;
        return BuiltInClientRegistries.BLOCK_ENTITY_RENDERER.getValue(id);
    }

    /** Los bloques de mods que tienen un dibujante, uno por línea. */
    public static String cuales() {
        List<String> r = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            BlockEntity x = horizon.juego.Entidades.nueva(net.minecraft.core.BlockPos.ZERO, b.defaultBlockState());
            if (x != null && quien(x.getType()) != null) r.add(BuiltInRegistries.BLOCK.getKey(b).toString());
        }
        return String.join("\n", r);
    }

    private static BlockEntityRenderer<?, ?> de(BlockEntityType<?> t) {
        return dibujantes.computeIfAbsent(t, k -> {
            var q = quien(k);
            if (q == null) return null;
            return q.create(new BlockEntityRendererProvider.Context(null, Lienzo.BLOQUES, Lienzo.OBJETOS, null, EntityModelSet.vanilla(), Letras.crear(), Lienzo.TEXTURAS, null));
        });
    }

    /**
     * Lo que dibuja el bloque de ese lugar. Los parámetros son los de {@link Vista#preparar}.
     *
     * @return primero un 1 si el dibujo cambia solo con el paso del tiempo y un 0 si no; después, los trazos de {@link Lienzo}
     */
    public static byte[] dibujar(int x, int y, int z, int[] cubo, int[] luces, byte[] datos, boolean nuevos, long hora, float parcial,
                                 double ojoX, double ojoY, double ojoZ, float giro, float inclinacion) {
        synchronized (horizon.juego.Prediccion.class) {
            BlockEntity e;
            Vista.mundo();
            Vista.mirando(ojoX, ojoY - 1.62, ojoZ, giro, inclinacion);
            try { e = Vista.preparar(x, y, z, cubo, luces, datos, nuevos, hora); } catch (Vista.SinDatos s) { return Vista.FALTAN; }
            var d = e == null ? null : de(e.getType());
            if (d == null) return new byte[1];
            Vec3 ojo = camara.pos = new Vec3(ojoX, ojoY, ojoZ);
            byte[] ahora = ClienteMudo.enElMundo(() -> trazos(d, e, parcial, ojo));
            // Si en otro momento saldría igual, Horizon no necesita volver a preguntar.
            Vista.reloj(hora + 7);
            byte[] luego = ClienteMudo.enElMundo(() -> trazos(d, e, parcial < 0.5f ? parcial + 0.4f : parcial - 0.4f, ojo));
            Vista.reloj(hora);
            ahora[0] = (byte) (Arrays.equals(ahora, luego) ? 0 : 1);
            return ahora;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity, S extends BlockEntityRenderState> byte[] trazos(BlockEntityRenderer<?, ?> quien, T e, float parcial, Vec3 ojo) {
        var d = (BlockEntityRenderer<T, S>) quien;
        S s = d.createRenderState();
        d.extractRenderState(e, s, parcial, ojo, null);
        Lienzo l = new Lienzo(s.lightCoords);
        d.submit(s, new PoseStack(), l, camara);
        return l.trazos();
    }

    /** Lo que algún dibujante pidió y todavía no sabemos pasar a Horizon. */
    public static String faltan() { return String.join(", ", Lienzo.FALTAN); }
}
