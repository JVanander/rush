package horizon.medir;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Comprueba el Medidor contra el Mixin de verdad.
 *
 * Aplica los Mixins de unos jars a Minecraft con el cargador de la fase 2, que
 * anota qué métodos cambiaron, y compara esa lista con la del Medidor.
 *
 * Uso: VerificarConMixin medicion.json minecraft.jar carpetaConJars
 */
public final class VerificarConMixin {
    public static void main(String[] a) throws Exception {
        Set<String> medidos = new TreeSet<>();
        for (JsonElement m : JsonParser.parseString(Files.readString(Path.of(a[0]))).getAsJsonObject().getAsJsonArray("mods"))
            for (JsonElement g : m.getAsJsonObject().getAsJsonArray("ganchos")) medidos.add(g.getAsString());

        List<String> jars = new ArrayList<>(List.of(a[1])), configs = new ArrayList<>();
        Set<String> objetivos = new TreeSet<>();
        for (Mods.Jar j : Mods.leer(Path.of(a[2]), true)) {
            jars.add(Path.of(a[2], j.archivo).toString());
            configs.addAll(j.configs);
        }
        for (String m : medidos) objetivos.add(m.substring(0, m.indexOf('|')));

        Class<?> puente = Class.forName("horizon.capa.Puente");
        puente.getMethod("iniciar", String.class, String.class, String.class, String.class, long.class, long.class)
                .invoke(null, String.join(";", jars), String.join(";", configs), "raiz|net/minecraft/world/entity/Entity", "", 1L, 0L);
        Class.forName("com.llamalad7.mixinextras.MixinExtrasBootstrap").getMethod("init").invoke(null);

        // Un pack normal corre como cliente: sin esto Mixin se salta la lista "client".
        var entorno = org.spongepowered.asm.mixin.MixinEnvironment.getCurrentEnvironment();
        entorno.setSide(org.spongepowered.asm.mixin.MixinEnvironment.Side.CLIENT);

        Set<String> reales = new TreeSet<>(), fallidas = new TreeSet<>();
        for (String c : objetivos) {
            try {
                String g = (String) puente.getMethod("ganchos", String.class).invoke(null, c.replace('/', '.'));
                if (!g.isEmpty()) for (String m : g.split(",")) reales.add(c + "|" + m.replaceFirst("\\(", "|("));
            } catch (Exception | LinkageError e) {
                Throwable t = e; while (t.getCause() != null) t = t.getCause();
                fallidas.add(c + "  " + t);
            }
        }
        for (String f : fallidas) { String c = f.substring(0, f.indexOf(' ')); medidos.removeIf(m -> m.startsWith(c + "|")); }
        Set<String> ambos = new TreeSet<>(medidos); ambos.retainAll(reales);
        Set<String> soloMedidor = new TreeSet<>(medidos); soloMedidor.removeAll(reales);
        Set<String> soloMixin = new TreeSet<>(reales); soloMixin.removeAll(medidos);
        System.out.printf("%d configs, %d clases comparadas, %d no se pudieron cargar%n", configs.size(), objetivos.size() - fallidas.size(), fallidas.size());
        System.out.printf("coinciden %d, solo el Medidor %d, solo Mixin %d%n", ambos.size(), soloMedidor.size(), soloMixin.size());
        soloMedidor.forEach(m -> System.out.println("  solo Medidor: " + m));
        soloMixin.forEach(m -> System.out.println("  solo Mixin:   " + m));
        fallidas.forEach(m -> System.out.println("  no cargó:     " + m));
    }
}
