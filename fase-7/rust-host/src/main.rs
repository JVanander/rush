//! Fase 7: animales y monstruos de verdad, con su inteligencia, y sus datos en Rust.
//!
//! Lo normal es correrlo con `run.sh`. Opciones:
//!   --sin-mods       no carga el mod de prueba
//!   --ticks N        cuánto dura la prueba (300 por defecto)
//!   --semilla N      para repetir una prueba al azar
//!   --todas          con todas las especies del juego
//!   --solo A,B       solo esas especies, como wolf,sheep
//!   --lugares N      cuántas criaturas caben en el mostrador, contando las que Java todavía recuerda (4096)
//!   --guion ARCHIVO  dónde escribir lo que pasó, para el árbitro
//!   --medir          solo mide cuánto cuesta el turno de una criatura

#[path = "../../../fase-6/rust-host/src/bloques.rs"]
mod bloques;
mod criaturas;
#[path = "../../../fase-2/rust-host/src/jvm.rs"]
mod jvm;
mod mundo;
#[path = "../../../fase-6/rust-host/src/zonas.rs"]
mod zonas;

use anyhow::{bail, ensure, Context, Result};
use criaturas::{tabla_campos, Criatura, DESTINO, MUDADA, TAMANO, V3};
use jni::objects::{JClass, JIntArray, JObject, JString, JValue, JValueOwned};
use jni::JNIEnv;
use mundo::{funciones, respondiendo, Mundo};
use std::collections::{BTreeMap, HashMap};
use std::fmt::Write as _;
use std::io::Write as _;
use std::path::PathBuf;
use std::time::Instant;

const LADO: i32 = 24; // el terreno va de -LADO a LADO
const SUELO: i32 = 64;
const EJEMPLO: i32 = 100; // el centro del cuadro del ejemplo
const EJEMPLO_TICKS: usize = 200;
const MEDIR_TICKS: usize = 2000;

struct Opciones { build: PathBuf, minecraft: PathBuf, guion: PathBuf, con_mods: bool, ticks: usize, semilla: u64, medir: bool, todas: bool, lugares: usize, solo: Option<String> }

fn leer_opciones() -> Result<Opciones> {
    let mut o = Opciones { build: "build".into(), minecraft: PathBuf::new(), guion: "build/guion.txt".into(), con_mods: true, ticks: 300, semilla: 1, medir: false, todas: false, lugares: 4096, solo: None };
    let mut it = std::env::args().skip(1);
    while let Some(a) = it.next() {
        let mut valor = || it.next().with_context(|| format!("falta el valor de {a}"));
        match a.as_str() {
            "--build" => o.build = valor()?.into(),
            "--minecraft" => o.minecraft = valor()?.into(),
            "--guion" => o.guion = valor()?.into(),
            "--ticks" => o.ticks = valor()?.parse()?,
            "--semilla" => o.semilla = valor()?.parse()?,
            "--solo" => o.solo = Some(valor()?),
            "--sin-mods" => o.con_mods = false,
            "--lugares" => o.lugares = valor()?.parse()?,
            "--todas" => o.todas = true,
            "--medir" => o.medir = true,
            otro => bail!("opción desconocida: {otro}"),
        }
    }
    Ok(o)
}

struct Java<'a> { env: JNIEnv<'a>, clases: HashMap<&'static str, JClass<'a>>, hora: i64 }

