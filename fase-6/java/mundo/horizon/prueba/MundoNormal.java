package horizon.prueba;

import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import net.minecraft.world.level.entity.Visibility;

/** El mundo de comparación: bloques y criaturas guardados en Java, con las clases que usa Minecraft para eso. */
final class MundoNormal {
    private final EntityLookup<Entity> indice = new EntityLookup<>();
    private final EntitySectionStorage<Entity> zonas = new EntitySectionStorage<>(Entity.class, k -> Visibility.TICKING);
    final NivelConBloques nivel = new NivelConBloques(MundoPrueba.registros,
            (f, x, y, z) -> new LevelChunkSection(f), new LevelEntityGetterAdapter<>(indice, zonas));

    /** Sin avisar a los vecinos: es Rust poniendo un bloque por su cuenta. */
    void ponerBloque(int x, int y, int z, int bloque) {
        nivel.getChunk(x >> 4, z >> 4).getSection(nivel.getSectionIndex(y))
                .setBlockState(x & 15, y & 15, z & 15, Block.stateById(bloque), false);
    }

    void agregar(Entity e) {
        indice.add(e);
        long primera = SectionPos.asLong(e.blockPosition());
        zonas.getOrCreateSection(primera).add(e);
        e.setLevelCallback(new EntityInLevelCallback() { // lo mismo que hace un servidor
            private long zona = primera;
            @Override public void onMove() {
                long ahora = SectionPos.asLong(e.blockPosition());
                if (ahora == zona) return;
                salir();
                zonas.getOrCreateSection(ahora).add(e);
                zona = ahora;
            }
            @Override public void onRemove(Entity.RemovalReason r) { }
            private void salir() {
                EntitySection<Entity> s = zonas.getSection(zona);
                s.remove(e);
                if (s.isEmpty()) zonas.remove(zona);
            }
        });
    }

    void quitar(Entity e) {
        indice.remove(e);
        zonas.getSection(SectionPos.asLong(e.blockPosition())).remove(e);
        e.setLevelCallback(EntityInLevelCallback.NULL);
    }
}
