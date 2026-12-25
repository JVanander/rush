//! Fase 6: a mitad de un tick, Java le pregunta a Rust por bloques y criaturas.
//!
//! Lo normal es correrlo con `run.sh`. Opciones:
//!   --sin-mods       no carga el mod de prueba
//!   --ticks N        cuánto dura la prueba (300 por defecto)
//!   --semilla N      para repetir una prueba al azar
//!   --guion ARCHIVO  dónde escribir lo que pasó, para el árbitro
//!   --medir          solo mide cuánto cuesta preguntar

mod bloques;
mod criaturas;
#[path = "../../../fase-2/rust-host/src/jvm.rs"]
mod jvm;
mod mundo;
mod zonas;

use anyhow::{bail, ensure, Context, Result};
use criaturas::{tabla_campos, Criatura, DESTINO, MUDADA, TAMANO, V3};
use jni::objects::{JClass, JIntArray, JObject, JString, JValue, JValueOwned};
use jni::JNIEnv;
use mundo::{funciones, respondiendo, Mundo};
use std::collections::HashMap;
use std::fmt::Write as _;
use std::io::Write as _;
use std::path::PathBuf;
use std::time::Instant;

const LUGARES: usize = 1000;
const LADO: i32 = 24; // el terreno va de -LADO a LADO
const SUELO: i32 = 64;

struct Opciones { build: PathBuf, minecraft: PathBuf, guion: PathBuf, con_mods: bool, ticks: usize, semilla: u64, medir: bool }

fn leer_opciones() -> Result<Opciones> {
    let mut o = Opciones { build: "build".into(), minecraft: PathBuf::new(), guion: "build/guion.txt".into(), con_mods: true, ticks: 300, semilla: 1, medir: false };
    let mut it = std::env::args().skip(1);
    while let Some(a) = it.next() {
        let mut valor = || it.next().with_context(|| format!("falta el valor de {a}"));
        match a.as_str() {
            "--build" => o.build = valor()?.into(),
            "--minecraft" => o.minecraft = valor()?.into(),
            "--guion" => o.guion = valor()?.into(),
            "--ticks" => o.ticks = valor()?.parse()?,
            "--semilla" => o.semilla = valor()?.parse()?,
            "--sin-mods" => o.con_mods = false,
            "--medir" => o.medir = true,
            otro => bail!("opción desconocida: {otro}"),
        }
    }
    Ok(o)
}

struct Java<'a> { env: JNIEnv<'a>, clases: HashMap<&'static str, JClass<'a>> }

impl<'a> Java<'a> {
    fn llamar(&mut self, clase: &str, metodo: &str, firma: &str, args: &[JValue]) -> Result<JValueOwned<'a>> {
        let r = self.env.call_static_method(&self.clases[clase], metodo, firma, args);
        jvm::revisar(&mut self.env, r)
    }
    fn tick(&mut self, m: &mut Mundo, ids: &[u32]) -> Result<Vec<(i32, i32, i32)>> {
        m.prestar_lista(ids);
        let args = [JValue::Long(m.mostrador.pos_lista()), JValue::Int(ids.len() as i32)];
        respondiendo(m, || self.llamar("MundoRust", "tick", "(JI)V", &args))?;
        Ok(m.recoger())
    }
}

/// Los bloques por su nombre, con el número que les da Rust y el que les da Minecraft.
struct Nombres { de_rust: Vec<String>, a_minecraft: Vec<i32>, numero: HashMap<String, u32>, por_bloque: HashMap<String, Vec<u32>> }

impl Nombres {
    /// Rust los ordena por nombre, así sus números no se parecen a los de Minecraft.
    fn nuevos(texto: &str) -> (Self, Vec<i32>) {
        let originales: Vec<&str> = texto.lines().collect();
        let mut orden: Vec<usize> = (0..originales.len()).collect();
        orden.sort_by_key(|&i| originales[i]);
        let mut a_rust = vec![0; orden.len()];
        for (r, &i) in orden.iter().enumerate() { a_rust[i] = r as i32; }
        let de_rust: Vec<String> = orden.iter().map(|&i| originales[i].to_string()).collect();
        let numero = de_rust.iter().enumerate().map(|(i, n)| (n.clone(), i as u32)).collect();
        let mut por_bloque: HashMap<String, Vec<u32>> = HashMap::new();
        for (i, n) in de_rust.iter().enumerate() { por_bloque.entry(n.split('[').next().unwrap().into()).or_default().push(i as u32); }
        (Nombres { de_rust, a_minecraft: orden.iter().map(|&i| i as i32).collect(), numero, por_bloque }, a_rust)
    }
    fn uno(&self, n: &str) -> u32 { self.numero[&format!("minecraft:{n}")] }
}

