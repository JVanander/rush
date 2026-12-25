//! Fase 5: los datos viven como en Horizon y a Java solo se le presta una copia.
//!
//! Lo normal es correrlo con `run.sh`. Opciones:
//!   --operaciones N  cuántas operaciones al azar (200000 por defecto)
//!   --semilla N      para repetir una prueba al azar
//!   --medir          solo mide cuánto cuesta prestar

#[path = "../../../fase-2/rust-host/src/estado.rs"]
#[allow(dead_code)] // de aquí se usan la forma de una entidad y la tabla de campos
mod estado;
mod horizonte;
#[path = "../../../fase-2/rust-host/src/jvm.rs"]
mod jvm;
mod mostrador;
mod prestamo;

use estado::EntidadEstado;
use anyhow::{bail, ensure, Context, Result};
use horizonte::{Cofre, Criatura, Detalles, Pila};
use jni::objects::{JClass, JObject, JString, JValue, JValueOwned};
use jni::JNIEnv;
use mostrador::Mostrador;
use prestamo::{estado, prestar_criaturas, recoger_criaturas, Lugares, Nombres, Prestamo};
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::Arc;
use std::time::Instant;

const LUGARES: usize = 2100; // la mitad para las criaturas prestadas y la mitad para las de comparación
const ESCENA: usize = 59; // barril (27), tolva (5) y barril (27)
const AL_AZAR: usize = 9;

type Pos = (i32, i32, i32);
/// Los bloques de la escena: dónde están, y cuántas casillas tienen.
const BLOQUES: [(Pos, usize); 3] = [((0, 66, 0), 27), ((0, 65, 0), 5), ((0, 64, 0), 27)];

struct Opciones { build: PathBuf, minecraft: PathBuf, operaciones: usize, semilla: u64, medir: bool }

fn leer_opciones() -> Result<Opciones> {
    let mut o = Opciones { build: "build".into(), minecraft: PathBuf::new(), operaciones: 200_000, semilla: 1, medir: false };
    let mut it = std::env::args().skip(1);
    while let Some(a) = it.next() {
        let mut valor = || it.next().with_context(|| format!("falta el valor de {a}"));
        match a.as_str() {
            "--build" => o.build = valor()?.into(),
            "--minecraft" => o.minecraft = valor()?.into(),
            "--operaciones" => o.operaciones = valor()?.parse()?,
            "--semilla" => o.semilla = valor()?.parse()?,
            "--medir" => o.medir = true,
            otro => bail!("opción desconocida: {otro}"),
        }
    }
    Ok(o)
}

/// Las clases de Java que usa la prueba.
pub struct Java<'a> {
    env: JNIEnv<'a>,
    clases: HashMap<&'static str, JClass<'a>>,
    pub nombres: Nombres,
    /// Cuántas veces hubo que traducir detalles: es lo caro.
    traducciones: usize,
}

