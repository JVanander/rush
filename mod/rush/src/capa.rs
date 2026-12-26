//! El turno de una vaca de Horizon, hecho por el código de Minecraft con sus mods.
//!
//! Este archivo no conoce los tipos internos de Horizon: recibe y devuelve datos
//! sencillos. Quien traduce es `enlace.rs`, que se compila dentro del juego.

use crate::criaturas::{DESTINO, MUDADA, Prestada, TAMANO, V3, tabla_campos};
use crate::{bloques, jvm};
use crate::zonas::{Zonas, se_tocan};
use anyhow::{Context, Result, bail};
use jni::JavaVM;
use jni::objects::{GlobalRef, JClass, JObject, JString, JValue, JValueOwned};
use std::collections::{HashMap, HashSet};
use std::fmt::Write as _;
use std::io::Write as _;
use std::sync::atomic::{AtomicPtr, Ordering};
use std::any::Any;
use std::sync::{Arc, Mutex, Once, OnceLock};
use std::thread::ThreadId;
use std::time::Instant;

/// Un pedazo del mundo de Horizon. Aquí solo sirve para saber si es el mismo de antes.
pub type Trozo = Arc<dyn Any + Send + Sync>;

/// El mundo de Horizon, solo para leer.
pub trait Mundo {
    fn bloque(&self, x: i32, y: i32, z: i32) -> u32;
    /// Cambia cada vez que cambia algún bloque.
    fn revision(&self) -> u64;
    /// El trozo de 16×16×16 donde está ese bloque. Mientras alguien lo tenga guardado, Horizon no
    /// le escribe encima: hace una copia. Por eso, si sigue siendo el mismo, no cambió nada adentro.
    fn trozo(&self, x: i32, y: i32, z: i32) -> Option<Trozo>;
    fn aire(&self) -> u32;
    /// Todos los bloques en orden, escritos como `minecraft:lever[face=wall,powered=true]`.
    fn nombres(&self) -> Vec<String>;
}

/// Lo que hace falta saber para hacer un turno.
pub struct Turno<'a> {
    pub id: u32,
    pub tipo: &'a str,
    pub datos: Prestada,
    pub hora: i64,
    /// Si la golpearon desde su turno anterior. El daño ya está descontado de su vida.
    pub golpe: Option<Golpe>,
    pub mundo: &'a dyn Mundo,
    pub otras: &'a [Otra<'a>],
    pub jugadores: &'a [Jugador],
}

pub struct Golpe {
    /// Como `minecraft:player_attack`.
    pub tipo: String,
    pub quien: Option<u32>,
    /// Lo tocó con sus manos o su arma, y no con una flecha u otra cosa que lanzó.
    pub con_la_mano: bool,
    pub desde: V3,
    /// Turnos de protección que le quedan, y cuánto daño fue.
    pub inmune: i32,
    pub cuanto: f32,
}

#[derive(Clone)]
pub struct Jugador {
    pub id: u32,
    /// Su número único, escrito como lo hace Minecraft.
    pub quien: String,
    pub datos: Prestada,
    /// Lo que espera `JugadorRust.estado()`.
    pub estado: String,
}

/// Otra criatura que está cerca.
pub struct Otra<'a> { pub id: u32, pub tipo: &'a str, pub cria: bool, pub vida: f32, pub posicion: V3, pub velocidad: V3, pub giro: f32 }

/// Cómo quedó la criatura, a quiénes empujó, qué sonó y si algo la hirió.
pub struct Hecho { pub datos: Prestada, pub empujones: Vec<(u32, V3)>, pub sonidos: Vec<Sonido>, pub herida: Option<Herida> }

pub struct Sonido { pub cual: String, pub categoria: usize, pub donde: V3, pub volumen: f32, pub tono: f32 }

/// Un daño que recibió en su propio turno, como el de una caída.
pub struct Herida { pub tipo: String, pub inmune: i32, pub cuanto: f32 }

const LUGARES: usize = 4096;
/// Hasta dónde se le muestran otras criaturas a la vaca. Ninguna de sus metas mira más lejos.
const VISTA: f64 = 48.0;
/// Cuánto terreno se vigila alrededor de la primera vaca. Es también lo que recibe el árbitro.
const LADO: i32 = 40;
const ALTO: std::ops::RangeInclusive<i32> = -12..=40;
/// Cuántos números caben en la lista de un turno: las criaturas, y cinco por cada bloque del terreno
/// vigilado. Así cabe aunque cambie todo a la vez (chunks que terminan de cargar, un `/fill` grande).
const LISTA: usize = LUGARES + 5 * ((2 * LADO + 1) * (2 * LADO + 1) * (*ALTO.end() - *ALTO.start() + 1)) as usize;

enum Estado { SinArrancar, Lista(Box<Capa>), Apagada }
static CAPA: Mutex<Estado> = Mutex::new(Estado::SinArrancar);

