//! Fase 2: la vida de una entidad real de Minecraft vive en Rust, y un Mixin
//! aplicado a `LivingEntity.tick()` la cambia.
//!
//! Lo normal es correrlo con `run.sh`, que arma las rutas. Opciones:
//!   --sin-mods     no carga el mod: la vida no debe cambiar
//!   --entidades N  cuántas entidades crear (100 por defecto)

mod estado;
mod jvm;

use anyhow::{bail, ensure, Context, Result};
use estado::{tabla_campos, EntidadEstado, Mundo};
use jni::objects::{JClass, JObject, JObjectArray, JValue};
use jni::JNIEnv;
use std::path::PathBuf;
use std::time::Instant;

const TICKS: usize = 8;
const DESGASTE: f32 = 0.5; // lo que quita el mod en cada tick
const VIDA_MAXIMA: f32 = 20.0; // la de un soporte para armadura

struct Opciones {
    build: PathBuf,
    minecraft: PathBuf,
    con_mods: bool,
    entidades: usize,
}

fn leer_opciones() -> Result<Opciones> {
    let mut o = Opciones { build: "build".into(), minecraft: PathBuf::new(), con_mods: true, entidades: 100 };
    let mut it = std::env::args().skip(1);
    while let Some(a) = it.next() {
        let mut valor = || it.next().with_context(|| format!("falta el valor de {a}"));
        match a.as_str() {
            "--build" => o.build = valor()?.into(),
            "--minecraft" => o.minecraft = valor()?.into(),
            "--entidades" => o.entidades = valor()?.parse()?,
            "--sin-mods" => o.con_mods = false,
            otro => bail!("opción desconocida: {otro}"),
        }
    }
    ensure!(o.entidades >= 3, "hacen falta al menos 3 entidades");
    Ok(o)
}

/// La vida con la que Rust crea cada entidad: 6, 7, 8, 9, 10, 6...
fn vida_inicial(i: usize) -> f32 {
    6.0 + (i % 5) as f32
}

