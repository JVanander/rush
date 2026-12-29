package horizon.juego;

import horizon.capa.Injertos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.util.context.ContextKey;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.InsideBlockEffectType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static horizon.juego.Bloques.TODO;

/**
 * La continuación de {@link Bloques}: lo que pasa entre un mod y las criaturas, los objetos que se
 * usan poco a poco, los efectos, los dispensadores y los comparadores.
 *
 * Vale lo mismo que allá: Horizon dice cuándo, aquí corre el código del mod, y lo que ese código
 * cambia sale por {@link Salidas}.
 */
public final class Toques {
    private Toques() { }

    private static InteractionHand mano(boolean otra) { return otra ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND; }

    /** Los pasos de siempre alrededor de algo que hace el jugador. */
    interface Paso { int dar(JugadorRust j); }
    static long conJugador(long hora, long azar, String que, Object[] resto, Paso p) { return conJugador(null, hora, azar, que, resto, p); }
    /** Con el lugar donde pasa, si no es donde está parado. */
    private static long conJugador(BlockPos donde, long hora, long azar, String que, Object[] resto, Paso p) {
        int antes = Bloques.entrar(TODO, hora, azar), r = 0;
        JugadorRust j = Bloques.jugador();
        BlockPos c = donde != null ? donde : BlockPos.containing(j.position());
        Bloques.anotar(j, azar, que, c.getX(), c.getY(), c.getZ(), resto);
        try {
            r = p.dar(j);
            j.entregar(Bloques.entidades());
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, r); }
        return azar;
    }

    // ---- Usar algo poco a poco ----

    /** Un tic más usando lo que tiene en la mano. */
    public static long usoTic(boolean otra, int quedan, long hora, long azar) {
        return conJugador(hora, azar, "usoTic", new Object[]{otra, quedan}, j -> {
            j.usando(mano(otra), quedan);
            j.getItemInHand(mano(otra)).onUseTick(Bloques.nivel, j, quedan);
            return 0;
        });
    }

    /** Lo soltó antes de terminar. 1 si el objeto necesita descansar. */
    public static long soltarUso(boolean otra, int quedan, long hora, long azar) {
        return conJugador(hora, azar, "soltarUso", new Object[]{otra, quedan}, j -> {
            j.usando(mano(otra), quedan);
            ItemStack s = j.getItemInHand(mano(otra));
            return s.getItem().releaseUsing(s, Bloques.nivel, j, quedan) ? 1 : 0;
        });
    }

    // ---- Las criaturas ----

    static final int EVENTO = 0, CON_OBJETO = 1;

    /** El jugador hizo clic derecho en una criatura. "Que" es quién contesta: los mods que escuchan, o el objeto que lleva. */
    public static long tocarCriatura(int que, int id, boolean otra, long hora, long azar) {
        return conJugador(hora, azar, "tocarCriatura", new Object[]{que, id, otra}, j -> {
            Entity e = Huespedes.traer(id);
            if (e == null) return 0;
            // Lo que un mod mete en Player.interactOn, sin pasar por el aviso de Fabric.
            if (que == EVENTO && Injertos.antes("interact", () -> j, Injertos.JUGADOR, "interactOn", InteractionResult.PASS, e, mano(otra), e.getBoundingBox().getCenter()))
                return Bloques.numero(InteractionResult.SUCCESS_SERVER);
            // Y lo que mete en lo que esa cosa hace al tocarla: agacharse y recoger un bote, por ejemplo.
            if (que == EVENTO && e != null && !(e instanceof LivingEntity)) for (Class<?> c = e.getClass(); c != Object.class; c = c.getSuperclass()) {
                if (Injertos.alPrincipio(() -> e, c.getName(), "interact", "fabric-", null, j, mano(otra), Vec3.ZERO)) return Bloques.numero(InteractionResult.SUCCESS_SERVER);
            }
            return Bloques.numero(probar(que, j, e, otra));
        });
    }

    /** Los avisos de usar un objeto en el aire, y lo que un mod mete al principio de lo que ese objeto hace. */
    static InteractionResult antesDeUsar(JugadorRust j, Level n, ItemStack s, InteractionHand mano) {
        InteractionResult r = Comienzo.de(() -> j.gameMode.useItem(j, n, s, mano));
        if (r != InteractionResult.PASS) return r;
        for (Class<?> c = s.getItem().getClass(); c != Object.class; c = c.getSuperclass())
            if (Injertos.alPrincipio(s::getItem, c.getName(), "use", "fabric-", null, n, j, mano)) return InteractionResult.FAIL;
        return r;
    }

    /** También lo llama Prediccion. */
    static InteractionResult probar(int que, JugadorRust j, Entity e, boolean otra) {
        if (que == EVENTO) return Eventos.<InteractionResult>disparar(Eventos.CRIATURA, InteractionResult.PASS, j, j.level(), mano(otra), e, new EntityHitResult(e));
        if (!(e instanceof LivingEntity l)) return InteractionResult.PASS;
        InteractionResult r = j.getItemInHand(mano(otra)).interactLivingEntity(j, l, mano(otra));
        return r;
    }

    /** El jugador le pegó a una criatura con el objeto que lleva. El golpe ya lo dio Horizon. */
    public static long pegar(int id, long hora, long azar) {
        return conJugador(hora, azar, "pegar", new Object[]{id}, j -> {
            ItemStack s = j.getMainHandItem();
            Entity v = Huespedes.traer(id);
            if (v != null) Injertos.correr(() -> j, Injertos.JUGADOR, "itemAttackInteraction", v, s, j.damageSources().playerAttack(j), true);
            Class<?> c = s.getItem().getClass(); // lo que hacen los de Minecraft al golpear ya lo hizo Horizon
            if (v instanceof LivingEntity l && (Bloques.cambia(c, "hurtEnemy") || Bloques.cambia(c, "postHurtEnemy"))) { s.getItem().hurtEnemy(s, l, j); s.getItem().postHurtEnemy(s, l, j); }
            return 0;
        });
    }

    // ---- Lo que Fabric les avisa a los mods ----

    /** Va a romper un bloque cualquiera. 1 si un mod no lo deja. */
    public static long antesDeRomper(int x, int y, int z, int estado, long hora, long azar) {
        BlockPos p = new BlockPos(x, y, z);
        return conJugador(p, hora, azar, "antesDeRomper", new Object[]{estado}, j -> {
            BlockState s = Block.stateById(estado);
            BlockEntity e = Bloques.nivel.getBlockEntity(p);
            if (Eventos.<Boolean>disparar(Eventos.ANTES_DE_ROMPER, true, Bloques.nivel, j, p, s, e)) return 0;
            Eventos.disparar(Eventos.NO_ROTO, null, Bloques.nivel, j, p, s, e);
            return 1;
        });
    }

    /** Ya lo rompió. Si guardaba algo, eso es "guarda". */
    public static long roto(int x, int y, int z, int estado, byte[] guarda, long hora, long azar) {
        BlockPos p = new BlockPos(x, y, z);
        return conJugador(p, hora, azar, "roto", new Object[]{estado, guarda == null ? "-" : HexFormat.of().formatHex(guarda)}, j -> {
            BlockState s = Block.stateById(estado);
            BlockEntity e = Entidades.nueva(p, s);
            if (e != null && guarda != null) Entidades.cargar(e, (net.minecraft.nbt.CompoundTag) Entidades.leer(guarda), Bloques.nivel);
            Eventos.disparar(Eventos.ROTO, null, Bloques.nivel, j, p, s, e);
            return 0;
        });
    }

    /** Le dio clic izquierdo a un bloque. 1 si un mod no lo deja. */
    public static long golpearBloque(int x, int y, int z, int cara, long hora, long azar) {
        BlockPos p = new BlockPos(x, y, z);
        return conJugador(p, hora, azar, "golpearBloque", new Object[]{cara}, j ->
                Comienzo.cortado(() -> j.gameMode.handleBlockBreakAction(p, Action.START_DESTROY_BLOCK, net.minecraft.core.Direction.from3DDataValue(cara), Bloques.nivel.getMaxY() + 1, 0)) ? 1 : 0);
    }

    /** Va a pegarle a una criatura. 1 si un mod no lo deja. */
    public static long golpearCriatura(int id, long hora, long azar) {
        return conJugador(hora, azar, "golpearCriatura", new Object[]{id}, j -> {
            Entity e = Huespedes.traer(id);
            if (Golpes.cambianElAtaque() && e instanceof LivingEntity l) return Golpes.atacar(j, l); // cambiaron algo por dentro: hay que correrlo
            if (e instanceof VehicleEntity v && Injertos.alPrincipio(() -> v, VehicleEntity.class.getName(), "hurtServer", "fabric-", false, Bloques.nivel, j.damageSources().playerAttack(j), 1F)) return 1;
            return e != null && Comienzo.cortado(() -> j.attack(e)) ? 1 : 0;
        });
    }

    // ---- Entrar, salir y lo que pasa mientras tanto ----

    /**
     * El jugador entró a la partida.
     *
     * @param id      su número de criatura en Horizon
     * @param deAqui  si es quien juega en este equipo: a ese se le pueden mandar mensajes
     */
    public static long entra(String nombre, int id, boolean deAqui, long hora, long azar) { return entra(nombre, id, deAqui ? Correo.delCliente() : "-", deAqui, hora, azar); }

    private static long entra(String nombre, int id, String canales, boolean deAqui, long hora, long azar) {
        return conJugador(hora, azar, "entra", new Object[]{nombre, id, canales}, j -> {
            j.entrar(nombre, id);
            if (deAqui && !Testigo.puro) Correo.saludar(j);
            if (deAqui) Correo.entra(j.getUUID(), nombre, id);
            // El cliente dice qué mensajes entiende antes que nada, como en Minecraft: un mod puede mandar el primero apenas alguien entra.
            if (!canales.equals("-")) j.connection.handleCustomPayload(Correo.presentacion(canales));
            for (String e : Eventos.PARTIDA) Eventos.hay(e); // que un mod roto no les corte el aviso a los demás
            var lista = Bloques.nivel.getServer().getPlayerList();
            Presencia.llega(j); // en Minecraft entra primero al mundo, y después se avisa que entró a la partida
            Injertos.correr(() -> lista, Injertos.LISTA, "placeNewPlayer", j.tubo, j, net.minecraft.server.network.CommonListenerCookie.createInitial(j.getGameProfile(), false));
            return 0;
        });
    }

    /** Se fue. Ya no hay a quién cambiarle nada, así que el mod lo ve como estaba la última vez. */
    public static long sale(long alto, long bajo, long hora, long azar) {
        int antes = Bloques.entrar(TODO, hora, azar);
        try {
            JugadorRust j = JugadorRust.despedir(new java.util.UUID(alto, bajo));
            if (j != null) {
                Injertos.correr(() -> j.tubo, Injertos.CABLE, "handleDisconnection");
                var lista = Bloques.nivel.getServer().getPlayerList();
                Injertos.correr(() -> lista, Injertos.LISTA, "remove", j);
                Presencia.seVa(j, net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_WITH_PLAYER);
                j.salir();
                Correo.sale(j.getUUID());
            }
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, 0); }
        return azar;
    }

    /** Cuántos mensajes de los mods del cliente hay para entregar. */
    public static int mensajes() { return Correo.esperanEnElServidor(); }

    /** Le entrega al mod del servidor un mensaje que mandó su parte del cliente. */
    public static long recibe(long hora, long azar) {
        Correo.Carta c = Correo.paraElServidor();
        return c == null ? azar : recibe(c.bytes(), c.suelto(), hora, azar);
    }
    private static long recibe(byte[] b, net.minecraft.network.protocol.Packet<?> suelto, long hora, long azar) {
        return conJugador(hora, azar, "recibe", new Object[]{Correo.hex(b)}, j -> {
            // Minecraft tampoco deja que un mensaje malo tumbe la partida: lo avisa y sigue.
            try { j.connection.handleCustomPayload(b != null ? Correo.delCliente(b) : (net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket) suelto); }
            catch (RuntimeException e) { Bloques.avisar("un mod falló al recibir un mensaje en el servidor: " + e); }
            return 0;
        });
    }

    /**
     * Lo que los mods meten en el tic del jugador. El tic en sí lo hace Horizon. No se anota para el árbitro,
     * por lo mismo que los otros momentos del tic.
     *
     * @param como un bit por cosa: 1 en el agua, 2 nada, 4 planea, 8 vuela, 16 va montado, 32 pisa el suelo
     * @return la postura que le ponen los mods: ver Cuerpo.postura
     */
    public static long ticJugador(int como, long hora, long azar) {
        int antes = Bloques.entrar(TODO, hora, azar), r = 0;
        try {
            JugadorRust j = Bloques.actua = Bloques.jugador();
            j.camina((como & 32) != 0);
            Injertos.correr(() -> j, Injertos.JUGADOR_SERVIDOR, "tick");
            // Uno llama al otro, así que lo que un mod mete al final de uno corre después de todo lo de adentro.
            Runnable vive = () -> Injertos.correr(() -> j, Injertos.VIVA, "tick", "fabric-", () -> {
                Injertos.correr(() -> j, Injertos.VIVA, "baseTick", "fabric-", () -> { });
                Injertos.correr(() -> j, Injertos.JUGADOR, "aiStep", "fabric-", () -> Injertos.correr(() -> j, Injertos.VIVA, "aiStep", "fabric-", () -> { }));
            });
            Runnable tic = () -> Injertos.correr(() -> j, Injertos.JUGADOR_SERVIDOR, "doTick", null, () -> Injertos.correr(() -> j, Injertos.JUGADOR, "tick", null, () -> Injertos.correr(() -> j, AVATAR, "tick", null, vive)));
            if ((como & 16) != 0) Injertos.correr(() -> j, "net.minecraft.world.entity.Entity", "rideTick", null, tic); else tic.run();
            r = Cuerpo.postura(j, como);
            j.entregar(Bloques.entidades());
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, r); }
        return azar;
    }
    private static final String AVATAR = "net.minecraft.world.entity.Avatar";
    private static boolean hayTicJugador() { return Cuerpo.cambian() || Injertos.hay(AVATAR, "tick") || List.of("tick", "baseTick", "aiStep").stream().anyMatch(m -> Injertos.hay(Injertos.VIVA, m)) || Injertos.hay(Injertos.JUGADOR, "aiStep") || Injertos.hay(Injertos.JUGADOR_SERVIDOR, "tick") || Injertos.hay(Injertos.JUGADOR_SERVIDOR, "doTick") || Injertos.hay(Injertos.JUGADOR, "tick"); }

    /** Un momento del tic: ver Eventos.TICS. No se anota para el árbitro: ahí los mods hacen lo que dejaron pendiente en cualquier otro lugar. */
    public static long ticGeneral(int cual, long hora, long azar) {
        int antes = Bloques.entrar(TODO, hora, azar);
        try {
            Eventos.disparar(Eventos.TICS.get(cual), null, cual == 1 || cual == 2 ? Bloques.nivel : Bloques.nivel.getServer());
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, 0); }
        return azar;
    }

    /** Alguien está parado sobre el bloque. Id -1 es el jugador que se presentó. */
    public static long pisar(int x, int y, int z, int estado, int id, long hora, long azar) {
        int antes = Bloques.entrar(TODO, hora, azar);
        JugadorRust j = id < 0 ? Bloques.jugador() : null;
        Bloques.anotar(j, azar, "pisar", x, y, z, estado, id);
        try {
            BlockPos p = new BlockPos(x, y, z);
            Entity e = id < 0 ? j : Huespedes.traer(id);
            BlockState s = Block.stateById(estado);
            if (e != null && Bloques.nivel.getBlockState(p) == s) s.getBlock().stepOn(Bloques.nivel, p, s, e);
            if (j != null) j.entregar(Bloques.entidades());
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, 0); }
        return azar;
    }

    /**
     * Alguien cayó sobre el bloque. Horizon ya calculó cuánto duele, y aquí se sabe en qué lo cambia el
     * bloque: por cuánto se multiplica. Lo que el bloque le haga al mundo queda para el final del tic.
     */
    public static float caer(int x, int y, int z, int estado, String clase, double distancia, float duele, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, -1);
        try {
            BlockPos p = new BlockPos(x, y, z);
            Bloques.anotar(null, Bloques.SIN_AZAR, "caer", x, y, z, estado, clase, distancia, duele);
            Entity e = Huespedes.cualquiera(clase, x + 0.5, y + 1, z + 0.5);
            if (e == null) return duele;
            Huespedes.sacarGolpe();
            Blocks.STONE.fallOn(Bloques.nivel, Blocks.STONE.defaultBlockState(), p, e, distancia);
            float normal = Huespedes.sacarGolpe();
            BlockState s = Block.stateById(estado);
            s.getBlock().fallOn(Bloques.nivel, s, p, e, distancia);
            float ahora = Huespedes.sacarGolpe();
            float queda = normal == duele ? ahora : normal == 0 ? duele : (float) Math.floor(duele * ahora / normal);
            Bloques.contestar(String.valueOf(queda));
            return queda;
        } finally { Bloques.salir(antes, 0); }
    }

    /**
     * Alguien pasa por dentro del bloque. Devuelve lo que hay que hacerle, de a cuatro números: qué
     * (1 frenarlo, 2 herirlo, 3 moverlo, 4 olvidar la caída), y tres más.
     */
    public static float[] dentro(int x, int y, int z, int estado, String clase, boolean preciso, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, -1);
        try {
            BlockPos p = new BlockPos(x, y, z);
            Bloques.anotar(null, Bloques.SIN_AZAR, "dentro", x, y, z, estado, clase, preciso);
            Entity e = Huespedes.cualquiera(clase, x + 0.5, y, z + 0.5);
            if (e == null) return null;
            Huespedes.sacarGolpe();
            e.fallDistance = 1;
            Interno.poner(Entity.class, "stuckSpeedMultiplier", e, Vec3.ZERO);
            var efectos = new InsideBlockEffectApplier() {
                @Override public void apply(InsideBlockEffectType t) { }
                @Override public void runBefore(InsideBlockEffectType t, Consumer<Entity> c) { c.accept(e); }
                @Override public void runAfter(InsideBlockEffectType t, Consumer<Entity> c) { c.accept(e); }
            };
            Block.stateById(estado).entityInside(Bloques.nivel, p, e, efectos, preciso);
            List<float[]> l = new ArrayList<>();
            Vec3 freno = Interno.leer(Entity.class, "stuckSpeedMultiplier", e), va = e.getDeltaMovement();
            if (!freno.equals(Vec3.ZERO)) l.add(new float[]{1, (float) freno.x, (float) freno.y, (float) freno.z});
            float golpe = Huespedes.sacarGolpe();
            if (golpe > 0) l.add(new float[]{2, golpe, 0, 0});
            if (!va.equals(Vec3.ZERO)) l.add(new float[]{3, (float) va.x, (float) va.y, (float) va.z});
            if (e.fallDistance == 0) l.add(new float[]{4, 0, 0, 0});
            float[] r = new float[l.size() * 4];
            for (int i = 0; i < l.size(); i++) System.arraycopy(l.get(i), 0, r, i * 4, 4);
            Bloques.contestar(java.util.Arrays.toString(r).replace(' ', '_'));
            return r.length == 0 ? null : r;
        } finally { Bloques.salir(antes, 0); }
    }

    /**
     * El jugador está dentro de un bloque de Minecraft, o a punto. Frenarlo y herirlo lo hace Horizon mientras lo mueve,
     * pero un mod pudo cambiar esa parte. Aquí se prueba qué haría Minecraft con el mod, como si el jugador caminara, sin
     * entregarle nada a Horizon. Suma 1 si no lo frena y 2 si no lo hiere.
     */
    public static long anula(int x, int y, int z, int estado, long hora, long azar) {
        int antes = Bloques.entrar(TODO, hora, azar), r = 0;
        JugadorRust j = Bloques.jugador();
        Bloques.anotar(j, azar, "anula", x, y, z, estado);
        try {
            Huespedes.sacarGolpe();
            Vec3 iba = Interno.leer(net.minecraft.server.level.ServerPlayer.class, "lastKnownClientMovement", j);
            Interno.poner(net.minecraft.server.level.ServerPlayer.class, "lastKnownClientMovement", j, new Vec3(1, 0, 0));
            Interno.poner(Entity.class, "stuckSpeedMultiplier", j, Vec3.ZERO);
            Block.stateById(estado).entityInside(Bloques.nivel, new BlockPos(x, y, z), j, new InsideBlockEffectApplier() {
                @Override public void apply(InsideBlockEffectType t) { }
                @Override public void runBefore(InsideBlockEffectType t, Consumer<Entity> c) { c.accept(j); }
                @Override public void runAfter(InsideBlockEffectType t, Consumer<Entity> c) { c.accept(j); }
            }, true);
            Vec3 freno = Interno.leer(Entity.class, "stuckSpeedMultiplier", j);
            r = (freno.equals(Vec3.ZERO) ? 1 : 0) | (Huespedes.sacarGolpe() == 0 ? 2 : 0);
            Interno.poner(Entity.class, "stuckSpeedMultiplier", j, Vec3.ZERO);
            Interno.poner(net.minecraft.server.level.ServerPlayer.class, "lastKnownClientMovement", j, iba);
        } finally { azar = Bloques.salir(antes, r); }
        return azar;
    }

    private static final Map<Class<?>, Boolean> USOS = new java.util.concurrent.ConcurrentHashMap<>();
    /**
     * ¿Un mod cambió lo que hace un objeto de Minecraft al usarlo en un bloque? Vale también si cambió una parte: el polvo de
     * hueso hace crecer un cultivo en otro método, growCrop. Entonces ese uso lo hace Java entero.
     */
    static boolean usoCambiado(net.minecraft.world.item.Item i) {
        if (i instanceof net.minecraft.world.item.BlockItem) return false; // colocar un bloque tiene su propio camino
        return USOS.computeIfAbsent(i.getClass(), k -> {
            List<String> suyas = new ArrayList<>();
            for (Class<?> c = k; c != net.minecraft.world.item.Item.class; c = c.getSuperclass()) { if (!c.getName().startsWith("net.minecraft.")) return false; suyas.add(c.getName()); }
            String por = suyas.isEmpty() ? null : Injertos.porDentro(suyas, "useOn");
            if (por != null) System.err.println("[rush] " + BuiltInRegistries.ITEM.getKey(i) + " se usa con el código de Minecraft: un mod cambió " + por);
            return por != null;
        });
    }

    /** Va a colocar un bloque de Minecraft: ¿algún mod quiere que ahí quede otro? Por ejemplo, un farol colgado de la pared. */
    static boolean poneOtro(net.minecraft.world.entity.player.Player j, ItemStack s, InteractionHand mano, BlockHitResult donde) {
        if (!(s.getItem() instanceof net.minecraft.world.item.BlockItem b)) return false;
        var c = new net.minecraft.world.item.context.BlockPlaceContext(j, mano, s, donde);
        if (!c.canPlace() || (c = b.updatePlacementContext(c)) == null) return false;
        return Injertos.<BlockState>contestar(() -> b, Injertos.COLOCA, "getPlacementState", null, null, c) != null;
    }

    /** Algo que inventó un mod y que alguien lanzó pegó en una criatura (victima) o en un bloque. Lo demás del golpe lo hace Horizon. */
    public static long impacto(String clase, int victima, boolean victimaEsJugador, boolean loLanzoJugador, int bx, int by, int bz, int cara, double x, double y, double z, long hora, long azar) {
        int antes = Bloques.entrar(TODO, hora, azar);
        JugadorRust j = victimaEsJugador || loLanzoJugador ? Bloques.jugador() : null;
        Bloques.anotar(j, azar, "impacto", (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), clase, victima, victimaEsJugador, loLanzoJugador, bx, by, bz, cara, x, y, z);
        try {
            if (Huespedes.cualquiera(clase, x, y, z) instanceof Projectile p) {
                p.setOwner(loLanzoJugador ? j : null);
                Entity v = victimaEsJugador ? j : victima > 0 ? Huespedes.traer(victima) : null;
                HitResult h = v != null ? new EntityHitResult(v, new Vec3(x, y, z)) : new BlockHitResult(new Vec3(x, y, z), Direction.from3DDataValue(cara), new BlockPos(bx, by, bz), false);
                Interno.llamar(Projectile.class, "onHit", p, HitResult.class, h);
                if (p.isRemoved()) Interno.poner(Entity.class, "removalReason", p, null); // se vuelve a usar
                p.setOwner(null);
            }
            if (j != null) j.entregar(Bloques.entidades());
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, 0); }
        return azar;
    }

    // ---- Los efectos ----

    private static MobEffect efecto(String cual) { return BuiltInRegistries.MOB_EFFECT.getValue(Identifier.parse(cual)); }

    /** ¿Le toca hacer algo en este tic? */
    public static boolean efectoToca(String cual, int quedan, int fuerza) { return efecto(cual).shouldApplyEffectTickThisTick(quedan, fuerza); }

    /** Su turno en una criatura, o en el jugador que se presentó. Falso si el efecto se acaba. Lo que cambie sale por Salidas.cambioDeEfecto. */
    public static boolean efectoTic(String cual, int fuerza, String clase, float vida, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, -1);
        try {
            LivingEntity e;
            if (clase == null) e = Bloques.jugador();
            else if (Huespedes.cualquiera(clase, 0, 0, 0) instanceof LivingEntity l) (e = l).setHealth(vida);
            else return true;
            FoodData f = e instanceof JugadorRust j ? j.getFoodData() : null;
            int comida = f == null ? 0 : f.getFoodLevel();
            float antesVida = e.getHealth(), saturacion = f == null ? 0 : f.getSaturationLevel(), cansancio = f == null ? 0 : cansancio(f);
            Huespedes.sacarGolpe();
            boolean sigue = efecto(cual).applyEffectTick(Bloques.nivel, e, fuerza);
            float golpe = Huespedes.sacarGolpe();
            if (e.getHealth() != antesVida) Salidas.cambioDeEfecto(0, "", e.getHealth() - antesVida, 0);
            if (golpe > 0) Salidas.cambioDeEfecto(1, "minecraft:magic", golpe, 0);
            if (f != null && cansancio(f) != cansancio) Salidas.cambioDeEfecto(2, "", cansancio(f) - cansancio, 0);
            if (f != null && (f.getFoodLevel() != comida || f.getSaturationLevel() != saturacion)) Salidas.cambioDeEfecto(3, "", f.getFoodLevel() - comida, f.getSaturationLevel() - saturacion);
            return sigue;
        } finally { Bloques.salir(antes, 0); }
    }

    private static float cansancio(FoodData f) { return Interno.<Float>leer(FoodData.class, "exhaustionLevel", f); }

    // ---- Los comparadores, y elegir un bloque con el botón del medio ----

    /** La señal que lee un comparador desde ese lado. */
    public static int comparador(int x, int y, int z, int estado, int cara, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, -1);
        Bloques.anotar(null, Bloques.SIN_AZAR, "comparador", x, y, z, estado, cara);
        try {
            int n = Block.stateById(estado).getAnalogOutputSignal(Bloques.nivel, new BlockPos(x, y, z), Direction.from3DDataValue(cara));
            Bloques.contestar(String.valueOf(n));
            return n;
        } finally { Bloques.salir(antes, 0); }
    }

    /**
     * Un bloque les avisa a sus vecinos que cambió. Lo hace Horizon; aquí corre lo que un mod metió en ese momento
     * (el que hace caer las hojas de un árbol cortado, por ejemplo). "Menos" es el lado al que no le avisa, o -1.
     */
    public static void avisaVecinos(int x, int y, int z, int estado, int menos, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, -1);
        try {
            BlockPos p = new BlockPos(x, y, z);
            Block b = Block.stateById(estado).getBlock();
            if (menos < 0) Injertos.correr(() -> Bloques.nivel, Injertos.MUNDO, "updateNeighborsAt", p, b);
            else Injertos.correr(() -> Bloques.nivel, Injertos.MUNDO, "updateNeighborsAtExceptFromFacing", p, b, Direction.from3DDataValue(menos));
        } finally { Bloques.salir(antes, 0); }
    }

    /**
     * El jugador que se presentó toca un orbe de experiencia. Corre el método entero de Minecraft, con lo que
     * le hayan cambiado los mods: la espera, el encantamiento que repara y los puntos salen todos de ahí.
     *
     * @param cuenta cuántos orbes hay juntos en ese
     * @return 0 si no lo recogió; si no, uno más de los que quedan
     */
    public static long orbe(int id, int valor, int cuenta, double x, double y, double z, long hora, long azar) {
        return conJugador(BlockPos.containing(x, y, z), hora, azar, "orbe", new Object[]{id, valor, cuenta, x, y, z}, j -> {
            ExperienceOrb o = Mesas.orbe(id, valor, cuenta, x, y, z);
            j.takeXpDelay = 0; // Horizon no avisa mientras todavía espera
            o.playerTouch(j);
            int quedan = o.isRemoved() ? 0 : Interno.<Integer>leer(ExperienceOrb.class, "count", o);
            if (quedan == cuenta && j.takeXpDelay == 0) return 0;
            RandomSource r = RandomSource.create(hora); // el sonido lo elige cada cliente por su lado: no gasta del azar del mundo
            Bloques.nivel.playSound(null, x, y, z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.1f, (r.nextFloat() - r.nextFloat()) * 0.35f + 0.9f);
            return 1 + Math.min(quedan, 30000);
        });
    }

    /** Qué tan rápido pica un bloque el jugador que se presentó. "Rapidez" es la que calculó Horizon, y devuelve la que quieren los mods. */
    public static float velocidad(int x, int y, int z, int estado, float rapidez, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, -1);
        JugadorRust j = Bloques.jugador();
        Bloques.anotar(j, Bloques.SIN_AZAR, "velocidad", x, y, z, estado, rapidez);
        try {
            float r = Pica.rapidez(j, Bloques.nivel, new BlockPos(x, y, z), Block.stateById(estado), rapidez);
            Bloques.contestar(String.valueOf(r));
            return r;
        } finally {
            Bloques.salir(antes, 0);
        }
    }

    /** Qué objeto da al elegirlo. */
    public static byte[] copiar(int x, int y, int z, int estado, boolean conDatos, long hora) {
        int antes = Bloques.entrar(Bloques.LEER, hora, -1);
        Bloques.anotar(null, Bloques.SIN_AZAR, "copiar", x, y, z, estado, conDatos);
        try {
            byte[] r = Bloques.item(Block.stateById(estado).getCloneItemStack(Bloques.nivel, new BlockPos(x, y, z), conDatos));
            Bloques.contestar(hex(r));
            return r;
        } finally { Bloques.salir(antes, 0); }
    }

    // ---- Los dispensadores ----

    private static Segun.Sonda sonda;

    /**
     * Un dispensador va a actuar con ese objeto. Si algún mod lo resuelve por su cuenta, devuelve un byte
     * en 1 y lo que queda del objeto; si no, null, y sigue Horizon.
     */
    public static byte[] dispensador(int x, int y, int z, byte[] item, long hora) {
        int antes = Bloques.entrar(TODO, hora, Bloques.SIN_AZAR);
        BlockPos p = new BlockPos(x, y, z);
        Bloques.anotar(null, Bloques.azar(), "dispensador", x, y, z, hex(item));
        try {
            if (sonda == null) sonda = Interno.hueco(Segun.Sonda.class);
            sonda.loDeSiempre = false;
            BlockState s = Bloques.nivel.getBlockState(p);
            var caja = new DispenserBlockEntity(p, s) { @Override public int getRandomSlot(RandomSource r) { return 0; } };
            caja.setLevel(Bloques.nivel);
            caja.setItem(0, Bloques.entidades().item(item));
            Bloques.sustituto = caja;
            Interno.llamar(DispenserBlock.class, "dispenseFrom", sonda, new Class<?>[]{ServerLevel.class, BlockState.class, BlockPos.class}, Bloques.nivel, s, p);
            Bloques.sustituto = null;
            byte[] queda = Bloques.item(caja.getItem(0));
            Bloques.contestar(sonda.loDeSiempre ? "nada" : hex(queda));
            if (sonda.loDeSiempre) return null;
            Bloques.cerrarEntrada();
            byte[] r = new byte[1 + (queda == null ? 0 : queda.length)];
            r[0] = 1;
            if (queda != null) System.arraycopy(queda, 0, r, 1, queda.length);
            return r;
        } finally { Bloques.sustituto = null; Bloques.salir(antes, 0); }
    }

    // ---- El botín ----

    private static final ContextKeySet TODAS = new ContextKeySet.Builder().optional(LootContextParams.THIS_ENTITY).optional(LootContextParams.ATTACKING_ENTITY)
            .optional(LootContextParams.DIRECT_ATTACKING_ENTITY).optional(LootContextParams.LAST_DAMAGE_PLAYER).optional(LootContextParams.DAMAGE_SOURCE)
            .optional(LootContextParams.ORIGIN).optional(LootContextParams.BLOCK_STATE).optional(LootContextParams.TOOL).build();

    /**
     * Se va a soltar un botín, y un mod puede cambiarlo.
     *
     * @param clase       qué criatura murió, o null si fue un bloque
     * @param estado      el bloque, o 0
     * @param conJugador  si lo hizo el jugador que se presentó
     * @param cosas       lo que iba a salir: cada uno con su largo delante
     * @return la lista nueva, igual de escrita, o null si nadie la cambió
     */
    public static byte[] botin(String tabla, String clase, int estado, boolean conJugador, String conQue, double x, double y, double z, byte[] herramienta, byte[] cosas, long hora) throws IOException {
        int antes = Bloques.entrar(TODO, hora, Bloques.SIN_AZAR);
        try {
            JugadorRust j = conJugador ? Bloques.jugador() : null;
            Bloques.anotar(j, Bloques.azar(), "botin", (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), tabla, clase, estado, conJugador, conQue, x, y, z, hex(herramienta), hex(cosas));
            var n = Bloques.nivel;
            var p = new LootParams.Builder(n).withParameter(LootContextParams.ORIGIN, new Vec3(x, y, z));
            opcional(p, LootContextParams.THIS_ENTITY, clase != null ? Huespedes.cualquiera(clase, x, y, z) : j);
            if (estado != 0) opcional(p, LootContextParams.BLOCK_STATE, Block.stateById(estado));
            if (herramienta != null) opcional(p, LootContextParams.TOOL, Bloques.entidades().item(herramienta));
            if (clase != null) {
                opcional(p, LootContextParams.ATTACKING_ENTITY, j);
                opcional(p, LootContextParams.LAST_DAMAGE_PLAYER, j);
                var tipos = n.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
                Optional<? extends Holder<net.minecraft.world.damagesource.DamageType>> t = conQue == null ? Optional.empty() : tipos.get(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(conQue)));
                opcional(p, LootContextParams.DAMAGE_SOURCE, new DamageSource(t.isPresent() ? t.get() : tipos.getOrThrow(DamageTypes.GENERIC), j));
            }
            List<ItemStack> lista = leer(cosas), igual = lista.stream().map(ItemStack::copy).toList();
            var cual = n.getServer().reloadableRegistries().lookup().lookupOrThrow(Registries.LOOT_TABLE).get(ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(tabla)));
            if (cual.isEmpty()) return null;
            Eventos.disparar(Eventos.BOTIN, null, cual.get(), new LootContext.Builder(p.create(TODAS)).create(Optional.empty()), lista);
            Bloques.contestar(hex(escribir(lista)));
            Bloques.cerrarEntrada();
            boolean igualita = lista.size() == igual.size();
            for (int i = 0; igualita && i < igual.size(); i++) igualita = ItemStack.matches(lista.get(i), igual.get(i));
            return igualita ? null : escribir(lista);
        } finally { Bloques.salir(antes, 0); }
    }

    /** Un aldeano llegó a su puesto de trabajo, y ahí decide si renueva su mercancía. */
    public static long repone(int id, long diaVisto, long hora, long azar) {
        int antes = Bloques.entrar(TODO, hora, azar);
        Bloques.anotar(null, azar, "repone", 0, 0, 0, id, diaVisto);
        try {
            if (Huespedes.traer(id) instanceof net.minecraft.world.entity.npc.villager.Villager v) {
                Interno.poner(net.minecraft.world.entity.npc.villager.Villager.class, "lastRestockCheckDay", v, diaVisto);
                if (v.shouldRestock(Bloques.nivel)) v.restock();
            }
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, 0); }
        return azar;
    }

    private static <T> void opcional(LootParams.Builder b, ContextKey<T> k, T v) { if (v != null) b.withParameter(k, v); }

    private static List<ItemStack> leer(byte[] b) throws IOException {
        List<ItemStack> l = new ArrayList<>();
        var d = new DataInputStream(new ByteArrayInputStream(b));
        while (d.available() > 0) l.add(Bloques.entidades().item(d.readNBytes(d.readInt())));
        return l;
    }

    private static byte[] escribir(List<ItemStack> l) throws IOException {
        var o = new ByteArrayOutputStream();
        var d = new DataOutputStream(o);
        for (ItemStack s : l) if (!s.isEmpty()) { byte[] x = Bloques.item(s); d.writeInt(x.length); d.write(x); }
        return o.toByteArray();
    }

    // ---- Lo que se pregunta una sola vez, al arrancar ----

    /**
     * Qué sabe Java que haya que preguntarle: 1 si algún mod escucha los clics en bloques, 2 en criaturas,
     * 4 los botines, 8 si algún mod cambió los dispensadores, 16 si cambió lo que hace cualquier objeto en un bloque,
     * 32 si cambió cuándo se puede comer.
     */
    public static int queEscuchan() {
        int n = (Eventos.hay(Eventos.BLOQUE) ? 1 : 0) | (Eventos.hay(Eventos.CRIATURA) || Injertos.hay(Injertos.JUGADOR, "interactOn") || Injertos.hay(BOTE, "interact") ? 2 : 0) | (Eventos.hay(Eventos.BOTIN) ? 4 : 0)
                | (cambiada(DispenserBlock.class, BlockPos.class) ? 8 : 0) | (cambiada(Item.class, net.minecraft.world.item.context.UseOnContext.class) ? 16 : 0)
                | (cambiada(net.minecraft.world.entity.player.Player.class, boolean.class) ? 32 : 0);
        String[] otros = {Eventos.OBJETO, Eventos.ANTES_DE_ROMPER, Eventos.ROTO, Eventos.GOLPE_BLOQUE, Eventos.GOLPE_CRIATURA, Eventos.TICS.get(0), Eventos.TICS.get(1), Eventos.TICS.get(2), Eventos.TICS.get(3)};
        for (int i = 0; i < otros.length; i++) if (Eventos.hay(otros[i])) n |= 64 << i;
        // En el clic del cliente, antes de que Minecraft pruebe con el bloque o con el objeto: ver Prediccion.antes.
        if (Injertos.cambiado(Injertos.CLIENTE, "startUseItem") || Injertos.cambiado("net.minecraft.client.multiplayer.MultiPlayerGameMode", "useItemOn")) n |= 1 | 64;
        if (hayTicJugador()) n |= 1 << 15;
        if (Injertos.hay(Injertos.MUNDO, "updateNeighborsAt") || Injertos.hay(Injertos.MUNDO, "updateNeighborsAtExceptFromFacing")) n |= 1 << 16;
        if (Injertos.cambiado(Injertos.BLOQUE, "getDestroyProgress") || Injertos.cambiado(Injertos.JUGADOR, "getDestroySpeed")) n |= 1 << 17;
        if (Injertos.cambiado(Injertos.ORBE, "playerTouch")) n |= 1 << 18;
        if (Injertos.hay(Injertos.COLOCA, "getPlacementState") || BuiltInRegistries.ITEM.stream().anyMatch(Toques::usoCambiado)) n |= 1 << 19;
        // Los que no usan los avisos de Fabric sino su propio mixin: no se sabe en cuál método, así que se les pregunta en todos.
        if (ajena(net.minecraft.server.level.ServerPlayerGameMode.class, null)) n |= 1 | 64 << 0 | 64 << 3;
        if (ajena(net.minecraft.world.entity.player.Player.class, Entity.class)) n |= 64 << 4;
        if (Injertos.hay(VehicleEntity.class.getName(), "hurtServer")) n |= 64 << 4;
        n |= Golpes.cuales() | Mapas.cuales() << 27;
        System.err.println("[rush] los mods escuchan " + Integer.toBinaryString(n) + " (de derecha a izquierda: clic en bloques, en criaturas, botines, dispensadores, cualquier objeto, comer, usar, antes de romper, roto, golpear bloques, golpear criaturas, cuatro momentos del tic, tic del jugador, avisos a los vecinos, velocidad al picar, orbes de experiencia, poner otro bloque, y de los golpes: si llegan, cuánto duelen, cuánto empujan, cuando ya pasaron, qué se suelta al morir, con cuánta experiencia, y la muerte de un jugador)");
        return n;
    }

    private static final String BOTE = "net.minecraft.world.entity.vehicle.boat.AbstractBoat";

    /** Lo que ya no cupo en {@link #queEscuchan}: ver Mesas. */
    public static int queMas() { return Mesas.cuales(); }
    /** Ni en ese: ver Momentos. */
    public static int queMomentos() { return Momentos.cuales(); }

    /** Ver NivelServidor.ambiente. */
    public static void ambiente(String s) { Testigo.ambiente(s); Bloques.nivel.ambiente(s); }

    /** ¿El mixin de algún mod, que no sea de Fabric ni de la capa, se cuelga de esa clase en un método que recibe eso? */
    private static boolean ajena(Class<?> c, Class<?> recibe) {
        for (var m : c.getDeclaredMethods()) {
            var p = Arrays.asList(m.getParameterTypes());
            if (p.stream().noneMatch(x -> x.getName().startsWith("org.spongepowered.asm.mixin.injection.callback.")) || recibe != null && !p.contains(recibe)) continue;
            for (var a : m.getAnnotations()) if (a.annotationType().getSimpleName().equals("MixinMerged")) {
                String de = Interno.llamar(a.annotationType(), "mixin", a, new Class<?>[0]);
                if (!de.startsWith("net.fabricmc.") && !de.startsWith("horizon.")) return true;
            }
        }
        return false;
    }

    /** ¿Algún mixin le agregó a esa clase un método que recibe eso? Mixin deja marcado lo que agrega. */
    private static boolean cambiada(Class<?> c, Class<?> recibe) {
        for (var m : c.getDeclaredMethods()) {
            if (!Arrays.asList(m.getParameterTypes()).contains(recibe)) continue;
            for (var a : m.getAnnotations()) if (a.annotationType().getSimpleName().equals("MixinMerged")) return true;
        }
        return false;
    }

    /**
     * De los bloques de los mods, una línea por cada cosa: por dónde no quieren pasar las criaturas ("número camino TIPO"),
     * cuáles hacen subir más el humo ("número humo") y con qué facilidad se prenden y se queman ("número fuego 5 20").
     * De los de Minecraft, con qué hieren los que cambió un mod ("número hiere minecraft:cactus").
     */
    public static String rarezas() {
        StringBuilder sb = new StringBuilder();
        for (Block b : BuiltInRegistries.BLOCK) {
            if (BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
                for (String con : Bloques.hiere(b)) for (BlockState s : b.getStateDefinition().getPossibleStates()) sb.append(Block.getId(s)).append(" hiere ").append(con).append('\n');
                continue;
            }
            for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                Object camino = camino(s);
                if (camino != null) sb.append(Block.getId(s)).append(" camino ").append(camino).append('\n');
                if (Interno.<Boolean>llamar(CampfireBlock.class, "isSmokeSource", Blocks.CAMPFIRE, new Class<?>[]{BlockState.class}, s)) sb.append(Block.getId(s)).append(" humo\n");
                int prende = Interno.<Integer>llamar(FireBlock.class, "getIgniteOdds", Blocks.FIRE, new Class<?>[]{BlockState.class}, s), quema = Interno.<Integer>llamar(FireBlock.class, "getBurnOdds", Blocks.FIRE, new Class<?>[]{BlockState.class}, s);
                if (prende + quema > 0) sb.append(Block.getId(s)).append(" fuego ").append(prende).append(' ').append(quema).append('\n');
            }
        }
        return sb.toString();
    }

    /** ¿Esa cerca, muro o reja se une a ese bloque? "Lado" es hacia dónde queda quien pregunta, visto desde el bloque. -1 si no es ninguna de las tres. */
    public static int seUne(int quien, int estado, int lado, boolean caraEntera) {
        Block q = Block.stateById(quien).getBlock();
        BlockState s = Block.stateById(estado);
        Direction d = Direction.from3DDataValue(lado);
        if (q instanceof FenceBlock f) return f.connectsTo(s, caraEntera, d) ? 1 : 0;
        if (q instanceof IronBarsBlock r) return r.attachsTo(s, caraEntera) ? 1 : 0;
        if (q instanceof WallBlock w) return Interno.<Boolean>llamar(WallBlock.class, "connectsTo", w, new Class<?>[]{BlockState.class, boolean.class, Direction.class}, s, caraEntera, d) ? 1 : 0;
        return -1;
    }

    private static Object camino(BlockState s) {
        try {
            var m = Class.forName("net.fabricmc.fabric.api.registry.LandPathTypeRegistry").getMethod("getPathType", BlockState.class, net.minecraft.world.level.BlockGetter.class, BlockPos.class, boolean.class);
            return m.invoke(null, s, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, false);
        } catch (ReflectiveOperationException e) { return null; }
    }

    // ---- El árbitro ----

    static long repetir(String[] t, int x, int y, int z, int[] n, long hora, long azar) {
        return switch (t[6]) {
            case "usoTic" -> usoTic(n[7] == 1, n[8], hora, azar);
            case "soltarUso" -> soltarUso(n[7] == 1, n[8], hora, azar);
            case "tocarCriatura" -> tocarCriatura(n[7], n[8], n[9] == 1, hora, azar);
            case "pegar" -> pegar(n[7], hora, azar);
            case "antesDeRomper" -> antesDeRomper(x, y, z, n[7], hora, azar);
            case "roto" -> roto(x, y, z, n[7], t[8].equals("-") ? null : bytes(t[8]), hora, azar);
            case "golpearBloque" -> golpearBloque(x, y, z, n[7], hora, azar);
            case "golpearCriatura" -> golpearCriatura(n[7], hora, azar);
            case "entra" -> entra(t[7], n[8], t[9], false, hora, azar);
            case "recibe" -> t[7].equals("-") ? azar : recibe(bytes(t[7]), null, hora, azar);
            case "comando" -> Comandos.comando(letras(t[7]), n[8], Double.parseDouble(t[9]), Double.parseDouble(t[10]), Double.parseDouble(t[11]), Float.parseFloat(t[12]), Float.parseFloat(t[13]), hora, azar);
            case "comandoDeNadie" -> Comandos.comandoDeNadie(letras(t[7]), n[8], n[9], Double.parseDouble(t[10]), Double.parseDouble(t[11]), Double.parseDouble(t[12]), Float.parseFloat(t[13]), Float.parseFloat(t[14]), hora, azar);
            case "pisar" -> pisar(x, y, z, n[7], n[8], hora, azar);
            case "impacto" -> impacto(t[7], n[8], n[9] == 1, n[10] == 1, n[11], n[12], n[13], n[14], Double.parseDouble(t[15]), Double.parseDouble(t[16]), Double.parseDouble(t[17]), hora, azar);
            // Estos contestan algo que no cabe en un número: se compara con Bloques.contestar.
            case "caer" -> sinResultado(azar, () -> caer(x, y, z, n[7], t[8], Double.parseDouble(t[9]), Float.parseFloat(t[10]), hora));
            case "dentro" -> sinResultado(azar, () -> dentro(x, y, z, n[7], t[8], n[9] == 1, hora));
            case "comparador" -> sinResultado(azar, () -> comparador(x, y, z, n[7], n[8], hora));
            case "anula" -> anula(x, y, z, n[7], hora, azar);
            case "repone" -> repone(n[7], Long.parseLong(t[8]), hora, azar);
            case "orbe" -> orbe(n[7], n[8], n[9], Double.parseDouble(t[10]), Double.parseDouble(t[11]), Double.parseDouble(t[12]), hora, azar);
            case "velocidad" -> sinResultado(azar, () -> velocidad(x, y, z, n[7], Float.parseFloat(t[8]), hora));
            case "copiar" -> sinResultado(azar, () -> copiar(x, y, z, n[7], n[8] == 1, hora));
            case "dispensador" -> sinResultado(azar, () -> dispensador(x, y, z, bytes(t[7]), hora));
            case "botin" -> sinResultado(azar, () -> botin(t[7], nada(t[8]), n[9], n[10] == 1, nada(t[11]), Double.parseDouble(t[12]), Double.parseDouble(t[13]), Double.parseDouble(t[14]), bytes(t[15]), t.length > 16 ? bytes(t[16]) : new byte[0], hora));
            case "yunque", "sacaDelYunque", "encanta", "seJuntan", "junta", "lanza" -> Mesas.repetir(t, n, hora, azar);
            case "pintar", "llevar", "nuevo" -> Mapas.repetir(t, n, hora, azar);
            default -> Golpes.repetir(t, n, hora, azar);
        };
    }

    static long sinResultado(long azar, java.util.concurrent.Callable<?> f) {
        Bloques.azar(azar);
        try { f.call(); } catch (Exception e) { throw new IllegalStateException(e); }
        return Bloques.azar();
    }
    private static String nada(String s) { return s.equals("null") ? null : s; }
    private static String letras(String s) { return new String(bytes(s), java.nio.charset.StandardCharsets.UTF_8); }
    private static byte[] bytes(String s) { return s.equals("-") ? null : HexFormat.of().parseHex(s); }

    static String hex(byte[] b) { return b == null ? "-" : HexFormat.of().formatHex(b); }
}
