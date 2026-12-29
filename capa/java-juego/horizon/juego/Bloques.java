package horizon.juego;

import horizon.capa.Injertos;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * La puerta por la que Horizon le pregunta a un bloque o a un objeto qué hace.
 *
 * Horizon es el dueño del mundo: él sabe cuándo alguien toca un bloque, cuándo
 * le toca crecer y cuándo cambió su vecino. Cada método de aquí es uno de esos
 * momentos. Corre el código original del bloque, el que escribió Mojang o el
 * autor del mod, y lo que ese código cambia vuelve al mundo por {@link Salidas}.
 *
 * Un cambio puede provocar otro: el bloque pone un bloque, Horizon les avisa a
 * los vecinos, y uno de ellos también es de un mod. Entonces Horizon vuelve a
 * entrar por aquí antes de que termine la primera llamada, igual que en Minecraft.
 */
public final class Bloques {
    private Bloques() { }

    /** Qué deja hacer Horizon en cada momento, de menos a más. */
    static final int LEER = 0, PROGRAMAR = 1, ESCRIBIR = 2, TODO = 3;

    static NivelServidor nivel; // lo pone NivelServidor.crear
    private static Entidades entidades;
    private static int dentro, permiso;
    private static long hora = Long.MIN_VALUE;
    /** Lo que Horizon todavía no deja hacer. Se hace en este mismo tick, apenas deje. */
    private static final ArrayDeque<Runnable> pendientes = new ArrayDeque<>();
    static boolean callado; // sin sonidos ni partículas
    private static JugadorRust jugador; // el que está usando algo ahora, o null
    private static final Set<String> avisados = new HashSet<>();

    /** El mundo de verdad. Los que se creen después son copias para el cliente. */
    static void nivel(NivelServidor n) { nivel = n; entidades = new Entidades(n); }

    /** ¿Se está corriendo un bloque? Si no, el mundo se comporta como en la fase 10. */
    static boolean activo() { return dentro > 0; }

    /** El hilo que llama hará los turnos. */
    public static void adoptar() {
        ((ChunksPropios) nivel.getChunkSource()).adoptar();
        Testigo.orden();
        // Si había otro mundo abierto antes, nada de lo suyo vale aquí.
        entidades.olvidarTodo();
        pendientes.clear();
        Huespedes.olvidar();
        Presencia.olvidar();
        senales.clear();
        Correo.olvidar();
        Mapas.olvidar();
        Mesas.olvidar();
        JugadorRust.olvidar();
        JugadorRust.deMentira(nivel);
    }

    // ---- Entrar y salir ----

    /** Para entrar sin decir cómo va el azar: sigue donde estaba. */
    static final long SIN_AZAR = -1;
    static Entidades entidades() { return entidades; }
    static JugadorRust jugador() { return jugador; }
    static byte[] item(ItemStack s) { return entidades.item(s); }
    /** El jugador de esta entrada, si lo hay: dónde está ya se sabe. */
    static JugadorRust actua;
    /** Si se está probando un bloque que no es el de verdad, su entidad. */
    static BlockEntity sustituto;

    static int entrar(int p, long h, long azar) {
        int antes = permiso;
        if (!Testigo.puro) { permiso = p; dentro++; }
        if (h != hora) nivel.empezarTick(hora = h);
        // Lo que quedó esperando pasó antes que esto: se entrega primero, y no se mezcla con lo que haga esta entrada.
        if (dentro == 1 && p == TODO) for (Runnable r; (r = pendientes.poll()) != null; ) r.run();
        azar(azar);
        return antes;
    }

    /** Terminó lo que se pidió: las criaturas prestadas se van, y si no queda nadie más adentro se entrega todo. */
    static void cerrarEntrada() {
        if (dentro > 1) return;
        Huespedes.despedir();
        entregar();
    }

    static long salir(int antes, int resultado) {
        long r = (long) resultado << 48 | azar();
        if (Testigo.puro) return r;
        if (dentro == 1 && anotando) { Testigo.despues(nivel, entidades, quien, r); anotando = false; }
        if (dentro == 1) Huespedes.despedir(); // lo que cambió queda pendiente si aquí no se podía
        permiso = antes;
        dentro--;
        if (dentro == 0) { actua = null; entidades.terminar(); }
        return r;
    }

    /** Con el permiso completo, entrega lo que quedó esperando. Devuelve si había algo. */
    private static void entregar() {
        if (Testigo.puro) return;
        for (Runnable r; (r = pendientes.poll()) != null; ) r.run();
        entidades.guardar();
    }

    /** ¿Quedó algo por hacer? */
    public static boolean pendiente() { return !pendientes.isEmpty() || entidades.hayCambios(); }

    /** Horizon la llama cuando hay algo pendiente y ya se puede hacer. */
    public static long vaciar(long hora, long azar) {
        int antes = entrar(TODO, hora, azar);
        try { entregar(); } finally { azar = salir(antes, 0); }
        return azar;
    }

    private static final int BITS = 48;
    private static final long MASCARA = (1L << BITS) - 1, GIRO = 0x5DEECE66DL; // setSeed() mezcla la semilla con este número
    private static AtomicLong semilla;

    static void azar(long estado) { if (estado >= 0) nivel.getRandom().setSeed(estado ^ GIRO); }

    static long azar() {
        if (semilla == null) semilla = Interno.leer(LegacyRandomSource.class, "seed", nivel.getRandom());
        return semilla.get() & MASCARA;
    }

    /** El bloque con ese número, que es el de Minecraft. */
    private static BlockState estado(int n) { return Block.stateById(n); }

