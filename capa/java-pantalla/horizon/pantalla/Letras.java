package horizon.pantalla;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * La letra de Minecraft, pero solo sus medidas. Las pantallas preguntan cuánto mide un
 * texto para centrarlo; dibujarlo le toca a Horizon. Las medidas salen de las mismas
 * imágenes de letras que trae el jar, con la misma cuenta que hace Minecraft.
 */
final class Letras implements Font.Provider, GlyphSource {
    private final Map<Integer, BakedGlyph> hechas = new HashMap<>();
    private final Map<Integer, Float> medidas = new HashMap<>();

    static Font crear() {
        Letras l = new Letras();
        try { l.leer("minecraft:default"); } catch (IOException e) { throw new IllegalStateException(e); }
        return new Font(l);
    }

    private static InputStream abrir(String ruta) throws IOException {
        InputStream in = Letras.class.getClassLoader().getResourceAsStream(ruta);
        if (in == null) throw new IOException("falta " + ruta);
        return in;
    }

    private void leer(String fuente) throws IOException {
        Identifier id = Identifier.parse(fuente);
        JsonObject json;
        try (var r = new InputStreamReader(abrir("assets/" + id.getNamespace() + "/font/" + id.getPath() + ".json"), StandardCharsets.UTF_8)) {
            json = JsonParser.parseReader(r).getAsJsonObject();
        }
        for (JsonElement e : json.getAsJsonArray("providers")) {
            JsonObject p = e.getAsJsonObject();
            switch (p.get("type").getAsString()) {
                case "reference" -> { if (!p.get("id").getAsString().endsWith("unifont")) leer(p.get("id").getAsString()); }
                case "space" -> p.getAsJsonObject("advances").entrySet().forEach(a -> medidas.putIfAbsent(a.getKey().codePointAt(0), a.getValue().getAsFloat()));
                case "bitmap" -> imagen(p);
                default -> { }
            }
        }
    }

    private void imagen(JsonObject p) throws IOException {
        Identifier archivo = Identifier.parse(p.get("file").getAsString());
        BufferedImage img;
        try (InputStream in = abrir("assets/" + archivo.getNamespace() + "/textures/" + archivo.getPath())) { img = ImageIO.read(in); }
        var filas = p.getAsJsonArray("chars");
        int[] primera = filas.get(0).getAsString().codePoints().toArray();
        int ancho = img.getWidth() / primera.length, alto = img.getHeight() / filas.size();
        float escala = (p.has("height") ? p.get("height").getAsInt() : 8) / (float) alto;
        for (int f = 0; f < filas.size(); f++) {
            int[] letras = filas.get(f).getAsString().codePoints().toArray();
            for (int c = 0; c < letras.length; c++) {
                if (letras[c] != 0) medidas.putIfAbsent(letras[c], (float) ((int) (0.5F + ocupa(img, c * ancho, f * alto, ancho, alto) * escala) + 1));
            }
        }
    }

    /** Hasta qué columna llega el dibujo de la letra. */
    private static int ocupa(BufferedImage img, int x0, int y0, int ancho, int alto) {
        for (int x = ancho - 1; x >= 0; x--) {
            for (int y = 0; y < alto; y++) if ((img.getRGB(x0 + x, y0 + y) >>> 24) != 0) return x + 1;
        }
        return 0;
    }

    @Override public GlyphSource glyphs(FontDescription f) { return this; }
    @Override public EffectGlyph effect() { return null; }
    @Override public BakedGlyph getRandomGlyph(RandomSource r, int letra) { return getGlyph(letra); }

    @Override public BakedGlyph getGlyph(int letra) {
        return hechas.computeIfAbsent(letra, c -> {
            // Lo que no está en las imágenes sale de la letra de repuesto: 16 puntos los signos anchos y 8 los demás.
            GlyphInfo info = GlyphInfo.simple(medidas.getOrDefault(c, c >= 0x1100 ? 9F : 5F));
            return new BakedGlyph() {
                @Override public GlyphInfo info() { return info; }
                @Override public TextRenderable.Styled createGlyph(float x, float y, int color, int sombra, Style s, float a, float b) { return null; }
            };
        });
    }
}
