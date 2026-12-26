package horizon.pantalla;

import horizon.juego.ChunksPropios;
import horizon.juego.JugadorRust;
import horizon.juego.NivelServidor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Map;
import java.util.UUID;

/**
 * El mundo que ven las pantallas. En Minecraft el cliente tiene su propia copia del mundo,
 * aparte de la del servidor; aquí también. Solo se llena con el bloque que se abrió y los
 * que tiene alrededor, y así una pantalla puede preguntar "¿hay fuego debajo?" sin tocar
 * el mundo donde trabajan los bloques de verdad ni esperar a su hilo.
 */
final class MundoCliente {
    final NivelServidor nivel;
    final JugadorRust jugador;
    private Thread dueno = Thread.currentThread();

    MundoCliente(MinecraftServer s) {
        Map<ResourceKey<Level>, ServerLevel> mundos = Fuerza.leer(MinecraftServer.class, "levels", s);
        ServerLevel antes = mundos.get(Level.OVERWORLD);
        nivel = NivelServidor.crear(s, (f, x, y, z) -> new LevelChunkSection(f));
        if (antes == null) mundos.remove(Level.OVERWORLD); else mundos.put(Level.OVERWORLD, antes); // el mundo del servidor sigue siendo el suyo
        Fuerza.si(Level.class, "isClientSide", nivel, true);
        jugador = new JugadorRust(nivel, new UUID(0, 0));
    }

    /**
     * Horizon dibuja en un hilo y pregunta por las casillas en otro. Pantallas los deja pasar de uno
     * en uno, y el que entra queda como dueño. Solo se toca este mundo: el del servidor tiene su hilo.
     */
    void entrar() {
        Thread yo = Thread.currentThread();
        if (yo == dueno) return;
        dueno = yo;
        yo.setContextClassLoader(MundoCliente.class.getClassLoader());
        var chunks = nivel.getChunkSource();
        Fuerza.poner(ChunksPropios.class, "hilo", chunks, yo);
        Fuerza.poner(ServerChunkCache.class, "mainThread", chunks, yo);
        Fuerza.poner(Level.class, "thread", nivel, yo);
    }

    /** Un bloque como lo escribe Horizon: "minecraft:campfire[lit=true]". Lo que Java no conozca se ignora. */
    static BlockState leer(String texto) {
        int c = texto.indexOf('[');
        Block b = BuiltInRegistries.BLOCK.getValue(Identifier.parse(c < 0 ? texto : texto.substring(0, c)));
        BlockState s = b.defaultBlockState();
        if (c < 0) return s;
        StateDefinition<Block, BlockState> def = b.getStateDefinition();
        for (String par : texto.substring(c + 1, texto.length() - 1).split(",")) {
            int i = par.indexOf('=');
            Property<?> p = i < 0 ? null : def.getProperty(par.substring(0, i));
            if (p != null) s = con(s, p, par.substring(i + 1));
        }
        return s;
    }

    private static <T extends Comparable<T>> BlockState con(BlockState s, Property<T> p, String valor) {
        return p.getValue(valor).map(v -> s.setValue(p, v)).orElse(s);
    }

    void poner(BlockPos p, String texto) {
        BlockState s = leer(texto);
        if (nivel.getBlockState(p) != s) nivel.setBlock(p, s, Block.UPDATE_SKIP_ALL_SIDEEFFECTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** El menú que abre ese bloque, o null si no abre ninguno. */
    MenuProvider quien(BlockPos p) {
        MenuProvider m = nivel.getBlockState(p).getMenuProvider(nivel, p);
        return m != null ? m : nivel.getBlockEntity(p) instanceof MenuProvider b ? b : null;
    }

    AbstractContainerMenu menu(MenuProvider m) { return m.createMenu(1, jugador.getInventory(), jugador); }
}