    /** Pone la semilla de los dados que un mod saque por su cuenta. Lo llena quien quiera poder repetir la partida. */
    public static java.util.function.LongConsumer dado = semilla -> { };
    private static boolean anotando;
    private static JugadorRust quien; // el jugador de esta entrada, si lo hay

    /** Para el árbitro: qué se va a hacer, con los mismos números que mandó Horizon. */
    static void anotar(JugadorRust j, long azar, String que, int x, int y, int z, Object... resto) {
        if (j != null && (Testigo.puro || Testigo.anota())) j.getRandom().setSeed(hora); // el azar del jugador es suyo, y hay que poder repetirlo
        // Un mod puede sacar su propio dado, que en Minecraft arranca con lo que diga el reloj. Para poder repetirlo, aquí arranca igual en los dos lados.
        if (Testigo.puro || dentro == 1 && Testigo.anota()) dado.accept(azar * 31 + hora);
        if (j != null || Testigo.puro) actua = j;
        if (dentro != 1 || !Testigo.anota()) return;
        StringBuilder sb = new StringBuilder(que);
        for (Object o : resto) sb.append(' ').append(o);
        anotando = true;
        quien = j;
        Testigo.antes(nivel, entidades, new BlockPos(x, y, z), sb.toString(), j, hora, azar);
    }

    /** Para el árbitro: qué se contestó, cuando la respuesta no es un simple número. */
    static void contestar(String que) { if (Testigo.puro || dentro == 1 && anotando) Testigo.contesto(que); }

    /** El árbitro vuelve a hacer lo que quedó anotado. t: "entra hora azar x y z orden...". */
    static long repetir(String[] t, long h, long azar) {
        int x = Integer.parseInt(t[3]), y = Integer.parseInt(t[4]), z = Integer.parseInt(t[5]);
        int[] n = new int[t.length];
        for (int i = 7; i < t.length; i++) try { n[i] = Integer.parseInt(t[i]); } catch (NumberFormatException no) { n[i] = Boolean.parseBoolean(t[i]) ? 1 : 0; }
        return switch (t[6]) {
            case "ticAzaroso" -> ticAzaroso(x, y, z, n[7], h, azar);
            case "tic" -> tic(x, y, z, n[7], h, azar);
            case "vecino" -> vecino(x, y, z, n[7], n[8], n[9] == 1, h, azar);
            case "alPoner" -> alPoner(x, y, z, n[7], n[8], n[9] == 1, h, azar);
            case "forma" -> (long) forma(x, y, z, n[7], n[8], n[9], h) << 48;
            case "huesos" -> huesos(x, y, z, n[7], h, azar);
            case "colocado" -> colocado(x, y, z, n[7], n[8] == 1, t[9].equals("-") ? null : java.util.HexFormat.of().parseHex(t[9]), h, azar);
            case "usar" -> usar(n[7], x, y, z, n[8], n[9], Double.parseDouble(t[10]), Double.parseDouble(t[11]), Double.parseDouble(t[12]), n[13] == 1, n[14] == 1, h, azar);
            case "cerrar" -> cerrar(x, y, z, h, azar);
            case "romper" -> romper(x, y, z, n[7], n[8] == 1, h, azar);
            case "terminar" -> terminar(t[7].equals("-") ? null : java.util.HexFormat.of().parseHex(t[7]), n[8] == 1, h, azar);
            case "alComer" -> alComer(java.util.HexFormat.of().parseHex(t[7]), h, azar);
            case "ticEntidad" -> ticEntidad(x, y, z, n[7], h, azar);
            default -> Toques.repetir(t, x, y, z, n, h, azar);
        };
    }

    static JugadorRust jugadorAnotado(String s) {
        String[] t = s.split(" ");
        jugador = JugadorRust.de(nivel, UUID.fromString(t[0]));
        jugador.permiso = Integer.parseInt(t[18]);
        jugador.estar(Double.parseDouble(t[1]), Double.parseDouble(t[2]), Double.parseDouble(t[3]), Float.parseFloat(t[4]), Float.parseFloat(t[5]), t[6].equals("1"), t[7],
                Integer.parseInt(t[8]), Integer.parseInt(t[9]), Float.parseFloat(t[10]), Float.parseFloat(t[11]), Float.parseFloat(t[12]));
        if (!t[13].equals("-")) for (String e : t[13].split(";")) {
            String[] p = e.split(",");
            efecto(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Boolean.parseBoolean(p[3]), Boolean.parseBoolean(p[4]), Boolean.parseBoolean(p[5]));
        }
        experiencia(Integer.parseInt(t[14]), Float.parseFloat(t[15]), Integer.parseInt(t[16]));
        if (!t[17].equals("-")) for (String e : t[17].split(";")) espera(e.substring(0, e.indexOf(',')), Integer.parseInt(e.substring(e.indexOf(',') + 1)));
        return jugador;
    }

    // ---- Lo que Horizon le pide a un bloque ----

    public static long ticAzaroso(int x, int y, int z, int estado, long hora, long azar) {
        int antes = entrar(ESCRIBIR, hora, azar);
        anotar(null, azar, "ticAzaroso", x, y, z, estado);
        try { estado(estado).randomTick(nivel, new BlockPos(x, y, z), nivel.getRandom()); } finally { azar = salir(antes, 0); }
        return azar;
    }

    public static long tic(int x, int y, int z, int estado, long hora, long azar) {
        int antes = entrar(ESCRIBIR, hora, azar);
        anotar(null, azar, "tic", x, y, z, estado);
        try { estado(estado).tick(nivel, new BlockPos(x, y, z), nivel.getRandom()); } finally { azar = salir(antes, 0); }
        return azar;
    }