impl<'a> Java<'a> {
    fn llamar(&mut self, clase: &str, metodo: &str, firma: &str, args: &[JValue]) -> Result<JValueOwned<'a>> {
        let r = self.env.call_static_method(&self.clases[clase], metodo, firma, args);
        jvm::revisar(&mut self.env, r)
    }
    fn texto(&mut self, clase: &str, metodo: &str, firma: &str, args: &[JValue]) -> Result<String> {
        let s = JString::from(self.llamar(clase, metodo, firma, args)?.l()?);
        let t = self.env.get_string(&s)?.into();
        self.env.delete_local_ref(s)?;
        Ok(t)
    }
    fn crear_ficha(&mut self, objeto: i32, p: &Pila) -> Result<i32> {
        if p.dano == 0 && p.detalles.is_none() {
            return Ok(0);
        }
        self.traducciones += 1;
        let s: JObject = self.env.new_string(p.detalles.as_ref().map_or("", |d| &d.0))?.into();
        let args = [JValue::Int(objeto), JValue::Int(p.dano as i32), JValue::Object(&s)];
        let f = self.llamar("Detalles", "crearFicha", "(IILjava/lang/String;)I", &args)?.i()?;
        self.env.delete_local_ref(s)?;
        Ok(f)
    }
    fn leer_ficha(&mut self, f: i32) -> Result<(u32, Option<Arc<Detalles>>)> {
        if f == 0 {
            return Ok((0, None));
        }
        self.traducciones += 1;
        Ok(prestamo::leer_detalles(&self.texto("Detalles", "leerFicha", "(I)Ljava/lang/String;", &[JValue::Int(f)])?))
    }
    fn liberar_ficha(&mut self, f: i32) -> Result<()> {
        if f == 0 { return Ok(()); }
        self.llamar("Inventario", "liberarFicha", "(I)V", &[JValue::Int(f)]).map(drop)
    }
    fn sincronizar(&mut self) -> Result<()> { self.llamar("Inventario", "sincronizar", "()V", &[]).map(drop) }
    fn describir(&mut self, e: &JObject) -> Result<String> {
        self.texto("Escena", "describir", "(Ljava/lang/Object;)Ljava/lang/String;", &[JValue::Object(e)])
    }
    fn nacer(&mut self, lugar: usize, m: &Mostrador) -> Result<()> {
        self.llamar("Mostrador", "nacer", "(IJ)V", &[JValue::Int(lugar as i32), JValue::Long(m.pos_criatura(lugar))]).map(drop)
    }
    fn morir(&mut self, lugar: usize) -> Result<()> { self.llamar("Mostrador", "morir", "(I)V", &[JValue::Int(lugar as i32)]).map(drop) }
    fn tick_criaturas(&mut self, m: &Mostrador, n: usize) -> Result<()> {
        self.llamar("Mostrador", "tick", "(JI)V", &[JValue::Long(m.pos_lista()), JValue::Int(n as i32)]).map(drop)
    }
}

/// xorshift: basta para elegir operaciones, y se repite igual con la misma semilla.
struct Dado(u64);
impl Dado {
    fn tirar(&mut self, n: usize) -> usize {
        self.0 ^= self.0 << 13; self.0 ^= self.0 >> 7; self.0 ^= self.0 << 17;
        (self.0 % n as u64) as usize
    }
}

fn main() -> Result<()> {
    let o = leer_opciones()?;
    println!("== Fase 5: datos guardados como en Horizon, prestados a Java ==\n");
    let mut m = Mostrador::nuevo(LUGARES, ESCENA + AL_AZAR);

    let t = Instant::now();
    let classpath = std::fs::read_to_string(o.build.join("classpath.txt")).context("falta build/classpath.txt")?;
    let vm = jvm::arrancar(classpath.trim())?;
    let mut env = vm.attach_current_thread()?;
    let jar = |n: &str| o.build.join(n).display().to_string();
    let textos = [
        [o.minecraft.display().to_string(), jar("prueba.jar"), jar("mod-vida.jar"), jar("mod-fundidor.jar")].join(";"),
        "vida.mixins.json;fundidor.mixins.json".into(),
        estado::tabla_campos() + "\n" + TABLA_ITEMS,
        jar("clases-transformadas"),
    ];
    let textos: Vec<JObject> = textos.iter().map(|s| env.new_string(s).map(JObject::from)).collect::<jni::errors::Result<_>>()?;
    let mut args: Vec<JValue> = textos.iter().map(JValue::Object).collect();
    args.extend([JValue::Long(m.base()), JValue::Long(m.bytes())]);
    let puente = env.find_class("horizon/capa/Puente")?;
    let r = env.call_static_method(&puente, "iniciar", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJ)V", &args);
    jvm::revisar(&mut env, r)?;
    let mut j = Java { env: unsafe { env.unsafe_clone() }, clases: HashMap::new(), nombres: Nombres::nuevos(""), traducciones: 0 };
    j.clases.insert("Puente", puente);
    for (corto, largo) in [("Mostrador", "horizon.prueba.Mostrador"), ("Escena", "horizon.prueba.Escena"), ("Azar", "horizon.prueba.Azar"),
                           ("Detalles", "horizon.juego.Detalles"), ("Inventario", "horizon.juego.InventarioRust")] {
        let n: JObject = j.env.new_string(largo)?.into();
        let c = j.llamar("Puente", "clase", "(Ljava/lang/String;)Ljava/lang/Class;", &[JValue::Object(&n)])?.l()?;
        j.clases.insert(corto, c.into());
        if corto == "Mostrador" { // las demás clases necesitan Minecraft ya iniciado
            j.llamar("Mostrador", "preparar", "(I)V", &[JValue::Int(LUGARES as i32)])?;
        }
    }
    j.nombres = Nombres::nuevos(&j.texto("Detalles", "nombres", "()Ljava/lang/String;", &[])?);
    println!("[java] Minecraft listo con los dos mods en {:.1} s\n", t.elapsed().as_secs_f64());

    if o.medir {
        medir_criaturas(&mut j, &mut m)?;
        return medir_inventario(&mut j, &mut m);
    }
    probar_criaturas(&mut j, &mut m, &mut Dado(o.semilla ^ 0x9E37_79B9_7F4A_7C15))?;
    probar_tolva(&mut j, &mut m)?;
    probar_al_azar(&mut j, &mut m, &o)?;
    println!("\nFASE 5: todas las comprobaciones pasaron.");
    Ok(())
}

