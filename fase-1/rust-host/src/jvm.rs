//! Arrancar la JVM (HotSpot) DENTRO del proceso de Rust, y las funciones de
//! Rust que Java puede llamar.

use anyhow::{anyhow, Context, Result};
use jni::objects::{JClass, JObject, JValue};
use jni::sys::{jint, jlong};
use jni::{InitArgsBuilder, JNIEnv, JNIVersion, JavaVM, NativeMethod};
use std::path::Path;

// ---------------------------------------------------------------------------
// Funciones de Rust que Java llama
// ---------------------------------------------------------------------------

/// Para Panama (downcall): una función de C normal. Java recibe su dirección.
#[no_mangle]
pub extern "C" fn horizon_sumar_uno(x: i32) -> i32 {
    x.wrapping_add(1)
}

/// Para Panama: lee un i32 de la memoria de Rust. Es el diseño "una llamada
/// por campo", el que la memoria compartida quiere evitar.
#[no_mangle]
pub extern "C" fn horizon_leer_int(dir: i64) -> i32 {
    unsafe { *(dir as *const i32) }
}

/// Para JNI: implementación de `Puente.rustSumarUno(int)`.
extern "system" fn jni_sumar_uno(_env: JNIEnv, _clase: JClass, x: jint) -> jint {
    x.wrapping_add(1)
}

/// Para JNI: implementación de `Puente.rustLeerInt(long)`.
extern "system" fn jni_leer_int(_env: JNIEnv, _clase: JClass, dir: jlong) -> jint {
    unsafe { *(dir as *const i32) }
}

// ---------------------------------------------------------------------------
// Arranque
// ---------------------------------------------------------------------------

/// Crea la JVM. `build` es la carpeta que deja build.sh; `lib` la de los jars
/// de Maven (Mixin, ASM...).
pub fn arrancar(build: &Path, lib: &Path, preview: bool) -> Result<JavaVM> {
    // La JVM embebida no expande "lib/*" como el comando `java`, así que
    // armamos el classpath jar por jar.
    let mut cp = vec![build.join("capa-runtime.jar")];
    let mut libs: Vec<_> = std::fs::read_dir(lib)
        .with_context(|| format!("no encuentro {}", lib.display()))?
        .filter_map(|e| e.ok().map(|e| e.path()))
        .filter(|p| p.extension().is_some_and(|x| x == "jar"))
        .collect();
    libs.sort();
    cp.extend(libs);
    let cp = std::env::join_paths(&cp)?.into_string().map_err(|_| anyhow!("ruta no UTF-8"))?;

    let mut b = InitArgsBuilder::new()
        .version(JNIVersion::V8)
        .option(format!("-Djava.class.path={cp}"))
        // Panama "restringido" (reinterpret, downcalls) sin advertencias:
        .option("--enable-native-access=ALL-UNNAMED")
        // Las direcciones de las funciones de Rust, para Banco.java:
        .option(format!("-Dhorizon.fn.sumar_uno={:#x}", horizon_sumar_uno as *const () as usize))
        .option(format!("-Dhorizon.fn.leer_int={:#x}", horizon_leer_int as *const () as usize))
        // El diseño propone ZGC por sus pausas cortas:
        .option("-XX:+UseZGC");
    if preview {
        // Con JDK 21, la API de memoria foránea todavía es "preview".
        b = b.option("--enable-preview");
    }
    let args = b.build().context("argumentos de la JVM")?;
    JavaVM::new(args).map_err(|e| anyhow!("no se pudo arrancar la JVM: {e}"))
}

/// Conecta los métodos `native` de Puente con las funciones de Rust de arriba.
pub fn registrar_nativos(env: &mut JNIEnv) -> Result<()> {
    let clase = env.find_class("horizon/capa/Puente")?;
    env.register_native_methods(
        &clase,
        &[
            NativeMethod { name: "rustSumarUno".into(), sig: "(I)I".into(), fn_ptr: jni_sumar_uno as *mut _ },
            NativeMethod { name: "rustLeerInt".into(), sig: "(J)I".into(), fn_ptr: jni_leer_int as *mut _ },
        ],
    )?;
    Ok(())
}

/// Llama un método estático de Puente que recibe y devuelve Strings. Si Java
/// lanza una excepción, la imprime y la convierte en error de Rust.
pub fn llamar_texto(env: &mut JNIEnv, clase: &str, metodo: &str, firma: &str, args: &[&str]) -> Result<String> {
    let jstrs: Vec<JObject> = args
        .iter()
        .map(|s| env.new_string(s).map(JObject::from))
        .collect::<jni::errors::Result<_>>()?;
    let jargs: Vec<JValue> = jstrs.iter().map(JValue::Object).collect();
    let r = env.call_static_method(clase, metodo, firma, &jargs);
    let r = revisar(env, r)?;
    let obj = r.l()?;
    Ok(env.get_string(&obj.into())?.into())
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