/// xorshift: basta para elegir, y se repite igual con la misma semilla.
struct Dado(u64);
impl Dado {
    fn tirar(&mut self, n: usize) -> usize {
        self.0 ^= self.0 << 13; self.0 ^= self.0 >> 7; self.0 ^= self.0 << 17;
        (self.0 % n as u64) as usize
    }
    fn entre(&mut self, a: f64, b: f64) -> f64 { a + (b - a) * self.tirar(1_000_000) as f64 / 1e6 }
}

fn main() -> Result<()> {
    let o = leer_opciones()?;
    println!("== Fase 6: Java le pregunta a Rust a mitad del tick ==\n");
    let mut m = Mundo::nuevo(LUGARES, 0);

    let t = Instant::now();
    let classpath = std::fs::read_to_string(o.build.join("classpath.txt")).context("falta build/classpath.txt")?;
    let vm = jvm::arrancar(classpath.trim())?;
    let mut env = vm.attach_current_thread()?;
    let jar = |n: &str| o.build.join(n).display().to_string();
    let mut jars = vec![o.minecraft.display().to_string(), jar("prueba.jar")];
    if o.con_mods { jars.push(jar("mod-vecino.jar")); }
    let textos = [jars.join(";"), if o.con_mods { "vecino.mixins.json".into() } else { String::new() }, tabla_campos(), jar("clases-transformadas")];
    let textos: Vec<JObject> = textos.iter().map(|s| env.new_string(s).map(JObject::from)).collect::<jni::errors::Result<_>>()?;
    let mut args: Vec<JValue> = textos.iter().map(JValue::Object).collect();
    args.extend([JValue::Long(m.mostrador.base()), JValue::Long(m.mostrador.bytes())]);
    let puente = env.find_class("horizon/capa/Puente")?;
    let r = env.call_static_method(&puente, "iniciar", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJ)V", &args);
    jvm::revisar(&mut env, r)?;
    let direcciones = env.find_class("horizon/capa/PreguntasRust$Direcciones")?;
    let f = funciones().map(JValue::Long);
    let r = env.call_static_method(&direcciones, "poner", "(JJJJJ)V", &f);
    jvm::revisar(&mut env, r)?;

    let mut j = Java { env: unsafe { env.unsafe_clone() }, clases: HashMap::from([("Puente", puente)]) };
    for (corto, largo) in [("MundoPrueba", "horizon.prueba.MundoPrueba"), ("SeccionRust", "horizon.juego.SeccionRust"),
                           ("MundoRust", "horizon.prueba.MundoRust")] {
        let n: JObject = j.env.new_string(largo)?.into();
        let c = j.llamar("Puente", "clase", "(Ljava/lang/String;)Ljava/lang/Class;", &[JValue::Object(&n)])?.l()?;
        j.clases.insert(corto, c.into());
        if corto == "MundoPrueba" { j.llamar(corto, "preparar", "()V", &[])?; }
    }
    let s = JString::from(j.llamar("SeccionRust", "nombres", "()Ljava/lang/String;", &[])?.l()?);
    let texto: String = j.env.get_string(&s)?.into();
    let (n, a_rust) = Nombres::nuevos(&texto);
    let numeros: JIntArray = j.env.new_int_array(a_rust.len() as i32)?;
    j.env.set_int_array_region(&numeros, 0, &a_rust)?;
    j.llamar("SeccionRust", "traduccion", "([I)V", &[JValue::Object(&numeros)])?;
    m.bloques.aire = n.uno("air");
    let q = &m.mostrador;
    let args = [JValue::Int(LUGARES as i32), JValue::Long(q.pos_respuestas()), JValue::Long(q.pos(0)), JValue::Long(TAMANO as i64), JValue::Int(MUDADA as i32), JValue::Int(DESTINO as i32)];
    j.llamar("MundoRust", "preparar", "(IJJJII)V", &args)?;
    println!("[java] Minecraft listo{} en {:.1} s\n", if o.con_mods { " con el mod" } else { ", sin mods," }, t.elapsed().as_secs_f64());

    if o.medir { return medir(&mut j, &mut m, &n, &o); }
    if o.con_mods { ejemplo(&mut j, &mut m, &n)?; }
    todos_los_bloques(&mut j, &mut m, &n)?;
    al_azar(&mut j, &mut m, &n, &o)?;
    println!("\nFASE 6: la corrida terminó. Falta que el árbitro la compare con Minecraft puro (lo hace run.sh).");
    Ok(())
}