/// Lo mismo que en la fase 4.
const TABLA_ITEMS: &str = "\
ligado|net/minecraft/world/item/ItemStack|count
aviso|net/minecraft/core/component/PatchedDataComponentMap|set,remove,applyPatch,restorePatch,clearPatch,setAll
lista|net/minecraft/core/NonNullList";

// ---------------------------------------------------------------- criaturas

/// Criaturas prestadas y, en paralelo, otras iguales cuyos datos no se mueven
/// nunca del mostrador, como en la fase 2. Siempre deben ir iguales.
struct Mundo {
    criaturas: Vec<Criatura>,
    prestadas: Lugares,
    fijas: Lugares,
    ultimo_id: u32,
}

impl Mundo {
    const FIJAS: usize = LUGARES / 2;

    fn nacer(&mut self, j: &mut Java, m: &mut Mostrador, vida: f32) -> Result<()> {
        self.ultimo_id += 1;
        let c = Criatura::nueva(self.ultimo_id, vida);
        let (a, b) = (self.prestadas.asignar(c.id), Self::FIJAS + self.fijas.asignar(c.id));
        assert!(a < Self::FIJAS && b < LUGARES);
        j.nacer(a, m)?;
        j.nacer(b, m)?;
        m.poner_criatura(b, estado(&c));
        self.criaturas.push(c);
        Ok(())
    }

    fn quitar(&mut self, j: &mut Java, i: usize) -> Result<()> {
        let c = self.criaturas.remove(i); // mueve a todas las que siguen
        j.morir(self.prestadas.soltar(c.id))?;
        j.morir(Self::FIJAS + self.fijas.soltar(c.id))
    }

    fn fija(&self, i: usize) -> usize { Self::FIJAS + self.fijas.de(self.criaturas[i].id) }
}

