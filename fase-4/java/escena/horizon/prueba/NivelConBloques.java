package horizon.prueba;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/** El mundo vacío de la fase 2, con unos pocos bloques puestos a mano. */
final class NivelConBloques extends NivelVacio {
    private final Map<BlockPos, BlockEntity> bloques = new HashMap<>();

    NivelConBloques(RegistryAccess registros) { super(registros); }

    <T extends BlockEntity> T poner(T b) {
        b.setLevel(this);
        bloques.put(b.getBlockPos(), b);
        return b;
    }

    @Override public BlockEntity getBlockEntity(BlockPos p) {
        return bloques == null ? null : bloques.get(p); // null mientras corre el constructor de Level
    }

    @Override public BlockState getBlockState(BlockPos p) {
        BlockEntity b = getBlockEntity(p);
        return b != null ? b.getBlockState() : super.getBlockState(p);
    }
}
