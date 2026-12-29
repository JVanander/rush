package horizon.juego;

import horizon.capa.Injertos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Los momentos en que un mod quiere enterarse de algo que hace Horizon: alguien empieza a usar un objeto, se monta, se
 * acuesta, revive, abre un cofre, recoge algo, coloca un bloque; algo explota; un pistón se mueve.
 *
 * En Minecraft, un mod se entera porque metió una llamada en el método que lo hace. Aquí lo hace Horizon, así que ese
 * método no corre. Horizon avisa, aquí se arma lo mismo que habría visto el método, y corre solo lo que metieron los mods
 * (ver {@link Injertos}). Si un mod dice que no, Horizon tampoco lo hace.
 *
 * No se anota para el árbitro: en Minecraft puro no hay mods, y no habría con qué comparar.
 */
public final class Momentos {
    private Momentos() { }

    // Los mismos números que en momentos.rs.
    static final int EMPIEZA = 0, SIGUE = 1, SUELTA = 2, TERMINA = 3, PIERDE_EFECTO = 4, MONTA = 5, BAJA = 6, REVIVE = 7, SE_ACUESTA = 8, SE_LEVANTA = 9, ABRE = 10,
            VA_A_RECOGER = 11, RECOGIO = 12, PONE = 13, ROMPE = 14, EXPLOTA = 15, DETONA = 16, GUARDA = 17, COMANDO = 18, VUELVE = 19, MUNICION = 20, TENSA = 21, DISPARA = 22, USO = 23, AVANZA_LOGRO = 25, LOGRO = 26,
            LLEGA = 27, SE_VA = 28, EMPIEZA_A_VER = 29, DEJA_DE_VER = 30, RECARGA = 31;

    /** Lo que un mod dejó distinto en el último momento: un objeto, o qué queda de una explosión. */
    private static byte[] queda;
    public static byte[] queda() { byte[] r = queda; queda = null; return r; }

    /** Lo que alguien recogió, desde que lo tocó hasta que se lo llevó: es el mismo método, y un mod se deja cosas de un lado a otro. */
    private static final Map<String, Object> RECOGIENDO = new HashMap<>();