/// Arranca Java en otro hilo mientras carga el juego, para no detener la partida.
pub fn arrancar() {
    static UNA_VEZ: Once = Once::new();
    // Sin este aviso, el primer bloque de un mod esperaría a Java para siempre y la partida se congelaría.
    if std::env::var_os("RUSH_BUILD").is_none() || solo_medir() { return bloques::sin_java(); }
    UNA_VEZ.call_once(|| {
        std::thread::Builder::new().name("rush".into()).stack_size(16 << 20).spawn(|| {
            let mut estado = CAPA.lock().unwrap();
            *estado = match Capa::arrancar() {
                Ok(c) => { bloques::java_lista(c.vm, |n| c.clase(n)); Estado::Lista(Box::new(c)) }
                Err(e) => { eprintln!("[rush] Java no arrancó, las vacas siguen en Rust: {e:#}"); bloques::sin_java(); Estado::Apagada }
            };
        }).expect("no se pudo crear el hilo de arranque");
    });
}

/// Hace el turno en Java. `None` es "que lo haga Horizon".
pub fn turno(t: &Turno) -> Option<Hecho> {
    // La prueba avisa con un archivo cuándo empezar, para no tomar una vaca que nació con el mundo.
    static EMPEZAR: OnceLock<Option<std::path::PathBuf>> = OnceLock::new();
    if let Some(aviso) = EMPEZAR.get_or_init(|| std::env::var_os("RUSH_ESPERA").map(Into::into)) && !aviso.exists() { return None; }
    // Mientras Java arranca, el candado está ocupado y las vacas siguen en Rust.
    let mut estado = CAPA.try_lock().ok()?;
    let Estado::Lista(capa) = &mut *estado else { return None };
    // Mientras se graba, solo una: el árbitro no tiene el terreno de las demás.
    if capa.guion.as_ref().is_some_and(|g| g.vaca != 0 && g.vaca != t.id) { return None; }
    match capa.turno(t) {
        Ok(h) => Some(h),
        Err(e) => {
            eprintln!("[rush] error en el turno de la vaca {}, las vacas vuelven a Rust: {e:#}", t.id);
            *estado = Estado::Apagada;
            None
        }
    }
}

/// Sin RUSH_BUILD el mod no hace nada, ni siquiera pide los avisos.
pub fn encendido() -> bool {
    static SI: OnceLock<bool> = OnceLock::new();
    *SI.get_or_init(|| solo_medir() || std::env::var_os("RUSH_BUILD").is_some())
}

/// Para comparar: el turno lo hace Horizon, y solo se mira cuánto tarda.
pub fn solo_medir() -> bool {
    static SI: OnceLock<bool> = OnceLock::new();
    *SI.get_or_init(|| std::env::var_os("RUSH_SOLO_MEDIR").is_some())
}

/// Lo que pasa entre una vaca y la siguiente del mismo tick: el turno y todo lo que Horizon hace alrededor.
pub fn cronometro(hora: i64) {
    static VISTO: Mutex<(Option<(i64, Instant)>, Vec<f64>)> = Mutex::new((None, Vec::new()));
    let ahora = Instant::now();
    let mut v = VISTO.lock().unwrap();
    if let Some((h, antes)) = v.0 && h == hora { v.1.push((ahora - antes).as_secs_f64() * 1e6); }
    if v.1.len() >= 200 { eprintln!("[rush] de una vaca a la siguiente, contando todo: {:.1} µs", medio(&mut v.1)); v.1.clear(); }
    v.0 = Some((hora, Instant::now()));
}

fn medio(v: &mut [f64]) -> f64 { v.sort_unstable_by(f64::total_cmp); v[v.len() / 2] }

/// Una criatura que Java ya conoce, y cómo quedó la última vez que la vimos.
struct Conocida { lugar: u32, orden: u64, ultima: Prestada }

struct Capa {
    vm: &'static JavaVM,
    puente: GlobalRef,
    servidor: GlobalRef,
    respuestas: Box<Respuestas>,
    hilo: Option<ThreadId>, // el que hace los turnos: Minecraft solo acepta uno
    conocidas: HashMap<u32, Conocida>,
    estados: HashMap<u32, String>, // de cada jugador, lo último que se le dijo a Java
    guion: Option<Guion>,
    terreno: Option<Terreno>,
    turnos: u64,
    tiempos: Vec<f64>, // de los últimos turnos, en microsegundos
}

struct Guion { archivo: std::io::BufWriter<std::fs::File>, vaca: u32, a_minecraft: Vec<i32>, retoques: u64 }

/// El terreno alrededor de la primera vaca, para notar qué bloques cambia Horizon.
/// Los trozos van en el orden de `Terreno::trozos_de`.
struct Terreno { centro: [i32; 3], bloques: Vec<u32>, revision: u64, trozos: Vec<Option<Trozo>> }

impl Terreno {
    /// La esquina de cada trozo que toca el terreno vigilado.
    fn trozos_de(c: [i32; 3]) -> impl Iterator<Item = [i32; 3]> {
        let tramo = |desde: i32, hasta: i32| (desde >> 4)..=(hasta >> 4);
        tramo(c[0] - LADO, c[0] + LADO).flat_map(move |x| tramo(c[2] - LADO, c[2] + LADO)
            .flat_map(move |z| tramo(c[1] + ALTO.start(), c[1] + ALTO.end()).map(move |y| [x << 4, y << 4, z << 4])))
    }
}