impl<'a> Java<'a> {
    fn llamar(&mut self, clase: &str, metodo: &str, firma: &str, args: &[JValue]) -> Result<JValueOwned<'a>> {
        let r = self.env.call_static_method(&self.clases[clase], metodo, firma, args);
        jvm::revisar(&mut self.env, r)
    }
    fn texto(&mut self, clase: &str, metodo: &str) -> Result<String> {
        let s = JString::from(self.llamar(clase, metodo, "()Ljava/lang/String;", &[])?.l()?);
        let t = self.env.get_string(&s)?.into();
        Ok(t)
    }
    /// Un tick de las criaturas con esos números. Devuelve los bloques que cambió Java.
    fn tick(&mut self, m: &mut Mundo, ids: &[u32], costos: &mut Vec<[f64; 3]>) -> Result<Vec<(i32, i32, i32)>> {
        self.hora += 1;
        let (a, cuantas) = (Instant::now(), m.criaturas.len() as f64);
        m.prestar();
        let [movidas, bloques, turnos] = m.listas(ids);
        let args = [JValue::Long(m.mostrador.pos_lista()), JValue::Int(movidas), JValue::Int(bloques), JValue::Int(turnos), JValue::Long(self.hora)];
        let b = Instant::now();
        respondiendo(m, || self.llamar("ServidorRust", "tick", "(JIIIJ)V", &args))?;
        let c = Instant::now();
        let cambios = m.recoger();
        costos.push([b - a, c - b, c.elapsed()].map(|t| t.as_nanos() as f64 / cuantas));
        Ok(cambios)
    }
    /// Crea una criatura con el código de Minecraft. Puede traer compañía: a veces un zombi nace montado en una gallina.
    fn nacer(&mut self, m: &mut Mundo, tipo: &str, semilla: i32, p: V3) -> Result<Option<u32>> {
        let i = m.criaturas.len();
        let t: JObject = self.env.new_string(tipo)?.into();
        let args = [JValue::Object(&t), JValue::Int(semilla), JValue::Double(p[0]), JValue::Double(p[1]), JValue::Double(p[2])];
        m.prestar();
        respondiendo(m, || self.llamar("ServidorRust", "nacer", "(Ljava/lang/String;IDDD)V", &args))?;
        m.recoger();
        self.env.delete_local_ref(t)?;
        // Minecraft rechaza a una criatura si ya hay otra con su mismo número único. Pasa muy de vez en cuando.
        Ok(m.criaturas.get(i..).and_then(|n| n.last()).map(|c| c.id))
    }
    fn quitar(&mut self, m: &mut Mundo, id: u32) -> Result<()> {
        m.prestar();
        respondiendo(m, || self.llamar("ServidorRust", "quitar", "(I)V", &[JValue::Int(id as i32)]))?;
        m.recoger();
        Ok(())
    }
}

