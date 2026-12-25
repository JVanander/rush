//! Fase 4: Rust es dueño de los ítems de unos inventarios reales de Minecraft.
//!
//! Lo normal es correrlo con `run.sh`. Opciones:
//!   --sin-mods       no carga el mod fundidor
//!   --medir          solo mide cuánto tarda leer un ítem
//!   --medir-sin-rust lo mismo, si ningún inventario está en Rust
//!   --operaciones N  cuántas operaciones al azar probar (200000 por defecto)
//!   --semilla N      para repetir una prueba al azar

mod inventario;
#[path = "../../../fase-2/rust-host/src/jvm.rs"]
mod jvm;

use anyhow::{bail, ensure, Context, Result};
use inventario::Casillas;
use jni::objects::{JClass, JIntArray, JObject, JString, JValue};
use jni::JNIEnv;
use std::path::PathBuf;
use std::time::Instant;

const ARRIBA: usize = 0; // 27 casillas
const TOLVA: usize = 27; // 5
const ABAJO: usize = 32; // 27
const ESCENA: usize = 59;
const AL_AZAR: usize = 9;

/// Qué clases de Minecraft hay que preparar para que sus objetos se puedan ligar.
const TABLA: &str = "\
ligado|net/minecraft/world/item/ItemStack|count
aviso|net/minecraft/core/component/PatchedDataComponentMap|set,remove,applyPatch,restorePatch,clearPatch,setAll
lista|net/minecraft/core/NonNullList";

struct Opciones {
    build: PathBuf,
    minecraft: PathBuf,
    con_mods: bool,
    medir: bool,
    medir_sin_rust: bool,
    operaciones: usize,
    semilla: i64,
}

fn leer_opciones() -> Result<Opciones> {
    let mut o = Opciones { build: "build".into(), minecraft: PathBuf::new(), con_mods: true, medir: false, medir_sin_rust: false, operaciones: 200_000, semilla: 1 };
    let mut it = std::env::args().skip(1);
    while let Some(a) = it.next() {
        let mut valor = || it.next().with_context(|| format!("falta el valor de {a}"));
        match a.as_str() {
            "--build" => o.build = valor()?.into(),
            "--minecraft" => o.minecraft = valor()?.into(),
            "--operaciones" => o.operaciones = valor()?.parse()?,
            "--semilla" => o.semilla = valor()?.parse()?,
            "--medir-sin-rust" => o.medir_sin_rust = true,
            "--medir" => o.medir = true,
            "--sin-mods" => o.con_mods = false,
            otro => bail!("opción desconocida: {otro}"),
        }
    }
    Ok(o)
}

/// Las clases de Java que usa la prueba, y cómo llamarlas.
struct Java<'a> {
    env: JNIEnv<'a>,
    escena: JClass<'a>,
    azar: JClass<'a>,
    inventario: JClass<'a>,
}