fn nacer(j: &mut Java, m: &mut Mundo, id: u32, vida: f32, semilla: i32, p: V3) -> Result<()> {
    let l = m.agregar(Criatura::nueva(id, vida, p));
    let args = [JValue::Int(l as i32), JValue::Long(m.mostrador.pos(l)), JValue::Int(id as i32), JValue::Long(semilla as i64)];
    j.llamar("MundoRust", "nacer", "(IJIJ)V", &args).map(drop)
}

fn quitar(j: &mut Java, m: &mut Mundo, i: usize) -> Result<()> {
    let l = m.quitar(i);
    j.llamar("MundoRust", "morir", "(I)V", &[JValue::Int(l as i32)]).map(drop)
}

/// Una escena corta que se entiende a simple vista.
fn ejemplo(j: &mut Java, m: &mut Mundo, n: &Nombres) -> Result<()> {
    for x in -3..=3 { for z in -3..=3 { m.bloques.poner(x, SUELO, z, n.uno("stone")); } }
    m.bloques.poner(0, SUELO + 1, 0, n.uno("gold_block"));
    nacer(j, m, 1, 10.0, 1, [0.5, SUELO as f64 + 2.0, 0.5])?; // sobre el oro
    nacer(j, m, 2, 5.0, 2, [1.5, SUELO as f64 + 1.0, 0.5])?;  // al lado, en el suelo
    println!("Ejemplo: dos criaturas sobre piedra; la 1 está parada en un bloque de oro.");
    println!("  tick | bloque bajo la 1 | vida 1 | altura 1 | vida 2 | separación");
    let ver = |m: &Mundo, t: usize| {
        let (a, b) = (&m.criaturas[0], &m.criaturas[1]);
        println!("  {t:<4} | {:<16} | {:<6} | {:<8.3} | {:<6} | {:.3}", n.de_rust[m.bloques.leer(0, SUELO + 1, 0) as usize].trim_start_matches("minecraft:"),
                 a.vida, a.posicion[1], b.vida, (b.posicion[0] - a.posicion[0]).abs());
    };
    ver(m, 0);
    for t in 1..=16 {
        j.tick(m, &[1])?; // la 2 no tiene turno: solo se presta porque la 1 la encuentra
        if [1, 2, 3, 8, 16].contains(&t) { ver(m, t); }
    }
    let (a, b) = (&m.criaturas[0], &m.criaturas[1]);
    ensure!(m.bloques.leer(0, SUELO + 1, 0) == m.bloques.aire && a.posicion[1] == SUELO as f64 + 1.0);
    ensure!(a.vida + b.vida == 19.0 && b.vida > 5.0 && b.edad == 0);
    ok("la 1 se comió el oro, cayó sobre la piedra y compartió vida con la 2, que Java encontró preguntando");
    while !m.criaturas.is_empty() { quitar(j, m, 0)?; }
    for x in -3..=3 { for z in -3..=3 { m.bloques.poner(x, SUELO, z, m.bloques.aire); } }
    Ok(())
}

fn todos_los_bloques(j: &mut Java, m: &mut Mundo, n: &Nombres) -> Result<()> {
    const Y: i32 = 200;
    let mut de_minecraft = vec![0; n.a_minecraft.len()];
    for (r, &i) in n.a_minecraft.iter().enumerate() { de_minecraft[i as usize] = r as u32; }
    let total = de_minecraft.len();
    for (i, &r) in de_minecraft.iter().enumerate() { m.bloques.poner(i as i32, Y, 0, r); }
    respondiendo(m, || j.llamar("MundoRust", "todosLosBloques", "(I)I", &[JValue::Int(Y)]))?;
    m.bloques.aplicar();
    for i in 0..total {
        ensure!(m.bloques.leer(i as i32, Y, 0) == de_minecraft[(i + 1) % total], "Rust no recibió bien el bloque {i}");
        m.bloques.poner(i as i32, Y, 0, m.bloques.aire);
    }
    ok(&format!("los {total} bloques y variantes de Minecraft van y vuelven sin confundirse"));
    Ok(())
}

/// Bloques con los que una criatura se comporta distinto: resbala, rebota, flota, trepa, se atasca...
const TERRENO: [&str; 22] = ["stone", "gold_block", "gold_block", "oak_fence", "oak_stairs", "stone_slab", "water", "lava", "ice", "slime_block", "honey_block",
    "soul_sand", "cobweb", "ladder", "scaffolding", "sweet_berry_bush", "cactus", "magma_block", "oak_fence_gate", "white_carpet", "snow", "bubble_column"];