/// Lo que necesitan las funciones que llama Java.
struct Respuestas {
    mostrador: Vec<[u64; 8]>,
    mundo: Option<*const dyn Mundo>,
    zonas: Zonas,
    lugar: HashMap<u32, u32>, // número de criatura -> lugar
    nacidas: Vec<(u32, u32)>, // lugar y número, de las que agregó Java
    a_minecraft: Vec<i32>, // el número que le da Minecraft a cada bloque de Horizon
    bloques: u64,
    escritos: u64,
}
// El puntero solo vale durante un turno, y todo pasa detrás del candado de CAPA.
unsafe impl Send for Respuestas {}

impl Respuestas {
    fn base(&self) -> *mut u8 { self.mostrador.as_ptr() as *mut u8 }
    fn pos(lugar: usize) -> usize { (lugar + 1) * TAMANO }
    fn pos_lista() -> usize { (LUGARES + 1) * TAMANO }
    fn pos_halladas() -> usize { Self::pos_lista() + 4 * LISTA }
    fn ver(&self, lugar: u32) -> Prestada { unsafe { (self.base().add(Self::pos(lugar as usize)) as *const Prestada).read() } }
    fn poner(&mut self, lugar: u32, p: Prestada) { unsafe { (self.base().add(Self::pos(lugar as usize)) as *mut Prestada).write(p) } }
    fn numeros(&mut self, desde: usize, v: &[i32]) {
        assert!(v.len() <= if desde == Self::pos_lista() { LISTA } else { LUGARES });
        unsafe { (self.base().add(desde) as *mut i32).copy_from_nonoverlapping(v.as_ptr(), v.len()) }
    }
}

impl Capa {
    fn arrancar() -> Result<Self> {
        let antes = Instant::now();
        let var = |n: &str| std::env::var(n).with_context(|| format!("falta la variable {n}"));
        let build = var("RUSH_BUILD")?;
        let classpath = std::fs::read_to_string(format!("{build}/classpath.txt")).context("falta classpath.txt")?;
        let mut jars = format!("{};{build}/prueba.jar", var("RUSH_MINECRAFT")?);
        let mut mixins = "azar.mixins.json;capa.mixins.json".to_string();
        if let Ok(mod_) = std::env::var("RUSH_MOD") {
            let (jar, config) = mod_.split_once(';').context("RUSH_MOD se escribe jar;config")?;
            jars = format!("{jars};{jar}");
            mixins = format!("{mixins};{config}");
        }
        // Mods de Fabric tal como se descargan, separados por ';'. Los carga PuenteFabric.
        let mods = std::env::var("RUSH_MODS").ok();
        let vm: &'static JavaVM = Box::leak(Box::new(jvm::arrancar(classpath.trim())?)); // la JVM no se cierra nunca
        let respuestas = Box::new(Respuestas {
            mostrador: vec![[0; 8]; (Respuestas::pos_halladas() + 4 * LUGARES).div_ceil(64)],
            mundo: None, zonas: Zonas::default(), lugar: HashMap::new(), nacidas: Vec::new(),
            a_minecraft: Vec::new(), bloques: 0, escritos: 0,
        });
        let base = respuestas.base() as i64;
        ACTUAL.store(&raw const *respuestas as *mut Respuestas, Ordering::Relaxed);
        let mut env = jvm::entrar(vm)?;
        let bytes = respuestas.mostrador.len() as i64 * 64;
        let c = env.find_class("horizon/capa/Puente")?;
        let puente = env.new_global_ref(&c)?;
        if let Some(mods) = mods {
            // La carpeta del juego, donde ya está parado Horizon: ahí buscan los mods su `config`, unos por Fabric y otros a secas.
            let carpeta = std::env::var("RUSH_CARPETA").or_else(|_| std::env::current_dir().map(|d| d.display().to_string()))?;
            let (minecraft, nuestros) = jars.split_once(';').context("faltan los jars de la capa")?;
            let textos: Vec<JObject> = [minecraft, nuestros, &mixins, &mods, &carpeta, &tabla_campos(), ""].iter()
                .map(|s| env.new_string(s).map(JObject::from)).collect::<jni::errors::Result<_>>()?;
            let mut args: Vec<JValue> = textos.iter().map(JValue::Object).collect();
            args.insert(5, JValue::Bool(1)); // con la parte de cliente: aquí el juego y el servidor son el mismo programa
            args.extend([JValue::Long(base), JValue::Long(bytes)]);
            let c = env.find_class("horizon/capa/PuenteFabric")?;
            let s = "Ljava/lang/String;";
            let r = env.call_static_method(&c, "iniciar", format!("({s}{s}{s}{s}{s}Z{s}{s}JJ)V"), &args);
            jvm::revisar(&mut env, r)?;
            let r = env.call_static_method(&c, "arrancar", "()V", &[]);
            jvm::revisar(&mut env, r)?;
        } else {
            let textos: Vec<JObject> = [jars, mixins, tabla_campos(), String::new()].iter()
                .map(|s| env.new_string(s).map(JObject::from)).collect::<jni::errors::Result<_>>()?;
            let mut args: Vec<JValue> = textos.iter().map(JValue::Object).collect();
            args.extend([JValue::Long(base), JValue::Long(bytes)]);
            let r = env.call_static_method(&c, "iniciar", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJ)V", &args);
            jvm::revisar(&mut env, r)?;
        }
        let c = env.find_class("horizon/capa/PreguntasRust$Direcciones")?;
        let r = env.call_static_method(&c, "poner", "(JJJJJJJ)V", &funciones().map(JValue::Long));
        jvm::revisar(&mut env, r)?;

        let mut capa = Capa { servidor: puente.clone(), puente, vm, respuestas, hilo: None, conocidas: HashMap::new(), estados: HashMap::new(), guion: None, terreno: None, turnos: 0, tiempos: Vec::new() };
        capa.servidor = capa.clase("horizon.prueba.ServidorRust")?;
        capa.llamar(&capa.servidor.clone(), "crear", "()V", &[])?;
        let args = [JValue::Int(LUGARES as i32), JValue::Long(Respuestas::pos_halladas() as i64), JValue::Long(Respuestas::pos(0) as i64),
            JValue::Long(TAMANO as i64), JValue::Int(MUDADA as i32), JValue::Int(DESTINO as i32)];
        capa.llamar(&capa.servidor.clone(), "conectar", "(IJJJII)V", &args)?;
        if std::env::var_os("RUSH_MODS").is_some() {
            let pantallas = capa.clase("horizon.pantalla.Pantallas")?;
            capa.llamar(&pantallas, "conectar", "()V", &[])?;
            crate::pantalla::conectar(vm, pantallas);
            crate::vista::conectar(vm, capa.clase("horizon.juego.Vista")?, capa.clase("horizon.pantalla.Dibujante")?)?;
        }
        eprintln!("[rush] Java está listo en {:.1} s", antes.elapsed().as_secs_f64());
        Ok(capa)
    }

