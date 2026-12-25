//! Prueba de concepto (fase 1) de la capa de mods de Java para Horizon.
//!
//! El programa hace lo mismo que haría Horizon con la capa activada:
//!   1. Tiene sus hornos en Rust (struct HornoEstado, ver estado.rs).
//!   2. Arranca una JVM dentro del proceso.
//!   3. Java carga la clase "vanilla" de horno, le aplica el Mixin del mod y la
//!      convierte en cascarón: sus campos ahora son la memoria de Rust.
//!   4. Rust consulta la tabla de ganchos: si tick() tiene gancho, llama al
//!      tick() de Java; si no, corre su propio tick() en Rust.
//!   5. Rust lee el resultado directamente de su memoria.
//!   6. Mide cuánto cuesta cada cruce entre Rust y Java.
//!
//! Uso:  capa-horizon --build <carpeta build> --lib <carpeta lib> [opciones]
//!   --sin-mods     no carga el mod: la tabla de ganchos queda vacía y todo corre en Rust
//!   --forzar-java  corre el tick() de Java aunque no tenga gancho (sirve con --sin-mods
//!                  para comprobar que el cascarón da exactamente lo mismo que Rust)
//!   --hornos N     cuántos hornos simular (1000 por defecto)
//!   --sin-medir    no correr las mediciones de rendimiento

mod estado;
mod jvm;

use anyhow::{bail, Context, Result};
use estado::{HornoEstado, Mundo, CLASE_HORNO, TAM_HORNO};
use jni::objects::{GlobalRef, JObject, JObjectArray, JValue};
use jni::signature::{Primitive, ReturnType};
use jni::sys::jvalue;
use std::collections::HashSet;
use std::hint::black_box;
use std::path::PathBuf;
use std::time::Instant;

struct Opciones {
    build: PathBuf,
    lib: PathBuf,
    con_mods: bool,
    hornos: usize,
    medir: bool,
    forzar_java: bool,
}

fn leer_opciones() -> Result<Opciones> {
    let mut o = Opciones {
        build: "build".into(),
        lib: "java/lib".into(),
        con_mods: true,
        hornos: 1000,
        medir: true,
        forzar_java: false,
    };
    let mut it = std::env::args().skip(1);
    while let Some(a) = it.next() {
        match a.as_str() {
            "--build" => o.build = it.next().context("falta la carpeta de --build")?.into(),
            "--lib" => o.lib = it.next().context("falta la carpeta de --lib")?.into(),
            "--sin-mods" => o.con_mods = false,
            "--sin-medir" => o.medir = false,
            "--forzar-java" => o.forzar_java = true,
            "--hornos" => o.hornos = it.next().context("falta el número de --hornos")?.parse()?,
            otro => bail!("opción desconocida: {otro}"),
        }
    }
    Ok(o)
}

