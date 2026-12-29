package horizon.pantalla;

import com.mojang.blaze3d.platform.cursor.CursorType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;
import org.joml.Matrix3x2fc;
import org.joml.Quaternionfc;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * El "lápiz" que se le da a una pantalla de Java. La pantalla cree que está dibujando,
 * pero aquí cada trazo solo se anota, y Horizon lo pinta después con sus propias letras
 * y texturas. Por eso no hace falta una tarjeta gráfica del lado de Java.
 *
 * Las casillas con ítems no se anotan: esas las dibuja y las maneja Horizon.
 */
public final class Apuntador extends GuiGraphicsExtractor {
    /** Lo que alguna pantalla pidió dibujar y todavía no sabemos pasar a Horizon. */
    static final Set<String> FALTAN = new TreeSet<>();

    private Apunte apunte;
    private Pantalla de;
    private Font letra;

    private Apuntador() { super(null, null, 0, 0); } // nunca corre: ver nuevo()

    private int ancho, alto;
    private boolean enCasilla(int x, int y) { return de != null && de.enCasilla(x, y); }

    static Apuntador nuevo(Pantalla de, Minecraft mc, int x, int y) {
        Apuntador a = suelto(mc, de.ancho, de.alto);
        Class<?> c = GuiGraphicsExtractor.class;
        Fuerza.numero(c, "mouseX", a, x);
        Fuerza.numero(c, "mouseY", a, y);
        a.de = de;
        a.bx = -de.izquierda();
        a.by = -de.arriba();
        return a;
    }

    /** Uno para dibujar algo que no es una pantalla. */
    static Apuntador suelto(Minecraft mc, int ancho, int alto) {
        // El constructor de Minecraft pide las texturas ya cargadas en la tarjeta gráfica.
        Apuntador a = Fuerza.hueco(Apuntador.class);
        Class<?> c = GuiGraphicsExtractor.class;
        Fuerza.poner(c, "minecraft", a, mc);
        Fuerza.poner(c, "pose", a, new Matrix3x2fStack(16));
        Fuerza.poner(c, "scissorStack", a, recortes(ancho, alto));
        Fuerza.poner(c, "pendingCursor", a, CursorType.DEFAULT);
        a.apunte = new Apunte();
        a.letra = mc.font;
        a.ancho = ancho;
        a.alto = alto;
        return a;
    }