    /// Lo que falta cuando llega el primer turno: ya hay un mundo, y se sabe qué hilo lo mueve.
    fn estrenar(&mut self, m: &dyn Mundo) -> Result<()> {
        let antes = Instant::now();
        let mut env = jvm::entrar(self.vm)?;
        self.llamar(&self.servidor, "adoptar", "()V", &[])?;
        let seccion = self.clase("horizon.juego.SeccionRust")?;
        let nombres = self.llamar(&seccion, "nombres", "()Ljava/lang/String;", &[])?.l()?;
        let nombres: String = env.get_string(&JString::from(nombres))?.into();
        let a_horizon = traducir(&nombres, &m.nombres())?;
        // Con Java se habla siempre en los números de Minecraft, igual que en `bloques.rs`.
        let mut a_minecraft = vec![0; a_horizon.len()];
        for (i, &h) in a_horizon.iter().enumerate() { a_minecraft[h as usize] = i as i32; }
        self.respuestas.a_minecraft = a_minecraft.clone();
        if let Ok(ruta) = std::env::var("RUSH_GUION") {
            self.guion = Some(Guion { archivo: std::io::BufWriter::new(std::fs::File::create(ruta)?), vaca: 0, a_minecraft, retoques: 0 });
        }
        self.hilo = Some(std::thread::current().id());
        eprintln!("[rush] las vacas ejecutan el código de Minecraft (preparado en {:.0} ms)", antes.elapsed().as_secs_f64() * 1e3);
        Ok(())
    }

    fn clase(&self, nombre: &str) -> Result<GlobalRef> {
        let env = jvm::entrar(self.vm)?;
        let n: JObject = env.new_string(nombre)?.into();
        let c = self.llamar(&self.puente, "clase", "(Ljava/lang/String;)Ljava/lang/Class;", &[JValue::Object(&n)])?.l()?;
        Ok(env.new_global_ref(c)?)
    }

