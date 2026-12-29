package horizon.juego;

import horizon.capa.Injertos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Los golpes y las muertes, con lo que los mods les cambian.
 *
 * Los da Horizon: él sabe la armadura, el escudo, los encantamientos y qué suena. Pero un mod puede haber
 * cambiado cualquier parte: cuánto duele, cuánto empuja, si llega siquiera, qué suelta el que muere. Horizon
 * avisa en cada uno de esos momentos, y aquí corre el método de Minecraft que toca, ya cambiado por los mods,
 * sobre una copia de la criatura. Se corta justo donde empieza lo que Horizon ya hace, y se devuelve un número.
 *
 * <pre>
 *   Player.attack ──► hurtServer ──► actuallyHurt ──► knockback ──► die ──► dropAllDeathLoot, dropExperience
 *     atacar()         llega()          duele()        empuja()   muriendo()   suelta(), experiencia()
 * </pre>
 *
 * Para cortar, GolpesMixin pregunta en ciertos métodos si ya es suficiente, y {@link Corte} sale de ahí con el número.
 */
public final class Golpes {
    private Golpes() { }

    // ---- Correr un pedazo de un método ----

    public static final int LLEGA = 1, DUELE = 2, EMPUJA = 3, ATACA = 4, EXPERIENCIA = 5;
    private static int paso;
    private static Thread hilo;
    private static Entity victima;
    /** El método pasó de lo que los mods meten al principio. Si no, es que uno lo cortó. */
    private static boolean paso1;

    /** "Hasta aquí": lo de adelante lo hace Horizon. */
    private static final class Corte extends RuntimeException {
        final float cuanto;
        Corte(float cuanto) { super(null, null, false, false); this.cuanto = cuanto; }
    }

    private interface Pedazo { void correr() throws Throwable; }

    /** El número con el que se cortó, o null si el método terminó antes. */
    private static Float hasta(int cual, Entity v, Pedazo p) {
        int antes = paso; Entity antesV = victima; Thread antesH = hilo;
        paso = cual; victima = v; hilo = Thread.currentThread(); paso1 = false;
        try { p.correr(); return null; }
        catch (Corte c) { return c.cuanto; }
        catch (RuntimeException | Error x) { throw x; }
        catch (Throwable x) { throw new IllegalStateException(x); }
        finally { paso = antes; victima = antesV; hilo = antesH; }
    }

    /** Pregunta GolpesMixin: ¿se está corriendo ese pedazo con esa criatura? */
    public static boolean en(int cual, Object v) { return paso == cual && v == victima && Thread.currentThread() == hilo; }
    /** Si es así, hasta ahí llega. */
    public static void cortar(int cual, Object v, float cuanto) { if (en(cual, v)) throw new Corte(cuanto); }
    /** Horizon ya decidió que este golpe entra. Que la copia sea invulnerable no dice nada. */
    public static boolean entra(Object v) { return en(LLEGA, v) || en(DUELE, v); }

