package horizon.capa;

import horizon.capa.mixin.ServicioMixinHorizon;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * La puerta de entrada que usa Rust. Todo lo que el host de Rust llama en
 * Java pasa por métodos estáticos de esta clase, con tipos simples
 * (String, long, int) para que la llamada por JNI sea fácil.
 */
public final class Puente {
    private Puente() { }

    static CargadorCascaron cargador;

    /**
     * Arranca la capa: crea el cargador del cascarón y, si hay mods, arranca
     * Mixin con sus configs. Devuelve un texto corto con lo que hizo.
     *
     * @param jarVanilla   el jar "vanilla" (en la capa real: el jar de Minecraft del usuario)
     * @param jarsMods     rutas de los jars de mods, separadas por ';' (puede ir vacío)
     * @param configsMixin nombres de las configs de Mixin, separadas por ';'
     * @param tablaCampos  la tabla de campos que genera Rust (ver GeneradorCascaron)
     * @param exportar     carpeta donde guardar las clases ya transformadas, o ""
     */
    public static String iniciar(String jarVanilla, String jarsMods, String configsMixin,
                                 String tablaCampos, String exportar) throws Exception {
        long t0 = System.nanoTime();
        List<String> jars = new ArrayList<>();
        jars.add(jarVanilla);
        jars.addAll(partir(jarsMods));
        GeneradorCascaron gen = new GeneradorCascaron(tablaCampos);
        cargador = new CargadorCascaron(jars, gen,
                exportar.isEmpty() ? null : Path.of(exportar), Puente.class.getClassLoader());
        ServicioMixinHorizon.cargador = cargador;

        List<String> configs = partir(configsMixin);
        if (!configs.isEmpty()) {
            // Lo mismo que hace Fabric Loader al arrancar Mixin.
            MixinBootstrap.init();
            for (String c : configs) Mixins.addConfiguration(c);
            Method irAFase = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
            irAFase.setAccessible(true);
            irAFase.invoke(null, MixinEnvironment.Phase.INIT);
            irAFase.invoke(null, MixinEnvironment.Phase.DEFAULT);
            if (ServicioMixinHorizon.fabrica == null) {
                throw new IllegalStateException("Mixin no ofreció su fábrica de transformadores");
            }
            cargador.ponerMixin(ServicioMixinHorizon.fabrica.createTransformer());
        }
        double ms = (System.nanoTime() - t0) / 1e6;
        return String.format("cascarón listo, %d config(s) de Mixin, %.1f ms", configs.size(), ms);
    }

    private static List<String> partir(String s) {
        if (s == null || s.isBlank()) return List.of();
        return Arrays.stream(s.split(";")).filter(x -> !x.isBlank()).toList();
    }

    /** Carga la clase (aplicando Mixin + cascarón) y devuelve sus métodos con gancho. */
    public static String ganchos(String clase) throws Exception {
        Class.forName(clase, true, cargador);
        return String.join(",", cargador.ganchos.getOrDefault(clase, List.of()));
    }

    /**
     * Crea un proxy por cada struct de Rust: n structs seguidos desde dirBase,
     * cada uno de 'tam' bytes. Rust guarda estos objetos mientras existan sus
     * structs, así el mismo objeto de Rust siempre tiene el mismo proxy.
     */
    public static Object[] crearProxies(String clase, long dirBase, int n, int tam) throws Exception {
        var ctor = Class.forName(clase, true, cargador).getConstructor(long.class);
        Object[] r = new Object[n];
        for (int i = 0; i < n; i++) r[i] = ctor.newInstance(dirBase + (long) i * tam);
        return r;
    }

    // ---------- Para medir llamadas de Rust a Java ----------

    /** Método vacío (casi): Rust lo llama por JNI para medir el costo del cruce. */
    public static int vacioEstatico(int x) { return x + 1; }

    /** Lo mismo pero de instancia. */
    public int vacioInstancia(int x) { return x + 1; }

    /**
     * Crea un "upcall stub" de Panama: un puntero a función de C que, al
     * llamarlo desde Rust, entra a vacioEstatico. Es la otra forma de que
     * Rust llame a Java, sin JNI.
     */
    public static long crearUpcallVacio() throws Exception {
        var mh = MethodHandles.lookup().findStatic(Puente.class, "vacioEstatico",
                MethodType.methodType(int.class, int.class));
        return Linker.nativeLinker()
                .upcallStub(mh, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT), Arena.global())
                .address();
    }

    // ---------- Métodos nativos: los implementa Rust (RegisterNatives) ----------

    /** Rust devuelve x + 1. */
    public static native int rustSumarUno(int x);

    /** Rust lee un i32 en la dirección dada. */
    public static native int rustLeerInt(long dir);
}