    public static long vecino(int x, int y, int z, int estado, int cual, boolean movido, long hora, long azar) {
        int antes = entrar(ESCRIBIR, hora, azar);
        anotar(null, azar, "vecino", x, y, z, estado, cual, movido);
        try { estado(estado).handleNeighborChanged(nivel, new BlockPos(x, y, z), estado(cual).getBlock(), null, movido); } finally { azar = salir(antes, 0); }
        return azar;
    }

    public static long alPoner(int x, int y, int z, int estado, int viejo, boolean movido, long hora, long azar) {
        int antes = entrar(ESCRIBIR, hora, azar);
        anotar(null, azar, "alPoner", x, y, z, estado, viejo, movido);
        try { estado(estado).onPlace(nivel, new BlockPos(x, y, z), estado(viejo), movido); } finally { azar = salir(antes, 0); }
        return azar;
    }

    /** Cambió el bloque de un lado: en qué se convierte este. */
    public static int forma(int x, int y, int z, int estado, int lado, int vecino, long hora) {
        int antes = entrar(PROGRAMAR, hora, -1);
        try {
            BlockPos p = new BlockPos(x, y, z);
            Direction d = Direction.from3DDataValue(lado);
            return Block.getId(estado(estado).updateShape(nivel, nivel, p, d, p.relative(d), estado(vecino), nivel.getRandom()));
        } finally { salir(antes, 0); }
    }

    public static boolean sobrevive(int x, int y, int z, int estado, long hora) {
        int antes = entrar(LEER, hora, -1);
        try { return estado(estado).canSurvive(nivel, new BlockPos(x, y, z)); } finally { salir(antes, 0); }
    }

    public static boolean aceptaHuesos(int x, int y, int z, int estado, long hora) {
        int antes = entrar(LEER, hora, -1);
        try { return estado(estado).getBlock() instanceof BonemealableBlock b && b.isValidBonemealTarget(nivel, new BlockPos(x, y, z), estado(estado), BonemealSource.INTERACTION); }
        finally { salir(antes, 0); }
    }

    /** 1 si esta vez el polvo de huesos hace efecto. */
    public static long hacenEfectoHuesos(int x, int y, int z, int estado, long hora, long azar) {
        int antes = entrar(LEER, hora, azar);
        boolean si = false;
        try { si = ((BonemealableBlock) estado(estado).getBlock()).isBonemealSuccess(nivel, nivel.getRandom(), new BlockPos(x, y, z), estado(estado), BonemealSource.INTERACTION); }
        finally { azar = salir(antes, si ? 1 : 0); }
        return azar;
    }

    public static long huesos(int x, int y, int z, int estado, long hora, long azar) {
        int antes = entrar(ESCRIBIR, hora, azar);
        anotar(null, azar, "huesos", x, y, z, estado);
        try { ((BonemealableBlock) estado(estado).getBlock()).performBonemeal(nivel, nivel.getRandom(), new BlockPos(x, y, z), estado(estado), BonemealSource.INTERACTION); }
        finally { azar = salir(antes, 0); }
        return azar;
    }

    /** Qué estado toma al colocarlo, o -1 si no se puede. El jugador puede faltar: también coloca un dispensador. */
    public static int colocar(int bloque, int x, int y, int z, int cara, double hx, double hy, double hz, boolean adentro,
                              float giro, float inclinacion, boolean agachado, boolean reemplaza, long hora) {
        int antes = entrar(LEER, hora, -1);
        try {
            JugadorRust j = JugadorRust.deMentira(nivel);
            j.mirar(hx, hy, hz, giro, inclinacion, agachado);
            Direction d = Direction.from3DDataValue(cara);
            BlockPos p = new BlockPos(x, y, z);
            Block b = estado(bloque).getBlock();
            // Minecraft calcula el lugar a partir del bloque que se tocó, y aquí ya se sabe.
            var c = new BlockPlaceContext(nivel, j, InteractionHand.MAIN_HAND, new ItemStack(b), new BlockHitResult(new Vec3(hx, hy, hz), d, reemplaza ? p : p.relative(d.getOpposite()), adentro)) {
                @Override public BlockPos getClickedPos() { return p; }
                @Override public boolean replacingClickedOnBlock() { return reemplaza; }
            };
            BlockState s = b.getStateForPlacement(c);
            return s == null ? -1 : Block.getId(s);
        } finally { salir(antes, 0); }
    }

    /** Ya está puesto. "Quien" es el jugador actual, si lo hay. */
    public static long colocado(int x, int y, int z, int estado, boolean conJugador, byte[] item, long hora, long azar) {
        int antes = entrar(TODO, hora, azar);
        anotar(conJugador ? jugador : null, azar, "colocado", x, y, z, estado, conJugador, item == null ? "-" : java.util.HexFormat.of().formatHex(item));
        try {
            BlockPos p = new BlockPos(x, y, z);
            ItemStack s = entidades.item(item);
            BlockEntity e = nivel.getBlockEntity(p);
            if (e != null && !s.isEmpty()) { e.applyComponentsFromItemStack(s); e.setChanged(); }
            estado(estado).getBlock().setPlacedBy(nivel, p, estado(estado), conJugador ? jugador : null, s);
            cerrarEntrada();
        } finally { azar = salir(antes, 0); }
        return azar;
    }

    // ---- El jugador ----