fn probar_criaturas(j: &mut Java, m: &mut Mostrador, d: &mut Dado) -> Result<()> {
    let mut w = Mundo { criaturas: Vec::new(), prestadas: Lugares::default(), fijas: Lugares::default(), ultimo_id: 0 };
    // La primera es la del ejemplo de siempre.
    w.nacer(j, m, 6.0)?;
    for _ in 0..200 {
        w.nacer(j, m, 4.0 + d.tirar(17) as f32)?;
    }
    let mut antes: HashMap<u32, usize> = HashMap::new();
    let (mut movidas, mut murieron, mut comparadas, mut historia) = (0, 0, 0, vec![6.0]);
    for tick in 0..300 {
        // Entre ticks, Rust hace lo suyo: nacen, desaparecen, reciben golpes y se curan.
        for _ in 0..d.tirar(8) { w.nacer(j, m, 4.0 + d.tirar(17) as f32)?; }
        for _ in 0..d.tirar(4) { let i = 1 + d.tirar(w.criaturas.len() - 1); w.quitar(j, i)?; }
        for _ in 0..5 {
            let i = 1 + d.tirar(w.criaturas.len() - 1);
            let c = &mut w.criaturas[i];
            if c.vida > 0.0 { c.vida = (c.vida + d.tirar(5) as f32 - 2.0).clamp(0.0, 20.0); }
            c.hurt_time = 10;
            let (e, f) = (estado(c), w.fija(i));
            m.poner_criatura(f, e);
        }
        for c in &w.criaturas {
            let aqui = c as *const _ as usize;
            if antes.insert(c.id, aqui).is_some_and(|x| x != aqui) { movidas += 1; }
        }

        prestar_criaturas(&w.criaturas, &w.prestadas, m);
        j.tick_criaturas(m, w.criaturas.len())?;
        recoger_criaturas(&mut w.criaturas, &w.prestadas, m);

        for i in 0..w.criaturas.len() { let f = w.fija(i); m.poner_en_lista(i, f as i32); }
        j.tick_criaturas(m, w.criaturas.len())?;
        for i in 0..w.criaturas.len() {
            let (a, b) = (estado(&w.criaturas[i]), m.criatura(w.fija(i)));
            ensure!(a == b, "tick {tick}, criatura {}: prestada {a:?} y fija {b:?}", w.criaturas[i].id);
            comparadas += 1;
        }
        if tick < 8 { historia.push(w.criaturas[0].vida); }
        for i in (0..w.criaturas.len()).rev() {
            if w.criaturas[i].death_time >= 20 && i > 0 { w.quitar(j, i)?; murieron += 1; }
        }
    }
    println!("Criaturas:");
    println!("  vida de la primera en cada tick, leída donde la guarda Rust: {historia:?}");
    ensure!(historia == [6.0, 5.5, 5.0, 4.5, 4.0, 3.5, 3.0, 2.5, 2.0]);
    ok("el mod quita vida a una criatura que Rust guarda a su manera");
    ensure!(movidas > 1000 && murieron > 50, "movidas {movidas}, murieron {murieron}");
    ok(&format!("{comparadas} comparaciones en 300 ticks: iguales a las que no se prestan, aunque cambiaron {movidas} veces de sitio y murieron {murieron}"));
    while !w.criaturas.is_empty() { w.quitar(j, w.criaturas.len() - 1)?; }
    Ok(())
}

// ---------------------------------------------------------------- inventarios

fn cofres_iniciales() -> HashMap<Pos, Cofre> {
    let mut c: HashMap<Pos, Cofre> = BLOQUES.iter().map(|&(p, n)| (p, vec![None; n])).collect();
    let arriba = c.get_mut(&BLOQUES[0].0).unwrap();
    arriba[0] = Some(Pila::nueva("minecraft:raw_iron", 5));
    arriba[1] = Some(Pila { detalles: Some(Arc::new(Detalles("{\"minecraft:custom_name\":\"Excalibur\"}".into()))), ..Pila::nueva("minecraft:diamond_sword", 1) });
    arriba[2] = Some(Pila::nueva("minecraft:dirt", 3));
    c
}

fn prestamos() -> Vec<Prestamo> {
    let mut desde = 0;
    BLOQUES.iter().map(|&(_, n)| { desde += n; Prestamo::nuevo(desde - n, n) }).collect()
}

fn prestar_todos(c: &HashMap<Pos, Cofre>, p: &mut [Prestamo], m: &mut Mostrador, j: &mut Java) -> Result<()> {
    BLOQUES.iter().zip(p).try_for_each(|((pos, _), p)| p.prestar(&c[pos], m, j))
}

fn recoger_todos(c: &mut HashMap<Pos, Cofre>, p: &mut [Prestamo], m: &Mostrador, j: &mut Java) -> Result<()> {
    j.sincronizar()?;
    BLOQUES.iter().zip(p).try_for_each(|((pos, _), p)| p.recoger(c.get_mut(pos).unwrap(), m, j))
}

fn mostrar(c: &HashMap<Pos, Cofre>) {
    for ((pos, _), nombre) in BLOQUES.iter().zip(["barril arriba", "tolva", "barril abajo"]) {
        let v: Vec<_> = c[pos].iter().flatten()
            .map(|p| format!("{} {}{}", p.cantidad, p.item, p.detalles.as_ref().map_or(String::new(), |d| format!(" {}", d.0)))).collect();
        println!("  {nombre:<14} {}", if v.is_empty() { "vacío".into() } else { v.join(", ") });
    }
}

