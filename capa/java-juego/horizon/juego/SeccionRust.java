package horizon.juego;

import horizon.capa.PreguntasRust;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.material.FluidState;

import java.util.function.Predicate;

/**
 * Una caja de 16x16x16 bloques que no guarda nada: cada pregunta va a Rust.
 *
 * Es el lugar más profundo donde Minecraft lee bloques. Al cambiarlo aquí, todo
 * lo de arriba (mundo, chunks, choques, agua) sigue siendo el código de Mojang.
 */
public final class SeccionRust extends LevelChunkSection {
    // Mientras Rust no mande su propia numeración, los números son los de Minecraft.
    private static BlockState[] deRust; // número de Rust -> bloque
    private static int[] aRust;         // número de Minecraft -> número de Rust

    private final int x, y, z;

    /** Las coordenadas son las de su primer bloque. */
    public SeccionRust(PalettedContainerFactory f, int x, int y, int z) {
        super(f);
        this.x = x; this.y = y; this.z = z;
    }

    /** Todos los bloques posibles por su nombre, como "minecraft:oak_log[axis=y]", en el orden de Minecraft. */
    public static String nombres() {
        StringBuilder sb = new StringBuilder();
        for (BlockState s : Block.BLOCK_STATE_REGISTRY) sb.append(BlockStateParser.serialize(s)).append('\n');
        return sb.toString();
    }

    /** Rust numera los bloques a su manera y manda aquí su número para cada uno de los de Minecraft. */
    public static void traduccion(int[] numeros) {
        aRust = numeros;
        deRust = new BlockState[numeros.length];
        for (int i = 0; i < numeros.length; i++) deRust[numeros[i]] = Block.stateById(i);
    }

    public static BlockState deRust(int numero) {
        if (deRust == null) { int[] n = new int[Block.BLOCK_STATE_REGISTRY.size()]; for (int i = 0; i < n.length; i++) n[i] = i; traduccion(n); }
        return deRust[numero];
    }

    @Override public BlockState getBlockState(int i, int j, int k) { return deRust(PreguntasRust.bloque(x + i, y + j, z + k)); }
    @Override public FluidState getFluidState(int i, int j, int k) { return getBlockState(i, j, k).getFluidState(); }

    @Override public BlockState setBlockState(int i, int j, int k, BlockState s, boolean cerrojo) {
        deRust(0); // por si todavía no hay tablas
        return deRust[PreguntasRust.ponerBloque(x + i, y + j, z + k, aRust[Block.getId(s)])];
    }

    // Minecraft usa estas tres para saltarse secciones. "Puede que sí" siempre es una respuesta segura.
    @Override public boolean hasOnlyAir() { return false; }
    @Override public boolean hasFluid() { return true; }
    @Override public boolean maybeHas(Predicate<BlockState> p) { return true; }

    @Override public PalettedContainer<BlockState> getStates() {
        throw new UnsupportedOperationException("los bloques de esta sección están en Rust");
    }
}
