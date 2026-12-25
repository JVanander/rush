package horizon.juego;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightEventListener;

import java.util.concurrent.CompletableFuture;

/**
 * La luz todavía no se le pregunta a Rust: aquí todo está a cielo abierto y no
 * alumbra ningún bloque. Existe para que Minecraft no la calcule por su cuenta
 * en otro hilo, leyendo bloques que son de Rust.
 */
final class LuzFija extends ThreadedLevelLightEngine {
    LuzFija(LightChunkGetter chunks, ChunkMap mapa) { super(chunks, mapa, true, null, null); }

    @Override public LayerLightEventListener getLayerListener(LightLayer capa) { return capa == LightLayer.SKY ? CIELO : BLOQUES; }
    @Override public int getRawBrightness(BlockPos p, int oscuridad) { return Math.max(0, 15 - oscuridad); }
    @Override public void checkBlock(BlockPos p) { }
    @Override public boolean hasLightWork() { return false; }
    @Override public int runLightUpdates() { return 0; }
    @Override public void updateSectionStatus(SectionPos p, boolean vacia) { }
    @Override public void setLightEnabled(ChunkPos p, boolean si) { }
    @Override public void propagateLightSources(ChunkPos p) { }
    @Override public void queueSectionData(LightLayer c, SectionPos p, DataLayer d) { }
    @Override public void retainData(ChunkPos p, boolean si) { }
    @Override public void tryScheduleUpdate() { }
    @Override public CompletableFuture<?> waitForPendingTasks(int x, int z) { return CompletableFuture.completedFuture(null); }
    @Override public void close() { }

    private static final LayerLightEventListener CIELO = new Capa(15), BLOQUES = new Capa(0);

    private record Capa(int valor) implements LayerLightEventListener {
        @Override public DataLayer getDataLayerData(SectionPos p) { return null; }
        @Override public int getLightValue(BlockPos p) { return valor; }
        @Override public void checkBlock(BlockPos p) { }
        @Override public boolean hasLightWork() { return false; }
        @Override public int runLightUpdates() { return 0; }
        @Override public void updateSectionStatus(SectionPos p, boolean vacia) { }
        @Override public void setLightEnabled(ChunkPos p, boolean si) { }
        @Override public void propagateLightSources(ChunkPos p) { }
    }
}