    fn llamar(&self, clase: &GlobalRef, metodo: &str, firma: &str, args: &[JValue]) -> Result<JValueOwned<'static>> {
        let mut env = jvm::entrar(self.vm)?;
        let r = env.call_static_method(<&JClass>::from(clase.as_obj()), metodo, firma, args);
        jvm::revisar(&mut env, r)
    }

    /// Crea en Java la pareja de una criatura de Horizon.
    fn llegar(&mut self, id: u32, tipo: &str, edad: i32, p: V3) -> Result<()> {
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "llega {tipo} {id} {edad}{}", hex(&p))?; }
        let env = jvm::entrar(self.vm)?;
        let t: JObject = env.new_string(tipo)?.into();
        let args = [JValue::Object(&t), JValue::Int(id as i32), JValue::Int(edad), JValue::Double(p[0]), JValue::Double(p[1]), JValue::Double(p[2])];
        self.llamar(&self.servidor, "llegar", "(Ljava/lang/String;IIDDD)V", &args)?;
        env.delete_local_ref(t)?;
        self.conocer(id)
    }

    /// Crea en Java la pareja de un jugador de Horizon.
    fn entrar(&mut self, j: &Jugador) -> Result<()> {
        let p = j.datos.posicion;
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "entra {} {}{}", j.quien, j.id, hex(&p))?; }
        let env = jvm::entrar(self.vm)?;
        let t: JObject = env.new_string(&j.quien)?.into();
        let args = [JValue::Object(&t), JValue::Int(j.id as i32), JValue::Double(p[0]), JValue::Double(p[1]), JValue::Double(p[2])];
        self.llamar(&self.servidor, "entrar", "(Ljava/lang/String;IDDD)V", &args)?;
        env.delete_local_ref(t)?;
        self.conocer(j.id)
    }

    /// Cómo está parado y qué lleva. Casi nunca cambia, así que solo se dice cuando es distinto.
    fn actualizar(&mut self, j: &Jugador) -> Result<()> {
        if self.estados.get(&j.id) == Some(&j.estado) { return Ok(()); }
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "jugador {} {}", j.id, j.estado)?; }
        let env = jvm::entrar(self.vm)?;
        let t: JObject = env.new_string(&j.estado)?.into();
        self.llamar(&self.servidor, "jugador", "(ILjava/lang/String;)V", &[JValue::Int(j.id as i32), JValue::Object(&t)])?;
        env.delete_local_ref(t)?;
        self.estados.insert(j.id, j.estado.clone());
        // Al agacharse cambia de tamaño, y con él su caja.
        let c = self.conocidas.get_mut(&j.id).unwrap();
        c.ultima.caja = self.respuestas.ver(c.lugar).caja;
        Ok(())
    }

    /// Fue después del tick anterior y antes de este, así que lleva la hora de aquel.
    fn golpear(&mut self, id: u32, g: &Golpe, hora: i64) -> Result<()> {
        // Java solo conoce a quienes están cerca.
        let quien = g.quien.filter(|q| self.conocidas.contains_key(q)).map_or(-1, |q| q as i32);
        if let Some(a) = &mut self.guion {
            writeln!(a.archivo, "golpe {id} {} {quien} {}{} {}{} {hora}", g.tipo, g.con_la_mano as i32, hex(&g.desde), g.inmune, hex(&[g.cuanto as f64]))?;
        }
        let env = jvm::entrar(self.vm)?;
        let t: JObject = env.new_string(&g.tipo)?.into();
        let [x, y, z] = g.desde.map(JValue::Double);
        let args = [JValue::Int(id as i32), JValue::Object(&t), JValue::Int(quien), JValue::Bool(g.con_la_mano as u8), x, y, z, JValue::Int(g.inmune), JValue::Double(g.cuanto as f64), JValue::Long(hora)];
        self.llamar(&self.servidor, "golpe", "(ILjava/lang/String;IZDDDIDJ)V", &args)?;
        env.delete_local_ref(t)?;
        Ok(())
    }

    /// Lo que salió del turno además de los números. Java lo escribe igual que el guion.
    fn despues(&mut self, id: u32) -> Result<(Vec<Sonido>, Option<Herida>)> {
        let mut env = jvm::entrar(self.vm)?;
        let t = JString::from(self.llamar(&self.servidor, "despues", "(I)Ljava/lang/String;", &[JValue::Int(id as i32)])?.l()?);
        let texto: String = env.get_string(&t)?.into();
        env.delete_local_ref(t)?;
        if let Some(g) = &mut self.guion { write!(g.archivo, "despues {id} {}\n{texto}", texto.lines().count())?; }
        let (mut sonidos, mut herida) = (Vec::new(), None);
        for linea in texto.lines() {
            let t: Vec<&str> = linea.split(' ').collect();
            let d = |i: usize| u64::from_str_radix(t[i], 16).map(f64::from_bits);
            match t[0] {
                "suena" => sonidos.push(Sonido { cual: t[1].into(), categoria: t[2].parse()?, donde: [d(3)?, d(4)?, d(5)?], volumen: d(6)? as f32, tono: d(7)? as f32 }),
                "hiere" => herida = Some(Herida { tipo: t[1].into(), inmune: t[2].parse()?, cuanto: d(3)? as f32 }),
                _ => bail!("Java contestó algo que no se entiende: {linea}"),
            }
        }
        Ok((sonidos, herida))
    }

    fn conocer(&mut self, id: u32) -> Result<()> {
        let nacidas = std::mem::take(&mut self.respuestas.nacidas);
        let &[(lugar, quien)] = nacidas.as_slice() else { bail!("llegaron {} criaturas en vez de una", nacidas.len()) };
        if quien != id { bail!("llegó la criatura {quien} en vez de la {id}"); }
        let orden = self.conocidas.len() as u64 + self.turnos;
        self.conocidas.insert(id, Conocida { lugar, orden, ultima: self.respuestas.ver(lugar) });
        Ok(())
    }

    fn quitar(&mut self, id: u32) -> Result<()> {
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "quita {id}")?; }
        self.llamar(&self.servidor, "quitar", "(I)V", &[JValue::Int(id as i32)])?;
        self.conocidas.remove(&id);
        self.estados.remove(&id);
        Ok(())
    }

    /// Deja los datos de Horizon en el mostrador. Devuelve si Java debe enterarse de que se movió.
    fn prestar(&mut self, id: u32, mut p: Prestada, es_vaca: bool) -> Result<bool> {
        let c = self.conocidas.get_mut(&id).unwrap();
        let mudada = p.posicion != c.ultima.posicion;
        // La caja y la posición las cambia Java cuando la mueve, con su propio código.
        p.caja = c.ultima.caja;
        p.destino = p.posicion;
        p.posicion = c.ultima.posicion;
        p.mudada = mudada as i32;
        if let Some(g) = &mut self.guion {
            let mut antes = c.ultima;
            antes.destino = antes.posicion;
            if antes != p {
                writeln!(g.archivo, "presta {id}{}", hex(&datos(&p, p.destino)))?;
                g.retoques += es_vaca as u64;
            }
        }
        self.respuestas.poner(c.lugar, p);
        c.ultima = p;
        if mudada { self.respuestas.zonas.ubicar(c.lugar, p.destino); }
        Ok(mudada)
    }

    fn turno(&mut self, t: &Turno) -> Result<Hecho> {
        match self.hilo {
            None => self.estrenar(t.mundo)?,
            Some(h) if h != std::thread::current().id() => bail!("se abrió otro mundo, y eso todavía no se admite"),
            _ => {}
        }
        let antes = Instant::now();
        // Solo se usa hasta que termina el turno, unas líneas más abajo.
        self.respuestas.mundo = Some(unsafe { std::mem::transmute::<*const (dyn Mundo + '_), *const (dyn Mundo + 'static)>(t.mundo) });
        let r = self.turno_(t);
        self.respuestas.mundo = None;
        self.turnos += 1;
        self.tiempos.push(antes.elapsed().as_secs_f64() * 1e6);
        if self.turnos % 200 == 0 {
            let medio = medio(&mut self.tiempos);
            self.tiempos.clear();
            let q = &mut self.respuestas;
            eprintln!("[rush] {} turnos en Java; en los últimos 200: {medio:.0} µs cada uno, {} bloques preguntados, {} cambios de bloque sin aplicar; {} criaturas prestadas{}",
                self.turnos, std::mem::take(&mut q.bloques) / 200, q.escritos, self.conocidas.len(),
                self.guion.as_ref().map_or(String::new(), |g| format!("; guion: {} retoques de Horizon a la vaca", g.retoques)));
        }
        r
    }

    fn turno_(&mut self, t: &Turno) -> Result<Hecho> {
        let cambios = self.cambios(t)?;
        // Las que ya no existen en Horizon.
        let hay: HashSet<u32> = t.otras.iter().map(|o| o.id).chain(t.jugadores.iter().map(|j| j.id)).chain([t.id]).collect();
        let mut idas: Vec<u32> = self.conocidas.keys().copied().filter(|id| !hay.contains(id)).collect();
        idas.sort_unstable();
        for id in idas { self.quitar(id)?; }

        // La vaca y las demás criaturas.
        let aqui = t.datos.posicion;
        let mut movidas = Vec::new();
        for o in t.otras {
            let p = o.posicion;
            if !self.conocidas.contains_key(&o.id) {
                let lejos: f64 = (0..3).map(|i| (p[i] - aqui[i]).powi(2)).sum();
                if lejos > VISTA * VISTA || !o.tipo.starts_with("minecraft:") { continue; }
                self.llegar(o.id, o.tipo, if o.cria { -24000 } else { 0 }, p)?;
            }
            // De las demás, Horizon solo muestra una parte. El resto queda como lo tenga Java.
            let mut l = self.conocidas[&o.id].ultima;
            (l.vida, l.posicion, l.velocidad, l.giros[0]) = (o.vida, p, o.velocidad, o.giro);
            if self.prestar(o.id, l, false)? { movidas.push(self.conocidas[&o.id].lugar as i32); }
        }
        for j in t.jugadores {
            let p = j.datos.posicion;
            if !self.conocidas.contains_key(&j.id) {
                let lejos: f64 = (0..3).map(|i| (p[i] - aqui[i]).powi(2)).sum();
                if lejos > VISTA * VISTA { continue; }
                self.entrar(j)?;
            }
            self.actualizar(j)?;
            if self.prestar(j.id, j.datos, false)? { movidas.push(self.conocidas[&j.id].lugar as i32); }
        }
        if !self.conocidas.contains_key(&t.id) { self.llegar(t.id, t.tipo, t.datos.crecer, aqui)?; }
        if self.prestar(t.id, t.datos, true)? { movidas.push(self.conocidas[&t.id].lugar as i32); }
        if let Some(g) = &t.golpe { self.golpear(t.id, g, t.hora - 1)?; }

        // El turno.
        let (cuantas, lugar) = (movidas.len() as i32, self.conocidas[&t.id].lugar);
        let bloques = cambios.len() as i32 / 5;
        movidas.extend(cambios);
        movidas.push(lugar as i32);
        self.respuestas.numeros(Respuestas::pos_lista(), &movidas);
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "hora {}\ntick {}", t.hora, t.id)?; }
        let args = [JValue::Long(Respuestas::pos_lista() as i64), JValue::Int(cuantas), JValue::Int(bloques), JValue::Int(1), JValue::Long(t.hora)];
        self.llamar(&self.servidor, "tick", "(JIIIJ)V", &args)?;
        // Lo que suelte o cree la vaca lo hace Horizon a su manera; aquí no se duplica.
        for (_, id) in std::mem::take(&mut self.respuestas.nacidas) {
            self.llamar(&self.servidor, "quitar", "(I)V", &[JValue::Int(id as i32)])?;
        }

        // A quién empujó. Horizon suma esos empujones cuando le toque a cada una.
        let mut empujadas = Vec::new();
        for (&id, c) in &mut self.conocidas {
            let p = self.respuestas.ver(c.lugar);
            if p.mudada != 0 { bail!("Java no recibió la criatura {id}"); }
            let v: V3 = std::array::from_fn(|i| p.velocidad[i] - c.ultima.velocidad[i]);
            if id != t.id && v != [0.0; 3] { empujadas.push((c.orden, id, v)); }
            c.ultima = p;
        }
        empujadas.sort_unstable_by_key(|e| e.0);

        let p = self.respuestas.ver(lugar);
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "criatura {}{}", t.id, hex(&datos(&p, p.posicion)))?; }
        let (sonidos, herida) = self.despues(t.id)?;
        if let Some(g) = &mut self.guion { g.archivo.flush()?; }
        Ok(Hecho { datos: p, sonidos, herida, empujones: empujadas.into_iter().map(|(_, id, v)| (id, v)).collect() })
    }

    /// Los bloques que cambió Horizon desde el turno anterior: dónde, cuál había y cuál hay.
    /// Java tiene que enterarse, porque recuerda por dónde se puede caminar.
    fn cambios(&mut self, turno: &Turno) -> Result<Vec<i32>> {
        let sitios = |c: [i32; 3]| (-LADO..=LADO).flat_map(move |x| (-LADO..=LADO).flat_map(move |z| ALTO.map(move |y| (c[0] + x, c[1] + y, c[2] + z))));
        let w = turno.mundo;
        let aqui = turno.datos.posicion.map(|v| v.floor() as i32);
        let Some(t) = &mut self.terreno else {
            let bloques: Vec<u32> = sitios(aqui).map(|(x, y, z)| w.bloque(x, y, z)).collect();
            if let Some(g) = &mut self.guion {
                g.vaca = turno.id;
                for ((x, y, z), b) in sitios(aqui).zip(&bloques) {
                    if *b != w.aire() { writeln!(g.archivo, "bloque {x} {y} {z} {}", g.a_minecraft[*b as usize])?; }
                }
                writeln!(g.archivo, "listo")?;
            }
            let trozos = Terreno::trozos_de(aqui).map(|[x, y, z]| w.trozo(x, y, z)).collect();
            self.terreno = Some(Terreno { centro: aqui, bloques, revision: w.revision(), trozos });
            return Ok(Vec::new());
        };
        if self.guion.is_some() && (aqui[0] - t.centro[0]).abs().max((aqui[2] - t.centro[2]).abs()) > LADO - 20 {
            eprintln!("[rush] el guion termina aquí: la vaca se alejó del terreno copiado");
            self.guion = None;
        }
        let mut v = Vec::new();
        if t.revision == w.revision() { return Ok(v); }
        t.revision = w.revision();
        let c = t.centro;
        let (ancho, alto) = ((2 * LADO + 1) as usize, (ALTO.end() - ALTO.start() + 1) as usize);
        for (e, viejo) in Terreno::trozos_de(c).zip(&mut t.trozos) {
            let nuevo = w.trozo(e[0], e[1], e[2]);
            let el_mismo = match (&nuevo, &*viejo) {
                (Some(a), Some(b)) => std::ptr::addr_eq(Arc::as_ptr(a), Arc::as_ptr(b)),
                (None, None) => true,
                _ => false,
            };
            if el_mismo { continue; }
            *viejo = nuevo;
            for x in e[0].max(c[0] - LADO)..=(e[0] + 15).min(c[0] + LADO) {
                for z in e[2].max(c[2] - LADO)..=(e[2] + 15).min(c[2] + LADO) {
                    for y in e[1].max(c[1] + ALTO.start())..=(e[1] + 15).min(c[1] + ALTO.end()) {
                        let (dx, dz, dy) = ((x - c[0] + LADO) as usize, (z - c[2] + LADO) as usize, (y - c[1] - ALTO.start()) as usize);
                        let b = &mut t.bloques[(dx * ancho + dz) * alto + dy];
                        let ahora = w.bloque(x, y, z);
                        if ahora == *b { continue; }
                        if let Some(g) = &mut self.guion { writeln!(g.archivo, "bloque {x} {y} {z} {}", g.a_minecraft[ahora as usize])?; }
                        v.extend([x, y, z, self.respuestas.a_minecraft[*b as usize], self.respuestas.a_minecraft[ahora as usize]]);
                        *b = ahora;
                    }
                }
            }
        }
        Ok(v)
    }
}

