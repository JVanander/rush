package robot;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Juega solo, en el Minecraft de verdad, la misma vuelta que se juega en Horizon.
 *
 * Es un mod de Fabric cualquiera. Lee los renglones de ROBOT_VUELTA y los hace uno por uno, apretando
 * los mismos botones que apretaría una persona. En ROBOT_SALIDA anota a qué hora empezó cada paso.
 */
public final class Robot implements ClientModInitializer {
    private final Deque<String> faltan = new ArrayDeque<>();
    private PrintWriter salida;
    private int espera = 60; // al entrar, que termine de cargar
    private KeyMapping apretado;
    private boolean creado;

    @Override public void onInitializeClient() {
        String vuelta = System.getenv("ROBOT_VUELTA");
        if (vuelta == null) return;
        try {
            for (String l : Files.readAllLines(Path.of(vuelta))) if (!l.isBlank() && !l.startsWith("#")) faltan.add(l.strip());
            salida = new PrintWriter(Files.newBufferedWriter(Path.of(System.getenv("ROBOT_SALIDA"))), true);
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(this::tic);
    }

    private void tic(Minecraft mc) {
        try {
            if (mc.level == null) {
                if (!creado && mc.gui.overlay() == null && mc.gui.screen() instanceof TitleScreen) { creado = true; mundo(mc); }
                return;
            }
            // Ya puede haber jugador y mundo mientras la pantalla de carga sigue capturando los clics.
            if (mc.player == null || mc.gui.screen() instanceof LevelLoadingScreen) return;
            if (espera > 0) {
                // Minecraft solo deja picar si el ratón es suyo, y esta ventana no la mira nadie.
                Field f = MouseHandler.class.getDeclaredField("mouseGrabbed");
                f.setAccessible(true);
                f.setBoolean(mc.mouseHandler, true);
                espera--;
                return;
            }
            if (apretado != null) { apretado.setDown(false); apretado = null; }
            String l = faltan.poll();
            if (l == null) { anotar("fin"); mc.stop(); salida = null; espera = Integer.MAX_VALUE; return; }
            hacer(mc, l);
        } catch (Throwable t) { anotar("error " + t); t.printStackTrace(); }
    }

    private void anotar(String que) { if (salida != null) salida.println(System.currentTimeMillis() + " " + que); }

    private void hacer(Minecraft mc, String l) throws ReflectiveOperationException {
        if (l.startsWith("/")) { mc.player.connection.sendCommand(l.substring(1)); return; }
        String[] t = l.split(" ");
        double n = t.length > 1 && t[t.length - 1].matches("-?[0-9.]+") ? Double.parseDouble(t[t.length - 1]) : 0;
        switch (t[0]) {
            case "paso" -> { anotar(l); espera = 1; }
            case "espera" -> espera = (int) Math.round(n * 20);
            case "mira" -> { mc.player.setYRot(Float.parseFloat(t[1])); mc.player.setXRot(Float.parseFloat(t[2])); mc.player.setYHeadRot(Float.parseFloat(t[1])); espera = 2; }
            case "apunta" -> { // a un lugar, o a la criatura más cercana de una especie: @cow
                Vec3 a = t.length > 2 ? new Vec3(Double.parseDouble(t[1]), Double.parseDouble(t[2]), Double.parseDouble(t[3])) : cercana(mc, t[1].substring(1));
                if (a == null) return;
                Vec3 d = a.subtract(mc.player.getEyePosition());
                mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
                mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
                espera = 2;
            }
            case "usa", "pega" -> { // anota qué tenía delante: así se ve si la vuelta apunta bien
                anotar(t[0] + " " + (mc.gui.screen() != null ? "con una pantalla abierta: " + mc.gui.screen().getClass().getSimpleName()
                        : mc.hitResult instanceof BlockHitResult b ? mc.level.getBlockState(b.getBlockPos()) + " " + b.getBlockPos().toShortString()
                        : mc.hitResult instanceof EntityHitResult e ? e.getEntity().toString() : "nada"));
                apretar(t[0].equals("usa") ? mc.options.keyUse : mc.options.keyAttack, n);
            }
            case "agachado" -> { mc.options.keyShift.setDown(t[1].equals("si")); espera = 2; }
            case "camina" -> apretar(mc.options.keyUp, n);
            case "salta" -> apretar(mc.options.keyJump, n);
            case "tira" -> apretar(mc.options.keyDrop, 0);
            case "casilla" -> mc.player.getInventory().setSelectedSlot((int) n - 1);
            case "inventario" -> { mc.gui.setScreen(new InventoryScreen(mc.player)); espera = 6; }
            case "toca" -> { tocar(mc, Double.parseDouble(t[1]), Double.parseDouble(t[2]), t.length > 3); espera = 3; }
            case "revive" -> { mc.player.respawn(); mc.gui.setScreen(null); espera = 10; }
            case "cierra" -> { if (mc.gui.screen() != null) mc.gui.screen().onClose(); espera = 2; }
            default -> throw new IllegalArgumentException("no se entiende: " + l);
        }
    }

    /**
     * Un clic en la ventana abierta, contando desde su esquina. Con "shift", el ítem se pasa solo al otro lado.
     * Primero se lleva el ratón hasta ahí: Minecraft no sabe sobre qué casilla está hasta que dibuja.
     */
    private void tocar(Minecraft mc, double x, double y, boolean mayus) throws ReflectiveOperationException {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> s)) return;
        double gx = entero(s, "leftPos") + x, gy = entero(s, "topPos") + y;
        if (!llegoElRaton) {
            for (String eje : new String[]{"xpos", "ypos"}) {
                Field f = MouseHandler.class.getDeclaredField(eje);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, (eje.equals("xpos") ? gx : gy) * mc.getWindow().getGuiScale());
            }
            faltan.addFirst("toca " + x + " " + y + (mayus ? " shift" : ""));
        } else {
            MouseButtonEvent e = new MouseButtonEvent(gx, gy, new MouseButtonInfo(1, mayus ? 1 : 0));
            s.mouseClicked(e, false);
            s.mouseReleased(e);
        }
        llegoElRaton = !llegoElRaton;
    }
    private boolean llegoElRaton;

    private static int entero(AbstractContainerScreen<?> s, String campo) throws ReflectiveOperationException {
        Field f = AbstractContainerScreen.class.getDeclaredField(campo);
        f.setAccessible(true);
        return f.getInt(s);
    }

    private static Vec3 cercana(Minecraft mc, String especie) {
        Entity r = null;
        for (Entity e : mc.level.entitiesForRendering())
            if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals(especie) && (r == null || e.distanceTo(mc.player) < r.distanceTo(mc.player))) r = e;
        return r == null ? null : r.getBoundingBox().getCenter();
    }

    private void apretar(KeyMapping k, double segundos) {
        k.setDown(true);
        try {
            Field f = KeyMapping.class.getDeclaredField("clickCount");
            f.setAccessible(true);
            f.setInt(k, f.getInt(k) + 1);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        apretado = k;
        espera = Math.max(1, (int) Math.round(segundos * 20));
    }

    /** El mismo mundo que abre Horizon: normal, con la misma semilla. */
    private static void mundo(Minecraft mc) {
        mc.createWorldOpenFlows().createFreshLevel("prueba",
                new LevelSettings("prueba", GameType.SURVIVAL, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT),
                new WorldOptions(8, true, false), r -> r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), mc.gui.screen());
    }
}