/// Los bloques por su nombre, con el número que les da Rust y el que les da Minecraft.
struct Nombres { a_minecraft: Vec<i32>, numero: HashMap<String, u32>, por_bloque: HashMap<String, Vec<u32>> }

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
        (Nombres { a_minecraft: orden.iter().map(|&i| i as i32).collect(), numero, por_bloque }, a_rust)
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
    println!("== Fase 7: animales y monstruos de verdad con sus datos en Rust ==\n");
    let mut m = Mundo::nuevo(o.lugares);

    let t = Instant::now();
    let classpath = std::fs::read_to_string(o.build.join("classpath.txt")).context("falta build/classpath.txt")?;
    let vm = jvm::arrancar(classpath.trim())?;
    let mut env = vm.attach_current_thread()?;
    let jar = |n: &str| o.build.join(n).display().to_string();
    let mut jars = vec![o.minecraft.display().to_string(), jar("prueba.jar")];
    let mut mixins = "azar.mixins.json".to_string();
    if o.con_mods { jars.push(jar("mod-granja.jar")); mixins += ";granja.mixins.json"; }
    let textos = [jars.join(";"), mixins, tabla_campos(), String::new()];
    let textos: Vec<JObject> = textos.iter().map(|s| env.new_string(s).map(JObject::from)).collect::<jni::errors::Result<_>>()?;
    let mut args: Vec<JValue> = textos.iter().map(JValue::Object).collect();
    args.extend([JValue::Long(m.mostrador.base()), JValue::Long(m.mostrador.bytes())]);
    let puente = env.find_class("horizon/capa/Puente")?;
    let r = env.call_static_method(&puente, "iniciar", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJ)V", &args);
    jvm::revisar(&mut env, r)?;
    let direcciones = env.find_class("horizon/capa/PreguntasRust$Direcciones")?;
    let f = funciones().map(JValue::Long);
    let r = env.call_static_method(&direcciones, "poner", "(JJJJJJJ)V", &f);
    jvm::revisar(&mut env, r)?;

    let mut j = Java { env: unsafe { env.unsafe_clone() }, clases: HashMap::from([("Puente", puente)]), hora: 0 };
    for (corto, largo) in [("ServidorRust", "horizon.prueba.ServidorRust"), ("SeccionRust", "horizon.juego.SeccionRust")] {
        let n: JObject = j.env.new_string(largo)?.into();
        let c = j.llamar("Puente", "clase", "(Ljava/lang/String;)Ljava/lang/Class;", &[JValue::Object(&n)])?.l()?;
        j.clases.insert(corto, c.into());
        if corto == "ServidorRust" { j.llamar(corto, "crear", "()V", &[])?; }
    }
    let (n, a_rust) = Nombres::nuevos(&j.texto("SeccionRust", "nombres")?);
    let numeros: JIntArray = j.env.new_int_array(a_rust.len() as i32)?;
    j.env.set_int_array_region(&numeros, 0, &a_rust)?;
    j.llamar("SeccionRust", "traduccion", "([I)V", &[JValue::Object(&numeros)])?;
    m.bloques.aire = n.uno("air");
    let tipos: Vec<String> = j.texto("ServidorRust", "tipos")?.lines().map(|s| s.trim_start_matches("minecraft:").to_string()).collect();
    let q = &m.mostrador;
    let args = [JValue::Int(o.lugares as i32), JValue::Long(q.pos_respuestas()), JValue::Long(q.pos(0)), JValue::Long(TAMANO as i64), JValue::Int(MUDADA as i32), JValue::Int(DESTINO as i32)];
    j.llamar("ServidorRust", "conectar", "(IJJJII)V", &args)?;
    println!("[java] El servidor de Minecraft está listo{} en {:.1} s\n", if o.con_mods { " con el mod" } else { ", sin mods," }, t.elapsed().as_secs_f64());

    let g = std::io::BufWriter::new(std::fs::File::create(&o.guion)?);
    let mut p = Prueba { j, m, n, tipos, g, semilla: 0, costos: Vec::new() };
    if o.medir { return medir(&mut p); }
    let mut d = Dado(o.semilla ^ 0x9E37_79B9_7F4A_7C15);
    p.terreno(&mut d, 10)?;
    ejemplo(&mut p, o.con_mods)?;
    al_azar(&mut p, &mut d, &o)?;
    p.g.flush()?;
    println!("\nFASE 7: la corrida terminó. Falta que el árbitro la compare con Minecraft puro (lo hace run.sh).");
    Ok(())
}

/// Animales, monstruos y los que se pelean entre ellos. Los repetidos salen más veces.
const TIPOS: [&str; 16] = ["zombie", "zombie", "villager", "iron_golem", "cow", "cow", "sheep", "pig", "chicken", "wolf", "skeleton", "spider", "creeper", "cat", "fox", "slime"];

/// Bloques con los que una criatura se comporta distinto: resbala, rebota, flota, trepa, se atasca...
const TERRENO: [&str; 21] = ["stone", "grass_block", "gold_block", "oak_fence", "oak_stairs", "stone_slab", "water", "lava", "ice", "slime_block", "honey_block",
    "soul_sand", "cobweb", "ladder", "scaffolding", "sweet_berry_bush", "cactus", "magma_block", "oak_fence_gate", "white_carpet", "snow"];

fn lugar_al_azar(d: &mut Dado) -> V3 {
    let l = LADO as f64 - 2.5;
    [d.entre(-l, l), d.entre(SUELO as f64 + 1.0, SUELO as f64 + 5.0), d.entre(-l, l)]
}

fn hex(v: &[f64]) -> String { v.iter().fold(String::new(), |mut s, x| { write!(s, " {:x}", x.to_bits()).unwrap(); s }) }
fn lista(v: impl Iterator<Item = u32>) -> String { v.fold(String::new(), |mut s, x| { write!(s, " {x}").unwrap(); s }) }

/// Todo lo que se compara de una criatura.
fn datos(c: &Criatura) -> Vec<f64> {
    let mut v = vec![c.vida as f64, c.hurt_time as f64, c.death_time as f64, c.edad as f64, c.caida, c.en_suelo as i32 as f64, c.fuego as f64];
    v.extend(c.giros.map(|g| g as f64));
    v.push(c.crecer as f64);
    v.extend(c.posicion);
    v.extend(c.velocidad);
    v.extend(c.caja);
    v
}