/// Los números de la fase 7, en su mismo orden.
fn datos(p: &Prestada, posicion: V3) -> Vec<f64> {
    let mut v = vec![p.vida as f64, p.hurt_time as f64, p.death_time as f64, p.tick_count as f64, p.caida, p.en_suelo as f64, p.fuego as f64];
    v.extend(p.giros.map(f64::from));
    v.push(p.crecer as f64);
    v.extend(posicion);
    v.extend(p.velocidad);
    v.extend(p.caja);
    v
}

fn hex(v: &[f64]) -> String { v.iter().fold(String::new(), |mut s, x| { write!(s, " {:x}", x.to_bits()).unwrap(); s }) }

/// Para cada bloque de Minecraft, el número que le da Horizon. Se emparejan por su nombre y sus propiedades.
fn traducir(nombres: &str, de_horizon: &[String]) -> Result<Vec<i32>> {
    let clave = |nombre: &str, mut p: Vec<String>| { p.sort(); format!("{nombre}[{}]", p.join(",")) };
    let leer = |n: &str| {
        let (nombre, p) = n.trim_end_matches(']').split_once('[').unwrap_or((n, ""));
        clave(nombre, p.split(',').filter(|x| !x.is_empty()).map(String::from).collect())
    };
    let numero: HashMap<String, i32> = de_horizon.iter().enumerate().map(|(i, n)| (leer(n), i as i32)).collect();
    let r: Vec<i32> = nombres.lines().map(|n| {
        let k = leer(n);
        numero.get(&k).copied().with_context(|| format!("Horizon no tiene {k}"))
    }).collect::<Result<_>>()?;
    if r.len() != de_horizon.len() { bail!("Minecraft tiene {} bloques y Horizon {}", r.len(), de_horizon.len()); }
    let iguales = r.iter().enumerate().filter(|&(i, &h)| i as i32 == h).count();
    eprintln!("[rush] {} estados de bloque emparejados, {iguales} con el mismo número en los dos", r.len());
    Ok(r)
}