    /** Quién va a usar algo, y cómo está. Hay que llamarla antes de usar(). */
    public static void jugador(long a, long b, double x, double y, double z, float giro, float inclinacion, boolean agachado,
                               String modo, int ranura, int comida, float saturacion, float cansancio, float vida, int permiso) {
        jugador = JugadorRust.de(nivel, new UUID(a, b));
        jugador.permiso = permiso;
        jugador.estar(x, y, z, giro, inclinacion, agachado, modo, ranura, comida, saturacion, cansancio, vida);
    }

    /** Lo que tiene en una casilla. Solo se dice cuando cambia. */
    public static void casilla(int cual, byte[] item) { jugador.recibir(cual, entidades.item(item)); }

    /** Un efecto que ya tiene, como veneno o prisa. */
    public static void efecto(String cual, int dura, int fuerza, boolean ambiente, boolean seVe, boolean icono) {
        BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(cual)).ifPresent(e -> jugador.tenia(new MobEffectInstance(e, dura, fuerza, ambiente, seVe, icono)));
    }

    /** La experiencia que tiene: el nivel, cuánto lleva del siguiente (de 0 a 1) y los puntos de toda la partida. */
    public static void experiencia(int nivel, float avance, int total) { jugador.sabe(nivel, avance, total); }

    /** Un objeto que todavía no puede volver a usar, y cuántos tics le faltan. */
    public static void espera(String grupo, int tics) { jugador.descansa(grupo, tics); }

    static final int CON_OBJETO = 0, SIN_OBJETO = 1, OBJETO_EN_BLOQUE = 2, OBJETO = 3, EVENTO = 4, EVENTO_OBJETO = 5, PONER_OTRO = 6;

    /** El jugador usa el bloque, o el objeto que tiene en la mano. El resultado viene en los bits 48 en adelante. */
    public static long usar(int que, int x, int y, int z, int estado, int cara, double hx, double hy, double hz, boolean adentro, boolean otraMano, long hora, long azar) {
        int antes = entrar(TODO, hora, azar);
        int r = 0;
        // Si lo usa en el aire no hay bloque: lo que importa es lo que rodea al jugador, como una fogata para la sartén.
        BlockPos c = que == OBJETO || que == EVENTO_OBJETO ? jugador.blockPosition() : new BlockPos(x, y, z);
        anotar(jugador, azar, "usar", c.getX(), c.getY(), c.getZ(), que, estado, cara, hx, hy, hz, adentro, otraMano);
        try {
            InteractionHand mano = otraMano ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack s = jugador.getItemInHand(mano);
            var donde = new BlockHitResult(new Vec3(hx, hy, hz), Direction.from3DDataValue(cara), new BlockPos(x, y, z), adentro);
            InteractionResult i = probar(nivel, jugador, que, estado(estado), s, mano, donde);
            if (que <= SIN_OBJETO && i instanceof InteractionResult.Success ok && ok.heldItemTransformedTo() != null) jugador.setItemInHand(mano, ok.heldItemTransformedTo());
            r = jugador.quiereAbrir() ? ABRIR : jugador.quiereEscribir() ? EDITAR : jugador.empezoAUsar() ? EMPEZAR : numero(i);
            if (r == ABRIR) jugador.mira = new BlockPos(x, y, z);
            jugador.entregar(entidades);
            cerrarEntrada();
        } finally { azar = salir(antes, r); }
        return azar;
    }

    /** El jugador cerró la pantalla de este bloque. */
    public static long cerrar(int x, int y, int z, long hora, long azar) {
        int antes = entrar(TODO, hora, azar);
        anotar(jugador, azar, "cerrar", x, y, z);
        try {
            jugador.cerrar();
            jugador.entregar(entidades);
            cerrarEntrada();
        } finally { azar = salir(antes, 0); }
        return azar;
    }

    /** El uso, como lo reparte Minecraft. También lo llama Prediccion, con el mundo del cliente. */
    static InteractionResult probar(Level n, Player j, int que, BlockState b, ItemStack s, InteractionHand mano, BlockHitResult donde) {
        return switch (que) {
            case CON_OBJETO -> b.useItemOn(s, n, j, mano, donde);
            case SIN_OBJETO -> b.useWithoutItem(n, j, donde);
            case PONER_OTRO -> Toques.usoCambiado(s.getItem()) || Toques.poneOtro(j, s, mano, donde) ? s.useOn(new net.minecraft.world.item.context.UseOnContext(j, mano, donde)) : InteractionResult.PASS;
            case OBJETO_EN_BLOQUE -> s.useOn(new net.minecraft.world.item.context.UseOnContext(j, mano, donde));
            case EVENTO -> j instanceof JugadorRust s1 ? Comienzo.de(() -> s1.gameMode.useItemOn(s1, n, s, mano, donde)) : Eventos.<InteractionResult>disparar(Eventos.BLOQUE, InteractionResult.PASS, j, n, mano, donde);
            case EVENTO_OBJETO -> j instanceof JugadorRust s1 ? Toques.antesDeUsar(s1, n, s, mano) : Eventos.<InteractionResult>disparar(Eventos.OBJETO, InteractionResult.PASS, j, n, mano);
            default -> ((JugadorRust) j).gameMode.useItem((JugadorRust) j, n, s, mano);
        };
    }

    /**
     * Terminó de comer o de beber. Horizon ya hizo lo que hace Minecraft (el hambre, los efectos,
     * gastar uno). Se corre lo de Minecraft y lo del mod por separado, y solo se entrega la
     * diferencia: el tazón que devuelve, un efecto más, algo de vida.
     */
    public static long terminar(byte[] item, boolean otraMano, long hora, long azar) {
        int antes = entrar(TODO, hora, azar);
        anotar(jugador, azar, "terminar", 0, 0, 0, java.util.HexFormat.of().formatHex(item), otraMano);
        try {
            int ranura = otraMano ? 40 : jugador.getInventory().getSelectedSlot();
            long suerte = azar();
            callado = true; // el ruido de comer ya lo hizo Horizon
            byte[] queda;
            try { queda = entidades.item(jugador.diferencia(entidades.item(item), ranura)); } finally { callado = false; }
            azar(suerte);
            if (!Testigo.puro) Salidas.queda(queda);
            jugador.entregar(entidades);
            cerrarEntrada();
        } finally { azar = salir(antes, 0); }
        return azar;
    }

    /** Un efecto propio de una comida del mod (on_consume_effects), con los datos que trae el objeto. */
    public static long alComer(byte[] datos, long hora, long azar) {
        int antes = entrar(TODO, hora, azar);
        anotar(jugador, azar, "alComer", 0, 0, 0, java.util.HexFormat.of().formatHex(datos));
        boolean hizo = false;
        try {
            hizo = ConsumeEffect.CODEC.parse(nivel.registryAccess().createSerializationContext(NbtOps.INSTANCE), Entidades.leer(datos)).getOrThrow()
                    .apply(nivel, jugador.getMainHandItem(), jugador);
            jugador.entregar(entidades);
            cerrarEntrada();
        } finally { azar = salir(antes, hizo ? 1 : 0); }
        return azar;
    }

    /** Que Horizon siga con lo suyo y abra la pantalla del bloque. */
    static final int ABRIR = 6;
    /** Que Horizon ponga a correr el reloj: lo usa poco a poco. */
    static final int EMPEZAR = 7;
    /** Que Horizon siga con lo suyo y abra el editor del cartel. */
    static final int EDITAR = 8;

    /** En el orden de InteractionResult en Rust: Pass, Success, SuccessServer, Consume, Fail, TryWithEmptyHand. */
    static int numero(InteractionResult r) {
        if (r instanceof InteractionResult.Success s) return switch (s.swingSource()) { case PREDICTED -> 1; case SERVER_ONLY -> 2; case NONE -> 3; };
        if (r instanceof InteractionResult.Fail) return 4;
        return r instanceof InteractionResult.TryEmptyHandInteraction ? 5 : 0;
    }

    /**
     * El jugador rompe el bloque. Son los pasos de ServerPlayerGameMode.destroyBlock
     * que tocan al bloque; los de antes (si puede romperlo) ya los hizo Horizon.
     */
    public static long romper(int x, int y, int z, int estado, boolean cosecha, long hora, long azar) {
        int antes = entrar(TODO, hora, azar);
        boolean rota = false;
        anotar(jugador, azar, "romper", x, y, z, estado, cosecha);
        try {
            BlockPos p = new BlockPos(x, y, z);
            BlockEntity e = nivel.getBlockEntity(p);
            BlockState s = estado(estado);
            s = s.getBlock().playerWillDestroy(nivel, p, s, jugador);
            rota = nivel.removeBlock(p, false);
            if (rota) s.getBlock().destroy(nivel, p, s);
            if (rota) Eventos.disparar(Eventos.ROTO, null, nivel, jugador, p, s, e);
            if (rota && !jugador.preventsBlockDrops()) {
                ItemStack mano = jugador.getMainHandItem(), con = mano.copy();
                mano.mineBlock(nivel, s, p, jugador); // gasta la herramienta
                if (cosecha) s.getBlock().playerDestroy(nivel, jugador, p, s, e, con);
            }
            jugador.entregar(entidades);
            cerrarEntrada();
        } finally { azar = salir(antes, rota ? 1 : 0); }
        return azar;
    }

    // ---- Los bloques que guardan algo ----

    /** El turno de la entidad de bloque. 1 si cambiaron sus datos. */
    public static long ticEntidad(int x, int y, int z, int estado, long hora, long azar) {
        int antes = entrar(TODO, hora, azar);
        anotar(null, azar, "ticEntidad", x, y, z, estado);
        try {
            BlockPos p = new BlockPos(x, y, z);
            BlockEntity e = nivel.getBlockEntity(p);
            if (e != null) {
                avanzar(e, p, estado(estado));
                // Lo que avanza sin avisar (cuánto lleva cocinado) también se guarda, pero no en cada tick.
                if (!Testigo.puro && !e.isRemoved()) entidades.despuesDelTic(e, hora);
            }
            cerrarEntrada();
        } finally { azar = salir(antes, 0); }
        return azar;
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity> void avanzar(T e, BlockPos p, BlockState s) {
        BlockEntityTicker<T> t = s.getTicker(nivel, (BlockEntityType<T>) e.getType());
        if (t != null) t.tick(nivel, p, s, e);
    }

    /** El bloque se va: suelta lo que tenía dentro. */
    public static long antesDeQuitar(int x, int y, int z, int estado, long hora, long azar) {
        int antes = entrar(LEER, hora, azar);
        try {
            BlockPos p = new BlockPos(x, y, z);
            BlockEntity e = entidades.en(p, estado(estado));
            if (e != null) { e.preRemoveSideEffects(p, estado(estado)); entidades.olvidar(p); }
        } finally { azar = salir(antes, 0); }
        return azar;
    }

    // ---- Lo que el bloque le hace al mundo (llega desde NivelServidor) ----

    /** Hace algo que necesita todos los permisos, ahora o apenas se pueda. */
    static void todo(Runnable r) { if (permiso == TODO) r.run(); else pendientes.add(r); }

    static boolean poner(BlockPos p, BlockState s, int banderas) {
        if (permiso < ESCRIBIR) { BlockPos q = p.immutable(); pendientes.add(() -> poner(q, s, banderas)); return true; }
        long r = Salidas.poner(p.getX(), p.getY(), p.getZ(), Block.getId(s), banderas, azar());
        azar(r & MASCARA);
        return r >>> BITS != 0;
    }

    static BlockEntity entidad(BlockPos p) { return sustituto != null && sustituto.getBlockPos().equals(p) ? sustituto : entidades.en(p, nivel.getBlockState(p)); }
    static void ponerEntidad(BlockEntity e) { entidades.poner(e); }
    static void quitarEntidad(BlockPos p) { entidades.olvidar(p); BlockPos q = p.immutable(); todo(() -> Salidas.quitarEntidad(q.getX(), q.getY(), q.getZ())); }
    static void cambioEntidad(BlockPos p) { entidades.cambio(p); }
    static void cambioQueSeVe(BlockPos p) { entidades.cambioQueSeVe(p); }

    static void programar(BlockPos p, Block b, String liquido, int demora) {
        Testigo.programar(p, b, liquido, demora);
        if (Testigo.puro) return;
        int x = p.getX(), y = p.getY(), z = p.getZ(), estado = b == null ? 0 : Block.getId(b.defaultBlockState());
        if (permiso >= PROGRAMAR) Salidas.programar(x, y, z, estado, liquido, demora);
        else pendientes.add(() -> Salidas.programar(x, y, z, estado, liquido, demora));
    }

    static byte[] pedacitos(ParticleOptions t) { return t instanceof ItemParticleOption i ? entidades.item(i.getItem().create()) : null; }

    static void avisarVecinos(BlockPos p, Block b) { Salidas.avisarVecinos(p.getX(), p.getY(), p.getZ(), Block.getId(b.defaultBlockState())); }

    /** La última señal que se le contó a Horizon de cada bloque: guardar algo no siempre la cambia. */
    private static final Map<BlockPos, Integer> senales = new HashMap<>();
    static void avisarComparadores(BlockPos p) {
        if (sustituto != null) return;
        BlockState s = nivel.getBlockState(p);
        if (!s.hasAnalogOutputSignal()) return;
        int ahora = s.getAnalogOutputSignal(nivel, p, net.minecraft.core.Direction.NORTH);
        Integer antes = senales.put(p.immutable(), ahora);
        if (antes == null || antes != ahora) { BlockPos q = p.immutable(); todo(() -> Salidas.avisarComparadores(q.getX(), q.getY(), q.getZ(), Block.getId(s))); }
    }

    static void eventoBloque(BlockPos p, Block b, int uno, int dos) {
        int x = p.getX(), y = p.getY(), z = p.getZ();
        todo(() -> Salidas.eventoBloque(x, y, z, Block.getId(b.defaultBlockState()), uno, dos));
    }

    /** Una criatura nueva. Las cosas en el suelo y la experiencia las crea Rust; lo demás todavía no se puede. */
    static boolean nacer(Entity e) {
        Vec3 v = e.getDeltaMovement();
        double x = e.getX(), y = e.getY(), z = e.getZ();
        if (e instanceof ItemEntity i) {
            if (i.getItem().isEmpty()) return false;
            byte[] item = entidades.item(i.getItem());
            int espera = Interno.<Integer>leer(ItemEntity.class, "pickupDelay", i);
            Testigo.soltar(item, x, y, z, v.x, v.y, v.z, espera);
            if (!Testigo.puro) todo(() -> Salidas.soltar(item, x, y, z, v.x, v.y, v.z, espera));
            return true;
        }
        if (e instanceof ThrowableItemProjectile p && p.getOwner() instanceof JugadorRust) {
            Testigo.lanzar(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(), entidades.item(p.getItem()), v.x, v.y, v.z);
            return true;
        }
        if (e instanceof ExperienceOrb o) { int n = o.getValue(); Testigo.experiencia(x, y, z, n); if (!Testigo.puro) todo(() -> Salidas.experiencia(x, y, z, n)); return true; }
        // Lo demás (una flecha, una cría) nace en Horizon con los datos que ya trae.
        String cual = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        if (e instanceof net.minecraft.world.entity.player.Player || !e.getType().canSerialize()) { avisar("un mod quiso crear " + cual + ", y eso todavía no se puede"); return false; }
        var c = Huespedes.guardar(e);
        byte[] datos = Entidades.escribir(c);
        c.remove("UUID"); // es otro cada vez
        Testigo.nace(cual, x, y, z, Entidades.escribir(c));
        if (!Testigo.puro) todo(() -> { if (!Salidas.nacer(cual, x, y, z, datos)) avisar("Horizon no pudo crear " + cual); });
        return true;
    }

    /** Lo dice una sola vez. */
    static void avisar(String que) { if (avisados.add(que)) System.err.println("[rush] " + que); }

    // ---- Qué sabe hacer cada bloque ----

    private static final Object[][] DE_BLOQUE = { // en el orden de los bits de bloques.rs
            {"useItemOn"}, {"useWithoutItem"}, {"randomTick"}, {"tick"}, {"neighborChanged"}, {"updateShape"}, {"canSurvive"},
            {"onPlace"}, {"getStateForPlacement"}, {"setPlacedBy"}, {"playerWillDestroy", "playerDestroy", "destroy"}, {"getDrops"}};
    private static final int DESDE = 17; // los bits 12 a 16 no son de un método: ver ganchos()
    private static final String[] MAS_DE_BLOQUE = {"hasAnalogOutputSignal", "stepOn", "fallOn", "entityInside", "getCloneItemStack"};
    private static final String[][] DE_OBJETO = {{"useOn"}, {"use"}, {"finishUsingItem"}, {"getUseDuration"}, {"onUseTick"}, {"releaseUsing"}, {"isBarVisible", "getBarWidth", "getBarColor"},
            {"appendHoverText"}, {"getTooltipImage"}, {"interactLivingEntity"}, {"hurtEnemy", "postHurtEnemy"}};

    /** ¿Alguna clase, de la suya hacia arriba, cambia ese método antes de llegar a las de Minecraft que no hacen nada? */
    static boolean cambia(Class<?> c, String metodo) {
        for (; c != null && c != Block.class && c != BlockBehaviour.class && c != Item.class; c = c.getSuperclass())
            for (var m : c.getDeclaredMethods()) if (m.getName().equals(metodo) && !m.isSynthetic()) return !loHaceHorizon(c, metodo);
        return false;
    }

    /** Escribir en un cartel pide una pantalla, y esa la tiene Horizon, que también lo tiñe y lo encera. Java solo entra si un mod cambió esa parte. */
    private static boolean loHaceHorizon(Class<?> c, String metodo) {
        return SignBlock.class.isAssignableFrom(c) && c.getName().startsWith("net.minecraft.") && DEL_CARTEL.contains(metodo);
    }
    private static final Set<String> DEL_CARTEL = Set.of("useItemOn", "useWithoutItem", "setPlacedBy");

    /** El lado del cliente (java-cliente) es otra pieza, y las primeras fases no lo traen: sin él, ningún bloque tiene turno ahí. */
    private static final java.lang.reflect.Method TURNO_DE_CLIENTE = turnoDeCliente();
    private static java.lang.reflect.Method turnoDeCliente() {
        try { return Class.forName("horizon.juego.Vista").getDeclaredMethod("tieneTurno", Block.class); }
        catch (ReflectiveOperationException e) { return null; }
    }
    private static boolean turnoDeCliente(Block b) {
        try { return TURNO_DE_CLIENTE != null && (boolean) TURNO_DE_CLIENTE.invoke(null, b); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** Los bloques de Minecraft que tienen turnos: al fuego, a las hojas o al agua un mod les puede programar uno. Se pregunta al compilar. */
    public static String conTurno() {
        return BuiltInRegistries.BLOCK.entrySet().stream().filter(e -> e.getKey().identifier().getNamespace().equals("minecraft"))
                .filter(e -> e.getValue() instanceof LiquidBlock || cambia(e.getValue().getClass(), "tick"))
                .map(e -> "turno|" + e.getKey().identifier()).sorted().collect(Collectors.joining("\n"));
    }

    /** Lo que un mod pudo cambiar en un bloque de Minecraft y sabemos pasar por Java, en el orden de los bits. */
    private static final String[][] DE_SIEMPRE = java.util.stream.Stream.concat(Arrays.stream(DE_BLOQUE).map(v -> Arrays.copyOf(v, v.length, String[].class)),
            java.util.stream.Stream.<String[]>of(new String[]{"isValidBonemealTarget", "isBonemealSuccess", "performBonemeal"})).toArray(String[][]::new);
    private static final int ADENTRO = 23; // un mod metió algo en entityInside: ver Toques.anula
    private static final int ROMPE_JAVA = 1 << 22, AL_ROMPER = 1 << 10 | 1 << 11;
    private static final Map<Class<?>, Map<Integer, String>> CAMBIADOS = new HashMap<>();

    /** Qué cambiaron los mods en un bloque de Minecraft: el bit de cada cosa y quién la cambió. Lo que está en Block es de todos los bloques, y no cuenta. */
    private static Map<Integer, String> cambiado(Block b) {
        return CAMBIADOS.computeIfAbsent(b.getClass(), k -> {
            var r = new TreeMap<Integer, String>();
            var clases = new ArrayList<String>();
            for (Class<?> c = k; c != null && c != Block.class && c != BlockBehaviour.class; c = c.getSuperclass()) clases.add(c.getName());
            // Los que guardan algo adentro, y dormir: eso lo tiene Horizon, y Java los vería vacíos.
            if (b instanceof EntityBlock || b instanceof net.minecraft.world.level.block.AbstractBedBlock) return r;
            if (clases.stream().allMatch(c -> Injertos.cambiados(c).isEmpty())) return r;
            for (int i = 0; i < DE_SIEMPRE.length; i++) for (String m : DE_SIEMPRE[i]) {
                String por = cambia(k, m) ? Injertos.porDentro(clases, m) : null;
                if (por != null) r.putIfAbsent(i, por);
            }
            for (String c : clases) if (Injertos.hay(c, "entityInside")) r.put(ADENTRO, "entityInside por " + Injertos.cambiados(c).get("entityInside"));
            return r;
        });
    }

    /** Con qué hiere ese bloque a quien está adentro, si un mod cambió esa parte: "minecraft:sweet_berry_bush". */
    static List<String> hiere(Block b) {
        List<String> r = new ArrayList<>();
        if (!cambiado(b).containsKey(ADENTRO)) return r;
        for (Class<?> c = b.getClass(); c != Block.class && c != BlockBehaviour.class; c = c.getSuperclass())
            for (String m : Injertos.llamaA(c.getName(), "entityInside", "net.minecraft.world.damagesource.DamageSources")) try {
                r.add(((net.minecraft.world.damagesource.DamageSource) net.minecraft.world.damagesource.DamageSources.class.getMethod(m).invoke(nivel.damageSources())).typeHolder().getRegisteredName());
            } catch (ReflectiveOperationException x) { /* pide a alguien: no es el daño de un bloque */ }
        return r;
    }

    /** Los bloques de Minecraft que un mod cambió por dentro, como "siempre|minecraft:wheat". Se pregunta al compilar. */
    public static String cambiados() {
        StringBuilder sb = new StringBuilder();
        for (Block b : BuiltInRegistries.BLOCK) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(b);
            if (!id.getNamespace().equals("minecraft") || cambiado(b).isEmpty()) continue;
            sb.append("siempre|").append(id).append('\n');
            System.err.println("[rush] " + id + " pasa por Java: " + new TreeSet<>(cambiado(b).values()));
        }
        return sb.toString();
    }

    /** Un bit por cada cosa que este bloque hace a su manera. A lo demás ni se le pregunta. */
    public static int ganchos(String id) {
        Identifier i = Identifier.parse(id);
        if (!BuiltInRegistries.BLOCK.containsKey(i)) return 0;
        Block b = BuiltInRegistries.BLOCK.getValue(i);
        int bits = 0;
        if (i.getNamespace().equals("minecraft")) { // de los de siempre, solo lo que un mod cambió
            for (int k : cambiado(b).keySet()) bits |= 1 << k;
            return (bits & AL_ROMPER) != 0 ? bits | ROMPE_JAVA : bits;
        }
        Testigo.nuestro(id);
        bits |= ROMPE_JAVA;
        for (int k = 0; k < DE_BLOQUE.length; k++) for (Object m : DE_BLOQUE[k]) if (cambia(b.getClass(), (String) m)) bits |= 1 << k;
        for (int k = 0; k < MAS_DE_BLOQUE.length; k++) if (cambia(b.getClass(), MAS_DE_BLOQUE[k])) bits |= 1 << DESDE + k;
        if (b instanceof BonemealableBlock) bits |= 1 << 12;
        if (cambia(b.getClass(), "animateTick")) bits |= 1 << 15;
        if (b instanceof EntityBlock) {
            // Los datos de un cartel son los de siempre: los pone Horizon.
            if (!(b instanceof SignBlock)) bits |= 1 << 13;
            if (turnoDeCliente(b)) bits |= 1 << 16;
            for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                BlockEntity x = Entidades.nueva(BlockPos.ZERO, s);
                if (x != null && s.getTicker(nivel, x.getType()) != null) { bits |= 1 << 14; break; }
            }
        }
        return bits;
    }

    public static int ganchosObjeto(String id) {
        Identifier i = Identifier.parse(id);
        if (!BuiltInRegistries.ITEM.containsKey(i)) return 0;
        Item o = BuiltInRegistries.ITEM.getValue(i);
        int bits = 0;
        for (int k = 0; k < DE_OBJETO.length; k++) for (String m : DE_OBJETO[k]) if (cambia(o.getClass(), m)) bits |= 1 << k;
        // La barrita y el dibujo del globo los puede cambiar un mod en todos los objetos a la vez.
        if (Injertos.hay(Injertos.PILA, "isBarVisible") || Injertos.hay(Item.class.getName(), "isBarVisible")) bits |= 1 << 6;
        if (Injertos.hay(Injertos.PILA, "getTooltipImage")) bits |= 1 << 8;
        // Igual al terminar de comer o beber: un mod puede haberlo cambiado en la pila, para cualquier objeto.
        if (System.getenv("RUSH_SIN_ENCANTOS") == null && Injertos.hay(Injertos.PILA, "finishUsingItem")) bits |= 1 << 2;
        if (Injertos.hay(Injertos.JUGADOR, "itemAttackInteraction")) bits |= 1 << 10; // después de cada golpe, con lo que sea
        if ((bits & 1) != 0) bits |= 1 << DE_OBJETO.length; // tiene su propio uso, lo haga Java o lo haga Horizon
        // Un objeto que solo sirve para colocar su bloque lo coloca Horizon.
        return o instanceof net.minecraft.world.item.BlockItem b && !cambiaDeVerdad(o.getClass(), b.getBlock()) && !poneOtro(i, b) ? bits & ~1 : bits;
    }

    /** Un mod puede hacer que la mesa de trabajo de siempre ponga la suya. Horizon no lo sabe: la coloca Java. */
    private static boolean poneOtro(Identifier objeto, net.minecraft.world.item.BlockItem b) {
        return objeto.getNamespace().equals("minecraft") && !BuiltInRegistries.BLOCK.getKey(b.getBlock()).getNamespace().equals("minecraft");
    }

    private static boolean cambiaDeVerdad(Class<?> c, Block pone) {
        for (; c != net.minecraft.world.item.BlockItem.class; c = c.getSuperclass()) {
            // Horizon sabe elegir entre el cartel parado y el de pared, y al colocarlo abre el editor.
            if (pone instanceof SignBlock && c == net.minecraft.world.item.StandingAndWallBlockItem.class) continue;
            for (var m : c.getDeclaredMethods()) if (!m.isSynthetic() && (m.getName().equals("useOn") || m.getName().equals("place") || m.getName().startsWith("getPlacement"))) return true;
        }
        return false;
    }

    /** Todos los estados por su nombre, en el orden de sus números. */
    public static String nombres() {
        StringBuilder sb = new StringBuilder();
        for (BlockState s : Block.BLOCK_STATE_REGISTRY) sb.append(BlockStateParser.serialize(s)).append('\n');
        return sb.toString();
    }
}