    /**
     * @param cual   qué pasó
     * @param suyo   si le pasó al jugador que se acaba de presentar
     * @param a      depende del momento, como b, texto, cosa y el lugar
     * @return 1 si un mod no lo deja, 2 si dejó algo distinto en {@link #queda}
     */
    public static long pasa(int cual, boolean suyo, int a, int b, String texto, byte[] cosa, double x, double y, double z, long hora, long azar) {
        // En medio de otra entrada, es Horizon haciendo lo que Java le acaba de pedir. Si Java ya corrió ese método entero, el mod
        // ya se enteró; y en los demás, los dados de la otra entrada tienen que seguir por donde iban.
        boolean enMedio = Bloques.activo();
        if (enMedio && cual == PIERDE_EFECTO) return azar;
        long dados = enMedio ? Bloques.azar() : -1;
        int antes = Bloques.entrar(Bloques.TODO, hora, azar), r = 0;
        queda = null;
        try {
            JugadorRust j = suyo ? Bloques.jugador() : null;
            if (j != null) Bloques.actua = j;
            ItemStack s = cosa == null ? ItemStack.EMPTY : Bloques.entidades().item(cosa);
            r = pasa(cual, j, a, b, texto, s, new Vec3(x, y, z));
            if (j != null) j.entregar(Bloques.entidades());
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, r); Bloques.azar(dados); }
        return azar;
    }

    private static int no(boolean cortado) { return cortado ? 1 : 0; }
    private static InteractionHand mano(int n) { return n == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND; }
    /** Una criatura o un jugador, por su número. */
    static Entity alguien(int id) { JugadorRust j = JugadorRust.conNumero(id); return j != null ? j : id == 0 ? null : Huespedes.traer(id); }

    private static int pasa(int cual, JugadorRust j, int a, int b, String texto, ItemStack s, Vec3 p) {
        var nivel = Bloques.nivel;
        return switch (cual) {
            // ---- Usar algo poco a poco ----
            case EMPIEZA -> { j.usando(mano(a), b); try { yield no(Injertos.correr(() -> j, Injertos.VIVA, "startUsingItem", mano(a))); } finally { j.stopUsingItem(); } }
            case SIGUE -> { j.usando(mano(a), b); try { yield no(Injertos.correr(() -> j, Injertos.VIVA, "updateUsingItem", j.getItemInHand(mano(a)))); } finally { j.stopUsingItem(); } }
            case SUELTA -> { j.usando(mano(a), b); try { yield no(Injertos.correr(() -> j, Injertos.VIVA, "releaseUsingItem")); } finally { j.stopUsingItem(); } }
            case RECARGA -> { Recarga.avisar(); yield 0; }
            case TERMINA -> {
                // Lo que tenía antes de gastarlo ya no está en la mano: viene en "texto" quién era.
                ItemStack antes = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(texto)));
                InteractionHand m = mano(a);
                ItemStack enLaMano = j.getItemInHand(m);
                j.setItemInHand(m, antes);
                j.usando(m, 0);
                try {
                    ItemStack r = Injertos.juntos(new HashMap<>(), new Object[]{antes}, () -> {
                        Injertos.correr(() -> j, Injertos.VIVA, "completeUsingItem");
                        return Injertos.cambiar(() -> j, Injertos.VIVA, "completeUsingItem", "localvar", s);
                    });
                    yield cambio(s, r);
                } finally { j.stopUsingItem(); j.setItemInHand(m, enLaMano); }
            }
            // Usó algo que resuelve Horizon: falta lo que un mod agrega al final de Item.use.
            case USO -> {
                Item i = s.getItem();
                for (Class<?> c = i.getClass(); c != Object.class; c = c.getSuperclass())
                    if (Injertos.hayAlFinal(c.getName(), "use")) { Injertos.alFinal(() -> i, c.getName(), "use", "fabric-", net.minecraft.world.InteractionResult.SUCCESS, nivel, j, mano(a)); break; }
                yield 0;
            }

            // ---- El cuerpo ----
            case PIERDE_EFECTO -> {
                if (!(alguien(a) instanceof LivingEntity l)) yield 0;
                Holder<MobEffect> e = BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(texto)).orElse(null);
                if (e == null) yield 0;
                boolean falta = !l.hasEffect(e);
                if (falta) l.getActiveEffectsMap().put(e, new MobEffectInstance(e, 1, b));
                try { yield no(Injertos.correr(() -> l, Injertos.VIVA, "removeEffect", e)); }
                finally { if (falta) l.getActiveEffectsMap().remove(e); }
            }
            case MONTA -> {
                Entity quien = alguien(a), en = alguien(b);
                yield quien == null || en == null ? 0 : no(Injertos.correr(() -> quien, ENTIDAD, "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)", en, false, true));
            }
            case BAJA -> {
                Entity quien = alguien(a), de = alguien(b);
                if (quien == null || de == null) yield 0;
                Interno.poner(Entity.class, "vehicle", quien, de);
                try { yield no(Injertos.correr(() -> quien, ENTIDAD, "removeVehicle")); } finally { Interno.poner(Entity.class, "vehicle", quien, null); }
            }
            case SE_ACUESTA -> {
                BlockPos c = BlockPos.containing(p);
                boolean corto = Injertos.alPrincipio(() -> j, Injertos.VIVA, "startSleeping", null, false, c);
                if (!corto) { j.setSleepingPos(c); try { Injertos.alFinal(() -> j, Injertos.VIVA, "startSleeping", null, true, c); } finally { j.clearSleepingPos(); } }
                yield 0;
            }
            case SE_LEVANTA -> {
                j.setSleepingPos(BlockPos.containing(p));
                try {
                    Injertos.correr(() -> j, Injertos.JUGADOR_SERVIDOR, "stopSleepInBed", a == 1, b == 1);
                    Injertos.alPrincipio(() -> j, Injertos.VIVA, "stopSleeping", null, null);
                } finally { j.clearSleepingPos(); }
                Injertos.alFinal(() -> j, Injertos.VIVA, "stopSleeping", null, null);
                yield 0;
            }
            case REVIVE -> {
                // Horizon le da un cuerpo nuevo, y aquí el jugador es el mismo de antes: hace de los dos.
                Injertos.correr(() -> j, Injertos.JUGADOR_SERVIDOR, "restoreFrom", j, a == 1);
                Presencia.llega(j);
                var lista = nivel.getServer().getPlayerList();
                Injertos.contestar(() -> lista, Injertos.LISTA, "respawn", null, j, j, a == 1, a == 1 ? Entity.RemovalReason.CHANGED_DIMENSION : Entity.RemovalReason.KILLED);
                yield 0;
            }
            case VUELVE -> {
                var de = Mapas.suelo(ResourceKey.create(Registries.DIMENSION, Identifier.parse(texto)));
                if (de != null) Injertos.correr(() -> j, Injertos.JUGADOR_SERVIDOR, "triggerDimensionChangeTriggers", de);
                yield 0;
            }

            // ---- Las cosas ----
            case ABRE -> {
                var tipo = BuiltInRegistries.MENU.getOptional(Identifier.parse(texto)).orElse(null);
                if (tipo == null) yield 0;
                // La de un mod la acaba de abrir él mismo, y solo él sabe crearla; una de Minecraft la abrió Horizon, y se hace una igual.
                AbstractContainerMenu antes = j.containerMenu;
                boolean deMod = !BuiltInRegistries.MENU.getKey(tipo).getNamespace().equals("minecraft");
                if (deMod && antes == j.inventoryMenu) yield 0;
                AbstractContainerMenu m = deMod ? antes : tipo.create(1, j.getInventory());
                // Fabric exige que quien abre una pantalla con datos de más sea el mismo que sabe mandarlos.
                MenuProvider quien = deMod && j.abridor != null ? j.abridor : new SimpleMenuProvider((n, i, q) -> m, net.minecraft.network.chat.Component.empty());
                j.containerMenu = m;
                try { Injertos.juntos(new HashMap<>(), new Object[]{m}, () -> Injertos.contestar(() -> j, Injertos.JUGADOR_SERVIDOR, "openMenu", null, OptionalInt.of(1), quien)); } finally { j.containerMenu = antes; }
                yield 0;
            }
            case VA_A_RECOGER -> {
                ItemEntity e = tirado(a, s, p);
                RECOGIENDO.clear();
                yield no(Injertos.juntos(RECOGIENDO, new Object[]{s.copy()}, () -> Injertos.antes("take", () -> e, TIRADO, "playerTouch", null, j)));
            }
            case RECOGIO -> {
                // "b" es cuántos quedaron en el suelo. En Minecraft, cuando avisa, lo que se llevó ya salió de la pila.
                ItemStack resto = s.copyWithCount(Math.max(b, 0));
                ItemEntity e = tirado(a, b > 0 ? resto : s, p);
                if (b <= 0) e.getItem().setCount(0);
                Injertos.juntos(RECOGIENDO, new Object[]{s.copy()}, () -> { Injertos.despues("take", () -> e, TIRADO, "playerTouch", null, j); return null; });
                RECOGIENDO.clear();
                yield 0;
            }
            case PONE -> {
                BlockState puesto = Block.stateById(b);
                if (!(puesto.getBlock().asItem() instanceof BlockItem i)) yield 0;
                BlockPos c = BlockPos.containing(p);
                ItemStack de = j.getItemInHand(mano(a)).is(i) ? j.getItemInHand(mano(a)) : new ItemStack(i);
                var donde = new BlockPlaceContext(j, mano(a), de, new BlockHitResult(Vec3.atCenterOf(c), Direction.UP, c, false)) { @Override public BlockPos getClickedPos() { return c; } };
                yield no(Injertos.juntos(new HashMap<>(), new Object[]{donde, puesto}, () ->
                        Injertos.antes("placeBlock", () -> i, Injertos.COLOCA, "place", null, donde) || Injertos.alPrincipio(() -> i, Injertos.COLOCA, "placeBlock", null, false, donde, puesto)));
            }
            case ROMPE -> {
                BlockPos c = BlockPos.containing(p);
                BlockState antes = Block.stateById(b);
                var guarda = nivel.getBlockEntity(c);
                yield no(Injertos.juntos(new HashMap<>(), guarda == null ? new Object[]{antes} : new Object[]{antes, guarda}, () ->
                        Injertos.antes("playerWillDestroy", () -> j.gameMode, "net.minecraft.server.level.ServerPlayerGameMode", "destroyBlock", false, c)));
            }
            case MUNICION -> cambio(s, Injertos.cambiar(() -> j, Injertos.JUGADOR, "getProjectile", "modifyReturnValue", s, j.getMainHandItem()));
            case TENSA -> no(j.getItemInHand(mano(a)).getItem() instanceof BowItem i && Injertos.alPrincipio(() -> i, ARCO, "use", null, null, nivel, j, mano(a)));
            case DISPARA -> {
                if (!(j.getItemInHand(j.getUsedItemHand()).getItem() instanceof BowItem i)) yield 0;
                ItemStack arco = j.getItemInHand(j.getUsedItemHand());
                int carga = Injertos.cambiar(() -> i, ARCO, "releaseUsing", "localvar", a, arco, nivel, j, i.getUseDuration(arco, j) - a);
                yield no(Injertos.corto || carga != a && carga <= 0);
            }

            // ---- Los logros ----
            case AVANZA_LOGRO, LOGRO -> {
                String[] t = texto.split("\\|");
                var cual_ = nivel.getServer().getAdvancements().get(Identifier.parse(t[0]));
                if (cual_ == null) yield 0;
                var suyos = Interno.hueco(net.minecraft.server.PlayerAdvancements.class);
                Interno.poner(net.minecraft.server.PlayerAdvancements.class, "player", suyos, j);
                var lleva = new net.minecraft.advancements.AdvancementProgress();
                lleva.update(cual_.value().requirements());
                if (cual == LOGRO || a == 1) cual_.value().criteria().keySet().forEach(lleva::grantProgress); else lleva.grantProgress(t[1]);
                Interno.poner(net.minecraft.server.PlayerAdvancements.class, "progress", suyos, new HashMap<>(Map.of(cual_, lleva)));
                if (cual == LOGRO) Injertos.antes("grant", () -> suyos, LOGROS, "award", true, cual_, "");
                else Injertos.despues("grant", () -> suyos, LOGROS, "award", true, cual_, t[1]);
                yield 0;
            }

            // ---- Quién está, y quién lo ve ----
            case LLEGA -> { Presencia.llega(a, texto, p); yield 0; }
            case SE_VA -> { Presencia.seVa(a, b); yield 0; }
            case EMPIEZA_A_VER -> { Presencia.empiezaAVer(j, a, texto, p); yield 0; }
            case DEJA_DE_VER -> { Presencia.dejaDeVer(j, a); yield 0; }

            // ---- El mundo ----
            case EXPLOTA -> {
                ServerExplosion e = explosion(texto, p, j, a);
                boolean fuego = texto.charAt(0) == '1';
                Level.ExplosionInteraction que = switch (e.getBlockInteraction()) { case KEEP -> Level.ExplosionInteraction.NONE; case TRIGGER_BLOCK -> Level.ExplosionInteraction.TRIGGER; default -> Level.ExplosionInteraction.MOB; };
                yield no(Injertos.juntos(new HashMap<>(), new Object[]{e}, () -> Injertos.antes("explode", () -> nivel, Injertos.MUNDO, "explode", null,
                        e.getDirectSourceEntity(), e.getDamageSource(), null, p.x, p.y, p.z, e.radius(), fuego, que)));
            }
            case DETONA -> {
                String[] t = texto.split("\\|", -1);
                ServerExplosion e = explosion(t[0], p, j, a);
                List<BlockPos> bloques = new ArrayList<>();
                List<Entity> quienes = new ArrayList<>();
                if (!t[1].isEmpty()) for (String c : t[1].split(";")) { String[] n = c.split(","); bloques.add(new BlockPos(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2]))); }
                if (!t[2].isEmpty()) for (String c : t[2].split(",")) { Entity q = alguien(Integer.parseInt(c)); if (q != null) quienes.add(q); }
                int nb = bloques.size(), nq = quienes.size();
                List<BlockPos>[] rompe = new List[]{bloques};
                List<Entity>[] hiere = new List[]{quienes};
                Injertos.juntos(new HashMap<>(), new Object[]{hiere[0]}, () -> {
                    rompe[0] = Injertos.cambiar(() -> e, EXPLOSION, "explode", "localvar", rompe[0]);
                    hiere[0] = Injertos.cambiar(() -> e, EXPLOSION, "hurtEntities", "localvar", hiere[0]);
                    return Injertos.correr(() -> e, EXPLOSION, "hurtEntities");
                });
                Injertos.contestar(() -> e, EXPLOSION, "explode", null, rompe[0].size());
                if (rompe[0].size() == nb && hiere[0].size() == nq) yield 0;
                // Lo que queda: cuántos bloques, sus lugares, y el número de cada criatura.
                ByteBuffer r = ByteBuffer.allocate(4 + 12 * rompe[0].size() + 4 * hiere[0].size()).putInt(rompe[0].size());
                for (BlockPos c : rompe[0]) r.putInt(c.getX()).putInt(c.getY()).putInt(c.getZ());
                for (Entity q : hiere[0]) r.putInt(q.getId());
                queda = r.array();
                yield 2;
            }
            case GUARDA -> { Injertos.correr(() -> nivel, Injertos.MUNDO, "save", null, false, false); yield 0; }
            case COMANDO -> {
                var servidor = nivel.getServer();
                CommandSourceStack quien = j == null ? servidor.createCommandSourceStack() : j.createCommandSourceStack();
                Object leido = leer(servidor.getCommands(), quien, texto);
                yield leido == null ? 0 : no(Injertos.correr(() -> null, COMANDOS, "performCommand", quien, leido, texto));
            }
            default -> 0;
        };
    }

    private static final String LOGROS = "net.minecraft.server.PlayerAdvancements", ENTIDAD = "net.minecraft.world.entity.Entity", TIRADO = "net.minecraft.world.entity.item.ItemEntity", ARCO = "net.minecraft.world.item.BowItem",
            EXPLOSION = "net.minecraft.world.level.ServerExplosion", COMANDOS = "net.minecraft.commands.Commands", PISTON = "net.minecraft.world.level.block.piston.PistonBaseBlock";

    /** Si un mod dejó otro objeto, queda listo para que Horizon lo recoja. */
    private static int cambio(ItemStack era, ItemStack es) {
        if (ItemStack.matches(era, es)) return 0;
        queda = es.isEmpty() ? new byte[0] : Bloques.item(es);
        return 2;
    }

    private static ItemEntity tirado(int id, ItemStack s, Vec3 p) {
        ItemEntity e = new ItemEntity(Bloques.nivel, p.x, p.y, p.z, s.copy());
        e.setId(id);
        return e;
    }

    /** "Cómo" es: si deja fuego, su radio, qué les hace a los bloques, el tipo de daño, y quién la causó. */
    private static ServerExplosion explosion(String como, Vec3 p, JugadorRust j, int quien) {
        String[] t = como.split(",");
        Entity e = j != null ? j : alguien(quien);
        var tipos = Bloques.nivel.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
        Holder<net.minecraft.world.damagesource.DamageType> tipo = tipos.get(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(t[3])))
                .<Holder<net.minecraft.world.damagesource.DamageType>>map(x -> x).orElseGet(() -> tipos.getOrThrow(DamageTypes.EXPLOSION));
        return new ServerExplosion(Bloques.nivel, e, new DamageSource(tipo, e), null, p, Float.parseFloat(t[1]), t[0].equals("1"), Explosion.BlockInteraction.values()[Integer.parseInt(t[2])]);
    }

    /** El comando ya leído, como lo recibe Minecraft. Null si no se pudo leer. */
    private static Object leer(net.minecraft.commands.Commands c, CommandSourceStack quien, String texto) {
        try {
            // Por su nombre: en la 26.3, que usan las primeras fases, no existía.
            Class<?> con = Class.forName("net.minecraft.commands.ParseContext");
            Object caja = c.getClass().getMethod("parseBox").invoke(c), contexto = con.getMethod("of", CommandSourceStack.class).invoke(null, quien);
            for (var m : caja.getClass().getMethods()) if (m.getName().equals("parse") && m.getParameterCount() == 2 && m.getParameterTypes()[0] == String.class) return m.invoke(caja, texto, contexto);
            return null;
        } catch (ReflectiveOperationException | RuntimeException x) { return null; }
    }

    // ---- Los pistones: Horizon solo presta el mundo para leerlo ----

    private static final Map<BlockPos, BlockState> PISTONES = new java.util.concurrent.ConcurrentHashMap<>();
    /** Un pistón va a moverse, o ya se movió. Devuelve si un mod no lo deja. */
    public static boolean piston(boolean despues, int x, int y, int z, int estado, boolean sale, int lado, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        try {
            BlockPos p = new BlockPos(x, y, z);
            // Mientras se recoge, en su lugar hay otro bloque: uno que se mueve. Se busca el que era.
            BlockState ahora = Block.stateById(estado), s = ahora.getBlock() instanceof PistonBaseBlock ? ahora
                    : PISTONES.getOrDefault(p, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.from3DDataValue(lado)));
            if (PISTONES.size() > 4096) PISTONES.clear();
            PISTONES.put(p, s);
            Object[] datos = {s, Bloques.nivel, p, sale ? 0 : 1, lado};
            if (!despues) return Injertos.antes("moveBlocks", s::getBlock, PISTON, "triggerEvent", null, datos);
            Injertos.despues("moveBlocks", s::getBlock, PISTON, "triggerEvent", true, datos);
            return false;
        } finally { Bloques.salir(antes, 0); }
    }

    public static String alcances() { return Presencia.alcances(); }

    /** Un bit por momento, si algún mod metió algo ahí. */
    static int cuales() {
        String[][] donde = {
                {Injertos.VIVA, "startUsingItem"}, {Injertos.VIVA, "updateUsingItem"}, {Injertos.VIVA, "releaseUsingItem"}, {Injertos.VIVA, "completeUsingItem"}, {Injertos.VIVA, "removeEffect"},
                {ENTIDAD, "startRiding"}, {ENTIDAD, "removeVehicle"}, {Injertos.LISTA, "respawn", Injertos.JUGADOR_SERVIDOR, "restoreFrom"}, {Injertos.VIVA, "startSleeping"},
                {Injertos.JUGADOR_SERVIDOR, "stopSleepInBed", Injertos.VIVA, "stopSleeping"}, {Injertos.JUGADOR_SERVIDOR, "openMenu"}, {TIRADO, "playerTouch"}, {TIRADO, "playerTouch"},
                {Injertos.COLOCA, "place", Injertos.COLOCA, "placeBlock"}, {"net.minecraft.server.level.ServerPlayerGameMode", "destroyBlock"}, {Injertos.MUNDO, "explode"},
                {EXPLOSION, "explode", EXPLOSION, "hurtEntities"}, {Injertos.MUNDO, "save"}, {COMANDOS, "performCommand"}, {Injertos.JUGADOR_SERVIDOR, "triggerDimensionChangeTriggers"},
                {Injertos.JUGADOR, "getProjectile"}, {ARCO, "use"}, {ARCO, "releaseUsing"}, {}, {PISTON, "triggerEvent"}, {LOGROS, "award"}, {LOGROS, "award"}};
        int r = 0;
        if (Recarga.interesa()) r |= 1 << RECARGA;
        for (int i = 0; i < donde.length; i++) for (int k = 0; k < donde[i].length; k += 2) if (Injertos.cambiado(donde[i][k], donde[i][k + 1])) r |= 1 << i;
        // Los cuatro de la presencia llegan casi siempre por un aviso de Fabric.
        if (Presencia.interesa(Presencia.CARGA, Presencia.NIVEL, "onTrackingStart")) r |= 1 << LLEGA;
        if (Presencia.interesa(Presencia.DESCARGA, Presencia.NIVEL, "onTrackingEnd")) r |= 1 << SE_VA;
        if (Presencia.interesa(Presencia.VE, Presencia.PAREJA, Presencia.EMPIEZA)) r |= 1 << EMPIEZA_A_VER;
        if (Presencia.interesa(Presencia.PIERDE, Presencia.PAREJA, Presencia.DEJA)) r |= 1 << DEJA_DE_VER;
        // Item.use lo pudo cambiar un mod en cualquiera de sus clases.
        for (Class<?> c : BuiltInRegistries.ITEM.stream().<Class<?>>map(Item::getClass).distinct().toList())
            for (; c != Object.class; c = c.getSuperclass()) if (c.getName().startsWith("net.minecraft.") && Injertos.hayAlFinal(c.getName(), "use")) return r | 1 << USO;
        return r;
    }
}