fn poner_terreno(m: &mut Mundo, n: &Nombres, d: &mut Dado, mut anotar: impl FnMut(i32, i32, i32, u32)) {
    for x in -LADO..=LADO {
        for z in -LADO..=LADO {
            let borde = x.abs() == LADO || z.abs() == LADO;
            for y in SUELO..=SUELO + if borde { 8 } else { 2 } {
                let b = if borde || y == SUELO { n.uno("stone") }
                    else if d.tirar(100) < 22 { let v = &n.por_bloque[&format!("minecraft:{}", TERRENO[d.tirar(TERRENO.len())])]; v[d.tirar(v.len())] }
                    else { continue };
                m.bloques.poner(x, y, z, b);
                anotar(x, y, z, b);
            }
        }
    }
}

fn lugar_al_azar(d: &mut Dado) -> V3 {
    let l = LADO as f64 - 1.5;
    [d.entre(-l, l), d.entre(SUELO as f64 + 1.0, SUELO as f64 + 6.0), d.entre(-l, l)]
}

fn hex(v: &[f64]) -> String { v.iter().fold(String::new(), |mut s, x| { write!(s, " {:x}", x.to_bits()).unwrap(); s }) }

fn al_azar(j: &mut Java, m: &mut Mundo, n: &Nombres, o: &Opciones) -> Result<()> {
    let mut d = Dado(o.semilla ^ 0x9E37_79B9_7F4A_7C15);
    let mut g = std::io::BufWriter::new(std::fs::File::create(&o.guion)?);
    let mut lineas = String::new();
    poner_terreno(m, n, &mut d, |x, y, z, b| writeln!(lineas, "bloque {x} {y} {z} {}", n.a_minecraft[b as usize]).unwrap());
    g.write_all(lineas.as_bytes())?;
    m.cuenta = Default::default();
    let (mut id, mut turnos, mut quitadas, mut comidos) = (100u32, 0usize, 0, 0);
    let t = Instant::now();
    for tick in 0..o.ticks {
        // Entre ticks, Rust hace lo suyo.
        for _ in 0..if tick == 0 { 150 } else { d.tirar(3) } {
            id += 1;
            let (vida, p) = (4.0 + d.tirar(17) as f32, lugar_al_azar(&mut d));
            nacer(j, m, id, vida, id as i32, p)?;
            writeln!(g, "nace {id} {id}{}", hex(&[vida as f64, p[0], p[1], p[2]]))?;
        }
        for _ in 0..4 {
            let i = d.tirar(m.criaturas.len());
            let p = lugar_al_azar(&mut d);
            m.mudar(i, p);
            writeln!(g, "muda {}{}", m.criaturas[i].id, hex(&p))?;
        }
        for _ in 0..12 {
            let i = d.tirar(m.criaturas.len());
            let v = [d.entre(-0.8, 0.8), d.entre(0.0, 0.6), d.entre(-0.8, 0.8)];
            m.criaturas[i].velocidad = v;
            writeln!(g, "empuja {}{}", m.criaturas[i].id, hex(&v))?;
        }
        for _ in 0..3 {
            let i = d.tirar(m.criaturas.len());
            let c = &mut m.criaturas[i];
            if c.vida > 0.0 { c.vida = d.tirar(21) as f32; writeln!(g, "vida {}{}", c.id, hex(&[c.vida as f64]))?; }
        }
        for _ in 0..6 {
            let (x, y, z) = (d.tirar(40) as i32 - 20, SUELO + 1 + d.tirar(2) as i32, d.tirar(40) as i32 - 20);
            let v = &n.por_bloque[&format!("minecraft:{}", TERRENO[d.tirar(TERRENO.len())])];
            let b = v[d.tirar(v.len())];
            m.bloques.poner(x, y, z, b);
            writeln!(g, "bloque {x} {y} {z} {}", n.a_minecraft[b as usize])?;
        }

        // Solo algunas tienen turno en Java. Las demás son de Rust, y aun así las otras pueden empujarlas.
        let ids: Vec<u32> = m.criaturas.iter().filter(|_| d.tirar(10) < 7).map(|c| c.id).collect();
        turnos += ids.len();
        writeln!(g, "tick{}", ids.iter().fold(String::new(), |s, i| s + " " + &i.to_string()))?;
        let cambiados = j.tick(m, &ids)?;
        comidos += cambiados.len();
        for (x, y, z) in cambiados { writeln!(g, "hay {x} {y} {z} {}", n.a_minecraft[m.bloques.leer(x, y, z) as usize])?; }

        for c in &m.criaturas {
            let (p, v, b) = (c.posicion, c.velocidad, c.caja);
            let datos = [c.vida as f64, c.edad as f64, c.caida, c.en_suelo as i32 as f64, c.death_time as f64, p[0], p[1], p[2], v[0], v[1], v[2], b[0], b[1], b[2], b[3], b[4], b[5]];
            writeln!(g, "criatura {}{}", c.id, hex(&datos))?;
        }
        for i in (0..m.criaturas.len()).rev() {
            if m.criaturas[i].death_time >= 20 || m.criaturas[i].posicion[1] < 40.0 {
                writeln!(g, "quita {}", m.criaturas[i].id)?;
                quitar(j, m, i)?;
                quitadas += 1;
            }
        }
    }
    for x in -LADO..=LADO { for y in SUELO..SUELO + 10 { for z in -LADO..=LADO {
        writeln!(g, "hay {x} {y} {z} {}", n.a_minecraft[m.bloques.leer(x, y, z) as usize])?;
    } } }
    g.flush()?;
    let c = m.cuenta;
    let por = |x: u64| x as f64 / turnos as f64;
    println!("\nAl azar: {} ticks con {} criaturas al final ({quitadas} se fueron), {:.1} s", o.ticks, m.criaturas.len(), t.elapsed().as_secs_f64());
    println!("  en cada turno de una criatura, Java preguntó por {:.0} bloques y {:.1} veces por criaturas cercanas ({:.1} encontradas)", por(c.bloques), por(c.cercanas), por(c.halladas));
    println!("  {} criaturas se prestaron al vuelo y Java cambió {comidos} bloques", c.al_vuelo);
    ensure!(c.al_vuelo > 0 && (comidos > 0) == o.con_mods, "la prueba no ejercitó lo que debía");
    Ok(())
}

