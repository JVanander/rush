//! Arrancar la JVM dentro del proceso de Rust.

use anyhow::{anyhow, Context, Result};
use jni::{InitArgsBuilder, JNIEnv, JNIVersion, JavaVM};

pub fn arrancar(classpath: &str) -> Result<JavaVM> {
    let args = InitArgsBuilder::new()
        .version(JNIVersion::V8)
        .option(format!("-Djava.class.path={classpath}"))
        .option("--enable-native-access=ALL-UNNAMED")
        .option("-XX:+UseZGC")
        // Sin esto Java cree que el hilo principal tiene 1 MB de pila. Horizon lo llama con unos 1030 KB ya usados:
        // si le tocan unos pocos menos, Java cree que está por llenarse y lo rechaza con "Unknown error", y no se
        // dibuja nada de los mods. No gasta más memoria: se ocupa solo la pila que se usa.
        .option("-Xss8m")
        .build()
        .context("argumentos de la JVM")?;
    JavaVM::new(args).map_err(|e| anyhow!("no se pudo arrancar la JVM: {e}"))
}

/// Entra a Java desde este hilo. Cuando Java no lo deja solo contesta "Unknown error", así que aquí se
/// agrega qué hilo era y cuánta pila llevaba usada, que es la causa que ya nos pasó una vez.
#[allow(dead_code)] // las primeras fases entran una sola vez
pub fn entrar(vm: &JavaVM) -> Result<JNIEnv<'_>> {
    vm.attach_current_thread_permanently().map_err(|e| {
        let aqui = &raw const e as usize;
        let mapas = std::fs::read_to_string("/proc/self/maps").unwrap_or_default();
        let usada = mapas.lines().find_map(|l| {
            let (a, b) = l.split(' ').next()?.split_once('-')?;
            let (a, b) = (usize::from_str_radix(a, 16).ok()?, usize::from_str_radix(b, 16).ok()?);
            (a <= aqui && aqui < b).then(|| (b - aqui) / 1024)
        });
        let hilo = std::thread::current();
        anyhow!("Java no dejó entrar al hilo {} con {} KB de pila usados: {e}", hilo.name().unwrap_or("sin nombre"), usada.unwrap_or(0))
    })
}

/// Si hubo una excepción de Java, la muestra en la consola y devuelve error.
pub fn revisar<T>(env: &mut JNIEnv, r: jni::errors::Result<T>) -> Result<T> {
    match r {
        Ok(v) => Ok(v),
        Err(jni::errors::Error::JavaException) => {
            let _ = env.exception_describe();
            let _ = env.exception_clear();
            Err(anyhow!("Java lanzó una excepción (ver arriba)"))
        }
        Err(e) => Err(e.into()),
    }
}
