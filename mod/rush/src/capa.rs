//! El turno de una criatura de Horizon, hecho por el código de Minecraft con sus mods.
//!
//! Este archivo no conoce los tipos internos de Horizon: recibe y devuelve datos
//! sencillos. Quien traduce es `enlace.rs`, que se compila dentro del juego.

use crate::criaturas::{DESTINO, MUDADA, Prestada, TAMANO, V3, tabla_campos};
use crate::{bloques, bloques::midiendo, jvm};
use crate::zonas::{Zonas, se_tocan};
use anyhow::{Context, Result, bail};
use jni::JavaVM;
use jni::objects::{GlobalRef, JClass, JObject, JStaticMethodID, JString, JValue, JValueOwned};
use jni::signature::{Primitive, ReturnType};
use std::collections::{HashMap, HashSet};
use std::fmt::Write as _;
use std::io::Write as _;
use std::sync::atomic::{AtomicPtr, Ordering};
use std::any::Any;
use std::cell::Cell;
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
    /// Qué bloques cambiaron entre dos momentos del mismo trozo: su lugar adentro (`y*256 + z*16 + x`), cuál había y cuál hay.
    /// `None` es que no estaba cargado, y vale por puro aire.
    fn distintos(&self, antes: Option<&Trozo>, ahora: Option<&Trozo>, f: &mut dyn FnMut(usize, u32, u32));
    fn aire(&self) -> u32;
    /// Todos los bloques en orden, escritos como `minecraft:lever[face=wall,powered=true]`.
    fn nombres(&self) -> Vec<String>;
}

/// Lo que hace falta saber para hacer un turno.
pub struct Turno<'a> {
    pub id: u32,
    pub tipo: &'static str,
    pub datos: Prestada,
    pub hora: i64,
    /// El mundo donde está, y cómo pedirle cosas a Horizon mientras dura el turno.
    pub nivel: mod_api::LevelRef,
    pub juego: *mut dyn mod_api::ServerHost,
    /// Si la golpearon desde su turno anterior. El daño ya está descontado de su vida.
    pub golpe: Option<Golpe>,
    pub mundo: &'a dyn Mundo,
    pub otras: &'a dyn Otras,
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
pub struct Otra { pub id: u32, pub cria: bool, pub vida: f32, pub posicion: V3, pub velocidad: V3, pub giro: f32 }

/// Las demás criaturas de Horizon. En cada turno se repasan todas, así que no se copian a ninguna lista.
pub trait Otras {
    /// Su lugar en la lista de Horizon, y cómo está. Sin la del turno.
    fn cada(&self, f: &mut dyn FnMut(usize, Otra));
    fn tipo(&self, lugar: usize) -> &'static str;
}

/// Cómo quedó la criatura y lo que se ve de su turno. Lo que le hizo al mundo ya está hecho: pasó por `bloques.rs`.
#[derive(Default)]
pub struct Hecho {
    pub datos: Prestada,
    pub empujones: Vec<(u32, V3)>,
    pub herida: Option<Herida>,
    /// Quién y cuál: los avisos con los que Minecraft empieza una animación, y los brazos que movió.
    pub gestos: Vec<(u32, u8)>,
    pub brazos: Vec<(u32, i32)>,
    /// Lo que cambió de cómo se ve, en el formato de Minecraft (ClientboundSetEntityData).
    pub se_vio: Option<Vec<u8>>,
    /// Si entró al agua o salió de ella.
    pub agua: Option<bool>,
    /// Java la quitó del mundo: estaba demasiado lejos, por ejemplo.
    pub se_fue: bool,
}

/// Un daño que recibió en su propio turno, como el de una caída.
pub struct Herida { pub tipo: String, pub inmune: i32, pub cuanto: f32 }

const LUGARES: usize = 4096;
/// Hasta dónde se le muestran otras criaturas. Casi ninguna meta de Minecraft mira más lejos.
const VISTA: f64 = 48.0;
/// Cuánto terreno se vigila alrededor de la primera vaca. Es también lo que recibe el árbitro.
const LADO: i32 = 40;
const ALTO: std::ops::RangeInclusive<i32> = -12..=40;
/// Hasta dónde se vigila el terreno alrededor de cada criatura, en trozos de 16 bloques. Sus caminos no llegan más lejos.
const TROZOS: i32 = 2;
/// Si en un trozo cambian más bloques que estos, Java vuelve a mirar el chunk entero en vez de oírlos uno por uno.
const MUCHOS: usize = 512;
/// Cuántos números caben en la lista de un turno: las criaturas, y cinco por cada bloque que cambió. Así cabe aunque cambie
/// de golpe todo el terreno que recibe el árbitro (chunks que terminan de cargar, un `/fill` grande).
const LISTA: usize = LUGARES + 5 * 4096 * 6 * 6 * 5;
/// Cada cuántos turnos se cruzan los datos que cambian poco (un nombre, el equipo, lo que guarda un mod).
const CADA: u32 = 20;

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
                Err(e) => { eprintln!("[rush] Java no arrancó, las criaturas siguen en Rust: {e:#}"); bloques::sin_java(); Estado::Apagada }
            };
        }).expect("no se pudo crear el hilo de arranque");
    });
}