    // Los de LivingEntity a secas, sin lo que agrega cada especie: un enderman se teletransporta al golpearlo, y eso ya lo hace Horizon.
    private static MethodHandle suyo(String nombre, Class<?>... tipos) {
        try {
            return MethodHandles.privateLookupIn(LivingEntity.class, MethodHandles.lookup())
                    .findSpecial(LivingEntity.class, nombre, MethodType.methodType(nombre.equals("hurtServer") ? boolean.class : void.class, tipos), LivingEntity.class);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private static final class Metodos { // aparte: solo se buscan cuando hay un golpe
        static final MethodHandle HIERE = suyo("hurtServer", ServerLevel.class, DamageSource.class, float.class);
        static final MethodHandle DUELE = suyo("actuallyHurt", ServerLevel.class, DamageSource.class, float.class);
        static final MethodHandle EMPUJA = suyo("knockback", double.class, double.class, double.class, DamageSource.class, float.class, boolean.class);
        static final MethodHandle EMPUJA_CORTO = suyo("knockback", double.class, double.class, double.class, DamageSource.class, float.class);
        static final MethodHandle EXPERIENCIA = suyo("dropExperience", ServerLevel.class, Entity.class);
    }

    // ---- Quién y con qué ----

    /** Lo que Horizon sabe del golpe, y las copias con las que corre. */
    private record Golpe(LivingEntity v, DamageSource d, float armadura, float dureza) { }

    /**
     * @param quienes  el herido y quien lo hirió, separados por "|": número, clase, x, y, z, vida, vida máxima, absorción, armadura y dureza
     * @param tipo     de qué fue, y quién lo tocó: el número de una flecha, o el mismo que lo hirió
     */
    private static Golpe armar(String quienes, String tipo) {
        String[] q = quienes.split("\\|", -1), g = tipo.split(",");
        String[] v = q[0].split(",");
        Entity a = q[1].isEmpty() ? null : copia(q[1].split(","));
        return new Golpe((LivingEntity) copia(v), fuente(g[0], g[1].equals(q[1].split(",")[0]) ? a : null, a), Float.parseFloat(v[8]), Float.parseFloat(v[9]));
    }

    private static DamageSource fuente(String tipo, Entity directo, Entity quien) {
        var tipos = Bloques.nivel.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
        Holder<net.minecraft.world.damagesource.DamageType> t = tipos.get(ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.parse(tipo)))
                .<Holder<net.minecraft.world.damagesource.DamageType>>map(x -> x).orElseGet(() -> tipos.getOrThrow(DamageTypes.GENERIC));
        return new DamageSource(t, directo, quien);
    }

    /** La de siempre, si Java la mueve o es un jugador. Si no, una nueva como la describe Horizon. */
    private static Entity copia(String[] t) {
        int id = Integer.parseInt(t[0]);
        LivingEntity e = JugadorRust.conNumero(id);
        if (e == null && Bloques.nivel.getEntity(id) instanceof LivingEntity l) e = l;
        if (e == null) {
            var clase = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(t[1])).orElse(null);
            if (clase == null || !(clase.create(Bloques.nivel, EntitySpawnReason.LOAD) instanceof LivingEntity l)) return null;
            e = l;
            e.setId(id);
            e.snapTo(Double.parseDouble(t[2]), Double.parseDouble(t[3]), Double.parseDouble(t[4]));
            base(e, Attributes.MAX_HEALTH, Double.parseDouble(t[6]));
            base(e, Attributes.ARMOR, Double.parseDouble(t[8]));
            base(e, Attributes.ARMOR_TOUGHNESS, Double.parseDouble(t[9]));
        }
        if (e != Turnos.sujeto()) { // en su propio turno, los números de Java son los buenos
            e.setHealth(Float.parseFloat(t[5]));
            float abs = Float.parseFloat(t[7]);
            if (e.getAbsorptionAmount() != abs) { if (e.getMaxAbsorption() < abs) base(e, Attributes.MAX_ABSORPTION, abs); e.setAbsorptionAmount(abs); }
        }
        return e;
    }
    private static void base(LivingEntity e, Holder<Attribute> cual, double v) { AttributeInstance a = e.getAttribute(cual); if (a != null) a.setBaseValue(v); }

    private interface Cuenta<T> { T hacer(Golpe g) throws Throwable; }

    /**
     * Los pasos de siempre en medio de un golpe. Horizon está ocupado y solo presta el mundo para leerlo: lo que un mod
     * le haga ahí queda pendiente. Y puede venir de adentro de otra cosa que Java está haciendo, que no debe notarlo.
     */
    private static <T> T enMedio(String que, String quienes, String tipo, Object[] resto, long hora, T siFalla, Cuenta<T> c) {
        var aparte = Bloques.activo() ? Testigo.aparte() : null;
        int antes = Bloques.entrar(Bloques.LEER, hora, Bloques.SIN_AZAR);
        Entity v = null; float vida = 0, abs = 0;
        try {
            String[] t = quienes.split(",");
            Object[] con = new Object[resto.length + 2];
            con[0] = quienes; con[1] = tipo;
            System.arraycopy(resto, 0, con, 2, resto.length);
            Bloques.anotar(null, Bloques.azar(), que, (int) Math.floor(Double.parseDouble(t[2])), (int) Math.floor(Double.parseDouble(t[3])), (int) Math.floor(Double.parseDouble(t[4])), con);
            // El jugador puede estar en medio de otra cosa: su vida de aquí se cambia un momento y se le devuelve.
            JugadorRust j = JugadorRust.conNumero(Integer.parseInt(t[0]));
            if (j != null) { v = j; vida = j.getHealth(); abs = j.getAbsorptionAmount(); }
            Golpe g = armar(quienes, tipo);
            return g.v == null ? siFalla : c.hacer(g);
        } catch (Throwable x) {
            Bloques.avisar("un mod falla en medio de un golpe, y Horizon sigue como si no estuviera: " + x + Injertos.donde(x));
            return siFalla;
        } finally {
            if (v instanceof JugadorRust j) { j.setHealth(vida); j.setAbsorptionAmount(abs); }
            Bloques.salir(antes, 0);
            if (aparte != null) Testigo.volver(aparte);
        }
    }