impl<'a> Java<'a> {
    fn escena(&mut self, metodo: &str, firma: &str, args: &[JValue]) -> Result<jni::objects::JValueOwned<'a>> {
        let r = self.env.call_static_method(&self.escena, metodo, firma, args);
        jvm::revisar(&mut self.env, r)
    }

    fn azar(&mut self, metodo: &str, firma: &str, args: &[JValue]) -> Result<jni::objects::JValueOwned<'a>> {
        let r = self.env.call_static_method(&self.azar, metodo, firma, args);
        jvm::revisar(&mut self.env, r)
    }

    /// Antes de que Rust mire las casillas.
    fn sincronizar(&mut self) -> Result<()> {
        let r = self.env.call_static_method(&self.inventario, "sincronizar", "()V", &[]);
        jvm::revisar(&mut self.env, r).map(drop)
    }

    /// Le dice a Java qué detalles ya no hacen falta.
    fn soltar_basura(&mut self, c: &mut Casillas) -> Result<()> {
        for f in c.basura.drain(..) {
            let r = self.env.call_static_method(&self.inventario, "liberarFicha", "(I)V", &[JValue::Int(f)]);
            jvm::revisar(&mut self.env, r)?;
        }
        Ok(())
    }

    fn fichas_en_uso(&mut self) -> Result<i32> {
        let r = self.env.call_static_method(&self.inventario, "fichasEnUso", "()I", &[]);
        Ok(jvm::revisar(&mut self.env, r)?.i()?)
    }

    fn texto(&mut self, o: JObject) -> Result<String> {
        let s = JString::from(o);
        let t = self.env.get_string(&s)?.into();
        self.env.delete_local_ref(s)?;
        Ok(t)
    }

    fn describir(&mut self, escena: &JObject) -> Result<String> {
        let o = self.escena("describir", "(Ljava/lang/Object;)Ljava/lang/String;", &[JValue::Object(escena)])?.l()?;
        self.texto(o)
    }

    fn id(&mut self, nombre: &str) -> Result<i32> {
        let n: JObject = self.env.new_string(nombre)?.into();
        Ok(self.escena("idDe", "(Ljava/lang/String;)I", &[JValue::Object(&n)])?.i()?)
    }

    fn nombre(&mut self, id: i32) -> Result<String> {
        let o = self.escena("nombreDe", "(I)Ljava/lang/String;", &[JValue::Int(id)])?.l()?;
        self.texto(o)
    }

    fn tick(&mut self, escena: &JObject, n: usize) -> Result<()> {
        for _ in 0..n {
            self.escena("tick", "(Ljava/lang/Object;)V", &[JValue::Object(escena)])?;
        }
        self.sincronizar()
    }

    /// Lo que Rust ve en su memoria, sin preguntarle a Java por el contenido.
    fn mostrar(&mut self, c: &Casillas, titulo: &str, desde: usize, n: usize) -> Result<()> {
        let mut partes = Vec::new();
        for i in 0..n {
            let x = c.leer(desde + i);
            if !x.vacia() {
                let ficha = if x.ficha != 0 { format!(" (ficha {})", x.ficha) } else { String::new() };
                partes.push(format!("{} {}{ficha}", x.cantidad, self.nombre(x.objeto)?));
            }
        }
        println!("  {titulo:<14} {}", if partes.is_empty() { "vacío".into() } else { partes.join(", ") });
        Ok(())
    }
}

