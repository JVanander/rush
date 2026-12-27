package horizon.extraer;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.*;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.Writer;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Lee de los registros de Minecraft todo lo que agregó un mod y lo escribe en un
 * JSON. No sabe nada de ningún mod en particular: pregunta lo mismo que
 * preguntaría el juego (¿qué forma tienes?, ¿cuánta luz das?, ¿qué te comes?).
 */
public final class Extractor {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

    private final Set<String> nombres;       // los espacios de nombres del mod: "farmersdelight"
    private final RegistryAccess registros;
    private final RegistryOps<JsonElement> ops;
    private final JsonArray avisos = new JsonArray();

    private final ResourceManager datos;

    private Extractor(Set<String> nombres, RegistryAccess registros, ResourceManager datos) {
        this.nombres = nombres;
        this.datos = datos;
        this.registros = registros;
        this.ops = RegistryOps.create(JsonOps.INSTANCE, registros);
    }

    /**
     * @param mods   los id de los mods separados por ';', o "" para guardar solo cómo son los objetos de Minecraft sin ellos
     * @param antes  lo que guardó esa otra corrida: así se nota si algún mod cambió un objeto de Minecraft
     */
    public static void escribir(String carpeta, String mods, String salida, String antes) throws Exception {
        // Un servidor sin mundo: lee los datos de Minecraft y de los mods (etiquetas,
        // sonidos, recetas) y con ellos termina de armar cada objeto.
        var acceso = LevelStorageSource.createDefault(Path.of(carpeta, "saves")).createAccess("mundo");
        var servidor = GameTestServer.create(Thread.currentThread(), acceso, ServerPacksSource.createPackRepository(acceso), Optional.empty(), false, 0);
        CreativeModeTabs.tryRebuildTabContents(servidor.getWorldData().enabledFeatures(), true, servidor.registryAccess());

        if (mods.isEmpty()) {
            Files.writeString(Path.of(salida), GSON.toJson(new Extractor(Set.of("minecraft"), servidor.registryAccess(), servidor.getResourceManager()).deMinecraft()));
            return;
        }
        var nombres = new TreeMap<String, Set<String>>();
        for (String m : mods.split(";")) nombres.put(m, nombresDe(m));
        var juntos = new TreeSet<String>();
        nombres.values().forEach(juntos::addAll);
        var e = new Extractor(juntos, servidor.registryAccess(), servidor.getResourceManager());
        JsonObject todo = e.todo(mods.split(";"), nombres);
        // Las recetas que Minecraft aceptó de verdad: algunas tienen condiciones ("solo si está tal mod").
        var recetas = new TreeMap<String, TreeSet<String>>();
        for (var r : servidor.getRecipeManager().getRecipes()) if (e.nombres.contains(r.id().identifier().getNamespace())) {
            recetas.computeIfAbsent(String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(r.value().getType())), k -> new TreeSet<>()).add(r.id().identifier().toString());
        }
        todo.add("recetas", GSON.toJsonTree(recetas));
        todo.add("cambios_a_minecraft", e.cambios(JsonParser.parseString(Files.readString(Path.of(antes))).getAsJsonObject()));
        try (Writer w = Files.newBufferedWriter(Path.of(salida))) { imprimir(todo, w); }
        System.err.println("[extraer] " + e.resumen(todo));
    }

    /** El id del mod y las demás carpetas propias que trae en assets/ y data/. */
    private static Set<String> nombresDe(String mod) throws Exception {
        var r = new TreeSet<>(Set.of(mod));
        for (Path raiz : FabricLoader.getInstance().getModContainer(mod).orElseThrow().getRootPaths()) {
            for (String c : List.of("assets", "data")) {
                Path p = raiz.resolve(c);
                if (Files.isDirectory(p)) try (var hijos = Files.list(p)) {
                    hijos.map(h -> h.getFileName().toString().replace("/", "")).forEach(r::add);
                }
            }
        }
        r.removeAll(Set.of("minecraft", "c", "fabric", "neoforge", "forge"));
        // Las carpetas con el nombre de otro mod son para llevarse bien con él, no son de este.
        r.removeIf(n -> !n.equals(mod) && (FabricLoader.getInstance().isModLoaded(n) || BuiltInRegistries.REGISTRY.stream()
                .noneMatch(x -> x.keySet().stream().anyMatch(k -> k.getNamespace().equals(n)))));
        return r;
    }

    private JsonObject todo(String[] mods, Map<String, Set<String>> nombresDe) {
        JsonObject o = new JsonObject();
        JsonArray fichas = new JsonArray();
        for (String mod : mods) {
            var ficha = FabricLoader.getInstance().getModContainer(mod).orElseThrow().getMetadata();
            JsonObject m = new JsonObject();
            m.addProperty("id", mod);
            m.addProperty("version", ficha.getVersion().getFriendlyString());
            m.addProperty("nombre", ficha.getName());
            m.add("espacios", GSON.toJsonTree(nombresDe.get(mod)));
            fichas.add(m);
        }
        o.add("mods", fichas);
        // Por nombre: hay mods que registran sus bloques en un orden distinto cada vez.
        JsonArray bloques = new JsonArray();
        lista(BuiltInRegistries.BLOCK, this::bloque).asList().stream().sorted(java.util.Comparator.comparing(b -> b.getAsJsonObject().get("id").getAsString())).forEach(bloques::add);
        o.add("bloques", bloques);
        o.add("objetos", lista(BuiltInRegistries.ITEM, this::objeto));
        o.add("reemplazos", reemplazos());
        o.add("entidades_bloque", lista(BuiltInRegistries.BLOCK_ENTITY_TYPE, t -> {
            JsonObject j = new JsonObject();
            var b = new TreeSet<String>();
            for (Block x : Interno.<Set<Block>>leer(BlockEntityType.class, "validBlocks", t)) b.add(BuiltInRegistries.BLOCK.getKey(x).toString());
            j.add("bloques", GSON.toJsonTree(b));
            return j;
        }));
        o.add("oficios", lista(BuiltInRegistries.VILLAGER_PROFESSION, this::oficio));
        o.add("menus", lista(BuiltInRegistries.MENU, x -> clase(x.getClass())));
        o.add("efectos", lista(BuiltInRegistries.MOB_EFFECT, x -> {
            JsonObject j = clase(x.getClass());
            j.addProperty("color", x.getColor());
            j.addProperty("categoria", x.getCategory().name());
            return j;
        }));
        o.add("entidades", lista(BuiltInRegistries.ENTITY_TYPE, this::entidad));
        o.add("pestanas", pestanas());
        o.add("particulas", ids(BuiltInRegistries.PARTICLE_TYPE));
        o.add("sonidos", ids(BuiltInRegistries.SOUND_EVENT));
        o.add("tipos_receta", ids(BuiltInRegistries.RECIPE_TYPE));
        o.add("serializadores_receta", ids(BuiltInRegistries.RECIPE_SERIALIZER));
        o.add("tipos_componente", ids(BuiltInRegistries.DATA_COMPONENT_TYPE));
        o.add("funciones_botin", ids(BuiltInRegistries.LOOT_FUNCTION_TYPE));
        o.add("alias", alias());

        // Lo demás, por si el mod agrega algo que nadie esperaba.
        JsonObject otros = new JsonObject();
        var vistos = Set.of("block", "item", "block_entity_type", "menu", "mob_effect", "entity_type", "creative_mode_tab", "particle_type",
                "sound_event", "recipe_type", "recipe_serializer", "data_component_type", "loot_function_type");
        for (Registry<?> r : BuiltInRegistries.REGISTRY) {
            JsonArray a = ids(r);
            if (!a.isEmpty() && !vistos.contains(r.key().identifier().getPath())) otros.add(r.key().identifier().toString(), a);
        }
        o.add("otros_registros", otros);
        o.add("avisos", avisos);
        return o;
    }

    // ---- Bloques ----

    private JsonObject bloque(Block b) {
        String id = BuiltInRegistries.BLOCK.getKey(b).toString();
        BlockState base = b.defaultBlockState();
        JsonObject o = clase(b.getClass(), Block.class);
        JsonObject props = new JsonObject();
        for (Property<?> p : b.getStateDefinition().getProperties()) {
            JsonObject j = new JsonObject();
            j.addProperty("tipo", p instanceof BooleanProperty ? "bool" : p instanceof IntegerProperty ? "int" : "enum");
            j.add("valores", valoresDe(p));
            props.add(p.getName(), j);
        }
        o.add("propiedades", props);
        o.add("estado_inicial", valores(base));
        o.addProperty("dureza", b.defaultDestroyTime());
        o.addProperty("resistencia", b.getExplosionResistance());
        o.addProperty("herramienta", base.requiresCorrectToolForDrops());
        o.addProperty("friccion", b.getFriction());
        o.addProperty("velocidad", b.getSpeedFactor());
        o.addProperty("salto", b.getJumpFactor());
        o.addProperty("empuje", base.getPistonPushReaction().name());
        o.addProperty("color_mapa", b.defaultMapColor().id);
        o.addProperty("prende_con_lava", base.ignitedByLava());
        o.add("sonidos", sonidos(base));
        o.add("fuego", fuego(base));
        o.add("tabla_botin", texto(b.getLootTable().map(k -> k.identifier().toString()).orElse(null)));
        String entidad = null;
        for (BlockEntityType<?> t : BuiltInRegistries.BLOCK_ENTITY_TYPE) if (t.isValid(base)) entidad = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(t).toString();
        o.add("entidad", texto(entidad));
        o.add("objeto", texto(b.asItem() == Items.AIR ? null : BuiltInRegistries.ITEM.getKey(b.asItem()).toString()));
        o.addProperty("nombre", b.getDescriptionId());
        JsonArray estados = new JsonArray();
        for (BlockState s : b.getStateDefinition().getPossibleStates()) estados.add(estado(id, s));
        o.add("estados", estados);
        return o;
    }

    private JsonObject estado(String id, BlockState s) {
        var nada = EmptyBlockGetter.INSTANCE;
        var aqui = BlockPos.ZERO;
        JsonObject o = new JsonObject();
        o.add("valores", valores(s));
        o.addProperty("luz", s.getLightEmission());
        o.add("contorno", forma(id, s, "contorno", () -> s.getShape(nada, aqui)));
        o.add("colision", forma(id, s, "colision", () -> s.getCollisionShape(nada, aqui)));
        o.addProperty("tapa", s.canOcclude());
        o.addProperty("cubo_solido", s.isSolidRender());
        o.addProperty("conduce_redstone", seguro(id, s, "conduce_redstone", false, () -> s.isRedstoneConductor(nada, aqui)));
        o.addProperty("dibujo", s.getRenderShape().name());
        o.addProperty("tics_azar", s.isRandomlyTicking());
        o.addProperty("aire_como", s.isAir());
        o.addProperty("reemplazable", s.canBeReplaced());
        o.addProperty("luz_que_frena", s.getLightDampening());
        o.addProperty("deja_pasar_cielo", s.propagatesSkylightDown());
        o.addProperty("brilla", seguro(id, s, "brilla", false, s::emissiveRendering));
        o.addProperty("desplazado", s.hasOffsetFunction());
        if (!s.getFluidState().isEmpty()) o.addProperty("fluido", BuiltInRegistries.FLUID.getKey(s.getFluidState().getType()).toString());
        return o;
    }

    private JsonElement forma(String id, BlockState s, String que, Supplier<VoxelShape> f) {
        VoxelShape v = seguro(id, s, que, null, f);
        if (v == null) return JsonNull.INSTANCE;
        JsonArray cajas = new JsonArray();
        for (var c : v.toAabbs()) {
            JsonArray a = new JsonArray();
            for (double d : new double[]{c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ}) a.add(Math.round(d * 1e6) / 1e6);
            cajas.add(a);
        }
        return cajas;
    }

    /** Hay bloques que miran a sus vecinos o a su mundo para contestar, y aquí no hay: se anota y se sigue. */
    private <T> T seguro(String id, BlockState s, String que, T siNo, Supplier<T> f) {
        try {
            return f.get();
        } catch (RuntimeException e) {
            avisos.add(id + valores(s) + " " + que + ": " + e);
            return siNo;
        }
    }

    private JsonElement sonidos(BlockState s) {
        var llave = s.getSounds().orElse(null);
        var grupo = llave == null ? null : registros.lookupOrThrow(Registries.BLOCK_SOUND_SET).getValue(llave);
        if (grupo == null) return JsonNull.INSTANCE;
        JsonObject o = new JsonObject();
        o.addProperty("grupo", llave.identifier().toString());
        Function<Optional<net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent>>, JsonElement> n =
                x -> texto(x.map(h -> h.value().location().toString()).orElse(null));
        o.add("romper", n.apply(grupo.breakSound()));
        o.add("pisar", n.apply(grupo.stepSound()));
        o.add("poner", n.apply(grupo.placeSound()));
        o.add("golpear", n.apply(grupo.hitSound()));
        o.add("caer", n.apply(grupo.fallSound()));
        o.addProperty("volumen", grupo.volume());
        o.addProperty("tono", grupo.pitch());
        return o;
    }

    private JsonElement fuego(BlockState s) {
        int prende = Interno.llamar(FireBlock.class, "getIgniteOdds", Blocks.FIRE, BlockState.class, s);
        int quema = Interno.llamar(FireBlock.class, "getBurnOdds", Blocks.FIRE, BlockState.class, s);
        if (prende == 0 && quema == 0) return JsonNull.INSTANCE;
        JsonObject o = new JsonObject();
        o.addProperty("prende", prende);
        o.addProperty("quema", quema);
        return o;
    }

    private static JsonObject valores(BlockState s) {
        JsonObject o = new JsonObject();
        for (Property<?> p : s.getProperties()) o.addProperty(p.getName(), valor(s, p));
        return o;
    }

    private static <T extends Comparable<T>> String valor(BlockState s, Property<T> p) { return p.getName(s.getValue(p)); }

    private static <T extends Comparable<T>> JsonArray valoresDe(Property<T> p) {
        JsonArray a = new JsonArray();
        for (T v : p.getPossibleValues()) a.add(p.getName(v));
        return a;
    }

    // ---- Objetos ----

    private JsonObject objeto(Item i) {
        String id = BuiltInRegistries.ITEM.getKey(i).toString();
        JsonObject o = clase(i.getClass(), Item.class);
        o.add("bloque", texto(i instanceof BlockItem b ? BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString() : null));
        o.add("bloque_pared", texto(i instanceof StandingAndWallBlockItem
                ? BuiltInRegistries.BLOCK.getKey(Interno.<Block>leer(StandingAndWallBlockItem.class, "wallBlock", i)).toString() : null));
        o.add("componentes", componentes(id, i.components()));
        ItemStackTemplate resto = i.getCraftingRemainder();
        o.add("resto", texto(resto == null ? null : resto.item().getRegisteredName()));
        // En 26.4 ser combustible o abono es un componente (va completo arriba); aquí, solo el número:
        // los turnos que arde y la probabilidad de que suba la compostera.
        o.add("combustible", numero(id, i.components().getTyped(DataComponents.COOKING_FUEL), "burn_time"));
        o.add("composta", numero(id, i.components().getTyped(DataComponents.COMPOSTABLE), "layers"));
        o.addProperty("nombre", i.getDescriptionId());
        return o;
    }

    /** Solo lo que este objeto tiene distinto de un objeto cualquiera. */
    private JsonObject componentes(String id, DataComponentMap mapa) {
        JsonObject o = new JsonObject();
        var enOrden = new java.util.TreeMap<String, JsonElement>(); // el del mapa cambia cada vez, y con otro orden habría que compilar de nuevo
        for (TypedDataComponent<?> c : mapa) {
            if (Objects.equals(DataComponents.COMMON_ITEM_COMPONENTS.get(c.type()), c.value())) continue;
            JsonElement v = codificar(id, c);
            if (!v.isJsonNull()) enOrden.put(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(c.type()).toString(), v);
        }
        enOrden.forEach(o::add);
        return o;
    }

    private JsonObject deMinecraft() {
        JsonObject o = new JsonObject();
        for (Item i : BuiltInRegistries.ITEM) {
            String id = BuiltInRegistries.ITEM.getKey(i).toString();
            if (id.startsWith("minecraft:")) o.add(id, componentes(id, i.components()));
        }
        // Ida y vuelta por texto: 2.4 en memoria (float) y 2.4 leído de un archivo no son iguales.
        return JsonParser.parseString(GSON.toJson(o)).getAsJsonObject();
    }

    /** Los objetos de Minecraft que el mod dejó distintos. Un componente que quitó aparece como null. */
    private JsonArray cambios(JsonObject antes) {
        JsonArray a = new JsonArray();
        for (var e : deMinecraft().entrySet()) {
            JsonObject viejo = antes.getAsJsonObject(e.getKey()), nuevo = e.getValue().getAsJsonObject(), distinto = new JsonObject();
            for (var c : nuevo.entrySet()) if (!c.getValue().equals(viejo.get(c.getKey()))) distinto.add(c.getKey(), c.getValue());
            for (String c : viejo.keySet()) if (!nuevo.has(c)) distinto.add(c, JsonNull.INSTANCE);
            if (distinto.isEmpty()) continue;
            JsonObject o = new JsonObject();
            o.addProperty("id", e.getKey());
            o.add("componentes", distinto);
            a.add(o);
        }
        return a;
    }

    private JsonElement codificar(String id, TypedDataComponent<?> c) {
        if (c == null || c.type().isTransient()) return JsonNull.INSTANCE;
        return c.encodeValue(ops).resultOrPartial(e -> avisos.add(id + " " + c.type() + ": " + e)).orElse(JsonNull.INSTANCE);
    }

    private JsonElement numero(String id, TypedDataComponent<?> c, String campo) {
        if (codificar(id, c) instanceof JsonObject o && o.has(campo)) try {
            return new JsonPrimitive(promedio(o.get(campo)));
        } catch (Exception e) {
            avisos.add(id + " " + campo + ": " + e);
        }
        return JsonNull.INSTANCE;
    }

    /** En 26.4 un número puede ser un número, un sorteo, o el nombre de un archivo de datos que lo dice. */
    private double promedio(JsonElement e) throws Exception {
        if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) return e.getAsDouble();
        if (e.isJsonPrimitive()) {
            Identifier n = Identifier.parse(e.getAsString());
            try (var r = datos.getResourceOrThrow(n.withPath("context_int_provider/" + n.getPath() + ".json")).openAsReader()) {
                return promedio(JsonParser.parseReader(r));
            }
        }
        JsonObject o = e.getAsJsonObject();
        switch (o.get("type").getAsString()) {
            case "minecraft:constant": return promedio(o.get("value"));
            case "minecraft:number_dispatcher": return promedio(o.get("default")); // los casos especiales no cuentan
            case "minecraft:weighted_list": {
                double suma = 0, total = 0;
                for (JsonElement x : o.getAsJsonArray("distribution")) {
                    double peso = x.getAsJsonObject().get("weight").getAsDouble();
                    suma += peso * promedio(x.getAsJsonObject().get("data"));
                    total += peso;
                }
                return suma / total;
            }
            default: throw new IllegalArgumentException("no sé calcular " + o.get("type"));
        }
    }

    // ---- Lo demás ----

    private JsonObject entidad(EntityType<?> t) {
        JsonObject o = new JsonObject();
        o.addProperty("categoria", t.getCategory().getName());
        o.addProperty("ancho", t.getWidth());
        o.addProperty("alto", t.getHeight());
        o.addProperty("sin_fuego", t.fireImmune());
        o.addProperty("alcance", t.clientTrackingRange());
        o.addProperty("cada", t.updateInterval());
        return o;
    }

    /** Las pestañas propias, y lo que el mod metió en las de Minecraft. */
    private JsonArray pestanas() {
        JsonArray a = new JsonArray();
        for (CreativeModeTab t : BuiltInRegistries.CREATIVE_MODE_TAB) {
            Identifier id = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(t);
            boolean propia = nombres.contains(id.getNamespace());
            if (!propia && t.getType() != CreativeModeTab.Type.CATEGORY) continue;
            JsonArray objetos = new JsonArray();
            ItemStack anterior = ItemStack.EMPTY;
            for (ItemStack s : t.getDisplayItems()) {
                Identifier i = BuiltInRegistries.ITEM.getKey(s.getItem());
                if (propia || nombres.contains(i.getNamespace())) {
                    JsonObject j = new JsonObject();
                    j.addProperty("id", i.toString());
                    j.add("componentes", net.minecraft.core.component.DataComponentPatch.CODEC.encodeStart(ops, s.getComponentsPatch()).result().orElseGet(JsonObject::new));
                    if (!propia) j.addProperty("despues_de", BuiltInRegistries.ITEM.getKey(anterior.getItem()).toString());
                    objetos.add(j);
                }
                anterior = s;
            }
            if (!propia && objetos.isEmpty()) continue;
            JsonObject o = new JsonObject();
            o.addProperty("id", id.toString());
            o.addProperty("propia", propia);
            o.add("titulo", ComponentSerialization.CODEC.encodeStart(ops, t.getDisplayName()).result().orElse(JsonNull.INSTANCE));
            o.addProperty("icono", BuiltInRegistries.ITEM.getKey(t.getIconItem().getItem()).toString());
            o.add("objetos", objetos);
            a.add(o);
        }
        return a;
    }

    /** Nombres viejos que el mod sigue aceptando (Fabric API los guarda dentro de cada registro). */
    private JsonObject alias() {
        var r = new TreeMap<String, String>();
        for (Registry<?> reg : BuiltInRegistries.REGISTRY) for (var f : net.minecraft.core.MappedRegistry.class.getDeclaredFields()) {
            if (!f.getName().contains("aliases") || !(reg instanceof net.minecraft.core.MappedRegistry<?>)) continue;
            Map<Identifier, Identifier> m = Interno.leer(net.minecraft.core.MappedRegistry.class, f.getName(), reg);
            m.forEach((viejo, nuevo) -> { if (nombres.contains(nuevo.getNamespace())) r.put(viejo.toString(), nuevo.toString()); });
        }
        JsonObject o = new JsonObject();
        r.forEach(o::addProperty);
        return o;
    }

    /** Los objetos de Minecraft que ya no ponen su bloque sino el de un mod. */
    private static JsonArray reemplazos() {
        var a = new JsonArray();
        for (Item i : BuiltInRegistries.ITEM) if (i instanceof BlockItem b) {
            Identifier objeto = BuiltInRegistries.ITEM.getKey(i), bloque = BuiltInRegistries.BLOCK.getKey(b.getBlock());
            if (!objeto.getNamespace().equals("minecraft") || bloque.getNamespace().equals("minecraft")) continue;
            JsonObject j = new JsonObject();
            j.addProperty("objeto", objeto.toString());
            j.addProperty("bloque", bloque.toString());
            a.add(j);
        }
        return a;
    }

    /** Un oficio de aldeano: dónde trabaja, qué recoge y qué vende en cada nivel. */
    private JsonObject oficio(VillagerProfession v) {
        JsonObject j = new JsonObject();
        var puestos = new JsonArray();
        for (String[] c : new String[][] {{"conserva", ""}, {"busca", "x"}}) {
            var lugares = new TreeSet<String>();
            BuiltInRegistries.POINT_OF_INTEREST_TYPE.listElements().filter(c[1].isEmpty() ? v.heldJobSite() : v.acquirableJobSite())
                    .forEach(p -> lugares.add(p.key().identifier().toString()));
            j.add(c[0], GSON.toJsonTree(lugares));
        }
        for (var p : BuiltInRegistries.POINT_OF_INTEREST_TYPE.listElements().filter(v.acquirableJobSite()).toList()) {
            if (p.key().identifier().getNamespace().equals("minecraft")) continue; // ese puesto ya lo conoce Horizon
            var porBloque = new TreeMap<String, List<BlockState>>();
            for (BlockState s : p.value().matchingStates()) porBloque.computeIfAbsent(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(), k -> new ArrayList<>()).add(s);
            porBloque.forEach((bloque, estados) -> {
                // Si sirven todos los estados del bloque, no hace falta nombrar ninguno.
                boolean todos = estados.size() == estados.getFirst().getBlock().getStateDefinition().getPossibleStates().size();
                for (BlockState s : todos ? List.of(estados.getFirst()) : estados) {
                    JsonObject u = new JsonObject();
                    u.addProperty("lugar", p.key().identifier().toString());
                    u.addProperty("bloque", bloque);
                    JsonObject estado = new JsonObject();
                    if (!todos) s.getValues().forEach(x -> estado.addProperty(x.property().getName(), x.valueName()));
                    u.add("estado", estado);
                    puestos.add(u);
                }
            });
        }
        j.add("puestos", puestos);
        j.add("recoge", GSON.toJsonTree(v.requestedItems().stream().map(x -> BuiltInRegistries.ITEM.getKey(x).toString()).sorted().toList()));
        j.add("mira", GSON.toJsonTree(v.secondaryPoi().stream().map(x -> BuiltInRegistries.BLOCK.getKey(x).toString()).sorted().toList()));
        if (v.workSound() != null) j.addProperty("sonido", v.workSound().location().toString());
        JsonObject ventas = new JsonObject();
        v.tradeSetsByLevel().int2ObjectEntrySet().stream().sorted(Comparator.comparingInt(e -> e.getIntKey()))
                .forEach(e -> ventas.addProperty(String.valueOf(e.getIntKey()), e.getValue().identifier().toString()));
        j.add("ventas", ventas);
        return j;
    }

    private <T> JsonArray lista(Registry<T> r, Function<T, JsonObject> f) {
        JsonArray a = new JsonArray();
        for (T x : r) {
            Identifier id = r.getKey(x);
            if (!nombres.contains(id.getNamespace())) continue;
            JsonObject o = new JsonObject();
            o.addProperty("id", id.toString());
            f.apply(x).entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
            a.add(o);
        }
        return a;
    }

    private JsonArray ids(Registry<?> r) {
        JsonArray a = new JsonArray();
        r.keySet().stream().filter(k -> nombres.contains(k.getNamespace())).map(Identifier::toString).sorted().forEach(a::add);
        return a;
    }

    private static JsonObject clase(Class<?> c) {
        JsonObject o = new JsonObject();
        o.addProperty("clase", c.getName());
        return o;
    }

    /**
     * De qué clases viene, y qué métodos del juego cambia el código del mod
     * ("useItemOn", "randomTick"...): es la lista de lo que hay que seguir preguntándole a Java.
     */
    private static JsonObject clase(Class<?> c, Class<?> hasta) {
        JsonArray clases = new JsonArray();
        var interfaces = new TreeSet<String>();
        var cambia = new TreeSet<String>();
        var delJuego = new HashSet<String>();
        for (Class<?> x = hasta; x != Object.class; x = x.getSuperclass()) {
            for (var m : x.getDeclaredMethods()) if (!Modifier.isPrivate(m.getModifiers()) && !Modifier.isStatic(m.getModifiers())) delJuego.add(firma(m));
        }
        for (Class<?> x = c; x != null; x = x.getSuperclass()) {
            clases.add(x.getName());
            for (Class<?> i : x.getInterfaces()) interfaces.add(i.getName());
            if (!x.getName().startsWith("net.minecraft.")) {
                for (var m : x.getDeclaredMethods()) if (delJuego.contains(firma(m))) cambia.add(m.getName());
            }
            if (x == hasta) break;
        }
        JsonObject o = new JsonObject();
        o.add("clases", clases);
        o.add("interfaces", GSON.toJsonTree(interfaces));
        o.add("cambia", GSON.toJsonTree(cambia));
        return o;
    }

    private static String firma(java.lang.reflect.Method m) { return m.getName() + Arrays.toString(m.getParameterTypes()); }

    private static JsonElement texto(String s) { return s == null ? JsonNull.INSTANCE : new JsonPrimitive(s); }

    /** Un elemento por línea: se puede leer y comparar con diff. */
    private static void imprimir(JsonObject o, Writer w) throws Exception {
        w.write("{");
        String coma = "\n";
        for (var e : o.entrySet()) {
            w.write(coma + GSON.toJson(e.getKey()) + ": ");
            if (e.getValue() instanceof JsonArray a && !a.isEmpty()) {
                w.write("[");
                String c = "\n  ";
                for (JsonElement x : a) { w.write(c + GSON.toJson(x)); c = ",\n  "; }
                w.write("\n]");
            } else w.write(GSON.toJson(e.getValue()));
            coma = ",\n";
        }
        w.write("\n}\n");
    }

    private String resumen(JsonObject o) {
        int estados = 0;
        for (JsonElement b : o.getAsJsonArray("bloques")) estados += b.getAsJsonObject().getAsJsonArray("estados").size();
        return o.getAsJsonArray("bloques").size() + " bloques (" + estados + " estados), " + o.getAsJsonArray("objetos").size() + " objetos, "
                + o.getAsJsonArray("entidades_bloque").size() + " bloques con datos, " + o.getAsJsonObject("recetas").asMap().values().stream().mapToInt(x -> x.getAsJsonArray().size()).sum() + " recetas, " + o.getAsJsonArray("cambios_a_minecraft").size() + " objetos de Minecraft cambiados, " + avisos.size() + " avisos";
    }
}