// ---------------------------------------------------------------- mediciones

fn medio(mut v: Vec<f64>) -> f64 { v.sort_by(f64::total_cmp); v[v.len() / 2] }

/// Mide el mundo de Rust y deja escrito el mismo mundo para que el árbitro mida Minecraft puro.
fn medir(j: &mut Java, m: &mut Mundo, n: &Nombres, o: &Opciones) -> Result<()> {
    const N: usize = 200;
    let mut d = Dado(7);
    let mut g = String::new();
    poner_terreno(m, n, &mut d, |x, y, z, b| writeln!(g, "bloque {x} {y} {z} {}", n.a_minecraft[b as usize]).unwrap());
    let ids: Vec<u32> = (1..=N as u32).collect();
    for &id in &ids {
        let p = lugar_al_azar(&mut d);
        nacer(j, m, id, 20.0, id as i32, p)?;
        writeln!(g, "nace {id} {} {} {}", p[0], p[1], p[2])?;
    }
    std::fs::write(&o.guion, g)?;
    let lista = [JValue::Long(m.mostrador.pos_lista()), JValue::Int(N as i32)];
    let mut t: [Vec<f64>; 5] = Default::default();
    let mut en_ticks = 0;
    for vuelta in 0..1600 {
        // Antes de la 1000, Java todavía se está optimizando.
        let mut anotar = |k: usize, t0: Instant, entre: usize| if vuelta >= 1000 { t[k].push(t0.elapsed().as_nanos() as f64 / entre as f64) };
        let antes = m.cuenta.bloques;
        let t0 = Instant::now(); m.prestar_lista(&ids); anotar(0, t0, N);
        let t0 = Instant::now(); respondiendo(m, || j.llamar("MundoRust", "tick", "(JI)V", &lista))?; anotar(1, t0, N);
        let t0 = Instant::now(); m.recoger(); anotar(2, t0, N);
        en_ticks += m.cuenta.bloques - antes;
        let t0 = Instant::now(); let k = respondiendo(m, || j.llamar("MundoRust", "leerBloques", "()I", &[]))?.i()?; anotar(3, t0, k as usize);
        m.prestar_lista(&ids);
        let t0 = Instant::now(); respondiendo(m, || j.llamar("MundoRust", "buscar", "(JI)I", &lista))?; anotar(4, t0, N);
        m.recoger();
    }
    println!("bloques por los que pregunta cada criatura en un tick: {:.0}", en_ticks as f64 / (N * 1600) as f64);
    let [a, b, r, bl, ce] = t.map(medio);
    println!("medición: prestar {a:.0}\nmedición: recoger {r:.0}\nmedición: tick en Rust {b:.0}");
    println!("medición: un bloque en Rust {bl:.1}\nmedición: cercanas en Rust {ce:.0}");
    Ok(())
}

fn ok(que: &str) { println!("  OK  {que}"); }