fn main() -> Result<()> {
    let o = leer_opciones()?;
    println!("== Fase 4: inventarios de Minecraft con sus ítems en Rust ==\n");
    let mut casillas = Casillas::nuevas(ESCENA + AL_AZAR);

    // ---- 1. JVM, cascarón, mod y Minecraft ----
    let t = Instant::now();
    let classpath = std::fs::read_to_string(o.build.join("classpath.txt")).context("falta build/classpath.txt")?;
    let vm = jvm::arrancar(classpath.trim())?;
    let mut env = vm.attach_current_thread()?;
    let mut jars = vec![o.minecraft.display().to_string(), o.build.join("escena.jar").display().to_string()];
    if o.con_mods {
        jars.push(o.build.join("mod-fundidor.jar").display().to_string());
    }
    let textos = [
        jars.join(";"),
        if o.con_mods { "fundidor.mixins.json".into() } else { String::new() },
        TABLA.to_string(),
        o.build.join("clases-transformadas").display().to_string(),
    ];
    let textos: Vec<JObject> =
        textos.iter().map(|s| env.new_string(s).map(JObject::from)).collect::<jni::errors::Result<_>>()?;
    let mut args: Vec<JValue> = textos.iter().map(JValue::Object).collect();
    args.push(JValue::Long(casillas.base()));
    args.push(JValue::Long(casillas.bytes()));
    let puente = env.find_class("horizon/capa/Puente")?;
    let firma = "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJ)V";
    let r = env.call_static_method(&puente, "iniciar", firma, &args);
    jvm::revisar(&mut env, r)?;
    let mut clase = |nombre: &str| -> Result<JClass> {
        let n: JObject = env.new_string(nombre)?.into();
        let r = env.call_static_method(&puente, "clase", "(Ljava/lang/String;)Ljava/lang/Class;", &[JValue::Object(&n)]);
        Ok(JClass::from(jvm::revisar(&mut env, r)?.l()?))
    };
    // Escena se carga sin iniciar Minecraft; InventarioRust necesita que ya esté iniciado.
    let escena = clase("horizon.prueba.Escena")?;
    let r = env.call_static_method(&escena, "preparar", "()V", &[]);
    jvm::revisar(&mut env, r)?;
    let mut clase = |nombre: &str| -> Result<JClass> {
        let n: JObject = env.new_string(nombre)?.into();
        let r = env.call_static_method(&puente, "clase", "(Ljava/lang/String;)Ljava/lang/Class;", &[JValue::Object(&n)]);
        Ok(JClass::from(jvm::revisar(&mut env, r)?.l()?))
    };
    let azar = clase("horizon.prueba.Azar")?;
    let inventario = clase("horizon.juego.InventarioRust")?;
    let mut j = Java { env: unsafe { env.unsafe_clone() }, escena, azar, inventario };
    println!("[java] Minecraft listo{} en {:.1} s\n", if o.con_mods { " con el mod fundidor" } else { ", sin mods," }, t.elapsed().as_secs_f64());

    if o.medir || o.medir_sin_rust {
        return medir(&mut j, &casillas, o.medir);
    }

    // ---- 2. Una escena en Rust y otra igual toda en Java, para comparar ----
    let crear = "(J)Ljava/lang/Object;";
    let compartida = j.escena("crear", crear, &[JValue::Long(casillas.posicion(0))])?.l()?;
    let normal = j.escena("crear", crear, &[JValue::Long(0)])?.l()?;
    j.sincronizar()?;
    println!("Al empezar, en la memoria de Rust:");
    j.mostrar(&casillas, "barril arriba", ARRIBA, 27)?;
    j.mostrar(&casillas, "tolva", TOLVA, 5)?;
    j.mostrar(&casillas, "barril abajo", ABAJO, 27)?;
    let mut historia = String::new();
    for n in 1..=120 {
        j.tick(&compartida, 1)?;
        j.tick(&normal, 1)?;
        let (a, b) = (j.describir(&compartida)?, j.describir(&normal)?);
        ensure!(a == b, "tick {n}: en Rust hay\n  {a}\ny en Java\n  {b}");
        historia += &a;
        historia.push('\n');
    }
    println!("\nDespués de 120 ticks:");
    j.mostrar(&casillas, "barril arriba", ARRIBA, 27)?;
    j.mostrar(&casillas, "tolva", TOLVA, 5)?;
    j.mostrar(&casillas, "barril abajo", ABAJO, 27)?;
    println!();

    // ---- 3. Comprobaciones ----
    let hierro = j.id(if o.con_mods { "iron_ingot" } else { "raw_iron" })?;
    let (espada, tierra) = (j.id("diamond_sword")?, j.id("dirt")?);
    for i in 0..ABAJO {
        ensure!(casillas.leer(i).vacia(), "quedó algo en la casilla {i}");
    }
    let abajo: Vec<_> = (0..3).map(|i| casillas.leer(ABAJO + i)).collect();
    ensure!((abajo[0].objeto, abajo[0].cantidad, abajo[0].ficha) == (hierro, 5, 0), "hierro: {:?}", abajo[0]);
    ensure!((abajo[1].objeto, abajo[1].cantidad) == (espada, 1) && abajo[1].ficha != 0, "espada: {:?}", abajo[1]);
    ensure!((abajo[2].objeto, abajo[2].cantidad, abajo[2].ficha) == (tierra, 3, 0), "tierra: {:?}", abajo[2]);
    ok(if o.con_mods { "Rust ve que el mod fundió el hierro: entraron 5 crudos y salieron 5 lingotes" } else { "Rust ve los 9 ítems que movió la tolva" });
    ok("los 120 ticks fueron idénticos a los de una escena normal, casilla por casilla");
    let leer_nombre = |j: &mut Java, f: i32| -> Result<String> {
        let x = j.escena("nombreEnFicha", "(I)Ljava/lang/String;", &[JValue::Int(f)])?.l()?;
        j.texto(x)
    };
    ensure!(leer_nombre(&mut j, abajo[1].ficha)? == "Excalibur");
    ok("la espada conserva su nombre, aunque Rust solo guarda una ficha");

    // Rust sube la espada otra vez, sin llamar a Java, y la tolva la vuelve a bajar.
    let vieja = j.escena("pilaDeAbajo", "(Ljava/lang/Object;I)Ljava/lang/Object;", &[JValue::Object(&compartida), JValue::Int(1)])?.l()?;
    ensure!(casillas.mover(ABAJO + 1, ARRIBA + 20));
    let quedo = j.escena("estropear", "(Ljava/lang/Object;)I", &[JValue::Object(&vieja)])?.i()?;
    ensure!(quedo == 0 && casillas.leer(ARRIBA + 20).cantidad == 1, "la referencia vieja sigue viva: {quedo}");
    ensure!(casillas.poner(ARRIBA + 21, j.id("diamond")?, 2));
    let d = j.describir(&compartida)?;
    ensure!(d.contains("20:1 diamond_sword") && d.contains("Excalibur") && d.contains("21:2 diamond"), "Java ve: {d}");
    ok("Rust mueve la espada y pone 2 diamantes, y Minecraft los ve sin avisarle");
    ok("una referencia de Java a la espada, de antes de moverla, ya no puede cambiarla");
    j.tick(&compartida, 60)?;
    let otra_vez = casillas.leer(ABAJO + 1);
    ensure!(otra_vez.objeto == espada && leer_nombre(&mut j, otra_vez.ficha)? == "Excalibur", "{otra_vez:?}");
    ensure!(casillas.leer(ARRIBA + 21).vacia());
    ok("la tolva vuelve a bajar lo que puso Rust, con su nombre");

    // Guardar y volver a cargar el barril, como al cerrar y abrir un mundo.
    let antes = j.describir(&compartida)?;
    let uno = [JValue::Object(&compartida)];
    let datos = j.escena("guardar", "(Ljava/lang/Object;)Ljava/lang/Object;", &uno)?.l()?;
    j.escena("vaciarAbajo", "(Ljava/lang/Object;)V", &uno)?;
    j.sincronizar()?;
    ensure!((0..27).all(|i| casillas.leer(ABAJO + i).vacia()), "el barril no quedó vacío");
    j.escena("cargar", "(Ljava/lang/Object;Ljava/lang/Object;)V", &[JValue::Object(&compartida), JValue::Object(&datos)])?;
    j.sincronizar()?;
    let cargada = casillas.leer(ABAJO + 1);
    ensure!(cargada.objeto == espada && leer_nombre(&mut j, cargada.ficha)? == "Excalibur", "{cargada:?}");
    ensure!(j.describir(&compartida)? == antes);
    ensure!(casillas.quitar(ABAJO, 1) == 1 && j.describir(&compartida)? != antes, "Java no ve los cambios de Rust");
    ok("al guardar el barril y volver a cargarlo, sigue conectado a Rust y con lo mismo");

    // ---- 4. Operaciones al azar ----
    let t = Instant::now();
    let pos = casillas.posicion(ESCENA);
    let azar = j.azar("crear", "(JJ)Ljava/lang/Object;", &[JValue::Long(o.semilla), JValue::Long(pos)])?.l()?;
    let mut x = o.semilla as u64 ^ 0x9E37_79B9_7F4A_7C15; // xorshift: basta para elegir operaciones
    let mut dado = |n: usize| { x ^= x << 13; x ^= x >> 7; x ^= x << 17; (x % n as u64) as usize };
    let (mut de_rust, tandas) = (0, o.operaciones / 25);
    for tanda in 0..tandas {
        j.azar("tanda", "(Ljava/lang/Object;I)V", &[JValue::Object(&azar), JValue::Int(25)])?;
        j.sincronizar()?;
        revisar_memoria(&mut j, &casillas, &azar).with_context(|| format!("tanda {tanda}, después de Java"))?;

        let (op, a, b, n) = (dado(3), dado(AL_AZAR), dado(AL_AZAR), 1 + dado(8) as i32);
        let (hecha, b) = match op {
            0 => (casillas.mover(ESCENA + a, ESCENA + b), b),
            1 => (casillas.quitar(ESCENA + a, n) > 0, b),
            _ => (casillas.poner(ESCENA + a, tierra, n), tierra as usize),
        };
        j.soltar_basura(&mut casillas)?;
        if hecha {
            de_rust += 1;
            let args = [JValue::Object(&azar), JValue::Int(op as i32), JValue::Int(a as i32), JValue::Int(b as i32), JValue::Int(n)];
            j.azar("imitarRust", "(Ljava/lang/Object;IIII)V", &args)?;
            revisar_memoria(&mut j, &casillas, &azar).with_context(|| format!("tanda {tanda}, después de Rust"))?;
        }
    }
    ok(&format!("{} operaciones al azar de Java y {de_rust} de Rust: siempre igual a un inventario normal ({:.1} s)", tandas * 25, t.elapsed().as_secs_f64()));
    j.escena("retirar", "(Ljava/lang/Object;)V", &[JValue::Object(&compartida)])?;
    ensure!((0..27).all(|i| casillas.leer(ABAJO + i).vacia()) && j.describir(&compartida)?.contains("Excalibur"));
    ok("al quitar el barril, sus casillas quedan libres y Java conserva los ítems");
    let con_ficha = (0..ESCENA + AL_AZAR).filter(|&i| casillas.leer(i).ficha != 0).count() as i32;
    ensure!(j.fichas_en_uso()? == con_ficha, "hay {} fichas en uso y {con_ficha} casillas con ficha", j.fichas_en_uso()?);
    ok("no quedó ninguna ficha perdida");

    let ultima = historia.lines().last().unwrap_or_default();
    println!("\nHISTORIA {:x} {ultima}", hash_java(&historia));
    println!("FASE 4: todas las comprobaciones pasaron.");
    Ok(())
}

