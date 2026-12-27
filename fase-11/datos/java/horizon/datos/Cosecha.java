package horizon.datos;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.loot.LootTable;

import java.io.InputStreamReader;
import java.lang.reflect.Array;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.zip.ZipFile;

/**
 * Muchos mods cambian datos del juego con código en vez de con archivos: agregan plantas a
 * los biomas, casas a las aldeas u objetos a los cofres. Horizon solo lee archivos, así que
 * aquí dejamos que Minecraft cargue todo con el mod puesto y comparamos: lo que dicen los
 * archivos contra lo que quedó de verdad en memoria. La diferencia es lo que hizo el código.
 */
public final class Cosecha {
    private static final JsonObject salida = new JsonObject();
    private static final JsonArray avisos = new JsonArray();
    private static MinecraftServer servidor;
    private static DynamicOps<JsonElement> json;

    public static void escribir(String carpeta, String jares, String archivo) throws Exception {
        // El servidor que trae Minecraft para sus pruebas: carga todos los datos y no abre ningún mundo.
        var acceso = LevelStorageSource.createDefault(Path.of(carpeta, "mundos")).createAccess("mundo");
        servidor = GameTestServer.create(Thread.currentThread(), acceso, ServerPacksSource.createPackRepository(acceso), Optional.empty(), false, 0);
        json = servidor.registryAccess().createSerializationContext(JsonOps.INSTANCE);

        // Algunos mods esperan a este aviso para agregar sus casas a las aldeas.
        try {
            ServerLifecycleEvents.SERVER_STARTING.invoker().onServerStarting(servidor);
        } catch (Throwable e) {
            avisar("el aviso de «servidor arrancando» falló: " + e);
        }

        condiciones(jares.split(";"));
        recetas();
        biomas();
        comparar("piezas_de_aldea", servidor.registryAccess(), Registries.TEMPLATE_POOL, StructureTemplatePool.DIRECT_CODEC, "elements");
        comparar("procesadores", servidor.registryAccess(), Registries.PROCESSOR_LIST, StructureProcessorType.DIRECT_CODEC, "processors");
        json = servidor.reloadableRegistries().lookup().createSerializationContext(JsonOps.INSTANCE);
        comparar("botin", servidor.reloadableRegistries().lookup(), Registries.LOOT_TABLE, LootTable.DIRECT_CODEC, "pools");
        salida.add("escuchan_el_botin", escuchas(LootTableEvents.MODIFY_DROPS));
        salida.add("avisos", avisos);
        Files.writeString(Path.of(archivo), new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(salida));
    }

    /** Las condiciones de carga las contesta el propio mod: {"mod.jar": {"data/.../x.json": true o false}}. */
    private static void condiciones(String[] jares) throws Exception {
        JsonObject todas = new JsonObject();
        for (String jar : jares) try (ZipFile z = new ZipFile(jar)) {
            JsonObject r = new JsonObject();
            todas.add(Path.of(jar).getFileName().toString(), r);
            for (var e : z.stream().filter(x -> x.getName().startsWith("data/") && x.getName().endsWith(".json")).toList()) {
                JsonElement j = leer(new InputStreamReader(z.getInputStream(e), StandardCharsets.UTF_8));
                if (j == null || !j.isJsonObject() || !j.getAsJsonObject().has("fabric:load_conditions")) continue;
                try {
                    ResourceCondition c = ResourceCondition.CONDITION_CODEC.parse(json, j.getAsJsonObject().get("fabric:load_conditions")).getOrThrow();
                    r.addProperty(e.getName(), c.test(servidor.registryAccess()));
                } catch (Throwable x) {
                    avisar(e.getName() + ": no se pudo contestar su condición: " + x.getMessage());
                }
            }
        }
        salida.add("condiciones", todas);
    }

    /** Las recetas que Minecraft cargó, y a qué tipo pertenece cada formato de receta: {"mod:cooking": "mod:cooking"}. */
    private static void recetas() {
        JsonArray ids = new JsonArray();
        JsonObject formatos = new JsonObject();
        for (var r : servidor.getRecipeManager().getRecipes()) {
            ids.add(r.id().identifier().toString());
            formatos.addProperty(BuiltInRegistries.RECIPE_SERIALIZER.getKey(r.value().getSerializer()).toString(),
                    BuiltInRegistries.RECIPE_TYPE.getKey(r.value().getType()).toString());
        }
        salida.add("recetas", ids);
        salida.add("formatos_de_receta", formatos);
    }