    // ---- Los momentos de un golpe ----

    /** Lo que cambió un mod en el golpe que el jugador está dando ahora: ver atacar(). */
    private record Cambio(int aQuien, float antes, float ahora) { }
    private static Cambio cambio;
    private static float base = Float.NaN;
    /** Desde GolpesMixin: cuánto iba a doler antes de que opinen los mods. */
    public static float base(float cuanto) { if (paso == ATACA && Thread.currentThread() == hilo) base = cuanto; return cuanto; }
    /** Desde AtaqueMixin: los mods que van al principio de attack() ya hablaron. Lo que suene desde aquí, lo hace sonar Horizon. */
    public static void yaEmpezo(Object v) { if (en(ATACA, v)) { paso1 = true; Bloques.callado = true; } }

    /** El jugador va a pegarle, y Horizon espera. Corre attack() hasta que tocaría herir. 1 si un mod no lo deja. */
    static int atacar(JugadorRust j, LivingEntity v) {
        cambio = null;
        base = Float.NaN;
        // Lo que suma el arma: Minecraft lo pone en el tic del jugador, y a este lo mueve Horizon.
        AttributeInstance fuerza = j.getAttribute(Attributes.ATTACK_DAMAGE);
        var puestos = new ArrayList<Identifier>();
        j.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (a, m) -> { if (a.equals(Attributes.ATTACK_DAMAGE) && !fuerza.hasModifier(m.id())) { fuerza.addTransientModifier(m); puestos.add(m.id()); } });
        // Qué tan cargado estaba el brazo lo sabe Horizon, y ya lo cuenta en el golpe: aquí, cargado del todo.
        Interno.poner(LivingEntity.class, "attackStrengthTicker", j, 1000);
        boolean callado = Bloques.callado;
        Float n;
        boolean siguio;
        try { n = hasta(ATACA, v, () -> j.attack(v)); siguio = paso1; } finally { Bloques.callado = callado; puestos.forEach(fuerza::removeModifier); }
        if (n != null && n != base) cambio = new Cambio(v.getId(), base, n);
        Bloques.contestar(siguio + " " + (cambio == null ? "-" : cambio));
        return siguio ? 0 : 1;
    }

    /**
     * Horizon calcula los golpes por su cuenta, con cosas que aquí no se saben (si fue crítico, sus encantamientos).
     * Si llegan al mismo número, vale lo que dijo el mod. Si no, se cambia en la misma proporción.
     */
    private static float conElCambio(Golpe g, float cuanto) {
        Cambio c = cambio;
        if (c == null || !(g.d.getEntity() instanceof JugadorRust) || g.v.getId() != c.aQuien || g.d.getDirectEntity() != g.d.getEntity()) return cuanto;
        cambio = null;
        if (Math.abs(c.antes - cuanto) < 0.001f || c.antes <= 0) return c.ahora;
        return Math.min(cuanto * (c.ahora / c.antes), Float.MAX_VALUE);
    }

    /** Va a recibir un golpe. Devuelve cuánto, o -1 si un mod no deja que llegue. */
    public static float llega(String quienes, String tipo, float cuanto, long hora) {
        return enMedio("llega", quienes, tipo, new Object[]{cuanto}, hora, cuanto, g -> {
            float con = conElCambio(g, cuanto);
            boolean no = false;
            // La dificultad del mundo ya la contó Horizon, así que de los métodos del jugador corre solo lo que metieron los mods.
            if (g.v instanceof JugadorRust) for (String c : List.of(Injertos.JUGADOR_SERVIDOR, Injertos.JUGADOR)) no |= Injertos.correr(() -> g.v, c, "hurtServer", "fabric-", () -> { }, Bloques.nivel, g.d, con);
            // Lo que un mod vuelve invulnerable: una bota que no se quema, una caída que no duele.
            no = no || Injertos.cambiar(() -> g.v, Injertos.VIVA, "isInvulnerableTo", "modifyReturnValue", Injertos.cambiar(() -> g.v, ENTIDAD, "isInvulnerableToBase", "modifyReturnValue", false, g.d), Bloques.nivel, g.d);
            Float n = no ? null : hasta(LLEGA, g.v, () -> { boolean x = (boolean) Metodos.HIERE.invokeExact(g.v, (ServerLevel) Bloques.nivel, g.d, con); });
            float r = n == null ? -1 : n;
            Bloques.contestar("" + r);
            return r;
        });
    }

    private static float antes, tras, factor; // lo que Horizon calculó para su armadura, y qué parte dejan pasar su magia y sus efectos
    private static Golpe duele;

    /** Desde GolpesMixin. Si el mod no cambió nada antes, es lo de Horizon; si lo cambió, se vuelve a calcular con la misma armadura. */
    public static float trasArmadura(DamageSource d, float x) { return x == antes ? tras : tras == antes ? x : CombatRules.getDamageAfterAbsorb(duele.v, x, d, duele.armadura, duele.dureza); }
    public static float trasMagia(float x) { return x * factor; }

    /**
     * El golpe entró. Horizon ya le restó la armadura y la magia; falta quitarle la vida.
     *
     * @param venia    cuánto era antes de la armadura
     * @param armadura cuánto quedó después
     * @param queda    cuánto quedó después de los encantamientos y los efectos: es lo que va a quitar si nadie dice otra cosa
     */
    public static float duele(String quienes, String tipo, float venia, float armadura, float queda, long hora) {
        return enMedio("duele", quienes, tipo, new Object[]{venia, armadura, queda}, hora, queda, g -> {
            // En el jugador, Minecraft lo cuenta en un método aparte. Aquí corre el de todas las criaturas: falta lo que un mod metió en el suyo.
            float iba = g.v instanceof JugadorRust ? Injertos.cambiar(() -> g.v, Injertos.JUGADOR, "actuallyHurt", "localvar", venia, Bloques.nivel, g.d) : venia;
            antes = venia; tras = armadura; factor = armadura > 0 ? queda / armadura : 1; duele = g;
            float abs = g.v.getAbsorptionAmount();
            Float n = hasta(DUELE, g.v, () -> { Metodos.DUELE.invokeExact(g.v, (ServerLevel) Bloques.nivel, g.d, iba); });
            // Lo que se llevaron los corazones dorados más lo que iba para la vida: Horizon vuelve a repartirlo igual.
            float r = abs - g.v.getAbsorptionAmount() + (n == null ? 0 : n);
            if (Math.abs(r - queda) < 0.0001f) r = queda; // sumar y restar deja migajas
            duele = null;
            g.v.setAbsorptionAmount(abs);
            Bloques.contestar("" + r);
            return r;
        });
    }

    private static double[] empujon;
    /** Desde EmpujeMixin, después de todos los mods. */
    public static boolean empujado(Object v, double fuerza, double x, double z) { if (!en(EMPUJA, v)) return false; empujon = new double[]{fuerza, x, z}; return true; }

    /** Un golpe lo va a empujar. Devuelve la fuerza y hacia dónde, o nada si un mod no deja. "Corto" es por cuál de los dos métodos entra. */
    public static double[] empuja(String quienes, String tipo, boolean corto, double fuerza, double x, double z, long hora) {
        return enMedio("empuja", quienes, tipo, new Object[]{corto, fuerza, x, z}, hora, new double[]{fuerza, x, z}, g -> {
            empujon = null;
            // Minecraft ya habría anotado quién fue: los cuchillos de Farmer's Delight miran qué tiene en la mano.
            if (g.d.getEntity() instanceof JugadorRust j) g.v.setLastHurtByPlayer(j, 100);
            else if (g.d.getEntity() instanceof LivingEntity l) g.v.setLastHurtByMob(l);
            hasta(EMPUJA, g.v, () -> { if (corto) Metodos.EMPUJA_CORTO.invokeExact(g.v, fuerza, x, z, g.d, 0f); else Metodos.EMPUJA.invokeExact(g.v, fuerza, x, z, g.d, 0f, false); });
            double[] r = empujon == null ? new double[0] : empujon;
            // Lo que un mod hace después de empujar solo le sirve a una criatura que Java mueve: las demás son copias.
            if (empujon != null && Bloques.nivel.getEntity(g.v.getId()) == g.v) Injertos.alFinal(() -> g.v, Injertos.VIVA, "knockback", "fabric-", null, r[0], r[1], r[2], g.d, 0f, false);
            Bloques.contestar(java.util.Arrays.toString(r).replace(" ", ""));
            return r;
        });
    }

    // ---- Lo que se hace con el permiso completo ----

    /** Alguien de Horizon, con todo lo suyo. Null si ya no está. */
    private static Entity alguien(int id) {
        if (id == 0) return null;
        if (id < 0) return Bloques.jugador();
        JugadorRust j = JugadorRust.conNumero(id);
        return j != null ? j : Huespedes.traer(id);
    }

    private interface Que { int hacer(LivingEntity v, DamageSource d); }

    private static long conTodo(String que, int id, String tipo, int directo, int quien, Object[] resto, long hora, long azar, Que q) {
        int antes = Bloques.entrar(Bloques.TODO, hora, azar), r = 0;
        JugadorRust muerto = JugadorRust.conNumero(id);
        Object[] con = new Object[resto.length + 4];
        con[0] = id; con[1] = tipo; con[2] = directo; con[3] = quien;
        System.arraycopy(resto, 0, con, 4, resto.length);
        Bloques.anotar(muerto != null ? muerto : quien < 0 ? Bloques.jugador() : null, azar, que, 0, 0, 0, con);
        try {
            if (alguien(id) instanceof LivingEntity v) {
                Entity a = alguien(quien);
                r = q.hacer(v, fuente(tipo, directo == quien ? a : alguien(directo), a));
                if (v instanceof JugadorRust j) j.entregar(Bloques.entidades());
            }
            Bloques.cerrarEntrada();
        } finally { azar = Bloques.salir(antes, r); }
        return azar;
    }

    /**
     * Terminó el tic en que lo hirieron: los mods que se enteran al final de un golpe.
     *
     * @param cuanto  cuánto llegó
     * @param quito   cuánta vida le quitó
     * @param mueve   si la mueve Java: entonces lo que metieron los mods corre al empezar su turno (Turnos.golpeada)
     */
    public static long herido(int id, String tipo, int directo, int quien, float cuanto, float quito, boolean mueve, long hora, long azar) {
        return conTodo("herido", id, tipo, directo, quien, new Object[]{cuanto, quito, mueve}, hora, azar, (v, d) -> {
            if (!mueve) Injertos.alFinal(() -> v, Injertos.VIVA, "hurtServer", "fabric-", true, Bloques.nivel, d, cuanto); // el de Fabric pide variables de adentro del método
            Eventos.disparar(TRAS_HERIR, null, v, d, cuanto, quito, false);
            return 0;
        });
    }

    /** Se quedó sin vida, y todavía no ha soltado nada. 1 si un mod no lo deja morir. */
    public static long muriendo(int id, String tipo, int directo, int quien, long hora, long azar) {
        if (Turnos.yaMurio(id)) return azar;
        return conTodo("muriendo", id, tipo, directo, quien, new Object[0], hora, azar, (v, d) -> {
            if (!Eventos.<Boolean>disparar(DEJA_MORIR, true, v, d, 0f)) return 1;
            for (Class<?> c : clases(v)) if (Injertos.alPrincipio(() -> v, c.getName(), "die", null, null, d)) return 1;
            return 0;
        });
    }

    /** Horizon ya soltó lo suyo y su experiencia: lo que los mods agregaron al final de su muerte. */
    public static long muere(int id, String tipo, int directo, int quien, long hora, long azar) {
        if (Turnos.yaMurio(id)) return azar;
        return conTodo("muere", id, tipo, directo, quien, new Object[0], hora, azar, (v, d) -> {
            for (Class<?> c : clases(v)) Injertos.alFinal(() -> v, c.getName(), "die", null, null, d);
            return 0;
        });
    }

    /** De la clase más general a la suya, que es el orden en que terminan. ServerPlayer no llama a los de arriba. */
    private static Iterable<Class<?>> clases(LivingEntity v) {
        if (v instanceof JugadorRust) return List.of(net.minecraft.server.level.ServerPlayer.class);
        var l = new ArrayDeque<Class<?>>();
        for (Class<?> c = v.getClass(); LivingEntity.class.isAssignableFrom(c); c = c.getSuperclass()) l.push(c);
        return l;
    }

    // ---- Lo que suelta ----

    private static final String SORTEA = "dropFromLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;Z)V";
    private static List<ItemEntity> salen;
    /** Hace algo que deja cosas en el suelo, y en vez de dejarlas las devuelve. */
    static List<ItemEntity> recogiendo(Runnable r) {
        List<ItemEntity> antes = salen, l = salen = new ArrayList<>();
        try { r.run(); return l; } finally { salen = antes; }
    }
    /** Desde NivelServidor: lo que un mod o Minecraft iba a dejar en el suelo mientras alguien suelta lo suyo. */
    static boolean recoge(Entity e) { return salen != null && e instanceof ItemEntity i && salen.add(i); }

    private static LivingEntity elQueSuelta(int id, String clase) {
        if (alguien(id) instanceof LivingEntity v) return v;
        return Huespedes.cualquiera(clase, 0, 0, 0) instanceof LivingEntity l ? l : null; // ya no está
    }

    /** Para comparar: con RUSH_SIN_BLOQUES=1, lo que suelta el jugador sale como en Minecraft. */
    private static final boolean SIN_CAMBIOS = System.getenv("RUSH_SIN_BLOQUES") != null;

    /**
     * Murió, y va a soltar esto. Corre dropAllDeathLoot con las cosas de Horizon en lugar de las que sortearía Minecraft.
     *
     * @param cosas  cada una con su largo delante, dónde sale (x, y, z), con qué impulso y cuánto hay que esperar para recogerla
     * @return las que salen al final, igual de escritas y con su número en la lista de Horizon delante (-1 si es nueva), o null si nadie la cambió
     */
    public static byte[] suelta(int id, String clase, String tipo, int directo, int quien, byte[] cosas, long hora) throws IOException {
        int antes = Bloques.entrar(Bloques.TODO, hora, Bloques.SIN_AZAR);
        try {
            Bloques.anotar(JugadorRust.conNumero(id), Bloques.azar(), "suelta", 0, 0, 0, id, clase, tipo, directo, quien, Toques.hex(cosas));
            LivingEntity v = elQueSuelta(id, clase);
            if (v == null) return null;
            // Un mod puede cambiar hacia dónde vuela lo que suelta un jugador sin tocar qué suelta.
            boolean aventado = !SIN_CAMBIOS && v instanceof JugadorRust && Injertos.cambiado(Injertos.VIVA, AVENTAR);
            if (!aventado && !cambiaBotin()) { Bloques.contestar("igual"); Bloques.cerrarEntrada(); return null; }
            Entity a = alguien(quien);
            DamageSource d = fuente(tipo, directo == quien ? a : null, a);
            List<ItemStack> eran = new ArrayList<>(), copias = new ArrayList<>();
            List<double[]> donde = new ArrayList<>();
            var in = new DataInputStream(new ByteArrayInputStream(cosas));
            while (in.available() > 0) {
                ItemStack s = Bloques.entidades().item(in.readNBytes(in.readInt()));
                double[] p = new double[7];
                for (int i = 0; i < 7; i++) p[i] = in.readDouble();
                eran.add(s); copias.add(s.copy()); donde.add(p);
            }
            Interno.poner(LivingEntity.class, "lastHurtByPlayerMemoryTime", v, a instanceof JugadorRust ? 100 : 0);
            var lista = salen = new ArrayList<>();
            boolean nada;
            try {
                nada = Injertos.correr(() -> v, Injertos.VIVA, "dropAllDeathLoot", null, () -> {
                    Runnable deHorizon = () -> { for (ItemStack s : eran) v.spawnAtLocation(Bloques.nivel, s); };
                    // Aquí adentro Minecraft sortea el botín. Un mod puede pedir otro sorteo, y ese sí lo hace Java.
                    if (Interno.<Boolean>llamar(LivingEntity.class, "shouldDropLoot", v, new Class<?>[]{ServerLevel.class}, Bloques.nivel)) Injertos.correr(() -> v, Injertos.VIVA, SORTEA, null, deHorizon, Bloques.nivel, d, a instanceof JugadorRust);
                    else deHorizon.run();
                }, Bloques.nivel, d);
            } finally { salen = null; }
            // Si un mod cortó antes de tiempo, en Minecraft tampoco habría salido la experiencia.
            sinExperiencia = nada && lista.isEmpty() ? id : 0;
            var b = new ByteArrayOutputStream();
            var out = new DataOutputStream(b);
            boolean igual = lista.size() == eran.size();
            int n = 0;
            for (ItemEntity e : lista) {
                int cual = -1;
                for (int i = 0; i < eran.size(); i++) if (eran.get(i) == e.getItem()) cual = i;
                igual &= cual == n++ && ItemStack.matches(e.getItem(), copias.get(cual));
                if (e.getItem().isEmpty()) continue;
                byte[] x = Bloques.item(e.getItem());
                Vec3 m = e.getDeltaMovement();
                double[] p = cual >= 0 ? donde.get(cual) : new double[]{e.getX(), e.getY(), e.getZ(), m.x, m.y, m.z, Interno.<Integer>leer(ItemEntity.class, "pickupDelay", e)};
                if (aventado && cual >= 0) {
                    // Lo aventaría Minecraft así al morir (al azar, todo alrededor): corre el método entero, con lo de los mods.
                    v.getRandom().setSeed(hora + n);
                    ItemEntity x2 = v.createItemStackToDrop(e.getItem().copy(), true, false);
                    if (x2 != null) {
                        Vec3 impulso = x2.getDeltaMovement();
                        p = p.clone(); p[3] = impulso.x; p[4] = impulso.y; p[5] = impulso.z;
                        igual = false;
                    }
                }
                out.writeInt(cual); out.writeInt(x.length); out.write(x);
                for (double k : p) out.writeDouble(k);
            }
            // El impulso de una cosa nueva es un sorteo de cada lado: se compara qué sale y no hacia dónde vuela.
            Bloques.contestar(igual ? "igual" : lista.stream().map(e -> Toques.hex(Bloques.item(e.getItem()))).reduce("", (x, y) -> x + ' ' + y).trim());
            Bloques.cerrarEntrada();
            return igual ? null : b.toByteArray();
        } finally { Bloques.salir(antes, 0); }
    }

    private static final String AVENTAR = "createItemStackToDrop";
    private static boolean cambiaBotin() {
        var viva = Injertos.cambiados(Injertos.VIVA);
        return viva.containsKey("dropAllDeathLoot") || viva.containsKey("dropFromLootTable");
    }

    private static int sinExperiencia, original;
    /** Desde GolpesMixin: cuánta iba a dar, que ya lo calculó Horizon. */
    public static Integer experienciaDe(Object v) { if (!en(EXPERIENCIA, v)) return null; paso1 = true; return original; }
    public static void sale(int cuanta) { if (paso == EXPERIENCIA && Thread.currentThread() == hilo) throw new Corte(cuanta); }

    /** Murió y va a dar experiencia. Devuelve cuánta. */
    public static int experiencia(int id, String clase, int cuanta, long hora) {
        int antes = Bloques.entrar(Bloques.TODO, hora, Bloques.SIN_AZAR);
        try {
            Bloques.anotar(JugadorRust.conNumero(id), Bloques.azar(), "experiencia", 0, 0, 0, id, clase, cuanta);
            int r = cuanta;
            LivingEntity v = elQueSuelta(id, clase);
            if (sinExperiencia == id && id != 0) r = 0;
            else if (v != null) {
                Interno.poner(LivingEntity.class, "lastHurtByPlayerMemoryTime", v, 100); // las condiciones ya las revisó Horizon
                original = cuanta;
                Float n = hasta(EXPERIENCIA, v, () -> { Metodos.EXPERIENCIA.invokeExact(v, (ServerLevel) Bloques.nivel, (Entity) null); });
                if (n != null) r = Math.round(n); else if (paso1) r = 0; // llegó a preguntar cuánta y no la soltó: un mod no quiso
            }
            sinExperiencia = 0;
            Bloques.contestar("" + r);
            Bloques.cerrarEntrada();
            return r;
        } finally { Bloques.salir(antes, 0); }
    }

    // ---- Lo que se pregunta una sola vez, al arrancar ----

    private static final String ENTIDAD = "net.minecraft.world.entity.Entity";
    private static final String DE_FABRIC = "net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.";
    private static final String DEJA_HERIR = DE_FABRIC + "ALLOW_DAMAGE", TRAS_HERIR = DE_FABRIC + "AFTER_DAMAGE", DEJA_MORIR = DE_FABRIC + "ALLOW_DEATH", TRAS_MORIR = DE_FABRIC + "AFTER_DEATH";
    private static Boolean cambianElAtaque;
    static boolean cambianElAtaque() { return cambianElAtaque != null ? cambianElAtaque : (cambianElAtaque = Injertos.cambiados(Injertos.JUGADOR).containsKey("attack")); }

    /** En qué momentos hay que preguntarle a Java, desde el bit 20: llega, duele, empuja, herido, suelta, experiencia, y si alguno cambia la muerte de un jugador. */
    static int cuales() {
        Set<String> viva = new HashSet<>(Injertos.cambiados(Injertos.VIVA).keySet()), j = new HashSet<>(Injertos.cambiados(Injertos.JUGADOR).keySet()), s = Injertos.cambiados(Injertos.JUGADOR_SERVIDOR).keySet();
        boolean[] b = {
                viva.contains("hurtServer") || j.contains("hurtServer") || s.contains("hurtServer") || cambianElAtaque() || Eventos.hay(DEJA_HERIR)
                        || Injertos.cambiado(Injertos.VIVA, "isInvulnerableTo") || Injertos.cambiado(ENTIDAD, "isInvulnerableToBase"),
                viva.contains("actuallyHurt") || j.contains("actuallyHurt"),
                viva.contains("knockback"),
                Injertos.hayAlFinal(Injertos.VIVA, "hurtServer") || Eventos.hay(TRAS_HERIR),
                viva.contains("dropAllDeathLoot") || viva.contains("dropFromLootTable") || Injertos.cambiado(Injertos.VIVA, AVENTAR),
                viva.contains("dropExperience") || viva.contains("dropAllDeathLoot"),
                s.contains("die") || Eventos.hay(DEJA_MORIR) || Eventos.hay(TRAS_MORIR)};
        int n = 0;
        for (int i = 0; i < b.length; i++) if (b[i]) n |= 1 << 20 + i;
        return n;
    }

    // ---- El árbitro ----

    static long repetir(String[] t, int[] n, long hora, long azar) {
        return switch (t[6]) {
            case "llega" -> Toques.sinResultado(azar, () -> llega(t[7], t[8], Float.parseFloat(t[9]), hora));
            case "duele" -> Toques.sinResultado(azar, () -> duele(t[7], t[8], Float.parseFloat(t[9]), Float.parseFloat(t[10]), Float.parseFloat(t[11]), hora));
            case "empuja" -> Toques.sinResultado(azar, () -> empuja(t[7], t[8], n[9] == 1, Double.parseDouble(t[10]), Double.parseDouble(t[11]), Double.parseDouble(t[12]), hora));
            case "herido" -> herido(n[7], t[8], n[9], n[10], Float.parseFloat(t[11]), Float.parseFloat(t[12]), n[13] == 1, hora, azar);
            case "muriendo" -> muriendo(n[7], t[8], n[9], n[10], hora, azar);
            case "muere" -> muere(n[7], t[8], n[9], n[10], hora, azar);
            case "suelta" -> Toques.sinResultado(azar, () -> suelta(n[7], t[8], t[9], n[10], n[11], t.length > 12 && !t[12].equals("-") ? java.util.HexFormat.of().parseHex(t[12]) : new byte[0], hora));
            case "experiencia" -> Toques.sinResultado(azar, () -> experiencia(n[7], t[8], n[9], hora));
            default -> throw new IllegalArgumentException("el árbitro no sabe repetir " + t[6]);
        };
    }
}