fn main() -> Result<()> {
    let o = leer_opciones()?;
    let preview = std::fs::read_to_string(o.build.join("java-preview")).unwrap_or_default().trim() == "si";

    println!("== Capa de mods de Java para Horizon: prueba de concepto (fase 1) ==\n");

    // ---- 1. El estado vive en Rust ----
    // Cada horno empieza con distinto combustible para que no sean todos iguales.
    let inicial = |i: usize| HornoEstado::nuevo(150 + (i as i32 % 7) * 100);
    let mut mundo = Mundo::nuevo(o.hornos, inicial);
    let mut gemelo = Mundo::nuevo(o.hornos, inicial); // el mismo mundo, siempre en Rust puro
    println!("[rust] {} hornos en memoria de Rust, {} bytes cada uno, desde {:#x}", mundo.len(), TAM_HORNO, mundo.dir_base());

    // ---- 2. Arrancar la JVM dentro del proceso ----
    let t = Instant::now();
    let vm = jvm::arrancar(&o.build, &o.lib, preview)?;
    let mut env = vm.attach_current_thread()?;
    jvm::registrar_nativos(&mut env)?;
    let ms_jvm = t.elapsed().as_secs_f64() * 1e3;
    println!("[jvm]  HotSpot arrancado dentro del proceso en {ms_jvm:.1} ms");

    // ---- 3. Preparar el cascarón y Mixin ----
    let vanilla = o.build.join("vanilla-simulado.jar");
    let (mods, configs) = if o.con_mods {
        (o.build.join("mod-turbo.jar").display().to_string(), "turbo.mixins.json".to_string())
    } else {
        (String::new(), String::new())
    };
    let exportar = o.build.join("clases-transformadas").display().to_string();
    let t = Instant::now();
    let resumen = jvm::llamar_texto(
        &mut env,
        "horizon/capa/Puente",
        "iniciar",
        "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
        &[&vanilla.display().to_string(), &mods, &configs, &estado::tabla_campos(), &exportar],
    )?;
    let ms_iniciar = t.elapsed().as_secs_f64() * 1e3;
    println!("[java] {resumen}");

    // Cargar la clase: aquí Mixin la parchea y el generador la vuelve cascarón.
    let t = Instant::now();
    let ganchos_txt = jvm::llamar_texto(&mut env, "horizon/capa/Puente", "ganchos", "(Ljava/lang/String;)Ljava/lang/String;", &[CLASE_HORNO])?;
    let ms_clase = t.elapsed().as_secs_f64() * 1e3;
    let ganchos: HashSet<String> = ganchos_txt.split(',').filter(|s| !s.is_empty()).map(String::from).collect();
    println!("[java] clase {CLASE_HORNO} cargada en {ms_clase:.1} ms");
    println!("[rust] tabla de ganchos: {}", if ganchos.is_empty() { "vacía (ningún mod parchea nada)".into() } else { format!("{ganchos:?}") });
    let tick_con_gancho = ganchos.contains("tick()V") || o.forzar_java;
    if o.forzar_java {
        println!("[rust] --forzar-java: el tick() de cada horno se corre en Java aunque no tenga gancho");
    }

    // ---- 4. Un proxy de Java por cada horno de Rust ----
    let nombre_clase: JObject = env.new_string(CLASE_HORNO)?.into();
    let proxies_arr = env.call_static_method(
        "horizon/capa/Puente",
        "crearProxies",
        "(Ljava/lang/String;JII)[Ljava/lang/Object;",
        &[
            JValue::Object(&nombre_clase),
            JValue::Long(mundo.dir_base()),
            JValue::Int(mundo.len() as i32),
            JValue::Int(TAM_HORNO as i32),
        ],
    );
    let proxies_arr = jvm::revisar(&mut env, proxies_arr)?.l()?;
    let proxies_global = env.new_global_ref(&proxies_arr)?;
    let proxies_arr = JObjectArray::from(proxies_arr);
    let mut proxies: Vec<GlobalRef> = Vec::with_capacity(mundo.len());
    for i in 0..mundo.len() {
        let p = env.get_object_array_element(&proxies_arr, i as i32)?;
        proxies.push(env.new_global_ref(&p)?);
        env.delete_local_ref(p)?;
    }
    let clase_horno = env.get_object_class(proxies[0].as_obj())?;
    let id_tick = env.get_method_id(&clase_horno, "tick", "()V")?;
    println!("[rust] {} proxies creados (Rust guarda una referencia a cada uno)\n", proxies.len());

    // ---- 5. Simular ticks ----
    const TICKS: usize = 400;
    let t = Instant::now();
    for _ in 0..TICKS {
        for i in 0..mundo.len() {
            if tick_con_gancho {
                // Un mod parcheó tick(): corre la versión de Java (con su Mixin).
                let r = unsafe { env.call_method_unchecked(proxies[i].as_obj(), id_tick, ReturnType::Primitive(Primitive::Void), &[]) };
                jvm::revisar(&mut env, r)?;
            } else {
                // Nadie lo parcheó: Rust corre su propio código. Java ni se entera.
                mundo.tick_rust(i);
            }
            gemelo.tick_rust(i);
        }
    }
    let ms_ticks = t.elapsed().as_secs_f64() * 1e3;

    println!("Después de {TICKS} ticks ({ms_ticks:.1} ms en total, incluye el mundo gemelo en Rust puro):");
    println!("  horno   | Rust puro (sin mod)                 | con la capa ({})", match (ganchos.contains("tick()V"), tick_con_gancho) {
        (true, _) => "tick en Java con Mixin",
        (false, true) => "tick vanilla en Java",
        _ => "tick en Rust",
    });
    for i in [0usize, 1, 2] {
        let a = gemelo.leer(i);
        let b = mundo.leer(i);
        println!("  #{i:<6} | lit={:<4} prog={:<3} cocinados={:<3}     | lit={:<4} prog={:<3} cocinados={:<3}",
            a.lit_time, a.cooking_progress, a.items_cooked, b.lit_time, b.cooking_progress, b.items_cooked);
    }
    let total = |m: &Mundo| (0..m.len()).map(|i| m.leer(i).items_cooked as i64).sum::<i64>();
    println!("  total de ítems cocinados: Rust puro = {}, con la capa = {}", total(&gemelo), total(&mundo));
    if ganchos.contains("tick()V") {
        // El campo @Unique del mod vive en el objeto de Java, no en Rust.
        let r = env.call_method(proxies[0].as_obj(), "turbo$getTurboTicks", "()I", &[]);
        let turbo = jvm::revisar(&mut env, r)?.i()?;
        println!("  campo @Unique del mod (vive en Java) en el horno #0: turboTicks = {turbo}");
    }
    println!();

    // Comprobaciones: que la prueba falle en voz alta si algo no cuadra.
    if ganchos.contains("tick()V") {
        assert!(total(&mundo) > total(&gemelo) * 3, "el Mixin turbo debería cocinar mucho más");
        println!("OK: Rust ve en su propia memoria los cambios que hizo el Mixin.\n");
    } else {
        for i in 0..mundo.len() {
            assert_eq!(mundo.leer(i), gemelo.leer(i), "sin mods los dos mundos deben ser idénticos");
        }
        if tick_con_gancho {
            println!("OK: el tick() vanilla corrido en Java sobre la memoria de Rust da exactamente lo mismo que el tick() de Rust.\n");
        } else {
            println!("OK: sin mods, Java no corrió ningún tick y los dos mundos son idénticos.\n");
        }
    }

    let mut resultados = vec![
        ("arranque_jvm_ms".to_string(), ms_jvm, "arrancar HotSpot dentro del proceso (ms)".to_string()),
        ("iniciar_capa_ms".to_string(), ms_iniciar, "crear el cascarón y arrancar Mixin (ms)".to_string()),
        ("cargar_clase_ms".to_string(), ms_clase, "cargar la clase: Mixin + cascarón, primera vez (ms)".to_string()),
    ];

    if !o.medir {
        return Ok(());
    }

    // ---- 6. Mediciones ----
    println!("Midiendo (tarda unos segundos)...");
    medir_rust_a_java(&mut env, &proxies, id_tick, &proxies_global, &mut gemelo, &mut resultados)?;

    // Un bloque de 200 campos por entidad para el ejemplo del documento.
    const CAMPOS_GRANDE: usize = 200;
    let grande: Box<[i32]> = (0..o.hornos * CAMPOS_GRANDE).map(|i| (i % 13) as i32).collect();
    let r = env.call_static_method(
        "horizon/capa/Banco",
        "correr",
        "(JIIJI[Ljava/lang/Object;)Ljava/lang/String;",
        &[
            JValue::Long(mundo.dir_base()),
            JValue::Int(mundo.len() as i32),
            JValue::Int(TAM_HORNO as i32),
            JValue::Long(grande.as_ptr() as i64),
            JValue::Int(CAMPOS_GRANDE as i32),
            JValue::Object(proxies_global.as_obj()),
        ],
    );
    let txt = jvm::revisar(&mut env, r)?.l()?;
    let txt: String = env.get_string(&txt.into())?.into();
    for linea in txt.lines() {
        let p: Vec<&str> = linea.splitn(3, '|').collect();
        resultados.push((p[0].to_string(), p[1].parse()?, p[2].to_string()));
    }
    black_box(&grande);

    println!("\n{:<32} {:>12}  {}", "medición", "ns", "qué mide");
    let mut archivo = String::from("# clave|valor|descripción (ns por operación salvo que diga ms)\n");
    for (k, v, d) in &resultados {
        println!("{k:<32} {v:>12.2}  {d}");
        archivo.push_str(&format!("{k}|{v:.2}|{d}\n"));
    }
    let ruta = o.build.join(if o.con_mods { "resultados.txt" } else { "resultados-sin-mods.txt" });
    std::fs::write(&ruta, archivo)?;
    println!("\nResultados guardados en {}", ruta.display());
    Ok(())
}

