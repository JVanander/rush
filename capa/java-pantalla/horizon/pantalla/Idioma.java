package horizon.pantalla;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.resources.language.FormattedBidiReorder;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Las traducciones que traen los mods, en el idioma del jugador.
 *
 * Casi todos los textos viajan a Horizon sin traducir y él los pone en su idioma. Pero si el mod
 * parte un texto en renglones, o lo mide para saber qué tan ancho es algo, Java ya tiene que saber
 * qué dice.
 */
final class Idioma extends Language {
    private final Map<String, String> textos = new HashMap<>();

    private Idioma(String codigo) {
        // Primero en inglés: lo que nadie tradujo queda así, igual que en Minecraft.
        for (String c : new LinkedHashSet<>(List.of(DEFAULT, codigo)))
            for (ModContainer m : FabricLoader.getInstance().getAllMods()) for (Path raiz : m.getRootPaths()) leer(raiz.resolve("assets"), c);
    }

    private void leer(Path carpeta, String codigo) {
        if (!Files.isDirectory(carpeta)) return;
        try (DirectoryStream<Path> nombres = Files.newDirectoryStream(carpeta)) {
            for (Path n : nombres) {
                Path f = n.resolve("lang").resolve(codigo + ".json");
                if (Files.exists(f)) try (InputStream in = Files.newInputStream(f)) { loadFromJson(in, textos::put); }
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[rush] un idioma de un mod no se pudo leer: " + e); // en Minecraft tampoco impide jugar
        }
    }

    static void usar(String codigo) { inject(new Idioma(codigo)); }

    @Override public String getOrDefault(String clave, String si_no) { String t = textos.get(clave); return t != null ? t : DEFAULT_INSTANCE.getOrDefault(clave, si_no); }
    @Override public boolean has(String clave) { return textos.containsKey(clave) || DEFAULT_INSTANCE.has(clave); }
    @Override public boolean isDefaultRightToLeft() { return false; }
    // Como en el juego. El idioma de repuesto lo hace de otra manera, y no avisa bien cuando termina de recorrer el texto.
    @Override public FormattedCharSequence getVisualOrder(FormattedText t) { return FormattedBidiReorder.reorder(t, isDefaultRightToLeft()); }
}