/// Las que movió Java en este tic. Se pregunta una vez, cuando termina.
static CON_TURNO: Mutex<Vec<u32>> = Mutex::new(Vec::new());
pub fn con_turno() -> HashSet<u32> { std::mem::take(&mut *CON_TURNO.lock().unwrap()).into_iter().collect() }

/// Hace el turno en Java. `None` es "que lo haga Horizon".
pub fn turno(t: &Turno) -> Option<Hecho> {
    // La prueba avisa con un archivo cuándo empezar, para no tomar una criatura que nació con el mundo.
    static EMPEZAR: OnceLock<Option<std::path::PathBuf>> = OnceLock::new();
    if let Some(aviso) = EMPEZAR.get_or_init(|| std::env::var_os("RUSH_ESPERA").map(Into::into)) && !aviso.exists() { return None; }
    // Mientras Java arranca, el candado está ocupado y las criaturas siguen en Rust.
    let mut estado = CAPA.try_lock().ok()?;
    let Estado::Lista(capa) = &mut *estado else { return None };
    // Mientras se graba, solo las que están donde el árbitro tiene el terreno.
    if capa.fallaron.contains(t.tipo) || capa.guion.as_ref().is_some_and(|g| g.fuera(t.datos.posicion.map(|v| v.floor() as i32))) { return None; }
    match bloques::con_todo(unsafe { &mut *t.juego }, t.nivel, || capa.turno(t))? {
        Ok(h) => { CON_TURNO.lock().unwrap().push(t.id); Some(h) }
        Err(e) => {
            eprintln!("[rush] error en el turno de {} {}, y a esa especie la vuelve a mover Horizon: {e:#}", t.tipo, t.id);
            capa.fallaron.insert(t.tipo);
            // No se sabe a medio camino de qué quedó Java: la próxima empieza de cero, como al abrir otro mundo.
            capa.a_medias = true;
            if capa.fallaron.len() > 8 {
                eprintln!("[rush] fallan demasiadas especies: a todas las vuelve a mover Horizon");
                // Sin soltarla: Java sigue usando su memoria para los bloques.
                std::mem::forget(std::mem::replace(&mut *estado, Estado::Apagada));
            }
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
    if !midiendo() && !solo_medir() { return; }
    static VISTO: Mutex<(Option<(i64, Instant)>, Vec<f64>)> = Mutex::new((None, Vec::new()));
    let ahora = Instant::now();
    let mut v = VISTO.lock().unwrap();
    if let Some((h, antes)) = v.0 && h == hora { v.1.push((ahora - antes).as_secs_f64() * 1e6); }
    if v.1.len() >= 200 { eprintln!("[rush] de una vaca a la siguiente, contando todo: {:.1} µs", medio(&mut v.1)); v.1.clear(); }
    v.0 = Some((hora, Instant::now()));
}

fn medio(v: &mut [f64]) -> f64 { v.sort_unstable_by(f64::total_cmp); v[v.len() / 2] }

/// ¿La mueve Java? Las que cambió algún mod, que build.sh averigua (`Turnos.especies`), y la vaca, que está desde la fase 9.
/// Con RUSH_CRIATURAS="minecraft:pig ..." se eligen a mano, para probar.
pub fn la_mueve_java(tipo: &str) -> bool { especies().contains(tipo) }
pub fn especies() -> &'static HashSet<String> {
    static CUALES: OnceLock<HashSet<String>> = OnceLock::new();
    CUALES.get_or_init(|| match std::env::var("RUSH_CRIATURAS") {
        Ok(v) => v.split_whitespace().map(String::from).collect(),
        Err(_) => ESPECIES.lines().filter_map(|l| l.strip_prefix("criatura|")).chain(["minecraft:cow"]).map(String::from).collect(),
    })
}
/// Lo escribe build.sh.
const ESPECIES: &str = include!("especies.rs");

/// ¿Algún mod cambió ese momento de esa especie? Son cosas que Horizon hace solo, y donde Java pone lo del mod: "muere", "repone".
pub fn tiene_momento(tipo: &str, cual: &str) -> bool {
    static CUALES: OnceLock<HashSet<(&str, &str)>> = OnceLock::new();
    let c = CUALES.get_or_init(|| ESPECIES.lines().filter_map(|l| l.strip_prefix("momento|")?.split_once('|')).collect());
    static A_MANO: OnceLock<bool> = OnceLock::new(); // si las especies se eligieron a mano, lo demás es de Horizon
    encendido() && !A_MANO.get_or_init(|| std::env::var_os("RUSH_CRIATURAS").is_some()) && (c.contains(&(tipo, cual)) || c.contains(&("*", cual)))
}

/// Una criatura que Java ya conoce. Cómo quedó la última vez que la vimos está en `Capa::ultimas`, en el mismo lugar.
struct Conocida { lugar: u32, orden: u64, propia: Option<Propia> }
/// Además, si su turno lo hace Java: a qué hora fue el último, en qué trozo del mundo estaba, y los datos que Horizon y Java saben los dos.
struct Propia { hora: i64, trozo: [i32; 3], datos: mod_api::Compound }

struct Capa {
    vm: &'static JavaVM,
    puente: GlobalRef,
    servidor: GlobalRef,
    respuestas: Box<Respuestas>,
    donde: Option<(ThreadId, mod_api::LevelRef)>, // el hilo que hace los turnos (Minecraft solo acepta uno), y en qué mundo
    conocidas: HashMap<u32, Conocida>,
    ultimas: Vec<Prestada>,
    vistas: Vec<(u32, u32)>, // quién está en cada puesto de la lista de Horizon, y su lugar en el mostrador. Se vacía si llega o se va alguna
    quienes: u64, // un resumen de todas las que había en el turno anterior: si es el mismo, no se fue ninguna
    metodos: Option<Metodos>,
    rapidos: Vec<String>, // los datos que ya viajan en cada turno: ver Turnos.RAPIDOS
    estados: HashMap<u32, String>, // de cada jugador, lo último que se le dijo a Java
    fallaron: HashSet<&'static str>, // especies en las que el código de un mod lanzó un error
    a_medias: bool,
    guion: Option<Guion>,
    terreno: Terreno,
    turnos: u64,
    tiempos: Vec<f64>, // de los últimos turnos, en microsegundos
}

/// `ServidorRust.tick` y `ServidorRust.despues`, que se llaman en cada turno. Se buscan una sola vez.
type Metodos = (JStaticMethodID, JStaticMethodID);

/// El lugar de una criatura que Java no conoce, porque está lejos.
const LEJOS: u32 = u32::MAX;

struct Guion { archivo: std::io::BufWriter<std::fs::File>, centro: Option<[i32; 3]>, ambiente: String, retoques: u64 }

impl Guion {
    /// ¿Está muy lejos de la primera, o muy cerca del borde del terreno copiado?
    fn fuera(&self, p: [i32; 3]) -> bool {
        self.centro.is_some_and(|c| (p[0] - c[0]).abs().max((p[2] - c[2]).abs()) > LADO - 20 || !(ALTO.start() + 4..=ALTO.end() - 8).contains(&(p[1] - c[1])))
    }
}

/// El terreno alrededor de las criaturas que mueve Java, para notar qué bloques cambia Horizon.
#[derive(Default)]
struct Terreno { revision: u64, trozos: HashMap<[i32; 3], Vigilado>, limpieza: i64 }
struct Vigilado { trozo: Option<Trozo>, visto: i64 }

/// Lo que necesitan las funciones que llama Java.
struct Respuestas {
    mostrador: Vec<[u64; 8]>,
    zonas: Zonas,
    lugar: HashMap<u32, u32>, // número de criatura -> lugar
    nacidas: Vec<(u32, u32)>, // lugar y número, de las que agregó Java
    idas: Vec<u32>, // las que quitó Java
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
            zonas: Zonas::default(), lugar: HashMap::new(), nacidas: Vec::new(), idas: Vec::new(), bloques: 0, escritos: 0,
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

        let mut capa = Capa { servidor: puente.clone(), puente, vm, respuestas, donde: None, conocidas: HashMap::new(), ultimas: vec![Prestada::default(); LUGARES], vistas: Vec::new(), quienes: 0, metodos: None, rapidos: Vec::new(), estados: HashMap::new(), fallaron: HashSet::new(), a_medias: false, guion: None, terreno: Terreno::default(), turnos: 0, tiempos: Vec::new() };
        capa.servidor = capa.clase("horizon.prueba.ServidorRust")?;
        let metodo = |n, f| -> Result<_> { let mut env = jvm::entrar(vm)?; let r = env.get_static_method_id(<&JClass>::from(capa.servidor.as_obj()), n, f); jvm::revisar(&mut env, r) };
        capa.metodos = Some((metodo("tick", "(JIIIJ)V")?, metodo("despues", "(IZ)Ljava/lang/String;")?));
        capa.llamar(&capa.servidor.clone(), "crear", "()V", &[])?;
        let args = [JValue::Int(LUGARES as i32), JValue::Long(Respuestas::pos_halladas() as i64), JValue::Long(Respuestas::pos(0) as i64),
            JValue::Long(TAMANO as i64), JValue::Int(MUDADA as i32), JValue::Int(DESTINO as i32)];
        capa.llamar(&capa.servidor.clone(), "conectar", "(IJJJII)V", &args)?;
        capa.llamar(&capa.servidor.clone(), "encender", "(Z)V", &[JValue::Bool(std::env::var_os("RUSH_GUION").is_some() as u8)])?;
        let t = JString::from(capa.llamar(&capa.clase("horizon.juego.Turnos")?, "rapidos", "()Ljava/lang/String;", &[])?.l()?);
        capa.rapidos = String::from(env.get_string(&t)?).split(' ').map(String::from).collect();
        if std::env::var_os("RUSH_MODS").is_some() {
            let pantallas = capa.clase("horizon.pantalla.Pantallas")?;
            capa.llamar(&pantallas, "conectar", "()V", &[])?;
            crate::pantalla::conectar(vm, pantallas);
            crate::espejo::conectar(vm, capa.clase("horizon.pantalla.Espejo")?);
            crate::vista::conectar(vm, capa.clase("horizon.juego.Vista")?, capa.clase("horizon.pantalla.Dibujante")?)?;
        }
        eprintln!("[rush] Java está listo en {:.1} s", antes.elapsed().as_secs_f64());
        Ok(capa)
    }

    /// Lo que falta cuando llega el primer turno de un mundo: se sabe cuál es, y qué hilo lo mueve.
    fn estrenar(&mut self, t: &Turno) -> Result<()> {
        let antes = Instant::now();
        if self.donde.is_some() {
            // Se abrió otro mundo, o un turno quedó a medias. De las criaturas y el terreno del anterior no queda nada.
            self.guion = None;
            self.llamar(&self.servidor, "adoptar", "()V", &[])?;
            for id in self.conocidas.keys().copied().collect::<Vec<_>>() { self.quitar(id)?; }
            self.llamar(&self.servidor, "olvidarTodo", "()V", &[])?;
            self.terreno = Terreno::default();
            self.respuestas.nacidas.clear();
        } else {
            let mut env = jvm::entrar(self.vm)?;
            self.llamar(&self.servidor, "adoptar", "()V", &[])?;
            let seccion = self.clase("horizon.juego.SeccionRust")?;
            let nombres = self.llamar(&seccion, "nombres", "()Ljava/lang/String;", &[])?.l()?;
            let nombres: String = env.get_string(&JString::from(nombres))?.into();
            let a_horizon = traducir(&nombres, &t.mundo.nombres())?;
            // Con Java se habla siempre en los números de Minecraft, igual que en `bloques.rs`.
            let mut a_minecraft = vec![0; a_horizon.len()];
            for (i, &h) in a_horizon.iter().enumerate() { a_minecraft[h as usize] = i as i32; }
            let _ = A_MINECRAFT.set(a_minecraft);
            if let Ok(ruta) = std::env::var("RUSH_GUION") {
                let mut archivo = std::io::BufWriter::new(std::fs::File::create(ruta)?);
                writeln!(archivo, "completo")?;
                self.guion = Some(Guion { archivo, centro: None, ambiente: String::new(), retoques: 0 });
            }
            eprintln!("[rush] estas especies ejecutan el código de Minecraft: {} (preparado en {:.0} ms)", { let mut v: Vec<_> = especies().iter().map(|e| e.trim_start_matches("minecraft:")).collect(); v.sort_unstable(); v.join(", ") }, antes.elapsed().as_secs_f64() * 1e3);
        }
        self.donde = Some((std::thread::current().id(), t.nivel));
        self.a_medias = false;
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

    /// Llama a uno de los métodos que se usan en cada turno, sin buscarlo por su nombre.
    fn directo(&self, cual: impl Fn(&Metodos) -> &JStaticMethodID, da: ReturnType, args: &[JValue]) -> Result<JValueOwned<'static>> {
        let mut env = jvm::entrar(self.vm)?;
        let args: Vec<_> = args.iter().map(|a| a.as_jni()).collect();
        // Los tipos son los que se pidieron al buscarlos, en `arrancar`.
        let r = unsafe { env.call_static_method_unchecked(<&JClass>::from(self.servidor.as_obj()), cual(self.metodos.as_ref().context("falta buscar los métodos")?), da, &args) };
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
        let l = self.conocidas[&j.id].lugar;
        self.ultimas[l as usize].caja = self.respuestas.ver(l).caja;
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

    /// Le entrega a Java todo lo que Horizon guarda de una criatura: acaba de llegar, o la cambió algo que no fue Java.
    fn cargar(&mut self, id: u32, datos: &mod_api::Compound) -> Result<()> {
        let b = bloques::a_bytes(datos).context("no se pudieron escribir los datos de la criatura")?;
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "carga {id} {}", hex_de(&b))?; }
        let datos = bloques::bytes(self.vm, Some(&b))?;
        self.llamar(&self.servidor, "cargar", "(I[B)V", &[JValue::Int(id as i32), JValue::Object(&datos)])?;
        let l = self.conocidas[&id].lugar;
        self.ultimas[l as usize] = self.respuestas.ver(l);
        Ok(())
    }

    /// Lo que salió del turno además de los números, una cosa por línea. Las que van para el guion se devuelven aparte: lo que Java
    /// supo de Horizon, que el árbitro necesita antes de repetir el turno, y todo lo demás.
    fn despues(&mut self, id: u32, cruzar: bool, h: &mut Hecho) -> Result<(Option<mod_api::Compound>, String, String)> {
        let mut env = jvm::entrar(self.vm)?;
        let t = JString::from(self.directo(|m| &m.1, ReturnType::Object, &[JValue::Int(id as i32), JValue::Bool(cruzar as u8)])?.l()?);
        if t.is_null() { return Ok(Default::default()); } // casi siempre: no hay nada más que contar
        let texto: String = env.get_string(&t)?.into();
        let (mut datos, mut supo, mut resto) = (None, String::new(), String::new());
        for linea in texto.lines() {
            if self.guion.is_some() { let v = if linea.starts_with("supo ") { &mut supo } else { &mut resto }; v.push_str(linea); v.push('\n'); }
            let t: Vec<&str> = linea.split(' ').collect();
            match t[0] {
                "hiere" => h.herida = Some(Herida { tipo: t[1].into(), inmune: t[2].parse()?, cuanto: f64::from_bits(u64::from_str_radix(t[3], 16)?) as f32 }),
                "gesto" => h.gestos.push((t[1].parse()?, t[2].parse::<i8>()? as u8)),
                "brazo" => h.brazos.push((t[1].parse()?, t[2].parse()?)),
                "sevio" => h.se_vio = Some(de_hex(t[1])?),
                "agua" => h.agua = Some(t[1] == "1"),
                "datos" => datos = bloques::de_bytes(&de_hex(t[1])?),
                "sefue" => h.se_fue = true,
                "hizo" | "supo" => {}
                _ => bail!("Java contestó algo que no se entiende: {linea}"),
            }
        }
        Ok((datos, supo, resto))
    }

    fn conocer(&mut self, id: u32) -> Result<()> {
        let nacidas = std::mem::take(&mut self.respuestas.nacidas);
        let &[(lugar, quien)] = nacidas.as_slice() else { bail!("llegaron {} criaturas en vez de una", nacidas.len()) };
        if quien != id { bail!("llegó la criatura {quien} en vez de la {id}"); }
        let orden = self.conocidas.len() as u64 + self.turnos;
        self.conocidas.insert(id, Conocida { lugar, orden, propia: None });
        self.ultimas[lugar as usize] = self.respuestas.ver(lugar);
        self.vistas.clear();
        Ok(())
    }

    fn quitar(&mut self, id: u32) -> Result<()> {
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "quita {id}")?; }
        self.llamar(&self.servidor, "quitar", "(I)V", &[JValue::Int(id as i32)])?;
        self.respuestas.idas.clear();
        self.conocidas.remove(&id);
        self.vistas.clear();
        self.estados.remove(&id);
        Ok(())
    }

    /// Deja los datos de Horizon en el mostrador. Devuelve si Java debe enterarse de que se movió.
    fn prestar(&mut self, id: u32, lugar: u32, mut p: Prestada, es_suyo: bool) -> Result<bool> {
        let ultima = &mut self.ultimas[lugar as usize];
        let mudada = p.posicion != ultima.posicion;
        // La caja y la posición las cambia Java cuando la mueve, con su propio código.
        p.caja = ultima.caja;
        p.destino = p.posicion;
        p.posicion = ultima.posicion;
        p.mudada = mudada as i32;
        if let Some(g) = &mut self.guion {
            let mut antes = *ultima;
            antes.destino = antes.posicion;
            if antes != p {
                writeln!(g.archivo, "presta {id}{}", hex(&datos(&p, p.destino)))?;
                g.retoques += es_suyo as u64;
            }
        }
        self.respuestas.poner(lugar, p);
        *ultima = p;
        if mudada { self.respuestas.zonas.ubicar(lugar, p.destino); }
        Ok(mudada)
    }

    fn turno(&mut self, t: &Turno) -> Result<Hecho> {
        if self.a_medias || self.donde != Some((std::thread::current().id(), t.nivel)) { self.estrenar(t)?; }
        let antes = midiendo().then(Instant::now);
        parte(0);
        // Solo se usa hasta que termina el turno, unas líneas más abajo.
        MUNDO.set(Some(unsafe { std::mem::transmute::<*const (dyn Mundo + '_), *const (dyn Mundo + 'static)>(t.mundo) }));
        let r = self.turno_(t);
        MUNDO.set(None);
        self.turnos += 1;
        let Some(antes) = antes else { return r };
        self.tiempos.push(antes.elapsed().as_secs_f64() * 1e6);
        if self.tiempos.len() == 200 {
            let medio = medio(&mut self.tiempos);
            self.tiempos.clear();
            let q = &mut self.respuestas;
            eprintln!("[rush] {} turnos en Java; en los últimos 200: {medio:.0} µs cada uno, {} bloques preguntados, {} cambios de bloque sin aplicar; {} criaturas prestadas{}",
                self.turnos, std::mem::take(&mut q.bloques) / 200, q.escritos, self.conocidas.len(),
                self.guion.as_ref().map_or(String::new(), |g| format!("; guion: {} retoques de Horizon a la criatura", g.retoques)));
            let s = SUMA.replace([0; 8]);
            eprintln!("[rush]   cada turno, en µs de procesador: {}", PARTES.iter().zip(s).map(|(n, v)| format!("{n} {:.1}", v as f64 / 200e3)).collect::<Vec<_>>().join(" · "));
        }
        r
    }

    fn turno_(&mut self, t: &Turno) -> Result<Hecho> {
        let juego = unsafe { &mut *t.juego };
        let aqui = t.datos.posicion;
        let trozo = aqui.map(|v| (v.floor() as i32) >> 4);
        // Una vez por segundo, y no todas en el mismo tick.
        let cruzar = (t.datos.tick_count as u32).wrapping_add(t.id) % CADA == 0;
        let propia = self.conocidas.get(&t.id).and_then(|c| c.propia.as_ref()).map(|p| (p.hora, p.trozo));
        let cambios = self.cambios(t, cruzar || propia.is_none_or(|p| p.1 != trozo))?;
        parte(1);
        // Las demás criaturas. Casi ninguna cambió desde el turno anterior, y las que siguen igual que en el mostrador no se tocan.
        let cerca = |p: V3| (0..3).map(|i| (p[i] - aqui[i]).powi(2)).sum::<f64>() <= VISTA * VISTA;
        let (mut distintas, mut quienes) = (Vec::new(), 0u64);
        let mut sumar = |id: u32| quienes = quienes.wrapping_add((id as u64 + 1).wrapping_mul(0x9E37_79B9_7F4A_7C15).rotate_left(id % 63)); // sin importar el orden
        sumar(t.id);
        for j in t.jugadores { sumar(j.id); }
        let (vistas, conocidas, ultimas, respuestas) = (&mut self.vistas, &self.conocidas, &self.ultimas, &self.respuestas);
        t.otras.cada(&mut |k, o| {
            sumar(o.id);
            if vistas.len() <= k { vistas.resize(k + 1, (0, LEJOS)); }
            if vistas[k].0 != o.id { vistas[k] = (o.id, conocidas.get(&o.id).map_or(LEJOS, |c| c.lugar)); }
            let lugar = vistas[k].1;
            if lugar == LEJOS { if cerca(o.posicion) { distintas.push((k, o)); } return; }
            let u = &ultimas[lugar as usize];
            if (u.vida, u.posicion, u.velocidad, u.giros[0]) != (o.vida, o.posicion, o.velocidad, o.giro) || u.mudada != 0 || respuestas.ver(lugar) != *u { distintas.push((k, o)); }
        });
        // Las que ya no existen en Horizon.
        if self.quienes != quienes {
            self.quienes = quienes;
            let mut hay: HashSet<u32> = t.jugadores.iter().map(|j| j.id).chain([t.id]).collect();
            t.otras.cada(&mut |_, o| { hay.insert(o.id); });
            let mut idas: Vec<u32> = self.conocidas.keys().copied().filter(|id| !hay.contains(id)).collect();
            idas.sort_unstable();
            for id in idas { self.quitar(id)?; }
        }
        // Las que cambiaron, los jugadores y la del turno.
        let mut movidas = Vec::new();
        for (k, o) in distintas {
            if !self.conocidas.contains_key(&o.id) {
                let tipo = t.otras.tipo(k);
                if !tipo.starts_with("minecraft:") { continue; }
                self.llegar(o.id, tipo, if o.cria { -24000 } else { 0 }, o.posicion)?;
            }
            // De las demás, Horizon solo muestra una parte. El resto queda como lo tenga Java.
            let lugar = self.conocidas[&o.id].lugar;
            let mut l = self.ultimas[lugar as usize];
            (l.vida, l.posicion, l.velocidad, l.giros[0]) = (o.vida, o.posicion, o.velocidad, o.giro);
            if self.prestar(o.id, lugar, l, false)? { movidas.push(lugar as i32); }
        }
        for j in t.jugadores {
            // Aunque esté lejos: una criatura puede irse del mundo si no tiene a nadie cerca.
            if !self.conocidas.contains_key(&j.id) { self.entrar(j)?; }
            self.actualizar(j)?;
            let lugar = self.conocidas[&j.id].lugar;
            if self.prestar(j.id, lugar, j.datos, false)? { movidas.push(lugar as i32); }
        }
        if !self.conocidas.contains_key(&t.id) { self.llegar(t.id, t.tipo, t.datos.crecer, aqui)?; }
        parte(2);
        // Si no hizo Java su turno anterior, algo le pasó mientras tanto: se la montaron, la envenenaron, se abrió el mundo.
        let seguida = propia.is_some_and(|p| t.hora - p.0 <= 1);
        if !seguida || cruzar {
            let todos = datos_de(juego, t.id).context("Horizon no tiene los datos de la criatura")?;
            let lentos = self.lentos(&todos);
            let c = self.conocidas.get_mut(&t.id).unwrap();
            if !seguida || c.propia.as_ref().is_none_or(|p| p.datos != lentos) {
                c.propia = Some(Propia { hora: t.hora, trozo, datos: lentos });
                self.cargar(t.id, &todos)?;
            }
        }
        let lugar = self.conocidas[&t.id].lugar;
        if self.prestar(t.id, lugar, t.datos, true)? { movidas.push(lugar as i32); }
        if let Some(g) = &t.golpe { self.golpear(t.id, g, t.hora - 1)?; }

        parte(3);
        // El turno.
        let cuantas = movidas.len() as i32;
        let bloques = cambios.len() as i32 / 5;
        movidas.extend(cambios);
        movidas.push(lugar as i32);
        self.respuestas.numeros(Respuestas::pos_lista(), &movidas);
        self.respuestas.idas.clear();
        let args = [JValue::Long(Respuestas::pos_lista() as i64), JValue::Int(cuantas), JValue::Int(bloques), JValue::Int(1), JValue::Long(t.hora)];
        self.directo(|m| &m.0, ReturnType::Primitive(Primitive::Void), &args)?;
        parte(4);
        // Lo que nace en su turno nace en Horizon (Bloques.nacer). Si algo llegó por otro camino, aquí no se duplica.
        for (_, id) in std::mem::take(&mut self.respuestas.nacidas) {
            self.llamar(&self.servidor, "quitar", "(I)V", &[JValue::Int(id as i32)])?;
        }
        let mut hecho = Hecho { datos: self.respuestas.ver(lugar), ..Default::default() };
        let (datos, supo, resto) = self.despues(t.id, cruzar, &mut hecho)?;

        if let Some(g) = &mut self.guion {
            let ambiente = bloques::toques::ambiente(g.ambiente.is_empty());
            if g.ambiente != ambiente { writeln!(g.archivo, "ambiente {ambiente}")?; g.ambiente = ambiente; }
            write!(g.archivo, "{supo}hora {}\ntick {}\n", t.hora, t.id)?;
            if !hecho.se_fue { writeln!(g.archivo, "criatura {}{}", t.id, hex(&crate::capa::datos(&hecho.datos, hecho.datos.posicion)))?; }
            write!(g.archivo, "despues {} {} {}\n{resto}", t.id, resto.lines().count(), cruzar as i32)?;
            g.archivo.flush()?;
        }

        parte(5);
        // Las que Java quitó: ella misma, o una a la que hizo desaparecer.
        for id in std::mem::take(&mut self.respuestas.idas) {
            if self.conocidas.remove(&id).is_none() { continue; }
            self.vistas.clear();
            self.estados.remove(&id);
            if let Some(e) = juego.entity(id) && !t.jugadores.iter().any(|j| j.id == id) { e.discard(juego); }
        }
        // A quién empujó. Horizon suma esos empujones cuando le toque a cada una.
        let mut empujadas = Vec::new();
        for (&id, c) in &mut self.conocidas {
            let (p, ultima) = (self.respuestas.ver(c.lugar), &mut self.ultimas[c.lugar as usize]);
            if p.mudada != 0 { bail!("Java no recibió la criatura {id}"); }
            let v: V3 = std::array::from_fn(|i| p.velocidad[i] - ultima.velocidad[i]);
            if id != t.id && v != [0.0; 3] { empujadas.push((c.orden, id, v)); }
            *ultima = p;
        }
        empujadas.sort_unstable_by_key(|e| e.0);
        hecho.empujones = empujadas.into_iter().map(|(_, id, v)| (id, v)).collect();
        parte(6);
        if hecho.se_fue { return Ok(hecho); }

        // Los datos que cambian poco, de Java a Horizon.
        if let Some(d) = datos {
            if let Some(e) = juego.entity(t.id) { e.merge_nbt(juego, d); }
            if let Some(d) = datos_de(juego, t.id) {
                let lentos = self.lentos(&d);
                if let Some(p) = self.conocidas.get_mut(&t.id).and_then(|c| c.propia.as_mut()) { p.datos = lentos; }
            }
        }
        if let Some(p) = self.conocidas.get_mut(&t.id).and_then(|c| c.propia.as_mut()) { (p.hora, p.trozo) = (t.hora, trozo); }
        Ok(hecho)
    }

    /// Los datos que no viajan en cada turno por otro lado.
    fn lentos(&self, d: &mod_api::Compound) -> mod_api::Compound {
        let mut d = d.clone();
        for k in &self.rapidos { d.remove(&k.as_str().into()); }
        d
    }

    /// Los bloques que cambió Horizon desde el turno anterior: dónde, cuál había y cuál hay.
    /// Java tiene que enterarse, porque recuerda por dónde se puede caminar.
    fn cambios(&mut self, turno: &Turno, otro_sitio: bool) -> Result<Vec<i32>> {
        let w = turno.mundo;
        let numeros = A_MINECRAFT.get().unwrap();
        let aqui = turno.datos.posicion.map(|v| v.floor() as i32);
        let en = |e: [i32; 3], i: usize| [(e[0] << 4) + (i & 15) as i32, (e[1] << 4) + (i >> 8) as i32, (e[2] << 4) + (i >> 4 & 15) as i32];
        let tr = &mut self.terreno;
        let mut olvidar = HashSet::new();
        if let Some(g) = &mut self.guion {
            if g.centro.is_none() {
                // El árbitro recibe el terreno de los alrededores una sola vez, y después solo lo que cambie.
                g.centro = Some(aqui);
                let tramo = |c: i32, desde: i32, hasta: i32| ((c + desde) >> 4)..=((c + hasta) >> 4);
                for x in tramo(aqui[0], -LADO, LADO) { for z in tramo(aqui[2], -LADO, LADO) { for y in tramo(aqui[1], *ALTO.start(), *ALTO.end()) {
                    let (e, trozo) = ([x, y, z], w.trozo(x << 4, y << 4, z << 4));
                    let mut texto = String::new();
                    w.distintos(None, trozo.as_ref(), &mut |i, _, b| { let [x, y, z] = en(e, i); let _ = writeln!(texto, "bloque {x} {y} {z} {}", numeros[b as usize]); });
                    g.archivo.write_all(texto.as_bytes())?;
                    tr.trozos.insert(e, Vigilado { trozo, visto: i64::MAX });
                } } }
                writeln!(g.archivo, "listo")?;
                tr.revision = w.revision();
                return Ok(Vec::new());
            }
        } else if otro_sitio {
            let [cx, cy, cz] = aqui.map(|v| v >> 4);
            for x in cx - TROZOS..=cx + TROZOS { for z in cz - TROZOS..=cz + TROZOS {
                if !(cy - 1..=cy + 1).any(|y| tr.trozos.contains_key(&[x, y, z])) { olvidar.insert([x, z]); }
                for y in cy - 1..=cy + 1 { tr.trozos.entry([x, y, z]).or_insert_with(|| Vigilado { trozo: w.trozo(x << 4, y << 4, z << 4), visto: 0 }).visto = turno.hora; }
            } }
            if turno.hora - tr.limpieza > 200 { tr.limpieza = turno.hora; tr.trozos.retain(|_, v| v.visto > turno.hora - 100); }
        }
        let mut v = Vec::new();
        if tr.revision != w.revision() {
            tr.revision = w.revision();
            for (&e, viejo) in &mut tr.trozos {
                let nuevo = w.trozo(e[0] << 4, e[1] << 4, e[2] << 4);
                let el_mismo = match (&nuevo, &viejo.trozo) {
                    (Some(a), Some(b)) => std::ptr::addr_eq(Arc::as_ptr(a), Arc::as_ptr(b)),
                    (None, None) => true,
                    _ => false,
                };
                if el_mismo { continue; }
                let antes = v.len();
                w.distintos(viejo.trozo.as_ref(), nuevo.as_ref(), &mut |i, habia, hay| { let [x, y, z] = en(e, i); v.extend([x, y, z, numeros[habia as usize], numeros[hay as usize]]); });
                viejo.trozo = nuevo;
                if let Some(g) = &mut self.guion { for c in v[antes..].chunks(5) { writeln!(g.archivo, "bloque {} {} {} {}", c[0], c[1], c[2], c[4])?; } }
                else if v.len() - antes > 5 * MUCHOS || v.len() > LISTA / 2 { v.truncate(antes); olvidar.insert([e[0], e[2]]); }
            }
        }
        for [x, z] in olvidar { self.llamar(&self.servidor, "olvidarChunk", "(II)V", &[JValue::Int(x), JValue::Int(z)])?; }
        Ok(v)
    }
}

