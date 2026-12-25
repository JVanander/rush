package horizon.medir;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Lee los jars de los mods, con los que llevan dentro, sin ejecutar nada. */
final class Mods {

    /** Un jar: el del mod o uno que va dentro de otro. */
    static final class Jar {
        String id, archivo;
        final Map<String, byte[]> clases = new HashMap<>();
        final Map<String, byte[]> otros = new HashMap<>();
        final List<String> configs = new ArrayList<>();
        final List<Jar> dentro = new ArrayList<>();
        boolean deOtroCargador;

        List<Jar> todos() {
            List<Jar> r = new ArrayList<>(List.of(this));
            for (Jar j : dentro) r.addAll(j.todos());
            return r;
        }
    }

    private static final Pattern MOD_ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*[\"']([^\"']+)");
    private static final Pattern MIXINS = Pattern.compile("\\[\\[mixins]]\\s*(?:#.*\\s*)*config\\s*=\\s*[\"']([^\"']+)");

    static List<Jar> leer(Path carpeta, boolean fabric) throws IOException {
        List<Path> rutas;
        try (var s = Files.list(carpeta)) {
            rutas = s.filter(p -> p.toString().endsWith(".jar")).sorted().toList();
        }
        List<Jar> r = new ArrayList<>();
        for (Path p : rutas) r.add(abrir(p.getFileName().toString(), Files.readAllBytes(p), fabric));
        return r;
    }

    private static Jar abrir(String archivo, byte[] bytes, boolean fabric) throws IOException {
        Jar j = new Jar();
        j.archivo = archivo;
        Map<String, byte[]> jars = new TreeMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                if (n.endsWith(".class")) {
                    if (!n.startsWith("META-INF/") && !n.endsWith("-info.class")) j.clases.put(n.substring(0, n.length() - 6), z.readAllBytes());
                } else if (n.endsWith(".jar")) jars.put(n, z.readAllBytes());
                else if (n.endsWith(".json") && !n.startsWith("assets/") && !n.startsWith("data/") || n.endsWith("mods.toml") || n.equals("META-INF/MANIFEST.MF"))
                    j.otros.put(n, z.readAllBytes());
            }
        }
        identificar(j, fabric);
        for (var e : jars.entrySet()) {
            Jar d = abrir(e.getKey().substring(e.getKey().lastIndexOf('/') + 1), e.getValue(), fabric);
            if (!d.deOtroCargador) j.dentro.add(d);
        }
        return j;
    }

    private static void identificar(Jar j, boolean fabric) throws IOException {
        byte[] fmj = j.otros.get("fabric.mod.json");
        byte[] toml = j.otros.getOrDefault("META-INF/neoforge.mods.toml", j.otros.get("META-INF/mods.toml"));
        j.id = j.archivo.replaceAll("[-_]?\\d.*", "");
        Set<String> configs = new LinkedHashSet<>();
        if (fabric) {
            j.deOtroCargador = fmj == null && toml != null;
            if (fmj != null) {
                JsonObject o = json(fmj);
                j.id = o.get("id").getAsString();
                if (o.has("mixins")) for (JsonElement m : o.getAsJsonArray("mixins"))
                    configs.add(m.isJsonObject() ? m.getAsJsonObject().get("config").getAsString() : m.getAsString());
            }
        } else {
            j.deOtroCargador = fmj != null && toml == null;
            if (toml != null) {
                String t = new String(toml, StandardCharsets.UTF_8);
                Matcher m = MOD_ID.matcher(t);
                if (m.find()) j.id = m.group(1);
                for (m = MIXINS.matcher(t); m.find(); ) configs.add(m.group(1));
            }
            byte[] mf = j.otros.get("META-INF/MANIFEST.MF");
            if (mf != null) {
                String v = new Manifest(new ByteArrayInputStream(mf)).getMainAttributes().getValue("MixinConfigs");
                if (v != null) for (String s : v.split(",")) if (!s.isBlank()) configs.add(s.strip());
            }
        }
        for (String c : configs) if (j.otros.containsKey(c)) j.configs.add(c);
    }

    static JsonObject json(byte[] b) {
        JsonReader r = new JsonReader(new InputStreamReader(new ByteArrayInputStream(b), StandardCharsets.UTF_8));
        r.setLenient(true); // algunos mods llevan comentarios en su JSON
        return JsonParser.parseReader(r).getAsJsonObject();
    }

    static List<String> lista(JsonObject o, String clave) {
        List<String> r = new ArrayList<>();
        if (o.get(clave) instanceof JsonArray a) for (JsonElement e : a) if (!e.isJsonNull()) r.add(e.getAsString());
        return r;
    }
}