/// Hace cada cosa en el mundo de Rust y la anota en el guion, para que el árbitro la repita.
struct Prueba<'a> {
    j: Java<'a>,
    m: Mundo,
    n: Nombres,
    tipos: Vec<String>,
    g: std::io::BufWriter<std::fs::File>,
    semilla: i32,
    costos: Vec<[f64; 3]>, // prestar, Java, recoger; en nanosegundos por criatura
}

impl Prueba<'_> {
    fn tipo(&self, c: &Criatura) -> &str { &self.tipos[c.tipo as usize] }

    fn suelo(&mut self, x: i32, y: i32, z: i32, b: u32) -> Result<()> {
        self.m.bloques.poner(x, y, z, b);
        Ok(writeln!(self.g, "bloque {x} {y} {z} {}", self.n.a_minecraft[b as usize])?)
    }

    /// Un cuadro cerrado con obstáculos, y al lado otro vacío para el ejemplo.
    fn terreno(&mut self, d: &mut Dado, cuanto: usize) -> Result<()> {
        let (piedra, pasto) = (self.n.uno("stone"), self.n.uno("grass_block[snowy=false]"));
        for (centro, lado, cuanto) in [(0, LADO, cuanto), (EJEMPLO, 10, 0)] {
            for x in -lado..=lado {
                for z in -lado..=lado {
                    let borde = x.abs() == lado || z.abs() == lado;
                    for y in SUELO..=SUELO + if borde { 8 } else { 2 } {
                        let b = if borde { piedra } else if y == SUELO { pasto }
                            else if d.tirar(100) < cuanto { self.algun_bloque(d) }
                            else { continue };
                        self.suelo(centro + x, y, z, b)?;
                    }
                }
            }
        }
        Ok(writeln!(self.g, "listo")?)
    }

    fn algun_bloque(&self, d: &mut Dado) -> u32 {
        let v = &self.n.por_bloque[&format!("minecraft:{}", TERRENO[d.tirar(TERRENO.len())])];
        v[d.tirar(v.len())]
    }

    fn nacer(&mut self, tipo: &str, p: V3) -> Result<Option<u32>> {
        self.semilla += 1;
        writeln!(self.g, "nace {tipo} {}{}", self.semilla, hex(&p))?;
        self.j.nacer(&mut self.m, tipo, self.semilla, p)
    }

    fn quitar(&mut self, id: u32) -> Result<()> {
        writeln!(self.g, "quita {id}")?;
        self.j.quitar(&mut self.m, id)
    }

    /// Devuelve cuántos bloques cambió Java.
    fn tick(&mut self, ids: &[u32], comparar: bool) -> Result<usize> {
        writeln!(self.g, "tick{}", lista(ids.iter().copied()))?;
        let cambios = self.j.tick(&mut self.m, ids, &mut self.costos)?;
        if !comparar { return Ok(cambios.len()); }
        for &(x, y, z) in &cambios { writeln!(self.g, "hay {x} {y} {z} {}", self.n.a_minecraft[self.m.bloques.leer(x, y, z) as usize])?; }
        writeln!(self.g, "criaturas{}", lista(self.m.criaturas.iter().map(|c| c.id)))?;
        for c in &self.m.criaturas { writeln!(self.g, "criatura {}{}", c.id, hex(&datos(c)))?; }
        Ok(cambios.len())
    }
}