fn escena_llena<'a>(j: &mut Java<'a>, pos: i64) -> Result<JObject<'a>> {
    let e = j.escena("crear", "(J)Ljava/lang/Object;", &[JValue::Long(pos)])?.l()?;
    j.escena("llenar", "(Ljava/lang/Object;)V", &[JValue::Object(&e)])?;
    Ok(e)
}

/// Cuánto tarda leer un ítem y su cantidad.
fn medir(j: &mut Java, casillas: &Casillas, con_rust: bool) -> Result<()> {
    let normal = escena_llena(j, 0)?;
    let en_rust = if con_rust { escena_llena(j, casillas.posicion(0))? } else { JObject::null() };
    let firma = "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/String;";
    let o = j.escena("medirMezcla", firma, &[JValue::Object(&normal), JValue::Object(&en_rust)])?.l()?;
    println!("medición: {}", j.texto(o)?);
    Ok(())
}

/// Compara la memoria de Rust con el inventario normal que recibió lo mismo.
fn revisar_memoria(j: &mut Java, c: &Casillas, azar: &JObject) -> Result<()> {
    let arr = JIntArray::from(j.azar("esperado", "(Ljava/lang/Object;)[I", &[JValue::Object(azar)])?.l()?);
    let mut v = [0i32; AL_AZAR * 3];
    j.env.get_int_array_region(&arr, 0, &mut v)?;
    j.env.delete_local_ref(arr)?;
    for i in 0..AL_AZAR {
        let x = c.leer(ESCENA + i);
        let veo = if x.vacia() { [0, 0, 0] } else { [x.objeto, x.cantidad, (x.ficha != 0) as i32] };
        ensure!(veo == v[i * 3..i * 3 + 3], "casilla {i}: Rust ve {veo:?} y debería ser {:?}", &v[i * 3..i * 3 + 3]);
    }
    Ok(())
}

/// El mismo cálculo que String.hashCode() de Java, para comparar con Minecraft puro.
fn hash_java(s: &str) -> u32 {
    s.encode_utf16().fold(0u32, |h, c| h.wrapping_mul(31).wrapping_add(c as u32))
}

fn ok(que: &str) {
    println!("  OK  {que}");
}