/// En qué se va el tiempo de un turno, si se pide con RUSH_MEDIR_BLOQUES. `parte(n)` suma a la parte `n` lo que pasó desde la llamada anterior.
const PARTES: [&str; 8] = ["traducir", "terreno", "las demás", "sus datos", "Minecraft", "recoger", "empujones", "aplicar"];
thread_local! { static PARTE: Cell<Option<u64>> = const { Cell::new(None) }; static SUMA: Cell<[u64; 8]> = const { Cell::new([0; 8]) }; }
pub fn empieza_a_medir() { if midiendo() { PARTE.set(Some(trabajado())); } }
/// Los nanosegundos de procesador que usó este hilo. No cuenta cuando le toca esperar a otros programas.
fn trabajado() -> u64 {
    #[repr(C)] struct Hora { segundos: i64, nanos: i64 }
    unsafe extern "C" { fn clock_gettime(cual: i32, h: *mut Hora) -> i32; }
    let mut h = Hora { segundos: 0, nanos: 0 };
    unsafe { clock_gettime(3, &mut h); } // CLOCK_THREAD_CPUTIME_ID, en Linux
    h.segundos as u64 * 1_000_000_000 + h.nanos as u64
}
pub fn parte(n: usize) {
    let Some(antes) = PARTE.get() else { return };
    let ahora = trabajado();
    let mut s = SUMA.get();
    s[n] += ahora - antes;
    SUMA.set(s);
    PARTE.set(Some(ahora));
}

