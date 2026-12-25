package horizon.medir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/**
 * Traduce los nombres que usan los mods a los nombres oficiales de Mojang.
 *
 * Antes de la versión 26, Minecraft venía ofuscado y cada cargador inventó sus
 * nombres: Fabric dice "class_1309.method_5773" y Forge "LivingEntity.m_8119_".
 * Solo se usa para mostrar y comparar resultados entre packs; el análisis
 * trabaja siempre con los nombres del pack.
 */
final class Nombres {
    private final Map<String, String> clases = new HashMap<>();   // pack -> Mojang
    private final Map<String, String> miembros = new HashMap<>(); // field_123, m_123_ -> Mojang

    String clase(String c) { return clases.getOrDefault(c, c); }

    String miembro(String m) { return miembros.getOrDefault(m, m); }

    /** Traduce también los tipos que aparecen dentro de un descriptor. */
    String desc(String d) {
        if (clases.isEmpty()) return d;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            sb.append(c);
            if (c == 'L') {
                int fin = d.indexOf(';', i);
                sb.append(clase(d.substring(i + 1, fin))).append(';');
                i = fin;
            }
        }
        return sb.toString();
    }

    /**
     * @param oficial    mapa de Mojang (nombre oficial -> ofuscado), o null si no hace falta traducir
     * @param intermedio mapa ofuscado -> nombres del pack: un jar "intermediary" de Fabric o un tsrg2 de Forge
     */
    static Nombres leer(Path oficial, Path intermedio) throws IOException {
        Nombres n = new Nombres();
        if (oficial == null) return n;

        // Mapa de Mojang: "net.minecraft.X -> abc:" y debajo "    tipo nombre(args) -> a"
        Map<String, String> clasePorOfuscada = new HashMap<>();
        List<String> lineas = Files.readAllLines(oficial);
        Map<String, String> ofuscadaPorClase = new HashMap<>();
        for (String l : lineas) {
            if (l.startsWith("#") || l.startsWith(" ")) continue;
            String[] p = l.split(" -> ");
            String moj = p[0].replace('.', '/'), of = p[1].substring(0, p[1].length() - 1).replace('.', '/');
            clasePorOfuscada.put(of, moj);
            ofuscadaPorClase.put(moj, of);
        }
        Map<String, String> miembroPorOfuscado = new HashMap<>(); // "clase nombre" o "clase nombre(desc)ret"
        String actual = null;
        for (String l : lineas) {
            if (l.startsWith("#")) continue;
            if (!l.startsWith(" ")) {
                actual = ofuscadaPorClase.get(l.substring(0, l.indexOf(" -> ")).replace('.', '/'));
                continue;
            }
            String[] p = l.strip().split(" -> ");
            String firma = p[0].substring(p[0].lastIndexOf(':') + 1); // quita los números de línea
            int esp = firma.indexOf(' '), par = firma.indexOf('(');
            String tipo = firma.substring(0, esp);
            if (par < 0) {
                miembroPorOfuscado.put(actual + " " + p[1], firma.substring(esp + 1));
            } else {
                StringBuilder d = new StringBuilder("(");
                String args = firma.substring(par + 1, firma.indexOf(')'));
                if (!args.isEmpty()) for (String a : args.split(",")) d.append(tipoADesc(a, ofuscadaPorClase));
                d.append(')').append(tipoADesc(tipo, ofuscadaPorClase));
                miembroPorOfuscado.put(actual + " " + p[1] + d, firma.substring(esp + 1, par));
            }
        }

        if (intermedio.toString().endsWith(".jar")) {
            try (ZipFile z = new ZipFile(intermedio.toFile())) {
                String t = new String(z.getInputStream(z.getEntry("mappings/mappings.tiny")).readAllBytes(), StandardCharsets.UTF_8);
                for (String l : t.split("\n")) {
                    String[] p = l.split("\t");
                    switch (p[0]) {
                        case "CLASS" -> n.clases.put(p[2], clasePorOfuscada.getOrDefault(p[1], p[2]));
                        case "FIELD" -> n.poner(p[4], miembroPorOfuscado.get(p[1] + " " + p[3]));
                        case "METHOD" -> n.poner(p[4], miembroPorOfuscado.get(p[1] + " " + p[3] + p[2]));
                        default -> { }
                    }
                }
            }
        } else { // tsrg2: las clases ya llevan el nombre de Mojang
            String clase = null;
            for (String l : Files.readAllLines(intermedio)) {
                if (l.startsWith("tsrg2") || l.startsWith("\t\t")) continue;
                String[] p = l.strip().split(" ");
                if (!l.startsWith("\t")) clase = p[0];
                else if (p.length == 2) n.poner(p[1], miembroPorOfuscado.get(clase + " " + p[0]));
                else n.poner(p[2], miembroPorOfuscado.get(clase + " " + p[0] + p[1]));
            }
        }
        return n;
    }

    private void poner(String pack, String moj) {
        if (moj != null) miembros.put(pack, moj);
    }

    private static String tipoADesc(String t, Map<String, String> ofuscadaPorClase) {
        if (t.endsWith("[]")) return "[" + tipoADesc(t.substring(0, t.length() - 2), ofuscadaPorClase);
        return switch (t) {
            case "void" -> "V"; case "int" -> "I"; case "long" -> "J"; case "float" -> "F"; case "double" -> "D";
            case "boolean" -> "Z"; case "byte" -> "B"; case "short" -> "S"; case "char" -> "C";
            default -> { String c = t.replace('.', '/'); yield "L" + ofuscadaPorClase.getOrDefault(c, c) + ";"; }
        };
    }
}
