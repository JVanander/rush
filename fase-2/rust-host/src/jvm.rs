//! Arrancar la JVM dentro del proceso de Rust.

use anyhow::{anyhow, Context, Result};
use jni::{InitArgsBuilder, JNIEnv, JNIVersion, JavaVM};

pub fn arrancar(classpath: &str) -> Result<JavaVM> {
    let args = InitArgsBuilder::new()
        .version(JNIVersion::V8)
        .option(format!("-Djava.class.path={classpath}"))
        .option("--enable-native-access=ALL-UNNAMED")
        .option("-XX:+UseZGC")
        .build()
        .context("argumentos de la JVM")?;
    JavaVM::new(args).map_err(|e| anyhow!("no se pudo arrancar la JVM: {e}"))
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