// ---- Las funciones que llama Java, siempre dentro de un turno ----

/// Corre `f` con las respuestas del turno actual. El hilo que llamó a Java está esperando, con el candado puesto.
fn responder<T>(f: impl FnOnce(&mut Respuestas) -> T) -> T {
    let p = ACTUAL.load(Ordering::Relaxed);
    assert!(!p.is_null(), "Java preguntó algo antes de tiempo");
    f(unsafe { &mut *p })
}
static ACTUAL: AtomicPtr<Respuestas> = AtomicPtr::new(std::ptr::null_mut());

extern "C" fn bloque(x: i32, y: i32, z: i32) -> i32 {
    // Si lo que corre es un bloque de un mod, atiende quien llamó a ese bloque.
    if let Some(b) = bloques::leer(x, y, z) { return b; }
    responder(|r| {
        r.bloques += 1;
        let m = r.mundo.expect("Java preguntó por un bloque fuera de un turno");
        r.a_minecraft[unsafe { &*m }.bloque(x, y, z) as usize]
    })
}

/// Horizon presta su mundo solo para leer. Se cuenta, y el bloque queda como estaba.
extern "C" fn poner_bloque(x: i32, y: i32, z: i32, _: i32) -> i32 {
    responder(|r| r.escritos += 1);
    bloque(x, y, z)
}