fn probar_tolva(j: &mut Java, m: &mut Mostrador) -> Result<()> {
    let crear = "(J)Ljava/lang/Object;";
    let prestada = j.llamar("Escena", "crearVacia", crear, &[JValue::Long(m.pos_casilla(0))])?.l()?;
    let normal = j.llamar("Escena", "crear", crear, &[JValue::Long(0)])?.l()?;
    let (mut cofres, mut p) = (cofres_iniciales(), prestamos());
    j.traducciones = 0;
    let mut tick = |j: &mut Java, cofres: &mut HashMap<Pos, Cofre>, m: &mut Mostrador| -> Result<()> {
        prestar_todos(cofres, &mut p, m, j)?;
        j.llamar("Escena", "tick", "(Ljava/lang/Object;)V", &[JValue::Object(&prestada)])?;
        recoger_todos(cofres, &mut p, m, j)
    };
    for n in 1..=120 {
        tick(j, &mut cofres, m)?;
        j.llamar("Escena", "tick", "(Ljava/lang/Object;)V", &[JValue::Object(&normal)])?;
        let (a, b) = (j.describir(&prestada)?, j.describir(&normal)?);
        ensure!(a == b, "tick {n}: prestada\n  {a}\ny normal\n  {b}");
    }
    println!("\nInventarios, después de 120 ticks, leídos donde los guarda Rust:");
    mostrar(&cofres);
    let abajo = &cofres[&BLOQUES[2].0];
    let hay = |i: usize| abajo[i].as_ref().map(|p| (&*p.item, p.cantidad));
    ensure!(hay(0) == Some(("minecraft:iron_ingot", 5)) && hay(2) == Some(("minecraft:dirt", 3)));
    ensure!(abajo[1].as_ref().and_then(|p| p.detalles.as_ref()).is_some_and(|d| d.0.contains("Excalibur")));
    ok(&format!("el mod fundió el hierro, igual que en Java, y Rust lee el nombre de la espada sin fichas ({} traducciones)", j.traducciones));

    // Rust renombra la espada, la gasta y la sube: esta vez entiende lo que mueve.
    let mut espada = cofres.get_mut(&BLOQUES[2].0).unwrap()[1].take().unwrap();
    espada.dano = 7;
    espada.detalles = Some(Arc::new(Detalles("{\"minecraft:custom_name\":\"Tizona\"}".into())));
    cofres.get_mut(&BLOQUES[0].0).unwrap()[5] = Some(espada);
    for _ in 0..40 { tick(j, &mut cofres, m)?; }
    let vuelta = cofres[&BLOQUES[2].0][1].clone().context("la espada no volvió")?;
    ensure!(vuelta.dano == 7 && vuelta.detalles.is_some_and(|d| d.0.contains("Tizona")));
    ok("Rust la renombra a Tizona, le pone 7 de desgaste y la tolva la baja tal cual");
    for c in cofres.values_mut() { c.fill(None); }
    prestar_todos(&cofres, &mut p, m, j)
}