/// Una escena corta que se entiende a simple vista: un zombi entre un aldeano y una vaca.
fn ejemplo(p: &mut Prueba, con_mods: bool) -> Result<()> {
    let en = |x: f64, z: f64| [EJEMPLO as f64 + x, SUELO as f64 + 1.0, z];
    let zombi = p.nacer("minecraft:zombie", en(0.5, 0.5))?.context("no nació nada")?;
    let aldeano = p.nacer("minecraft:villager", en(-5.5, 0.5))?.context("no nació nada")?;
    let vaca = p.nacer("minecraft:cow", en(4.5, 0.5))?.context("no nació nada")?;
    println!("Ejemplo: de día, un zombi con un aldeano a un lado y una vaca al otro.");
    println!("  tick | vida del zombi | ¿arde? | vida del aldeano | a qué distancia | distancia a la vaca");
    let (mut curas, mut antes, mut aldeano_vida) = (0, 20.0, 20.0);
    for t in 0..=EJEMPLO_TICKS {
        if t > 0 { let ids: Vec<u32> = p.m.criaturas.iter().map(|c| c.id).collect(); p.tick(&ids, true)?; }
        let (Some(z), Some(v)) = (p.m.una(zombi), p.m.una(vaca)) else { break };
        let lejos = |c: &Criatura| ((c.posicion[0] - z.posicion[0]).powi(2) + (c.posicion[2] - z.posicion[2]).powi(2)).sqrt();
        let a = p.m.una(aldeano);
        if let Some(a) = a { aldeano_vida = a.vida; }
        curas += (z.vida > antes) as i32;
        antes = z.vida;
        if t % 20 == 0 {
            println!("  {t:<4} | {:<14.1} | {:<6} | {:<16} | {:<15} | {:.1}", z.vida, if z.fuego > 0 { "sí" } else { "no" },
                     a.map_or("ya no está".into(), |a| format!("{:.1}", a.vida)), a.map_or("-".into(), |a| format!("{:.1}", lejos(a))), lejos(v));
        }
    }
    println!("  el aldeano perdió {} de vida, y el zombi se curó {curas} veces", 20.0 - aldeano_vida);
    ensure!(aldeano_vida < 20.0 && (curas > 0) == con_mods, "el zombi no hizo lo que debía");
    while let Some(c) = p.m.criaturas.first() { let id = c.id; p.quitar(id)?; }
    Ok(())
}