/// Mide la mediana de nanosegundos por operación de un bloque de código.
fn medir(mut f: impl FnMut(u64) -> u64, n: u64, ops: u64) -> f64 {
    for _ in 0..8 {
        black_box(f(n));
    }
    let mut r: Vec<f64> = (0..9)
        .map(|_| {
            let t = Instant::now();
            black_box(f(n));
            t.elapsed().as_nanos() as f64 / ops as f64
        })
        .collect();
    r.sort_by(|a, b| a.partial_cmp(b).unwrap());
    r[r.len() / 2]
}

fn medir_rust_a_java(
    env: &mut jni::JNIEnv,
    proxies: &[GlobalRef],
    id_tick: jni::objects::JMethodID,
    proxies_global: &GlobalRef,
    gemelo: &mut Mundo,
    res: &mut Vec<(String, f64, String)>,
) -> Result<()> {
    let puente = env.find_class("horizon/capa/Puente")?;
    let id_vacio = env.get_static_method_id(&puente, "vacioEstatico", "(I)I")?;
    let id_inst = env.get_method_id(&puente, "vacioInstancia", "(I)I")?;
    let obj_puente = env.alloc_object(&puente)?; // una instancia sin constructor, solo para medir
    const N: u64 = 2_000_000;

    // Rust -> Java por JNI, método estático
    let v = medir(|n| {
        let mut s = 0u64;
        for i in 0..n {
            let r = unsafe {
                env.call_static_method_unchecked(&puente, id_vacio, ReturnType::Primitive(Primitive::Int), &[jvalue { i: i as i32 }])
            };
            s = s.wrapping_add(r.unwrap().i().unwrap() as u64);
        }
        s
    }, N, N);
    res.push(("rust_a_java_jni_estatico".into(), v, "Rust -> Java, método estático vacío por JNI".into()));

    // Lo mismo, pero llamando la función de JNI "a pelo" (sin el crate jni en medio)
    let raw = env.get_raw();
    let llamar = unsafe { (**raw).CallStaticIntMethodA.expect("JNI sin CallStaticIntMethodA") };
    let (cls_raw, mid_raw) = (puente.as_raw(), id_vacio.into_raw());
    let v = medir(|n| {
        let mut s = 0u64;
        for i in 0..n {
            let a = [jvalue { i: i as i32 }];
            s = s.wrapping_add(unsafe { llamar(raw, cls_raw, mid_raw, a.as_ptr()) } as u64);
        }
        s
    }, N, N);
    res.push(("rust_a_java_jni_crudo".into(), v, "Rust -> Java, método estático vacío por JNI directo (jni-sys)".into()));

    // Rust -> Java por JNI, método de instancia
    let v = medir(|n| {
        let mut s = 0u64;
        for i in 0..n {
            let r = unsafe {
                env.call_method_unchecked(&obj_puente, id_inst, ReturnType::Primitive(Primitive::Int), &[jvalue { i: i as i32 }])
            };
            s = s.wrapping_add(r.unwrap().i().unwrap() as u64);
        }
        s
    }, N, N);
    res.push(("rust_a_java_jni_instancia".into(), v, "Rust -> Java, método de instancia vacío por JNI".into()));

    // Rust -> Java por un upcall stub de Panama (un puntero a función de C)
    let r = env.call_static_method(&puente, "crearUpcallVacio", "()J", &[]);
    let dir = jvm::revisar(env, r)?.j()?;
    let upcall: extern "C" fn(i32) -> i32 = unsafe { std::mem::transmute(dir as usize) };
    let v = medir(|n| {
        let mut s = 0u64;
        for i in 0..n {
            s = s.wrapping_add(upcall(i as i32) as u64);
        }
        s
    }, N, N);
    res.push(("rust_a_java_panama_upcall".into(), v, "Rust -> Java, upcall stub de Panama".into()));

    // Tick de todos los hornos: en Rust puro
    let hornos = gemelo.len() as u64;
    let v = medir(|rondas| {
        for _ in 0..rondas {
            for i in 0..gemelo.len() {
                gemelo.tick_rust(i);
            }
        }
        0
    }, 200, 200 * hornos);
    res.push(("tick_rust_puro".into(), v, "tick() de un horno en Rust, sin gancho (ns por horno)".into()));

    // Tick con gancho: una llamada JNI por horno
    let v = medir(|rondas| {
        for _ in 0..rondas {
            for p in proxies {
                let r = unsafe { env.call_method_unchecked(p.as_obj(), id_tick, ReturnType::Primitive(Primitive::Void), &[]) };
                r.unwrap();
            }
        }
        0
    }, 50, 50 * hornos);
    res.push(("tick_java_una_llamada_por_horno".into(), v, "tick() con Mixin en Java, Rust llama por JNI una vez por horno (ns por horno)".into()));

    // Tick con gancho en lote: una sola llamada JNI para todos los hornos
    let banco = env.find_class("horizon/capa/Banco")?;
    let id_lote = env.get_static_method_id(&banco, "tickLote", "([Ljava/lang/Object;)V")?;
    let arr = proxies_global.as_obj().as_raw(); // el arreglo Object[] con todos los proxies
    let v = medir(|rondas| {
        for _ in 0..rondas {
            let r = unsafe {
                env.call_static_method_unchecked(&banco, id_lote, ReturnType::Primitive(Primitive::Void), &[jvalue { l: arr }])
            };
            r.unwrap();
        }
        0
    }, 50, 50 * hornos);
    res.push(("tick_java_lote_una_llamada".into(), v, "tick() con Mixin en Java, una sola llamada JNI para todos (ns por horno)".into()));
    Ok(())
}