extern "C" fn cercanas(x0: f64, y0: f64, z0: f64, x1: f64, y1: f64, z1: f64) -> i32 {
    responder(|r| {
        let c = [x0, y0, z0, x1, y1, z1];
        let mut h = Vec::new();
        r.zonas.cerca(c, |l| if x0 == f64::NEG_INFINITY || se_tocan(&r.ver(l).caja, &c) { h.push(l as i32) });
        r.numeros(Respuestas::pos_halladas(), &h);
        h.len() as i32
    })
}

extern "C" fn por_id(id: i32) -> i32 { responder(|r| r.lugar.get(&(id as u32)).map_or(-1, |&l| l as i32)) }

extern "C" fn se_movio(lugar: i32) {
    responder(|r| { let p = r.ver(lugar as u32).posicion; r.zonas.ubicar(lugar as u32, p); })
}

extern "C" fn nacio(lugar: i32, id: i32, _tipo: i32) {
    se_movio(lugar);
    responder(|r| { r.lugar.insert(id as u32, lugar as u32); r.nacidas.push((lugar as u32, id as u32)); })
}

extern "C" fn murio(lugar: i32) {
    responder(|r| { r.zonas.quitar(lugar as u32); r.lugar.retain(|_, &mut l| l != lugar as u32); })
}

/// En el orden de PreguntasRust.Direcciones.
fn funciones() -> [i64; 7] {
    [bloque as *const () as i64, poner_bloque as *const () as i64, cercanas as *const () as i64, por_id as *const () as i64,
     se_movio as *const () as i64, nacio as *const () as i64, murio as *const () as i64]
}