fn al_azar(p: &mut Prueba, d: &mut Dado, o: &Opciones) -> Result<()> {
    let elegibles: Vec<String> = match &o.solo {
        Some(t) => t.split(',').map(|t| format!("minecraft:{t}")).collect(),
        None if o.todas => p.j.texto("ServidorRust", "especies")?.lines().map(String::from).collect(),
        None => TIPOS.iter().map(|t| format!("minecraft:{t}")).collect(),
    };
    let (mut turnos, mut cambiados, mut maximo) = (0usize, 0, 0);
    p.m.cuenta = Default::default();
    let t = Instant::now();
    for tick in 0..o.ticks {
        // Entre ticks, Rust hace lo suyo.
        if tick == 0 {
            for i in 0..elegibles.len().max(100) { p.nacer(&elegibles[i % elegibles.len()], lugar_al_azar(d))?; }
        } else if d.tirar(4) == 0 {
            let tipo = if d.tirar(6) == 0 { "minecraft:tnt" } else { &elegibles[d.tirar(elegibles.len())] };
            p.nacer(tipo, lugar_al_azar(d))?;
        }
        if d.tirar(20) == 0 { let id = p.m.criaturas[d.tirar(p.m.criaturas.len())].id; p.quitar(id)?; }
        for _ in 0..2 {
            let (i, a) = (d.tirar(p.m.criaturas.len()), lugar_al_azar(d));
            p.m.mudar(i, a);
            writeln!(p.g, "muda {}{}", p.m.criaturas[i].id, hex(&a))?;
        }
        for _ in 0..4 {
            let i = d.tirar(p.m.criaturas.len());
            let v = [d.entre(-0.8, 0.8), d.entre(0.0, 0.6), d.entre(-0.8, 0.8)];
            // El código del shulker ignora los empujones; Rust tiene que respetarlo también.
            if p.tipo(&p.m.criaturas[i]) == "shulker" { continue; }
            p.m.criaturas[i].velocidad = v;
            writeln!(p.g, "empuja {}{}", p.m.criaturas[i].id, hex(&v))?;
        }
        let i = d.tirar(p.m.criaturas.len());
        let c = &mut p.m.criaturas[i];
        // Solo la baja: el máximo de cada especie lo sabe Java.
        if c.vida > 1.0 { c.vida = 1.0 + d.tirar(c.vida as usize) as f32 * 0.5; writeln!(p.g, "vida {}{}", c.id, hex(&[c.vida as f64]))?; }
        let (x, y, z) = (d.tirar(40) as i32 - 20, SUELO + 1 + d.tirar(2) as i32, d.tirar(40) as i32 - 20);
        let b = p.algun_bloque(d);
        p.m.poner_bloque(x, y, z, b);
        writeln!(p.g, "bloque {x} {y} {z} {}", p.n.a_minecraft[b as usize])?;

        // Casi todas tienen turno en Java. A las que no, las demás igual pueden verlas y atacarlas.
        let ids: Vec<u32> = p.m.criaturas.iter().filter(|_| d.tirar(10) < 9).map(|c| c.id).collect();
        turnos += ids.len();
        maximo = maximo.max(p.m.criaturas.len());
        cambiados += p.tick(&ids, true)?;
    }
    for x in -LADO..=LADO { for y in SUELO - 5..SUELO + 10 { for z in -LADO..=LADO {
        writeln!(p.g, "hay {x} {y} {z} {}", p.n.a_minecraft[p.m.bloques.leer(x, y, z) as usize])?;
    } } }
    let (m, j) = (&mut p.m, &mut p.j);
    m.prestar();
    let alturas = JString::from(respondiendo(m, || j.llamar("ServidorRust", "alturas", "(I)Ljava/lang/String;", &[JValue::Int(LADO)]))?.l()?);
    m.recoger();
    let alturas: String = j.env.get_string(&alturas)?.into();
    write!(p.g, "{alturas}")?;
    let mut vistos: BTreeMap<&str, usize> = BTreeMap::new();
    for c in &p.m.criaturas { *vistos.entry(p.tipo(c)).or_default() += 1; }
    let c = p.m.cuenta;
    println!("\nAl azar: {} ticks con {} especies, hasta {maximo} criaturas y objetos a la vez, {:.1} s", o.ticks, elegibles.iter().collect::<std::collections::HashSet<_>>().len(), t.elapsed().as_secs_f64());
    println!("  al final: {}", vistos.iter().map(|(t, n)| format!("{n} {t}")).collect::<Vec<_>>().join(", "));
    println!("  nacieron {}, se fueron {}, y Java cambió {cambiados} bloques", c.nacidas, c.idas);
    println!("  en cada turno, Java preguntó por {:.0} bloques y {:.1} veces por criaturas cercanas", c.bloques as f64 / turnos as f64, c.cercanas as f64 / turnos as f64);
    println!("  lugares del mostrador en uso: {} de {}", p.j.llamar("ServidorRust", "ocupados", "()I", &[])?.i()?, o.lugares);
    Ok(())
}

/// Como el azar es repetible, el árbitro hace después exactamente el mismo trabajo en Minecraft puro.
fn medir(p: &mut Prueba) -> Result<()> {
    let mut d = Dado(7);
    p.terreno(&mut d, 10)?;
    let antes = Instant::now();
    let (mut bloques, mut turnos) = (0, 0);
    for t in 0..MEDIR_TICKS {
        while p.m.criaturas.iter().filter(|c| c.vida > 0.0).count() < 150 { p.nacer(&format!("minecraft:{}", TIPOS[d.tirar(TIPOS.len())]), lugar_al_azar(&mut d))?; }
        let ids: Vec<u32> = p.m.criaturas.iter().map(|c| c.id).collect();
        if t == MEDIR_TICKS / 2 { p.m.cuenta = Default::default(); turnos = 0; }
        turnos += ids.len();
        p.tick(&ids, false)?;
        bloques = p.m.cuenta.bloques;
    }
    p.g.flush()?;
    let v = &p.costos[MEDIR_TICKS / 2..]; // antes, Java todavía se está optimizando
    let medio = |k: usize| { let mut x: Vec<f64> = v.iter().map(|c| c[k]).collect(); x.sort_by(f64::total_cmp); x[x.len() / 2] };
    println!("bloques por los que pregunta cada criatura en su turno: {:.0}; duró {:.0} s", bloques as f64 / turnos as f64, antes.elapsed().as_secs_f64());
    println!("medición: prestar {:.0} ns\nmedición: recoger {:.0} ns\nmedición: turno en Rust {:.1}", medio(0), medio(2), medio(1) / 1000.0);
    Ok(())
}