fn probar_al_azar(j: &mut Java, m: &mut Mostrador, o: &Opciones) -> Result<()> {
    let t = Instant::now();
    let azar = j.llamar("Azar", "crear", "(JJ)Ljava/lang/Object;", &[JValue::Long(o.semilla as i64), JValue::Long(m.pos_casilla(ESCENA))])?.l()?;
    let (mut cofre, mut p, mut d) = (vec![None; AL_AZAR], Prestamo::nuevo(ESCENA, AL_AZAR), Dado(o.semilla ^ 0x9E37_79B9_7F4A_7C15));
    let (mut de_rust, tandas) = (0, o.operaciones / 25);
    let una = [JValue::Object(&azar)];
    for n in 0..tandas {
        p.prestar(&cofre, m, j)?;
        j.llamar("Azar", "revisar", "(Ljava/lang/Object;)V", &una)?;
        j.llamar("Azar", "tanda", "(Ljava/lang/Object;I)V", &[JValue::Object(&azar), JValue::Int(25)])?;
        j.sincronizar()?;
        p.recoger(&mut cofre, m, j)?;
        let debe = j.texto("Azar", "contenido", "(Ljava/lang/Object;)Ljava/lang/String;", &una)?;
        let hay: String = cofre.iter().map(|x| escribir(x) + "\n").collect();
        ensure!(hay == debe, "tanda {n}: Rust tiene\n{hay}\ny debería tener\n{debe}");

        // Ahora Rust cambia algo por su cuenta. Como entiende los ítems, también puede partirlos.
        let (a, b, k) = (d.tirar(AL_AZAR), d.tirar(AL_AZAR), 1 + d.tirar(8) as u32);
        let antes = cofre.clone();
        let cambiadas: &[usize] = match (d.tirar(6), cofre[a].clone()) {
            (0, Some(x)) if cofre[b].is_none() => { cofre[b] = Some(x); cofre[a] = None; &[a, b] }
            (1, Some(x)) if cofre[b].is_none() && x.cantidad > k => {
                cofre[b] = Some(Pila { cantidad: k, ..x.clone() });
                cofre[a] = Some(Pila { cantidad: x.cantidad - k, ..x });
                &[a, b]
            }
            (2, Some(x)) => { cofre[a] = (x.cantidad > k).then(|| Pila { cantidad: x.cantidad - k, ..x }); &[a] }
            (3, Some(x)) => { cofre[a] = Some(Pila { detalles: Some(Arc::new(Detalles(format!("{{\"minecraft:custom_name\":\"r{k}\"}}")))), ..x }); &[a] }
            (4, Some(x)) if &*x.item == "minecraft:diamond_sword" => { cofre[a] = Some(Pila { dano: k, ..x }); &[a] }
            (5, None) => { cofre[a] = Some(Pila::nueva("minecraft:dirt", k)); &[a] }
            _ => &[],
        };
        // Escribir lo que ya había no es un cambio: Java ni se entera.
        let cambiadas: Vec<usize> = cambiadas.iter().copied().filter(|&i| escribir(&cofre[i]) != escribir(&antes[i])).collect();
        de_rust += (!cambiadas.is_empty()) as usize;
        for i in cambiadas {
            let vacia = Pila::nueva("minecraft:air", 0);
            let x = cofre[i].as_ref().unwrap_or(&vacia);
            let s: JObject = j.env.new_string(x.detalles.as_ref().map_or("", |d| &d.0))?.into();
            let args = [JValue::Object(&azar), JValue::Int(i as i32), JValue::Int(j.nombres.numero(&x.item)), JValue::Int(x.cantidad as i32), JValue::Int(x.dano as i32), JValue::Object(&s)];
            j.llamar("Azar", "ponerNormal", "(Ljava/lang/Object;IIIILjava/lang/String;)V", &args)?;
            j.env.delete_local_ref(s)?;
        }
    }
    println!("\nAl azar:");
    ok(&format!("{} operaciones de Java y {de_rust} de Rust: siempre igual a un inventario normal ({:.1} s)", tandas * 25, t.elapsed().as_secs_f64()));
    let con_ficha = (0..ESCENA + AL_AZAR).filter(|&i| m.casilla(i).ficha != 0).count() as i32;
    let en_uso = j.llamar("Inventario", "fichasEnUso", "()I", &[])?.i()?;
    ensure!(en_uso == con_ficha, "hay {en_uso} fichas en uso y {con_ficha} casillas con ficha");
    ok("no quedó ninguna ficha perdida");
    Ok(())
}

/// Igual que Detalles.escribir en Java.
fn escribir(p: &Option<Pila>) -> String {
    p.as_ref().map_or(String::new(), |p| format!("{} {} {} {}", p.cantidad, p.item, p.dano, p.detalles.as_ref().map_or("", |d| &d.0)))
}

// ---------------------------------------------------------------- mediciones

fn medio(mut v: Vec<f64>) -> f64 { v.sort_by(f64::total_cmp); v[v.len() / 2] }