fn main() -> Result<()> {
    let o = leer_opciones()?;
    println!("== Fase 2: LivingEntity real con la vida en Rust ==\n");

    // ---- 1. Las entidades existen primero en Rust ----
    let mut mundo = Mundo::nuevo(o.entidades, |i| EntidadEstado {
        vida: vida_inicial(i),
        hurt_time: 10,
        ..Default::default()
    });

    // ---- 2. JVM, cascarón y Mixin ----
    let t = Instant::now();
    let classpath = std::fs::read_to_string(o.build.join("classpath.txt")).context("falta build/classpath.txt")?;
    let vm = jvm::arrancar(classpath.trim())?;
    let mut env = vm.attach_current_thread()?;
    println!("[jvm]  HotSpot arrancado en {:.0} ms", ms(t));

    let t = Instant::now();
    let mut jars = vec![o.minecraft.display().to_string(), o.build.join("mundo.jar").display().to_string()];
    if o.con_mods {
        jars.push(o.build.join("mod-vida.jar").display().to_string());
    }
    let textos = [
        jars.join(";"),
        if o.con_mods { "vida.mixins.json".into() } else { String::new() },
        tabla_campos(),
        o.build.join("clases-transformadas").display().to_string(),
    ];
    let textos: Vec<JObject> =
        textos.iter().map(|s| env.new_string(s).map(JObject::from)).collect::<jni::errors::Result<_>>()?;
    let mut args: Vec<JValue> = textos.iter().map(JValue::Object).collect();
    args.push(JValue::Long(mundo.base()));
    args.push(JValue::Long(mundo.bytes()));
    let puente = env.find_class("horizon/capa/Puente")?;
    let r = env.call_static_method(
        &puente,
        "iniciar",
        "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJ)V",
        &args,
    );
    jvm::revisar(&mut env, r)?;
    println!("[java] cascarón{} en {:.0} ms", if o.con_mods { " y Mixin listos" } else { " listo, sin mods," }, ms(t));

    // ---- 3. Minecraft de verdad, sin ventana ni servidor ----
    let t = Instant::now();
    let nombre: JObject = env.new_string("horizon.prueba.MundoPrueba")?.into();
    let r = env.call_static_method(&puente, "clase", "(Ljava/lang/String;)Ljava/lang/Class;", &[JValue::Object(&nombre)]);
    let prueba = JClass::from(jvm::revisar(&mut env, r)?.l()?);
    let r = env.call_static_method(&prueba, "preparar", "()V", &[]);
    jvm::revisar(&mut env, r)?;
    println!("[java] registros de Minecraft cargados en {:.0} ms", ms(t));

    let nombre: JObject = env.new_string("net.minecraft.world.entity.LivingEntity")?.into();
    let r = env.call_static_method(&puente, "ganchos", "(Ljava/lang/String;)Ljava/lang/String;", &[JValue::Object(&nombre)]);
    let g = jvm::revisar(&mut env, r)?.l()?;
    let ganchos: String = env.get_string(&g.into())?.into();
    println!("[rust] ganchos en LivingEntity: {}", if ganchos.is_empty() { "ninguno" } else { &ganchos });
    ensure!(ganchos == if o.con_mods { "tick()V" } else { "" }, "la tabla de ganchos no es la esperada");

    // ---- 4. Un objeto de Java por cada entidad de Rust ----
    let r = env.call_static_method(&prueba, "crear", "(I)[Ljava/lang/Object;", &[JValue::Int(mundo.len() as i32)]);
    let entidades = JObjectArray::from(jvm::revisar(&mut env, r)?.l()?);
    for i in 0..mundo.len() {
        ensure!(mundo.leer(i).vida == vida_inicial(i), "un constructor de Java pisó los datos de Rust");
        let c = env.get_object_array_element(&entidades, i as i32)?;
        let r = env.call_static_method(
            &puente,
            "enlazar",
            "(Ljava/lang/Object;J)V",
            &[JValue::Object(&c), JValue::Long(mundo.posicion(i))],
        );
        jvm::revisar(&mut env, r)?;
        env.delete_local_ref(c)?;
    }
    println!("[rust] {} soportes para armadura reales, enlazados cada uno a su struct de {} bytes\n", mundo.len(), size_of::<EntidadEstado>());
    let primero = env.get_object_array_element(&entidades, 0)?;
    let altura_antes = altura(&mut env, &prueba, &primero)?;

    // ---- 5. Correr el tick() completo de Mojang ----
    let t = Instant::now();
    let mut historia = vec![mundo.leer(0).vida]; // para la gráfica del README
    for _ in 0..TICKS {
        let r = env.call_static_method(&prueba, "tick", "([Ljava/lang/Object;)V", &[JValue::Object(&entidades)]);
        jvm::revisar(&mut env, r)?;
        historia.push(mundo.leer(0).vida);
    }
    println!("Después de {TICKS} ticks ({:.1} ms):", ms(t));
    println!("  nº    | vida al inicio | vida ahora, leída en Rust | hurtTime | tickCount | fallDistance");
    for i in 0..3 {
        let e = mundo.leer(i);
        println!("  #{i:<4} | {:<14} | {:<25} | {:<8} | {:<9} | {}", vida_inicial(i), e.vida, e.hurt_time, e.tick_count, e.fall_distance);
    }
    println!("  vida de #0 en cada tick: {historia:?}\n");

    // ---- 6. Comprobaciones ----
    let perdida = if o.con_mods { DESGASTE * TICKS as f32 } else { 0.0 };
    for i in 0..mundo.len() {
        let e = mundo.leer(i);
        ensure!(e.vida == vida_inicial(i) - perdida, "entidad {i}: vida {} y esperaba {}", e.vida, vida_inicial(i) - perdida);
        ensure!(e.hurt_time == 10 - TICKS as i32, "entidad {i}: hurtTime {}", e.hurt_time);
        ensure!(e.tick_count == TICKS as i32, "entidad {i}: tickCount {}", e.tick_count);
        ensure!(e.fall_distance > 0.0, "entidad {i}: fallDistance no cambió");
    }
    ok(if o.con_mods { "Rust ve en su memoria la vida que cambió el Mixin" } else { "sin mods, la vida no cambia" });
    ok("hurtTime, tickCount y fallDistance los cambia el código de Mojang y Rust los ve (dos son heredados de Entity)");
    let altura_ahora = altura(&mut env, &prueba, &primero)?;
    ensure!(altura_ahora < altura_antes, "la entidad no cayó");
    ok(&format!("el tick() real corrió: la entidad cayó de y={altura_antes:.1} a y={altura_ahora:.1}"));
    if o.con_mods {
        let r = env.call_method(&primero, "vida$ticksCompletos", "()I", &[]);
        let n = jvm::revisar(&mut env, r)?.i()?;
        ensure!(n == TICKS as i32, "tick() llegó al final {n} veces");
        ok("tick() llegó hasta el final en todos los ticks");
    }

    mundo.poner_vida(0, 3.25);
    ensure!(vida_en_java(&mut env, &prueba, &primero)? == 3.25, "Java no ve la vida que puso Rust");
    ok("Rust cambia la vida a 3.25 y getHealth() la ve sin avisarle a Java");

    let r = env.call_static_method(&prueba, "ponerVida", "(Ljava/lang/Object;F)V", &[JValue::Object(&primero), JValue::Float(999.0)]);
    jvm::revisar(&mut env, r)?;
    ensure!(mundo.leer(0).vida == VIDA_MAXIMA, "setHealth no respetó el máximo: {}", mundo.leer(0).vida);
    ok("setHealth(999) respeta el máximo de Mojang: Rust ve 20");

    let r = env.call_static_method(&prueba, "vidaPorEnviar", "(Ljava/lang/Object;)F", &[JValue::Object(&primero)]);
    let enviada = jvm::revisar(&mut env, r)?.f()?;
    ensure!(enviada == VIDA_MAXIMA, "el paquete de sincronización lleva {enviada}");
    ok("Minecraft mandaría a los clientes el valor que está en Rust");

    // ---- 7. Una medición corta ----
    let rondas = 2_000_000 / mundo.len();
    let mut tiempos: Vec<f64> = Vec::new();
    for vuelta in 0..13 {
        let t = Instant::now();
        let r = env.call_static_method(&prueba, "sumarVidas", "([Ljava/lang/Object;I)D", &[JValue::Object(&entidades), JValue::Int(rondas as i32)]);
        jvm::revisar(&mut env, r)?;
        if vuelta >= 6 {
            tiempos.push(t.elapsed().as_nanos() as f64 / (rondas * mundo.len()) as f64);
        }
    }
    tiempos.sort_by(f64::total_cmp);
    println!("\ngetHealth() con la vida en Rust: {:.1} ns (mediana de {})", tiempos[tiempos.len() / 2], tiempos.len());
    println!("\nFASE 2: todas las comprobaciones pasaron.");
    Ok(())
}

fn ms(t: Instant) -> f64 {
    t.elapsed().as_secs_f64() * 1e3
}

fn ok(que: &str) {
    println!("  OK  {que}");
}

fn vida_en_java(env: &mut JNIEnv, prueba: &JClass, e: &JObject) -> Result<f32> {
    let r = env.call_static_method(prueba, "vida", "(Ljava/lang/Object;)F", &[JValue::Object(e)]);
    Ok(jvm::revisar(env, r)?.f()?)
}

fn altura(env: &mut JNIEnv, prueba: &JClass, e: &JObject) -> Result<f64> {
    let r = env.call_static_method(prueba, "altura", "(Ljava/lang/Object;)D", &[JValue::Object(e)]);
    Ok(jvm::revisar(env, r)?.d()?)
}