    /** Plantas, criaturas y cuevas agregadas a cada bioma, y las etiquetas de cada bioma. */
    private static void biomas() {
        Registry<Biome> lista = servidor.registryAccess().lookupOrThrow(Registries.BIOME);
        JsonObject r = new JsonObject(), etiquetas = new JsonObject();
        lista.listElements().forEach(h -> {
            JsonObject antes = delArchivo(h.key(), Biome.DIRECT_CODEC), despues = escribir(Biome.DIRECT_CODEC, h.value());
            if (antes == null || despues == null || antes.equals(despues)) return;
            JsonObject b = new JsonObject();
            for (String campo : despues.keySet()) {
                if (!despues.get(campo).equals(antes.get(campo))) {
                    JsonObject c = new JsonObject();
                    c.add("antes", antes.get(campo));
                    c.add("despues", despues.get(campo));
                    b.add(campo, c);
                }
            }
            r.add(h.key().identifier().toString(), b);
        });
        lista.listTags().sorted(java.util.Comparator.comparing(t -> t.key().location().toString())).forEach(t -> {
            JsonArray ids = new JsonArray();
            t.forEach(h -> h.unwrapKey().ifPresent(k -> ids.add(k.identifier().toString())));
            etiquetas.add(t.key().location().toString(), ids);
        });
        salida.add("biomas", r);
        salida.add("etiquetas_de_bioma", etiquetas);
    }

    /**
     * Compara una lista de cada elemento (los premios de un cofre, las casas de una aldea) con la de su archivo.
     * "agregado" es lo que está de más al final; "otro" dice si además cambió algo que no es agregar;
     * "completo" es cómo quedó todo.
     */
    private static <T> void comparar(String nombre, HolderLookup.Provider registros, ResourceKey<Registry<T>> cual, Codec<T> codec, String campo) {
        JsonObject r = new JsonObject();
        registros.lookupOrThrow(cual).listElements().forEach(h -> {
            JsonObject antes = delArchivo(h.key(), codec), despues = escribir(codec, h.value());
            if (antes == null || despues == null || antes.equals(despues)) return;
            JsonArray a = lista(antes, campo), d = lista(despues, campo), mas = new JsonArray();
            boolean otro = false;
            for (int i = 0; i < d.size(); i++) {
                if (i >= a.size()) mas.add(d.get(i));
                else if (!a.get(i).equals(d.get(i))) otro = true;
            }
            JsonObject final_ = despues.deepCopy();
            antes.remove(campo);
            despues.remove(campo);
            JsonObject c = new JsonObject();
            c.add("agregado", mas);
            c.addProperty("otro", otro || a.size() > d.size() || !antes.equals(despues));
            c.add("completo", final_);
            r.add(h.key().identifier().toString(), c);
        });
        salida.add(nombre, r);
    }

    private static JsonArray lista(JsonObject o, String campo) {
        return o.has(campo) && o.get(campo).isJsonArray() ? o.getAsJsonArray(campo) : new JsonArray();
    }

    /** El archivo original, leído y vuelto a escribir por Minecraft para que se pueda comparar letra por letra. */
    private static <T> JsonObject delArchivo(ResourceKey<T> clave, Codec<T> codec) {
        Identifier id = clave.identifier().withPath(p -> clave.registry().getPath() + "/" + p + ".json");
        var archivo = servidor.getResourceManager().getResource(id);
        if (archivo.isEmpty()) return null;
        try (var r = archivo.get().openAsReader()) {
            return escribir(codec, codec.parse(json, leer(r)).getOrThrow());
        } catch (Exception e) {
            avisar(id + ": " + e.getMessage());
            return null;
        }
    }

    private static <T> JsonObject escribir(Codec<T> codec, T valor) {
        var r = codec.encodeStart(json, valor);
        r.error().ifPresent(e -> avisar("no se pudo escribir " + valor + ": " + e.message()));
        return r.result().filter(JsonElement::isJsonObject).map(JsonElement::getAsJsonObject).orElse(null);
    }

    private static JsonElement leer(java.io.Reader r) {
        try (r) {
            return JsonParser.parseReader(r);
        } catch (Exception e) {
            return null;
        }
    }

    /** Qué clases esperan un aviso de Fabric. Eso pasa mientras se juega: no se puede convertir en archivos. */
    private static JsonArray escuchas(Event<?> evento) {
        JsonArray r = new JsonArray();
        try {
            Class<?> clase = evento.getClass();
            while (Arrays.stream(clase.getDeclaredFields()).noneMatch(f -> f.getName().equals("handlers"))) clase = clase.getSuperclass();
            var campo = clase.getDeclaredField("handlers");
            campo.setAccessible(true);
            Object todos = campo.get(evento);
            for (int i = 0; i < Array.getLength(todos); i++) r.add(Array.get(todos, i).getClass().getName().replaceAll("[$/]+Lambda.*", ""));
        } catch (ReflectiveOperationException | NullPointerException e) {
            avisar("no se pudo ver quién escucha el botín: " + e);
        }
        return r;
    }

    private static void avisar(String que) {
        avisos.add(que);
        System.err.println("[cosecha] " + que);
    }
}
