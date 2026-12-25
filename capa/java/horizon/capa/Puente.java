package horizon.capa;

import horizon.capa.mixin.ServicioMixinHorizon;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * La puerta de entrada que usa Rust: métodos estáticos con tipos simples.
 */
public final class Puente {
    private Puente() { }

    static CargadorCascaron cargador;

    /**
     * Prepara el cargador del cascarón y Mixin.
     *
     * @param jars     jars que pasan por el cascarón, separados por ';' (Minecraft, el mundo de prueba, los mods)
     * @param configs  configs de Mixin, separadas por ';' (vacío = sin mods)
     * @param tabla    la tabla de campos que genera Rust
     * @param exportar carpeta local para revisar las clases transformadas, o ""
     * @param base     dirección del bloque de entidades de Rust, y su tamaño en bytes
     */
    public static void iniciar(String jars, String configs, String tabla, String exportar,
                               long base, long bytes) throws Exception {
        MemoriaRust.Region.base = base;
        MemoriaRust.Region.bytes = bytes;
        cargador = new CargadorCascaron(partir(jars), tabla,
                exportar.isEmpty() ? null : Path.of(exportar), Puente.class.getClassLoader());
        ServicioMixinHorizon.cargador = cargador;
        Thread.currentThread().setContextClassLoader(cargador);

        List<String> lista = partir(configs);
        if (lista.isEmpty()) return;
        // Lo mismo que hace Fabric Loader al arrancar Mixin.
        MixinBootstrap.init();
        for (String c : lista) Mixins.addConfiguration(c);
        Method irAFase = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
        irAFase.setAccessible(true);
        irAFase.invoke(null, MixinEnvironment.Phase.INIT);
        irAFase.invoke(null, MixinEnvironment.Phase.DEFAULT);
        cargador.ponerMixin(ServicioMixinHorizon.fabrica.createTransformer());
    }

    private static List<String> partir(String s) {
        return Arrays.stream(s.split(";")).filter(x -> !x.isBlank()).toList();
    }

    /** Los métodos de esa clase que cambió algún Mixin, separados por ','. */
    public static String ganchos(String clase) throws Exception {
        Class.forName(clase, false, cargador);
        return String.join(",", cargador.ganchos.getOrDefault(clase, List.of()));
    }

    /** Carga una clase a través del cascarón, para que Rust pueda usarla. */
    public static Class<?> clase(String nombre) throws Exception {
        return Class.forName(nombre, true, cargador);
    }

    /**
     * Conecta una entidad ya construida con su struct de Rust, que empieza en
     * 'pos'. Desde aquí los campos y datos de la tabla son los de Rust.
     */
    public static void enlazar(Object entidad, long pos) throws Exception {
        if (pos == GeneradorCascaron.POS_BORRADOR) throw new IllegalArgumentException("esa posición es el borrador");
        raiz().getField(GeneradorCascaron.CAMPO_POS).setLong(entidad, pos);
        enlazarCeldas(entidad, pos, false);
    }

    /**
     * Lo mismo para una criatura que creó Java y ya tiene su lugar (ver Nacimientos):
     * aquí manda el valor que le puso Java, y pasa a Rust.
     */
    public static void conectar(Object entidad) throws Exception {
        enlazarCeldas(entidad, raiz().getField(GeneradorCascaron.CAMPO_POS).getLong(entidad), true);
    }

    static Class<?> raiz() throws ClassNotFoundException {
        return Class.forName("net.minecraft.world.entity.Entity", true, cargador);
    }

    private static void enlazarCeldas(Object entidad, long pos, boolean copiar) throws Exception {
        Class<?> raiz = raiz();
        Object datos = privado(raiz, "entityData").get(entidad);
        Object[] celdas = (Object[]) privado(datos.getClass(), "itemsById").get(datos);
        for (var s : cargador.cascaron.sincronizados) {
            Class<?> dueno = Class.forName(s.clase().replace('/', '.'), true, cargador);
            if (!dueno.isInstance(entidad)) continue;
            Object llave = privado(dueno, s.llave()).get(null);
            int id = (int) llave.getClass().getMethod("id").invoke(llave);
            Object celda = celdas[id];
            if (celda.getClass().getField(GeneradorCascaron.CAMPO_POS).getLong(celda) != 0) continue; // ya estaba
            Field valor = privado(celda.getClass(), "value");
            if (copiar) DatosSincronizados.escribir(valor.get(celda), pos + s.offset(), s.tipo());
            celda.getClass().getField(GeneradorCascaron.CAMPO_TIPO).setInt(celda, s.tipo());
            celda.getClass().getField(GeneradorCascaron.CAMPO_POS).setLong(celda, pos + s.offset());
            valor.set(celda, null); // el valor de Java ya no cuenta; que se note si alguien lo lee
        }
    }

    private static Field privado(Class<?> c, String nombre) throws NoSuchFieldException {
        Field f = c.getDeclaredField(nombre);
        f.setAccessible(true);
        return f;
    }
}