fn medir_criaturas(j: &mut Java, m: &mut Mostrador) -> Result<()> {
    const N: usize = 1000;
    let mut w = Mundo { criaturas: Vec::new(), prestadas: Lugares::default(), fijas: Lugares::default(), ultimo_id: 0 };
    for _ in 0..N { w.nacer(j, m, 20.0)?; }
    let fijas: Vec<i32> = (0..N).map(|i| w.fija(i) as i32).collect();
    let mut t: [Vec<f64>; 5] = Default::default();
    let mut anotar = |vale: bool, k: usize, t0: Instant| if vale { t[k].push(t0.elapsed().as_nanos() as f64 / N as f64) };
    for vuelta in 0..1000 {
        let vale = vuelta >= 600; // antes, Java todavía se está optimizando
        for c in &mut w.criaturas { c.vida = 20.0; } // que no se mueran con el mod
        // Por turnos: el que va segundo encuentra la memoria más a mano, y eso falsearía la comparación.
        for turno in 0..2 {
            if (turno + vuelta) % 2 == 0 {
                let t0 = Instant::now(); prestar_criaturas(&w.criaturas, &w.prestadas, m); anotar(vale, 0, t0);
                let t0 = Instant::now(); j.tick_criaturas(m, N)?; anotar(vale, 1, t0);
                let t0 = Instant::now(); recoger_criaturas(&mut w.criaturas, &w.prestadas, m); anotar(vale, 2, t0);
            } else {
                for (i, &f) in fijas.iter().enumerate() {
                    m.poner_en_lista(i, f);
                    m.poner_criatura(f as usize, EntidadEstado { vida: 20.0, ..m.criatura(f as usize) });
                }
                let t0 = Instant::now(); j.tick_criaturas(m, N)?; anotar(vale, 3, t0);
            }
        }
    }
    // Como si hubiera que prestar cien números más de cada una.
    let mut aparte = vec![[0f64; 100]; N];
    for vuelta in 0..300 {
        j.tick_criaturas(m, N)?; // en el juego, entre copia y copia pasa un tick
        let t0 = Instant::now();
        for (c, a) in w.criaturas.iter().zip(&mut aparte) { *a = c.otros; }
        std::hint::black_box(&mut aparte);
        for (c, a) in w.criaturas.iter_mut().zip(&aparte) { c.otros = *a; }
        std::hint::black_box(&mut w.criaturas);
        anotar(vuelta >= 50, 4, t0);
    }
    let [a, b, c, d, e] = t.map(medio);
    println!("{N} criaturas de {} bytes, nanosegundos por criatura en cada tick:", size_of::<Criatura>());
    println!("medición: prestar 5 datos {a:.1}");
    println!("medición: recoger 5 datos {c:.1}");
    println!("medición: tick() de Minecraft con datos prestados {b:.0}");
    println!("medición: tick() de Minecraft con datos fijos {d:.0}");
    println!("medición: copiar 100 datos más, ida y vuelta {e:.1}");
    Ok(())
}

fn medir_inventario(j: &mut Java, m: &mut Mostrador) -> Result<()> {
    j.llamar("Escena", "crearVacia", "(J)Ljava/lang/Object;", &[JValue::Long(m.pos_casilla(0))])?;
    let (mut c, mut p) = (cofres_iniciales(), prestamos());
    let nombres: Vec<_> = ["A", "B"].map(|n| Arc::new(Detalles(format!("{{\"minecraft:custom_name\":\"{n}\"}}")))).into();
    println!("\nPrestar y recoger una tolva y dos barriles (59 casillas), microsegundos en total:");
    for caso in ["sin cambios", "cambia una cantidad", "cambia un nombre"] {
        let mut v = Vec::new();
        for vuelta in 0..60_000usize {
            let arriba = c.get_mut(&BLOQUES[0].0).unwrap();
            match caso {
                "cambia una cantidad" => arriba[0].as_mut().unwrap().cantidad = 5 + (vuelta % 2) as u32,
                "cambia un nombre" => arriba[1].as_mut().unwrap().detalles = Some(nombres[vuelta % 2].clone()),
                _ => {}
            }
            let t0 = Instant::now();
            prestar_todos(&c, &mut p, m, j)?;
            recoger_todos(&mut c, &mut p, m, j)?;
            if vuelta >= 40_000 { v.push(t0.elapsed().as_nanos() as f64 / 1e3); }
        }
        println!("medición: {caso} {:.2}", medio(v));
    }
    Ok(())
}

fn ok(que: &str) { println!("  OK  {que}"); }