    private static Object recortes(int ancho, int alto) {
        try {
            var k = Class.forName("net.minecraft.client.gui.GuiGraphicsExtractor$ScissorStack").getDeclaredConstructor(ScreenRectangle.class);
            k.setAccessible(true);
            return k.newInstance(new ScreenRectangle(0, 0, ancho, alto));
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    byte[] listo() { return apunte.listo(); }

    // ---- Solo lo de los mods (ver Espejo) ----

    /** Si es verdad, se anota solo lo que dibuja un mod: lo del juego ya lo pinta Horizon. */
    boolean soloMods;
    /** Si no es null, aquí quedan las letras que se escriben, con su lugar. */
    List<Letrero> letreros;
    record Letrero(Component texto, int x, int y, int color, boolean sombra) { }

    /** Si algún paso de quien pide el trazo es de un mod: una clase suya, o algo que metió en una del juego. */
    private static boolean deUnMod() {
        return StackWalker.getInstance().walk(pila -> pila.anyMatch(f -> {
            String c = f.getClassName(), m = f.getMethodName();
            if (m.indexOf('$') > 0 && m.matches("(handler|redirect|localvar|constant|args|modify\\w*|wrap\\w*)\\$.*")) return true;
            return !(c.startsWith("net.minecraft.") || c.startsWith("com.mojang.") || c.startsWith("net.fabricmc.") || c.startsWith("horizon.")
                    || c.startsWith("java.") || c.startsWith("jdk."));
        }));
    }
    private boolean ajeno() { return soloMods && !deUnMod(); }
    /** Lo que siga va a esta otra hoja. */
    void anotar(Apunte otro) { apunte = otro; }

    /** De una pantalla del juego no falta nada: el libro de la mesa de encantar, por ejemplo, ya lo pinta Horizon. */
    private void falta(String que) { if (!ajeno()) FALTAN.add(que); }

    @Override public int guiWidth() { return ancho; }
    @Override public int guiHeight() { return alto; }

    // ---- La posición: casi siempre es solo un corrimiento; si además hay giro o escala, se manda aparte ----

    private int dx, dy;
    private int bx, by; // Rust recibe todo contado desde la esquina de la ventana, no de la pantalla

    private void con(Runnable trazo) { con(pose(), trazo); }

    private void con(Matrix3x2fc m, Runnable trazo) {
        if (ajeno()) return;
        boolean corrida = m.m00() == 1 && m.m01() == 0 && m.m10() == 0 && m.m11() == 1 && m.m20() == (int) m.m20() && m.m21() == (int) m.m21();
        dx = corrida ? (int) m.m20() + bx : 0;
        dy = corrida ? (int) m.m21() + by : 0;
        if (corrida) { trazo.run(); return; }
        float ex = (float) Math.hypot(m.m00(), m.m01());
        float giro = (float) Math.atan2(m.m01(), m.m00());
        float ey = ex == 0 ? 0 : (m.m00() * m.m11() - m.m10() * m.m01()) / ex;
        apunte.cosa(Apunte.POSE).f(m.m20() + bx, m.m21() + by, giro, ex, ey);
        trazo.run();
        apunte.cosa(Apunte.SIN_POSE);
    }

    // ---- Imágenes ----

    @Override public void blit(GuiPipeline p, Identifier t, int x, int y, float u, float v, int w, int h, int sw, int sh, int tw, int th, int color) {
        con(() -> apunte.cosa(Apunte.TEXTURA).s(t.toString()).n(x + dx, y + dy, w, h).f(u, v).n(sw, sh, tw, th, color));
    }

    /** Esta variante da las cuatro esquinas y qué parte de la imagen, de 0 a 1. */
    @Override public void blit(Identifier t, int x0, int y0, int x1, int y1, float u0, float u1, float v0, float v1) {
        final int g = 4096;
        con(() -> apunte.cosa(Apunte.TEXTURA).s(t.toString()).n(x0 + dx, y0 + dy, x1 - x0, y1 - y0).f(u0 * g, v0 * g)
                .n(Math.round((u1 - u0) * g), Math.round((v1 - v0) * g), g, g, -1));
    }

    private void figura(Identifier s, int x, int y, int w, int h, int color, int... parte) {
        // El marco de la casilla bajo el ratón también lo pone Horizon.
        if (s.getPath().startsWith("container/slot_highlight_")) return;
        con(() -> apunte.cosa(Apunte.FIGURA).s(s.toString()).n(x + dx, y + dy, w, h, color).cosa(parte.length == 0 ? 0 : 1).n(parte));
    }

    @Override public void blitSprite(GuiPipeline p, Identifier s, int x, int y, int w, int h, int color) { figura(s, x, y, w, h, color); }
    @Override public void blitSprite(GuiPipeline p, Identifier s, int tw, int th, int u, int v, int x, int y, int w, int h, int color) { figura(s, x, y, w, h, color, tw, th, u, v); }
    @Override public void blitSprite(GuiPipeline p, TextureAtlasSprite s, int x, int y, int w, int h) { figura(s.contents().name(), x, y, w, h, -1); }
    @Override public void blitSprite(GuiPipeline p, TextureAtlasSprite s, int x, int y, int w, int h, int color) { figura(s.contents().name(), x, y, w, h, color); }

    // ---- Colores ----

    @Override public void fill(int x0, int y0, int x1, int y1, int color) {
        con(() -> apunte.cosa(Apunte.RECTANGULO).n(x0 + dx, y0 + dy, x1 + dx, y1 + dy, color));
    }
    @Override public void fill(GuiPipeline p, int x0, int y0, int x1, int y1, int color) { fill(x0, y0, x1, y1, color); }
    @Override public void fill(GuiPipeline p, TextureSetup t, int x0, int y0, int x1, int y1) { falta("fill con textura"); }
    @Override public void fillGradient(int x0, int y0, int x1, int y1, int arriba, int abajo) {
        // El fondo oscuro que cubre todo el juego ya lo pone Horizon.
        if (x0 == 0 && y0 == 0 && x1 == ancho && y1 == alto) return;
        con(() -> apunte.cosa(Apunte.DEGRADADO).n(x0 + dx, y0 + dy, x1 + dx, y1 + dy, arriba, abajo));
    }
    @Override public void textHighlight(int x0, int y0, int x1, int y1, boolean b) { fill(x0, y0, x1, y1, 0x800000FF); }

    // ---- Letras ----

    private void letras(Component c, int x, int y, int color, boolean sombra) {
        if (ARGB.alpha(color) == 0) return;
        if (letreros != null) letreros.add(new Letrero(c, x + (int) pose().m20(), y + (int) pose().m21(), color, sombra));
        con(() -> apunte.cosa(Apunte.TEXTO).texto(c).n(x + dx, y + dy, color).cosa(sombra ? 1 : 0));
    }

    @Override public void text(Font f, FormattedCharSequence t, int x, int y, int color, boolean sombra) { letras(Apunte.juntar(t), x, y, color, sombra); }
    @Override public void text(Font f, Component t, int x, int y, int color, boolean sombra) { letras(t, x, y, color, sombra); }

    @Override public ActiveTextCollector textRenderer(HoveredTextEffects e, Consumer<Style> c) {
        return new ActiveTextCollector() {
            private Parameters suyos = new Parameters(new org.joml.Matrix3x2f(pose()));
            @Override public Parameters defaultParameters() { return suyos; }
            @Override public void defaultParameters(Parameters p) { suyos = p; }
            @Override public void accept(TextAlignment a, int x, int y, Parameters p, FormattedCharSequence t) {
                if (ajeno()) return;
                ScreenRectangle r = p.scissor();
                if (r != null) apunte.cosa(Apunte.RECORTE).n(r.left() + bx, r.top() + by, r.width(), r.height());
                int color = ARGB.white(p.opacity()), donde = a.calculateLeft(x, letra, t);
                if (ARGB.alpha(color) != 0) con(p.pose(), () -> apunte.cosa(Apunte.TEXTO).texto(Apunte.juntar(t)).n(donde + dx, y + dy, color).cosa(1));
                if (r != null) apunte.cosa(Apunte.SIN_RECORTE);
            }
            @Override public void acceptScrolling(Component t, int centro, int izq, int der, int arriba, int abajo, Parameters p) {
                defaultScrollingHelper(t, centro, izq, der, arriba, abajo, letra.width(t), letra.lineHeight, p);
            }
        };
    }
    @Override public ActiveTextCollector textRenderer(HoveredTextEffects e) { return textRenderer(e, null); }
    @Override public ActiveTextCollector textRenderer() { return textRenderer(HoveredTextEffects.NONE, null); }

    // ---- Ítems que no están en una casilla (por ejemplo, un ejemplo de receta) ----

    private void uno(ItemStack s, int x, int y) {
        if (s.isEmpty() || enCasilla(x + (int) pose().m20(), y + (int) pose().m21())) return;
        con(() -> apunte.cosa(Apunte.ITEM).s(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()).n(s.getCount(), x + dx, y + dy));
    }

    @Override public void item(ItemStack s, int x, int y) { uno(s, x, y); }
    @Override public void item(ItemStack s, int x, int y, int semilla) { uno(s, x, y); }
    @Override public void item(LivingEntity e, ItemStack s, int x, int y, int semilla) { uno(s, x, y); }
    @Override public void fakeItem(ItemStack s, int x, int y) { uno(s, x, y); }
    @Override public void fakeItem(ItemStack s, int x, int y, int semilla) { uno(s, x, y); }
    @Override public void itemDecorations(Font f, ItemStack s, int x, int y) { itemDecorations(f, s, x, y, null); }
    @Override public void itemDecorations(Font f, ItemStack s, int x, int y, String cuantos) {
        if (s.isEmpty() || enCasilla(x + (int) pose().m20(), y + (int) pose().m21()) || (s.getCount() == 1 && cuantos == null)) return;
        String t = cuantos == null ? String.valueOf(s.getCount()) : cuantos;
        text(f, t, x + 17 - f.width(t), y + 9, -1, true);
    }

    // ---- Recortes ----

    @Override public void enableScissor(int x0, int y0, int x1, int y1) {
        super.enableScissor(x0, y0, x1, y1);
        if (!soloMods) con(() -> apunte.cosa(Apunte.RECORTE).n(x0 + dx, y0 + dy, x1 - x0, y1 - y0));
    }
    @Override public void disableScissor() { super.disableScissor(); if (!soloMods) apunte.cosa(Apunte.SIN_RECORTE); }

    // ---- Los globos de ayuda ----

    private void globo(List<Component> lineas) {
        if (lineas.isEmpty() || ajeno()) return;
        apunte.cosa(Apunte.GLOBO).n(lineas.size());
        lineas.forEach(apunte::texto);
    }
    private void globoDeLetras(List<? extends FormattedCharSequence> l) { globo(l.stream().map(Apunte::juntar).toList()); }

    @Override public void setTooltipForNextFrame(Component c, int x, int y) { globo(List.of(c)); }
    @Override public void setTooltipForNextFrame(List<FormattedCharSequence> l, int x, int y) { globoDeLetras(l); }
    @Override public void setTooltipForNextFrame(Font f, ItemStack s, int x, int y) { globo(List.of(s.getHoverName())); }
    @Override public void setTooltipForNextFrame(Font f, ItemStack s, ClientTooltipPositioner p, int x, int y) { globo(List.of(s.getHoverName())); }
    @Override public void setTooltipForNextFrame(Font f, List<Component> l, Optional<TooltipComponent> o, int x, int y) { globo(l); }
    @Override public void setTooltipForNextFrame(Font f, List<Component> l, Optional<TooltipComponent> o, int x, int y, Identifier e) { globo(l); }
    @Override public void setTooltipForNextFrame(Font f, Component c, int x, int y) { globo(List.of(c)); }
    @Override public void setTooltipForNextFrame(Font f, Component c, int x, int y, Identifier e) { globo(List.of(c)); }
    @Override public void setComponentTooltipForNextFrame(Font f, List<Component> l, int x, int y) { globo(l); }
    @Override public void setComponentTooltipForNextFrame(Font f, List<Component> l, int x, int y, Identifier e) { globo(l); }
    @Override public void setTooltipForNextFrame(Font f, List<? extends FormattedCharSequence> l, int x, int y) { globoDeLetras(l); }
    @Override public void setTooltipForNextFrame(Font f, List<? extends FormattedCharSequence> l, int x, int y, Identifier e) { globoDeLetras(l); }
    @Override public void setTooltipForNextFrame(Font f, List<FormattedCharSequence> l, ClientTooltipPositioner p, int x, int y, boolean b) { globoDeLetras(l); }

    // ---- Lo que ya hace Horizon, o todavía no sabemos pasar ----

    @Override public void nextStratum() { }
    @Override public void blurBeforeThisStratum() { }
    @Override public void extractDeferredElements() { }
    @Override public void requestCursor(CursorType c) { }
    @Override public void setPreeditOverlay(Renderable r) { }
    @Override public void map(MapRenderState m) { falta("mapas"); }
    @Override public void entity(EntityRenderState e, float a, Vector3fc b, Quaternionfc c, Quaternionfc d, int x0, int y0, int x1, int y1) { falta("criaturas"); }
    // Estos cuatro los arma la tarjeta gráfica, que aquí no hay. Si se dejan como en Minecraft, la pantalla entera falla.
    @Override public void book(net.minecraft.client.model.object.book.BookModel m, Identifier t, float a, float b, float c, int x0, int y0, int x1, int y1) { falta("libros"); }
    @Override public void skin(net.minecraft.client.model.Model.Simple m, Identifier t, float a, float b, float c, float d, int x0, int y0, int x1, int y1) { falta("aspectos de jugador"); }
    @Override public void bannerPattern(net.minecraft.client.model.object.banner.BannerFlagModel m, net.minecraft.world.item.DyeColor c, net.minecraft.world.level.block.entity.BannerPatternLayers l, int x0, int y0, int x1, int y1) { falta("estandartes"); }
    @Override public void profilerChart(List<net.minecraft.util.profiling.ResultField> l, int x0, int y0, int x1, int y1) { falta("gráficas de rendimiento"); }
}