/// Todo lo que Horizon guarda de una criatura.
fn datos_de(juego: &mut dyn mod_api::ServerHost, id: u32) -> Option<mod_api::Compound> { juego.entity(id)?.nbt(juego) }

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

fn hex_de(b: &[u8]) -> String { b.iter().fold(String::with_capacity(2 * b.len()), |mut s, x| { write!(s, "{x:02x}").unwrap(); s }) }
fn de_hex(s: &str) -> Result<Vec<u8>> { (0..s.len() / 2).map(|i| u8::from_str_radix(&s[2 * i..2 * i + 2], 16).map_err(Into::into)).collect() }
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

thread_local! {
    /// El mundo de Horizon, mientras dura el turno de una criatura.
    static MUNDO: Cell<Option<*const dyn Mundo>> = const { Cell::new(None) };
}
/// El número que le da Minecraft a cada bloque de Horizon.
static A_MINECRAFT: OnceLock<Vec<i32>> = OnceLock::new();

extern "C" fn bloque(x: i32, y: i32, z: i32) -> i32 {
    // Si a mitad del turno corre un bloque de un mod, atiende quien llamó a ese bloque.
    if let Some(m) = MUNDO.get() && bloques::cuantas_manos() == 1 {
        responder(|r| r.bloques += 1);
        return A_MINECRAFT.get().unwrap()[unsafe { &*m }.bloque(x, y, z) as usize];
    }
    bloques::leer(x, y, z).expect("Java preguntó por un bloque fuera de un turno")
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
    responder(|r| {
        r.zonas.quitar(lugar as u32);
        let id = r.lugar.iter().find(|(_, l)| **l == lugar as u32).map(|(&id, _)| id);
        if let Some(id) = id { r.lugar.remove(&id); r.idas.push(id); }
    })
}

/// En el orden de PreguntasRust.Direcciones.
fn funciones() -> [i64; 7] {
    [bloque as *const () as i64, poner_bloque as *const () as i64, cercanas as *const () as i64, por_id as *const () as i64,
     se_movio as *const () as i64, nacio as *const () as i64, murio as *const () as i64]
}
