//! Los bloques y los objetos de un mod, decididos por su código Java original.
//!
//! Horizon avisa: "alguien usó este bloque", "a este le toca crecer", "cambió su
//! vecino". Cada aviso entra a Java por `horizon.juego.Bloques`, corre el código del
//! mod, y lo que ese código le hace al mundo vuelve por las funciones del final de
//! este archivo (`horizon.juego.Salidas`), que lo hacen de verdad en Horizon.
//!
//! Una cosa provoca otra: Java pone un bloque, Horizon les avisa a los vecinos, y uno
//! de ellos es de un mod. Entonces se vuelve a entrar a Java antes de salir. Por eso
//! aquí no hay candados, sino una pila: el último anfitrión que llamó es el que atiende.
//!
//! Todo está escrito contra la API pública de Horizon para mods (`mod_api`).

use crate::jvm;
use anyhow::{Context, Result, bail};
use jni::objects::{GlobalRef, JByteArray, JClass, JIntArray, JObject, JStaticMethodID, JString};
use jni::signature::{Primitive, ReturnType};
use jni::sys::{jboolean, jbyteArray, jdouble, jfloat, jint, jlong, jvalue};
use jni::{JNIEnv, JavaVM, NativeMethod};
use mod_api::*;
use std::cell::{Cell, RefCell};
use std::collections::{HashMap, HashSet};
use std::ffi::c_void;
use std::sync::OnceLock;
use std::sync::atomic::{AtomicU64, Ordering};
use std::thread::ThreadId;
use std::time::Instant;

#[path = "toques.rs"]
pub mod toques; // la continuación, en su archivo: usa casi todo lo privado de este

// ---- Quién atiende ahora ----

/// El anfitrión que nos llamó, con lo que deja hacer. Los punteros solo se usan
/// mientras dura esa llamada: se apilan al entrar y se quitan al salir.
#[derive(Clone, Copy)]
enum Mano {
    Todo(*mut dyn ServerHost, LevelRef),
    Escribe(*mut dyn LevelWriteHost),
    Azar(*mut dyn LevelRandomHost),
    Programa(*mut dyn LevelTicksHost),
    Lee(*const dyn LevelHost),
    /// Solo leer, pero de todo el juego.
    Mira(*const dyn Host, LevelRef),
}

thread_local! {
    static PILA: RefCell<Vec<Mano>> = const { RefCell::new(Vec::new()) };
    /// Los tics que un bloque pidió cuando el anfitrión no dejaba programarlos.
    static TICS: RefCell<Vec<Tic>> = const { RefCell::new(Vec::new()) };
    static CEDER: Cell<bool> = const { Cell::new(false) };
    /// La entidad de bloque que tiene el turno, sus datos, y los nuevos si Java los cambió.
    static EN_TIC: RefCell<Option<EnTic>> = const { RefCell::new(None) };
}
struct EnTic { pos: [i32; 3], datos: Compound, nuevos: Option<Compound>, numeros: Option<Vec<i32>> }
struct Tic { pos: [i32; 3], bloque: BlockKey, liquido: String, demora: i32 }

// Le quitan el plazo a un préstamo. Es seguro porque `Mano` no sobrevive a la llamada.
fn mano_todo<'a>(h: &'a mut (dyn ServerHost + 'a), l: LevelRef) -> Mano { Mano::Todo(unsafe { std::mem::transmute::<*mut (dyn ServerHost + 'a), *mut (dyn ServerHost + 'static)>(h) }, l) }
fn mano_escribe<'a>(h: &'a mut (dyn LevelWriteHost + 'a)) -> Mano { Mano::Escribe(unsafe { std::mem::transmute::<*mut (dyn LevelWriteHost + 'a), *mut (dyn LevelWriteHost + 'static)>(h) }) }
fn mano_azar<'a>(h: &'a mut (dyn LevelRandomHost + 'a)) -> Mano { Mano::Azar(unsafe { std::mem::transmute::<*mut (dyn LevelRandomHost + 'a), *mut (dyn LevelRandomHost + 'static)>(h) }) }
fn mano_programa<'a>(h: &'a mut (dyn LevelTicksHost + 'a)) -> Mano { Mano::Programa(unsafe { std::mem::transmute::<*mut (dyn LevelTicksHost + 'a), *mut (dyn LevelTicksHost + 'static)>(h) }) }
fn mano_lee<'a>(h: &'a (dyn LevelHost + 'a)) -> Mano { Mano::Lee(unsafe { std::mem::transmute::<*const (dyn LevelHost + 'a), *const (dyn LevelHost + 'static)>(h) }) }

fn mano_mira<'a>(h: &'a (dyn Host + 'a), l: LevelRef) -> Mano { Mano::Mira(unsafe { std::mem::transmute::<*const (dyn Host + 'a), *const (dyn Host + 'static)>(h) }, l) }

/// Mientras corre `f`, Java puede leer este mundo desde el hilo del cliente (NivelCliente.prestado).
fn mirando<T>(h: &dyn ClientHost, f: impl FnOnce() -> T) -> T {
    let Some(l) = h.client_session().client_level() else { return f() };
    PILA.with(|p| p.borrow_mut().push(mano_mira(h, l)));
    let r = f();
    PILA.with(|p| p.borrow_mut().pop());
    r
}

/// Corre el turno de una criatura, que puede pedirle a Horizon lo mismo que un bloque. `None` si Java no está.
pub fn con_todo<T>(h: &mut dyn ServerHost, l: LevelRef, f: impl FnOnce() -> T) -> Option<T> { entrar(mano_todo(h, l), true, |_, _| Ok(f())) }
/// Cuántas entradas hay abiertas, una dentro de otra.
pub fn cuantas_manos() -> usize { PILA.with(|p| p.borrow().len()) }

fn mano() -> Option<Mano> { PILA.with(|p| p.borrow().last().copied()) }

impl Mano {
    /// Los cuatro anfitriones chicos leen igual.
    fn nivel(&self) -> Option<&dyn LevelHost> {
        Some(unsafe {
            match *self {
                Mano::Todo(..) | Mano::Mira(..) => return None,
                Mano::Escribe(h) => &*h as &dyn LevelHost,
                Mano::Azar(h) => &*h as &dyn LevelHost,
                Mano::Programa(h) => &*h as &dyn LevelHost,
                Mano::Lee(h) => &*h,
            }
        })
    }

    fn estado(&self, p: [i32; 3]) -> Option<BlockState> {
        match (self, self.nivel()) {
            (_, Some(n)) => n.block_state(p),
            (&Mano::Todo(h, l), _) => l.block_state(unsafe { &*h }, p),
            (&Mano::Mira(h, l), _) => l.block_state(unsafe { &*h }, p),
            _ => None,
        }
    }

    /// El azar del mundo, o -1 si este anfitrión no lo presta.
    fn azar(&self) -> i64 {
        let r = unsafe {
            match *self {
                Mano::Todo(h, l) => l.random(&*h),
                Mano::Escribe(h) => (*h).random(),
                Mano::Azar(h) => (*h).random(),
                _ => None,
            }
        };
        r.map_or(-1, |r| r.state() as i64)
    }

    fn poner_azar(&self, v: i64) {
        if v < 0 { return; }
        let r = LegacyRandom::from_state(v as u64);
        unsafe {
            match *self {
                Mano::Todo(h, l) => { l.set_random(&mut *h, r); }
                Mano::Escribe(h) => { (*h).set_random(r); }
                Mano::Azar(h) => { (*h).set_random(r); }
                _ => {}
            }
        }
    }

    fn hora(&self) -> i64 {
        let h = unsafe {
            match *self {
                Mano::Todo(h, l) => l.game_time(&*h),
                Mano::Mira(h, l) => l.game_time(&*h),
                Mano::Escribe(h) => (*h).game_time(),
                Mano::Programa(h) => (*h).game_time(),
                _ => None,
            }
        };
        // Los que solo leen no saben la hora: vale la última que se supo.
        static ULTIMA: AtomicU64 = AtomicU64::new(0);
        match h {
            Some(h) => { ULTIMA.store(h as u64, Ordering::Relaxed); h }
            None => ULTIMA.load(Ordering::Relaxed) as i64,
        }
    }
}

// ---- Java ----

#[derive(Clone, Copy)]
enum M { Adoptar, Nombres, Ganchos, GanchosObjeto, TicAzaroso, Tic, Vecino, AlPoner, Forma, Sobrevive, AceptaHuesos, EfectoHuesos, Huesos,
    Colocar, Colocado, Jugador, Casilla, Usar, Romper, TicEntidad, AntesDeQuitar, Pendiente, Vaciar, Efecto, Terminar, AlComer, Cerrar, Experiencia, Espera,
    // Desde aquí son de horizon.juego.Toques.
    UsoTic, SoltarUso, TocarCriatura, Pegar, Pisar, Caer, Dentro, Impacto, EfectoToca, EfectoTic, Comparador, Copiar, Dispensador, Botin, QueEscuchan, Rarezas, SeUne,
    AntesDeRomper, Roto, GolpearBloque, GolpearCriatura, Entra, Sale, TicGeneral, Mensajes, Recibe, TicJugador, AvisaVecinos, Velocidad, Orbe, Ambiente, Repone, Anula, QueMas, QueMomentos,
    // Y estos, de horizon.juego.Comandos.
    Comando, ComandoDeNadie,
    // Y estos, de horizon.juego.Golpes.
    Llega, Duele, Empuja, Herido, Muriendo, Muere, Suelta, Experiencias,
    // Y estos, de horizon.juego.Mapas.
    Pintar, Llevar, Nuevo,
    // Y estos, de horizon.juego.Mesas.
    Yunque, SacaDelYunque, Encanta, SeJuntan, Junta, Lanza,
    // Y de horizon.juego.Momentos.
    Pasa, Queda, Piston, Alcances }
const DE_BLOQUES: usize = M::UsoTic as usize;
const DE_TOQUES: usize = M::Comando as usize;
const DE_COMANDOS: usize = M::Llega as usize;
const DE_GOLPES: usize = M::Pintar as usize;
const DE_MAPAS: usize = M::Yunque as usize;
const DE_MESAS: usize = M::Pasa as usize;

const METODOS: [(&str, &str); 87] = [
    ("adoptar", "()V"), ("nombres", "()Ljava/lang/String;"), ("ganchos", "(Ljava/lang/String;)I"), ("ganchosObjeto", "(Ljava/lang/String;)I"),
    ("ticAzaroso", "(IIIIJJ)J"), ("tic", "(IIIIJJ)J"), ("vecino", "(IIIIIZJJ)J"), ("alPoner", "(IIIIIZJJ)J"), ("forma", "(IIIIIIJ)I"),
    ("sobrevive", "(IIIIJ)Z"), ("aceptaHuesos", "(IIIIJ)Z"), ("hacenEfectoHuesos", "(IIIIJJ)J"), ("huesos", "(IIIIJJ)J"),
    ("colocar", "(IIIIIDDDZFFZZJ)I"), ("colocado", "(IIIIZ[BJJ)J"), ("jugador", "(JJDDDFFZLjava/lang/String;IIFFFI)V"), ("casilla", "(I[B)V"),
    ("usar", "(IIIIIIDDDZZJJ)J"), ("romper", "(IIIIZJJ)J"), ("ticEntidad", "(IIIIJJ)J"), ("antesDeQuitar", "(IIIIJJ)J"),
    ("pendiente", "()Z"), ("vaciar", "(JJ)J"), ("efecto", "(Ljava/lang/String;IIZZZ)V"), ("terminar", "([BZJJ)J"), ("alComer", "([BJJ)J"),
    ("cerrar", "(IIIJJ)J"), ("experiencia", "(IFI)V"), ("espera", "(Ljava/lang/String;I)V"),
    ("usoTic", "(ZIJJ)J"), ("soltarUso", "(ZIJJ)J"), ("tocarCriatura", "(IIZJJ)J"), ("pegar", "(IJJ)J"), ("pisar", "(IIIIIJJ)J"),
    ("caer", "(IIIILjava/lang/String;DFJ)F"), ("dentro", "(IIIILjava/lang/String;ZJ)[F"), ("impacto", "(Ljava/lang/String;IZZIIIIDDDJJ)J"),
    ("efectoToca", "(Ljava/lang/String;II)Z"), ("efectoTic", "(Ljava/lang/String;ILjava/lang/String;FJ)Z"), ("comparador", "(IIIIIJ)I"), ("copiar", "(IIIIZJ)[B"),
    ("dispensador", "(III[BJ)[B"), ("botin", "(Ljava/lang/String;Ljava/lang/String;IZLjava/lang/String;DDD[B[BJ)[B"), ("queEscuchan", "()I"),
    ("rarezas", "()Ljava/lang/String;"), ("seUne", "(IIIZ)I"),
    ("antesDeRomper", "(IIIIJJ)J"), ("roto", "(IIII[BJJ)J"), ("golpearBloque", "(IIIIJJ)J"), ("golpearCriatura", "(IJJ)J"), ("entra", "(Ljava/lang/String;IZJJ)J"), ("sale", "(JJJJ)J"), ("ticGeneral", "(IJJ)J"),
    ("mensajes", "()I"), ("recibe", "(JJ)J"), ("ticJugador", "(IJJ)J"), ("avisaVecinos", "(IIIIIJ)V"), ("velocidad", "(IIIIFJ)F"), ("orbe", "(IIIDDDJJ)J"), ("ambiente", "(Ljava/lang/String;)V"),
    ("repone", "(IJJJ)J"), ("anula", "(IIIIJJ)J"), ("queMas", "()I"), ("queMomentos", "()I"),
    ("comando", "(Ljava/lang/String;IDDDFFJJ)J"), ("comandoDeNadie", "(Ljava/lang/String;IIDDDFFJJ)J"),
    ("llega", "(Ljava/lang/String;Ljava/lang/String;FJ)F"), ("duele", "(Ljava/lang/String;Ljava/lang/String;FFFJ)F"), ("empuja", "(Ljava/lang/String;Ljava/lang/String;ZDDDJ)[D"),
    ("herido", "(ILjava/lang/String;IIFFZJJ)J"), ("muriendo", "(ILjava/lang/String;IIJJ)J"), ("muere", "(ILjava/lang/String;IIJJ)J"),
    ("suelta", "(ILjava/lang/String;Ljava/lang/String;II[BJ)[B"), ("experiencia", "(ILjava/lang/String;IJ)I"),
    ("pintar", "(ILjava/lang/String;Ljava/lang/String;[BJ)[I"), ("llevar", "(ILjava/lang/String;Ljava/lang/String;I[BJ)[B"), ("nuevo", "(ILjava/lang/String;J)[B"),
    ("yunque", "([B[BLjava/lang/String;J)[B"), ("sacaDelYunque", "([B[B[BIJJ)J"), ("encanta", "([BIIIIJJ)J"), ("seJuntan", "(IIIIJ)Z"), ("junta", "(IIIIIIJ)[I"), ("lanza", "([BZJ)[D"),
    ("pasa", "(IZIILjava/lang/String;[BDDDJJ)J"), ("queda", "()[B"), ("piston", "(ZIIIIZIJ)Z"), ("alcances", "()Ljava/lang/String;"),
];

struct Java { vm: &'static JavaVM, clase: GlobalRef, toques: GlobalRef, comandos: GlobalRef, golpes: GlobalRef, mapas: GlobalRef, mesas: GlobalRef, momentos: GlobalRef, metodos: Vec<JStaticMethodID>, prediccion: (GlobalRef, JStaticMethodID), al_empezar: JStaticMethodID }

/// Vacío mientras Java arranca, y `None` si no pudo.
static JAVA: OnceLock<Option<Java>> = OnceLock::new();
/// Con mods, quien llega primero espera a que Java termine de arrancar, como en la pantalla de carga de Minecraft:
/// si no, se perdería lo que el mod iba a hacer. Sin mods no hay nada que perder, y el mundo no espera a nadie.
fn java() -> Option<&'static Java> {
    static HAY_MODS: OnceLock<bool> = OnceLock::new();
    if *HAY_MODS.get_or_init(|| std::env::var_os("RUSH_MODS").is_some_and(|m| !m.is_empty())) { JAVA.wait().as_ref() } else { JAVA.get()?.as_ref() }
}
static BLOQUES: OnceLock<HashMap<BlockKey, u32>> = OnceLock::new(); // qué le importa a cada bloque
static OBJETOS: OnceLock<HashMap<ItemKey, u32>> = OnceLock::new();
static PARTICULAS: OnceLock<HashMap<String, ParticleKey>> = OnceLock::new();
/// Las partículas simples de Minecraft. Horizon solo entrega sus llaves al registrar, y se niega a
/// abrir si se le pide una que no tiene.
const DE_MINECRAFT: &str = "angry_villager ash bubble bubble_column_up bubble_pop campfire_cosy_smoke campfire_signal_smoke cherry_leaves cloud \
    composter copper_fire_flame crimson_spore crit current_down damage_indicator dolphin dragon_breath dripping_dripstone_lava \
    dripping_dripstone_water dripping_honey dripping_lava dripping_obsidian_tear dripping_water dust dust_color_transition dust_plume effect \
    egg_crack electric_spark enchant enchanted_hit end_rod entity_effect explosion falling_dripstone_lava falling_dripstone_water falling_dust \
    falling_honey falling_lava falling_nectar falling_obsidian_tear falling_spore_blossom falling_water firefly firework fishing flame flash \
    freezing geyser_base geyser_plume geyser_poof glow glow_squid_ink gust happy_villager heart infested instant_effect item landing_honey \
    landing_lava landing_obsidian_tear large_smoke lava mycelium nautilus note noxious_gas ominous_spawning orange_poplar_leaves pale_oak_leaves \
    pause_mob_growth poof portal raid_omen rain red_poplar_leaves reset_mob_growth reverse_portal scrape sculk_charge sculk_charge_pop \
    sculk_soul shriek small_flame small_gust smoke sneeze snowflake sonic_boom soul soul_fire_flame spit splash spore_blossom_air squid_ink \
    sulfur_bubbles sulfur_cube_goo sweep_attack tinted_leaves totem_of_undying trail trial_omen trial_spawner_detection \
    trial_spawner_detection_ominous underwater vault_connection vibration warped_spore wax_off wax_on white_ash white_smoke witch \
    yellow_poplar_leaves";
static PEDIDOS: OnceLock<(Vec<(BlockKey, String)>, Vec<(ItemKey, String)>)> = OnceLock::new();

/// Los llama `capa.rs` cuando Java ya tiene su mundo, o cuando no pudo arrancar.
pub fn java_lista(vm: &'static JavaVM, clase: impl Fn(&str) -> Result<GlobalRef>) {
    let j = conectar(vm, clase).map_err(|e| eprintln!("[rush] los bloques de los mods no van a funcionar: {e:#}")).ok();
    let _ = JAVA.set(j);
}
pub fn sin_java() { let _ = JAVA.set(None); }

fn conectar(vm: &'static JavaVM, clase: impl Fn(&str) -> Result<GlobalRef>) -> Result<Java> {
    let (bloques, toques, comandos, golpes, mapas, mesas, momentos, salidas) = (clase("horizon.juego.Bloques")?, clase("horizon.juego.Toques")?, clase("horizon.juego.Comandos")?, clase("horizon.juego.Golpes")?, clase("horizon.juego.Mapas")?, clase("horizon.juego.Mesas")?, clase("horizon.juego.Momentos")?, clase("horizon.juego.Salidas")?);
    let mut env = jvm::entrar(vm)?;
    let todas: Vec<NativeMethod> = funciones().into_iter().chain(toques::funciones()).collect();
    env.register_native_methods(<&JClass>::from(salidas.as_obj()), &todas).context("Salidas no coincide con bloques.rs")?;
    let metodos = METODOS.iter().enumerate().map(|(k, (n, f))| {
        let de = if k < DE_BLOQUES { &bloques } else if k < DE_TOQUES { &toques } else if k < DE_COMANDOS { &comandos } else if k < DE_GOLPES { &golpes } else if k < DE_MAPAS { &mapas } else if k < DE_MESAS { &mesas } else { &momentos };
        env.get_static_method_id(<&JClass>::from(de.as_obj()), n, f).with_context(|| { let _ = env.exception_clear(); format!("falta {n}{f}") })
    }).collect::<Result<_>>()?;
    let p = clase("horizon.juego.Prediccion")?;
    let usar = env.get_static_method_id(<&JClass>::from(p.as_obj()), "usar", "(IIII[I[B[B[BIDDDZZDDDFFZLjava/lang/String;I)I").context("falta Prediccion.usar")?;
    let al_empezar = env.get_static_method_id(<&JClass>::from(p.as_obj()), "preparar", "()V").context("falta Prediccion.preparar")?;
    let j = Java { vm, clase: bloques, toques, comandos, golpes, mapas, mesas, momentos, metodos, prediccion: (p, usar), al_empezar };
    // Qué cambia cada bloque y cada objeto. A lo que no cambia, ni se le pregunta.
    let (b, o) = PEDIDOS.get_or_init(Default::default);
    let bits = |m, id: &str| -> Result<u32> { let t = env.new_string(id)?; let r = j.entero(m, &[obj(&t)])? as u32; Ok(r) };
    // Para comparar: con RUSH_SIN_BLOQUES=1, los de Minecraft los atiende Horizon, como si ningún mod los hubiera cambiado.
    let sin = std::env::var_os("RUSH_SIN_BLOQUES").is_some();
    let bloques: HashMap<BlockKey, u32> = b.iter().map(|(k, id)| Ok((*k, if sin && id.starts_with("minecraft:") { 0 } else { bits(M::Ganchos, id)? }))).collect::<Result<_>>()?;
    toques::HAY_QUE_ANULAR.store(bloques.values().any(|b| b & ANULA != 0), std::sync::atomic::Ordering::Relaxed);
    let _ = BLOQUES.set(bloques);
    toques::conectar(&j, &clase)?;
    let _ = OBJETOS.set(o.iter().map(|(k, id)| Ok((*k, bits(M::GanchosObjeto, id)?))).collect::<Result<_>>()?);
    Ok(j)
}

pub fn obj(o: &JObject) -> jvalue { jvalue { l: o.as_raw() } }
pub fn i(v: i32) -> jvalue { jvalue { i: v } }
pub fn l(v: i64) -> jvalue { jvalue { j: v } }
pub fn d(v: f64) -> jvalue { jvalue { d: v } }
pub fn f(v: f32) -> jvalue { jvalue { f: v } }
pub fn z(v: bool) -> jvalue { jvalue { z: v as u8 } }

impl Java {
    fn llamar(&self, m: M, tipo: Primitive, args: &[jvalue]) -> Result<jni::objects::JValueOwned<'static>> { self.llamar_(m, ReturnType::Primitive(tipo), args) }
    fn llamar_(&self, m: M, tipo: ReturnType, args: &[jvalue]) -> Result<jni::objects::JValueOwned<'static>> {
        let mut env = jvm::entrar(self.vm)?;
        let n = m as usize;
        let (de, nombre) = if n < DE_BLOQUES { (&self.clase, "Bloques") } else if n < DE_TOQUES { (&self.toques, "Toques") } else if n < DE_COMANDOS { (&self.comandos, "Comandos") } else if n < DE_GOLPES { (&self.golpes, "Golpes") } else if n < DE_MAPAS { (&self.mapas, "Mapas") } else if n < DE_MESAS { (&self.mesas, "Mesas") } else { (&self.momentos, "Momentos") };
        let antes = midiendo().then(Instant::now);
        let r = unsafe { env.call_static_method_unchecked(<&JClass>::from(de.as_obj()), self.metodos[n], tipo, args) };
        if let Some(antes) = antes { VECES[n].fetch_add(1, Ordering::Relaxed); TARDA[n].fetch_add(antes.elapsed().as_nanos() as u64, Ordering::Relaxed); }
        jvm::revisar(&mut env, r).with_context(|| format!("en {nombre}.{}", METODOS[n].0))
    }
    /// El mundo que ve este equipo empieza de nuevo.
    fn cliente(&self) -> Result<()> {
        let mut env = jvm::entrar(self.vm)?;
        let r = unsafe { env.call_static_method_unchecked(<&JClass>::from(self.prediccion.0.as_obj()), self.al_empezar, ReturnType::Primitive(Primitive::Void), &[]) };
        jvm::revisar(&mut env, r).context("en Prediccion.preparar").map(drop)
    }
    fn nada(&self, m: M, a: &[jvalue]) -> Result<()> { self.llamar(m, Primitive::Void, a).map(drop) }
    fn entero(&self, m: M, a: &[jvalue]) -> Result<i32> { Ok(self.llamar(m, Primitive::Int, a)?.i()?) }
    fn largo(&self, m: M, a: &[jvalue]) -> Result<i64> { Ok(self.llamar(m, Primitive::Long, a)?.j()?) }
    fn sino(&self, m: M, a: &[jvalue]) -> Result<bool> { Ok(self.llamar(m, Primitive::Boolean, a)?.z()?) }
}

// ---- Los números de los bloques ----
// Java y Rust hablan con el número que les da Minecraft. Horizon los identifica por
// bloque y orden, así que se emparejan una sola vez, por su nombre.

struct Tabla { a_horizon: Vec<BlockState>, a_minecraft: HashMap<BlockKey, Box<[i32]>> }
static TABLA: OnceLock<Tabla> = OnceLock::new();

fn tabla(j: &Java, m: &Mano) -> Result<&'static Tabla> {
    if let Some(t) = TABLA.get() { return Ok(t); }
    let antes = Instant::now();
    let mut env = jvm::entrar(j.vm)?;
    let r = unsafe { env.call_static_method_unchecked(<&JClass>::from(j.clase.as_obj()), j.metodos[M::Nombres as usize], ReturnType::Object, &[]) };
    let nombres = JString::from(jvm::revisar(&mut env, r)?.l()?);
    let nombres: String = env.get_string(&nombres)?.into();
    let buscar = |n: &str| match (m, m.nivel()) {
        (_, Some(h)) => h.block_state_id(n),
        (&Mano::Todo(h, _), _) => unsafe { &*h }.block_state_id(n),
        _ => None,
    };
    let aire = buscar("minecraft:air").context("Horizon no conoce el aire")?;
    let (mut a_horizon, mut a_minecraft, mut faltan) = (Vec::new(), HashMap::<BlockKey, Vec<i32>>::new(), Vec::new());
    for (n, nombre) in nombres.lines().enumerate() {
        let s = buscar(nombre).unwrap_or_else(|| { faltan.push(nombre); aire });
        a_horizon.push(s);
        if s == aire && n != 0 { continue; }
        let v = a_minecraft.entry(s.block()).or_default();
        if v.len() <= s.ordinal() as usize { v.resize(s.ordinal() as usize + 1, 0); }
        v[s.ordinal() as usize] = n as i32;
    }
    if !faltan.is_empty() { eprintln!("[rush] Horizon no tiene {} estados de bloque que Java sí, como {}", faltan.len(), faltan[0]); }
    eprintln!("[rush] {} estados de bloque emparejados para los mods en {:.0} ms", a_horizon.len() - faltan.len(), antes.elapsed().as_secs_f64() * 1e3);
    Ok(TABLA.get_or_init(|| Tabla { a_horizon, a_minecraft: a_minecraft.into_iter().map(|(k, v)| (k, v.into())).collect() }))
}

pub fn numero(s: BlockState) -> i32 {
    TABLA.get().and_then(|t| t.a_minecraft.get(&s.block())).and_then(|v| v.get(s.ordinal() as usize)).copied().unwrap_or(0)
}
pub fn de_numero(n: i32) -> Option<BlockState> { TABLA.get()?.a_horizon.get(n as usize).copied() }

// ---- Entrar a Java ----

static REHECHAS: AtomicU64 = AtomicU64::new(0); // entidades de bloque que Horizon cambió por su cuenta
static CUENTA: [AtomicU64; 4] = [const { AtomicU64::new(0) }; 4]; // entradas, nanosegundos, y lo mismo solo de las entidades de bloque

/// Corre algo en Java atendido por `m`. `None` si Java no está o si falló: decide Horizon.
/// `primero` dice si este momento sirve para adoptar el hilo; los que solo leen llegan desde cualquiera.
fn entrar<T>(m: Mano, primero: bool, f: impl FnOnce(&Java, i64) -> Result<T>) -> Option<T> {
    static HILO: std::sync::Mutex<Option<ThreadId>> = std::sync::Mutex::new(None);
    let j = java()?;
    let anidado = PILA.with(|p| !p.borrow().is_empty());
    if !anidado {
        let yo = std::thread::current().id();
        let mut h = HILO.lock().unwrap();
        if *h != Some(yo) {
            if !primero { return None; }
            if let Err(e) = tabla(j, &m).and_then(|_| j.nada(M::Adoptar, &[])).and_then(|_| j.cliente()) { queja(&e); return None; }
            // Es otro mundo: lo que se sabía del anterior ya no vale.
            toques::mapas::olvidar();
            SABIDAS.with(|s| s.borrow_mut().clear());
            MOCHILAS.with(|m| m.borrow_mut().clear());
            MIRAN.with(|m| m.borrow_mut().clear());
            *h = Some(yo);
        }
    }
    let antes = midiendo().then(Instant::now); // mirar el reloj es lento en algunos equipos
    PILA.with(|p| p.borrow_mut().push(m));
    let r = jvm::entrar(j.vm).and_then(|env| {
        // Los objetos que se crean para pasar datos se sueltan al salir.
        env.push_local_frame(16)?;
        let r = f(j, m.hora());
        unsafe { env.pop_local_frame(&JObject::null())? };
        r
    });
    PILA.with(|p| p.borrow_mut().pop());
    if let Some(antes) = antes && !anidado {
        CUENTA[0].fetch_add(1, Ordering::Relaxed);
        CUENTA[1].fetch_add(antes.elapsed().as_nanos() as u64, Ordering::Relaxed);
    }
    r.map_err(|e| queja(&e)).ok()
}

/// Los que cambian cosas devuelven su resultado y, en los 48 bits de abajo, cómo quedó el azar.
fn mover(m: Mano, f: impl FnOnce(&Java, i64, i64) -> Result<i64>) -> Option<i32> {
    entrar(m, true, |j, hora| {
        let r = f(j, hora, m.azar())?;
        m.poner_azar(r & MASCARA);
        Ok((r >> 48) as i32)
    })
}
const MASCARA: i64 = (1 << 48) - 1;

/// Cada error se cuenta una sola vez: un bloque roto se queja en todos los tics.
pub fn queja(e: &anyhow::Error) {
    static DICHAS: std::sync::Mutex<Option<HashSet<String>>> = std::sync::Mutex::new(None);
    let t = format!("{e:#}");
    if DICHAS.lock().unwrap().get_or_insert_default().insert(t.clone()) { eprintln!("[rush] error en un bloque de un mod: {t}"); }
}

fn le_importa(s: BlockState, bit: u32) -> bool {
    java();
    BLOQUES.get().and_then(|b| b.get(&s.block())).is_some_and(|b| b & bit != 0)
}

/// Lo mismo, para el cliente: si Java todavía no está, es que no. Quien dibuja no puede quedarse esperando.
pub fn ya_se_sabe_que(s: BlockState, bit: u32) -> bool { BLOQUES.get().and_then(|b| b.get(&s.block())).is_some_and(|b| b & bit != 0) && TABLA.get().is_some() }
pub fn llave(id: &str) -> Option<BlockKey> { PEDIDOS.get()?.0.iter().find(|(_, b)| b == id).map(|(k, _)| *k) }
pub fn particula(id: &str) -> Option<ParticleKey> { PARTICULAS.get()?.get(id).copied() }

// Los bits de Bloques.ganchos(), en su orden.
const CON_OBJETO: u32 = 1;
const SIN_OBJETO: u32 = 1 << 1;
const TIC_AZAROSO: u32 = 1 << 2;
const TIC: u32 = 1 << 3;
const VECINO: u32 = 1 << 4;
const FORMA: u32 = 1 << 5;
const SOBREVIVE: u32 = 1 << 6;
const AL_PONER: u32 = 1 << 7;
const COLOCAR: u32 = 1 << 8;
const COLOCADO: u32 = 1 << 9;
const HUESOS: u32 = 1 << 12;
const ENTIDAD: u32 = 1 << 13;
const ENTIDAD_CON_TIC: u32 = 1 << 14;
pub const ADORNO: u32 = 1 << 15;
pub const TIC_CLIENTE: u32 = 1 << 16;
const COMPARADOR: u32 = 1 << 17;
const PISAR: u32 = 1 << 18;
const CAER: u32 = 1 << 19;
const DENTRO: u32 = 1 << 20;
const COPIAR: u32 = 1 << 21;
/// Romperlo lo hace Java: los de los mods siempre, y los de Minecraft solo si un mod cambió esa parte.
const ROMPER: u32 = 1 << 22;
/// Un mod metió algo en lo que pasa al estar dentro de un bloque de Minecraft: ver toques::mirar_alrededor.
const ANULA: u32 = 1 << 23;
/// Lo que devuelve usar() cuando el mod quiso abrir una pantalla.
const ABRIR: i32 = 6;
/// Y cuando empezó a usar algo poco a poco.
const EMPEZAR: i32 = 7;
/// Y cuando quiso que el jugador escriba en un cartel.
const EDITAR: i32 = 8;

/// Java tiene un solo mundo por ahora.
fn aqui(d: &LevelDimension) -> bool { matches!(d, LevelDimension::Overworld) }

// ---- Conectar los bloques con Horizon ----

/// Conecta lo que traen los mods. Hay que llamarla desde `Hooks::register`, antes de que arranque Java.
/// La lista dice qué hay, una cosa por línea: "bloque|id", "objeto|id", "particula|id" y
/// "entidad|tipo|bloque,bloque...". Sale de contenido.json.
pub fn registrar(r: &mut dyn Registrar, lista: &str) {
    { let k = r.item_key(toques::MENSAJERO); r.item_part(k, toques::LineaDibujada); }
    let (mut b, mut o, mut particulas, mut proyectiles, mut con_turno) = (Vec::new(), Vec::new(), Vec::new(), HashSet::new(), Vec::new());
    // Al conectar una entidad de bloque, sus bloques quedan conectados también. Horizon no admite hacerlo dos veces.
    let con_entidad: HashSet<&str> = lista.lines().filter_map(|l| l.trim().strip_prefix("entidad|")?.split_once('|')).flat_map(|(_, b)| b.split(',')).collect();
    for linea in lista.lines() {
        let mut p = linea.trim().split('|');
        match (p.next(), p.next(), p.next()) {
            (Some("bloque"), Some(id), _) => { let k = r.block_key(id); if !con_entidad.contains(id) { r.block_part(k, Bloque); } b.push((k, id.to_string())); }
            (Some("objeto" | "reemplazo"), Some(id), _) => { let k = r.item_key(id); r.item_part(k, Objeto); o.push((k, id.to_string())); }
            (Some("particula"), Some(id), _) => particulas.push(id.to_string()),
            (Some("entidad"), Some(tipo), Some(suyos)) => {
                let k = r.block_entity_type(tipo).blocks(&suyos.split(',').collect::<Vec<_>>()).build();
                // Al romperlo, lo de adentro lo suelta el código del mod. Si Horizon también lo hiciera, saldría dos veces.
                for b in suyos.split(',') { let b = r.block_key(b); r.block_container_keeps_contents(&b); }
                if let Err(e) = r.block_entity_part(&k, Bloque) { eprintln!("[rush] la entidad de bloque {tipo} queda sin conectar: {e:?}"); }
            }
            (Some("componente" | "cambio" | "pestana" | "oficio" | "criatura" | "momento"), ..) => {} // los usan `component_types`, `modify_default_components`, `edit_creative_mode_tab_contents` y `register_villager_professions`, en lib.rs
            (Some("proyectil"), Some(id), _) => { proyectiles.insert(id.to_string()); }
            (Some("turno"), Some(id), _) => con_turno.push(id),
            // Un bloque de Minecraft que un mod cambió por dentro. Java hace solo esa parte; lo demás sigue en Horizon.
            (Some("siempre"), Some(id), _) => if !con_entidad.contains(id) { let k = r.block_key(id); r.block_part(k, Bloque); b.push((k, id.to_string())); },
            _ => {}
        }
    }
    // A un bloque de Minecraft que un mod ya tocó no hace falta: el suyo también sabe ceder.
    for id in con_turno { if !con_entidad.contains(id) && !b.iter().any(|(_, n)| n == id) { let k = r.block_key(id); r.block_part(k, Cede); } }
    let _ = toques::PROYECTILES.set(proyectiles);
    let _ = PARTICULAS.set(DE_MINECRAFT.split_whitespace().map(|n| format!("minecraft:{n}")).chain(particulas).map(|n| (n.clone(), r.particle_key(&n))).collect());
    let _ = PEDIDOS.set((b, o));
}

type Datos = mod_api::serde_json::Map<String, mod_api::serde_json::Value>;

/// Deja un objeto de Minecraft como lo dejó el mod. Lo que el mod le quitó viene como null.
pub fn cambiar_objeto(lista: &str, cual: &str, datos: &mut Datos) {
    static CAMBIOS: OnceLock<HashMap<String, Datos>> = OnceLock::new();
    let todos = CAMBIOS.get_or_init(|| lista.lines().filter_map(|l| {
        let (id, c) = l.strip_prefix("cambio|")?.split_once('|')?;
        Some((id.to_string(), mod_api::serde_json::from_str(c).ok()?))
    }).collect());
    for (k, v) in todos.get(cual).into_iter().flatten() {
        if v.is_null() { datos.remove(k); } else { datos.insert(k.clone(), v.clone()); }
    }
}

/// Pone en una pestaña creativa de Minecraft lo que los mods agregaron ahí, detrás del mismo objeto que en Java.
pub fn pestana(lista: &str, h: &dyn Host, e: &mut mod_api::EditCreativeModeTabContentsEvent<'_>) {
    let cual = e.tab.to_string();
    let uno = |id: &str| Identifier::parse(id).ok().and_then(|i| h.item_key(&i)).and_then(|k| ItemStack::new(k, 1));
    for (id, detras) in lista.lines().filter_map(|l| l.strip_prefix("pestana|")?.strip_prefix(&*cual)?.strip_prefix('|')?.split_once('|')) {
        let Some(stack) = uno(id) else { continue };
        if let Some(anchor) = uno(detras) { e.edits.push(mod_api::CreativeTabEdit::InsertAfter { anchor, stack: stack.clone() }); }
        e.edits.push(mod_api::CreativeTabEdit::Append { stack }); // si ya quedó puesto, Horizon no lo repite
    }
}

/// Los oficios de aldeano. Lo que venden son datos del mod, y Horizon los lee solo; aquí se dice dónde trabajan y qué buscan.
pub fn oficios(lista: &str, e: &mut mod_api::RegisterVillagerProfessionsEvent<'_>) {
    use mod_api::{PoiKey, ProfessionDefinition, ProfessionKey, ProfessionWorkstation, TradeSetKey};
    let id = |t: &str| if t.is_empty() { None } else { Identifier::parse(t).ok() };
    for l in lista.lines().filter_map(|l| l.strip_prefix("oficio|")) {
        let p: Vec<&str> = l.split('|').collect();
        let &[quien, puestos, conserva, busca, recoge, mira, sonido, ventas] = &p[..] else { continue };
        let Some(key) = id(quien) else { continue };
        let varios = |t: &str| t.split(',').filter_map(id).collect::<Vec<_>>();
        let lugares = |t: &str| varios(t).into_iter().map(PoiKey).collect::<Vec<_>>();
        let puesto = |t: &str| {
            let (lugar, resto) = t.split_once('=')?;
            let (bloque, estado) = resto.trim_end_matches(']').split_once('[')?;
            let properties = estado.split('&').filter_map(|x| x.split_once('=')).map(|(k, v)| (k.to_string(), v.to_string())).collect();
            Some(ProfessionWorkstation { poi: PoiKey(id(lugar)?), block: id(bloque)?, properties })
        };
        e.professions.register(ProfessionDefinition {
            key: ProfessionKey(key),
            workstations: puestos.split(';').filter_map(puesto).collect(),
            held_poi: lugares(conserva),
            acquirable_poi: lugares(busca),
            requested_items: varios(recoge),
            secondary_blocks: varios(mira),
            work_sound: id(sonido),
            trades: ventas.split(',').filter_map(|x| x.split_once('=')).filter_map(|(n, v)| Some((n.parse().ok()?, TradeSetKey(id(v)?)))).collect(),
        });
    }
}

/// Un bloque de Minecraft. Hace lo de siempre, menos cuando le pedimos el paso para programar (ver `programar`).
struct Cede;

#[mod_api::horizon_part]
impl BlockPart for Cede {
    fn tick_block(&self, h: &mut dyn LevelWriteHost, _: &mut TickBlockEvent) -> Flow {
        if CEDER.get() { programar_los_que_esperan(h); Flow::Cancel } else { Flow::Continue }
    }
}

#[derive(Clone, Copy)]
struct Bloque;

#[mod_api::horizon_part]
impl BlockPart for Bloque {
    fn random_tick(&self, h: &mut dyn LevelWriteHost, e: &mut RandomTickEvent) -> Flow {
        if !aqui(&e.dimension) || !le_importa(e.state, TIC_AZAROSO) { return Flow::Continue; }
        hecho(mover(mano_escribe(h), |j, hora, azar| j.largo(M::TicAzaroso, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), l(hora), l(azar)])))
    }

    fn tick_block(&self, h: &mut dyn LevelWriteHost, e: &mut TickBlockEvent) -> Flow {
        // No es un tic de verdad: lo pedimos nosotros para poder programar (ver `programar`).
        if CEDER.get() { programar_los_que_esperan(h); return Flow::Cancel; }
        if !aqui(&e.dimension) || !le_importa(e.state, TIC) { return Flow::Continue; }
        hecho(mover(mano_escribe(h), |j, hora, azar| j.largo(M::Tic, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), l(hora), l(azar)])))
    }

    fn neighbor_changed_v2(&self, h: &mut dyn LevelWriteHost, e: &mut NeighborChangedV2Event) {
        if !aqui(&e.dimension) || !le_importa(e.state, VECINO) { return; }
        let cual = TABLA.get().and_then(|t| t.a_minecraft.get(&e.changed)).and_then(|v| v.iter().copied().find(|&n| n != 0)).unwrap_or(0);
        mover(mano_escribe(h), |j, hora, azar| {
            j.largo(M::Vecino, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), i(cual), z(e.moved), l(hora), l(azar)])
        });
    }

    fn on_place(&self, h: &mut dyn LevelWriteHost, e: &mut OnPlaceEvent) -> Flow {
        if !aqui(&e.dimension) || !le_importa(e.state, AL_PONER) { return Flow::Continue; }
        hecho(mover(mano_escribe(h), |j, hora, azar| {
            j.largo(M::AlPoner, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), i(numero(e.old)), z(e.moved), l(hora), l(azar)])
        }))
    }

    fn update_shape(&self, h: &mut dyn LevelTicksHost, e: &mut UpdateShapeEvent) -> Option<BlockState> {
        if !aqui(&e.dimension) || !le_importa(e.state, FORMA) { return None; }
        let lado = lado(e.direction);
        entrar(mano_programa(h), false, |j, hora| {
            j.entero(M::Forma, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), i(lado), i(numero(e.neighbour)), l(hora)])
        }).and_then(de_numero)
    }

    fn can_survive(&self, h: &dyn LevelHost, e: &mut CanSurviveEvent) -> Option<bool> {
        if !aqui(&e.dimension) || !le_importa(e.state, SOBREVIVE) { return None; }
        entrar(mano_lee(h), false, |j, hora| j.sino(M::Sobrevive, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), l(hora)]))
    }

    fn is_valid_bonemeal_target(&self, h: LevelSide, e: &mut IsValidBonemealTargetEvent) -> Option<bool> {
        if !aqui(&e.dimension) || !le_importa(e.state, HUESOS) { return None; }
        let (LevelSide::Server(h) | LevelSide::Client(h)) = h;
        entrar(mano_lee(h), false, |j, hora| j.sino(M::AceptaHuesos, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), l(hora)]))
    }

    fn is_bonemeal_success(&self, h: &mut dyn LevelRandomHost, e: &mut IsBonemealSuccessEvent) {
        if !aqui(&e.dimension) || !le_importa(e.state, HUESOS) { return; }
        if let Some(r) = mover(mano_azar(h), |j, hora, azar| j.largo(M::EfectoHuesos, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), l(hora), l(azar)])) {
            e.success = r != 0;
        }
    }

    fn perform_bonemeal(&self, h: &mut dyn LevelWriteHost, e: &mut PerformBonemealEvent) {
        if !aqui(&e.dimension) || !le_importa(e.state, HUESOS) { return; }
        mover(mano_escribe(h), |j, hora, azar| j.largo(M::Huesos, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), l(hora), l(azar)]));
    }

    fn state_for_placement(&self, h: &dyn LevelHost, e: &mut StateForPlacementEvent<'_>) -> Option<Option<BlockState>> {
        if !aqui(&e.dimension) || !le_importa(e.state, COLOCAR) { return None; }
        let c = e.context;
        let r = entrar(mano_lee(h), false, |j, hora| {
            j.entero(M::Colocar, &[i(numero(e.state)), i(c.pos.x), i(c.pos.y), i(c.pos.z), i(lado(c.face)), d(c.hit[0]), d(c.hit[1]), d(c.hit[2]), z(c.inside),
                f(c.yaw), f(c.pitch), z(c.sneaking), z(c.replace_clicked), l(hora)])
        })?;
        Some(if r < 0 { None } else { de_numero(r) })
    }

    fn set_placed_by(&self, h: &mut dyn ServerHost, e: &mut SetPlacedByEvent<'_>) {
        if !le_importa(e.state, COLOCADO | ENTIDAD) || !en_la_superficie(h, e.level) { return; }
        let quien = e.placer.and_then(|p| p.uuid(h)).filter(|q| h.player(*q).is_some());
        let item = e.stack.and_then(|s| s.to_nbt(&*h)).and_then(|n| a_bytes(&n));
        let m = mano_todo(h, e.level);
        mover(m, |j, hora, azar| {
            let conocido = match quien { Some(q) => presentar(j, h_de(m), q)?, None => false };
            let item = bytes(j.vm, item.as_deref())?;
            j.largo(M::Colocado, &[i(e.pos[0]), i(e.pos[1]), i(e.pos[2]), i(numero(e.state)), z(conocido), obj(&item), l(hora), l(azar)])
        });
    }

    fn use_item_on(&self, h: &mut dyn ServerHost, e: &mut UseItemOnEvent<'_>) -> Option<InteractionResult> {
        ABRE.set(false);
        if !le_importa(e.state, CON_OBJETO) { return None; }
        usar(h, 0, e.state, e.click)
    }

    fn use_without_item(&self, h: &mut dyn ServerHost, e: &mut UseWithoutItemEvent<'_>) -> Option<InteractionResult> {
        if ABRE.replace(false) || !le_importa(e.state, SIN_OBJETO) { return None; }
        usar(h, 1, e.state, e.click)
    }

    fn has_analog_output(&self, _: &dyn LevelHost, e: &mut HasAnalogOutputEvent) { if le_importa(e.state, COMPARADOR) { e.output = true; } }
    fn analog_output(&self, h: &dyn LevelHost, e: &mut AnalogOutputEvent) { toques::comparador(h, e); }
    fn affect_neighbors_after_removal(&self, _: &dyn LevelHost, e: &mut AffectNeighborsAfterRemovalEvent<'_>) {
        if le_importa(e.state, COMPARADOR) { e.updates.push(NeighbourUpdate::OutputSignal); }
    }
    fn fall_on(&self, h: &mut dyn LevelRandomHost, e: &mut FallOnEvent<'_>) { toques::caer(h, e); }
    fn entity_inside(&self, h: &mut dyn LevelRandomHost, e: &mut EntityInsideEvent<'_>) { toques::dentro(h, e); }
    fn clone_item_stack(&self, h: &dyn Host, e: &mut CloneItemStackEvent<'_>) -> Option<ItemStack> { toques::copiar(h, e) }
    fn fire_odds(&self, _: &dyn LevelHost, e: &mut FireOddsEvent) -> Option<(i32, i32)> { toques::fuego(e) }
    fn block_path_type(&self, _: &dyn Host, e: &mut BlockPathTypeEvent) -> Option<PathType> { toques::por_donde(e) }
    fn smoke_source(&self, _: &dyn LevelHost, e: &mut SmokeSourceEvent) -> Option<bool> { toques::humo(e) }
    fn can_be_connected_to(&self, _: &dyn LevelHost, e: &mut CanBeConnectedToEvent) -> Option<bool> { toques::se_une(e) }

    /// Romperlo lo hace Java de principio a fin, como en ServerPlayerGameMode.destroyBlock: lo que
    /// suelta puede depender de código del mod. "Falso" le dice a Horizon que ya no haga nada más.
    fn on_destroyed_by_player(&self, h: &mut dyn ServerHost, e: &mut OnDestroyedByPlayerEvent<'_>) -> Option<bool> {
        if !le_importa(e.state, ROMPER) { return None; }
        let nivel = h.player(e.player)?.level(&*h)?;
        if !en_la_superficie(h, nivel) { return None; }
        let m = mano_todo(h, nivel);
        let roto = mover(m, |j, hora, azar| {
            if !presentar(j, h_de(m), e.player)? { bail!("no se encontró al jugador"); }
            j.largo(M::Romper, &[i(e.pos[0]), i(e.pos[1]), i(e.pos[2]), i(numero(e.state)), z(e.will_harvest), l(hora), l(azar)])
        })?;
        (roto != 0).then_some(false)
    }
}

#[mod_api::horizon_part]
impl BlockEntityPart for Bloque {
    fn block_entity_ticks(&self, _: &dyn Host, e: &mut BlockEntityTicksEvent<'_>) {
        java();
        if PEDIDOS.get().and_then(|(b, _)| b.iter().find(|(_, id)| id == e.block)).and_then(|(k, _)| BLOQUES.get()?.get(k)).is_some_and(|b| b & ENTIDAD_CON_TIC != 0) { e.ticks = true; }
    }

    fn block_entity_tick(&self, h: &mut dyn ServerHost, e: &mut BlockEntityTickEvent<'_>) {
        *e.reply = BlockEntityTickReply::Unchanged;
        let Some(nivel) = h.level("minecraft:overworld") else { return };
        let Some(s) = nivel.block_state(&*h, e.pos) else { return };
        if !le_importa(s, ENTIDAD_CON_TIC) || !en_la_superficie(h, nivel) { return; }
        let antes = midiendo().then(Instant::now);
        // Durante su turno, Horizon la saca del mundo. Lo que Java lea y escriba de ella pasa por aquí.
        if !e.entity.items.is_empty() { CON_CASILLAS.with(|c| c.borrow_mut().insert(s.block())); }
        let datos = completa(h, e.entity.data_view());
        EN_TIC.set(Some(EnTic { pos: e.pos, datos, nuevos: None, numeros: None }));
        mover(mano_todo(h, nivel), |j, hora, azar| j.largo(M::TicEntidad, &[i(e.pos[0]), i(e.pos[1]), i(e.pos[2]), i(numero(s)), l(hora), l(azar)]));
        let (nuevos, numeros) = EN_TIC.take().map_or((None, None), |t| (t.nuevos, t.numeros));
        // Lo de casi siempre: avanzó la flecha y nada más.
        if let Some(n) = numeros && n != *e.entity.data { e.entity.data = n; *e.reply = BlockEntityTickReply::Changed; }
        if let Some(mut c) = nuevos {
            let numeros = c.remove(&NUMEROS.into());
            // Lo que está encima cambió: los clientes lo ven desde el tic que viene, igual que en Minecraft.
            if c.remove(&AVISAR.into()).is_some() { h.block_entity_sync(e.pos); }
            if let Some(Tag::IntArray(n)) = numeros && *n != *e.entity.data { e.entity.data = n.to_vec(); }
            if !e.entity.items.is_empty() {
                let mut items = vec![None; e.entity.items.len()];
                for (n, s) in lista_de_items(h, c.remove(&"Items".into()).as_ref()) { if let Some(x) = items.get_mut(n) { *x = Some(s); } }
                if items != e.entity.items { e.entity.items = items; }
            }
            if c != e.entity.nbt { e.entity.nbt = c; }
            *e.reply = BlockEntityTickReply::Changed;
            let queda = completa(h, e.entity.data_view());
            SABIDAS.with(|s| s.borrow_mut().insert(e.pos, queda));
        }
        if let Some(antes) = antes {
            CUENTA[2].fetch_add(1, Ordering::Relaxed);
            CUENTA[3].fetch_add(antes.elapsed().as_nanos() as u64, Ordering::Relaxed);
        }
    }

    /// Lo que ve el cliente, para dibujar por ejemplo lo que hay sobre la tabla de cortar.
    fn block_entity_update_tag(&self, e: &mut BlockEntityUpdateTagEvent<'_>) -> Option<Compound> { Some(e.entity.data_view().nbt().clone()) }

    /// Todos los de los mods; en `vista::tic` se descartan los que no hacen nada.
    fn block_entity_client_ticks(&self, _: &dyn ClientHost, e: &mut BlockEntityClientTicksEvent<'_>) { e.ticks = true; }
    fn block_entity_client_tick(&self, h: &mut dyn ClientHost, e: &mut BlockEntityClientTickEvent<'_>) { crate::vista::tic(h, e); }
    fn block_entity_submit(&self, h: &dyn ClientHost, e: &mut BlockEntitySubmitEvent<'_>) { crate::vista::dibujar(h, e); }
    /// Lo que está encima puede sobresalir. Sin esto desaparecería al salirse el bloque de la pantalla.
    fn block_entity_render_bounding_box(&self, _: &dyn ClientHost, e: &mut BlockEntityRenderBoundingBoxEvent<'_>) { *e.bounds = [-1.0, -1.0, -1.0, 2.0, 2.0, 2.0]; }

    fn pre_remove_side_effects(&self, h: &mut dyn LevelRandomHost, e: &mut PreRemoveSideEffectsEvent<'_>) {
        if !le_importa(e.state, ENTIDAD) { return; }
        // Mientras la quita, Horizon ya no la muestra en el mundo: lo que tenía dentro viene en el aviso.
        let pos = [e.pos.x, e.pos.y, e.pos.z];
        let mut datos = e.entity.data_view().nbt().clone();
        // Este anfitrión no sabe pasar objetos a NBT: valen las casillas que se vieron por última vez.
        // Si Java nunca la vio, las suelta Horizon.
        match SABIDAS.with(|s| s.borrow().get(&pos).cloned()) {
            Some(c) => { if let Some(items) = c.get(&"Items".into()) { datos.insert("Items".into(), items.clone()); } }
            None if e.entity.items.iter().any(Option::is_some) => { e.drops.extend(e.entity.items.iter().flatten().cloned()); return; }
            None => {}
        }
        let otra = EN_TIC.replace(Some(EnTic { pos, datos, nuevos: None, numeros: None }));
        mover(mano_azar(h), |j, hora, azar| j.largo(M::AntesDeQuitar, &[i(pos[0]), i(pos[1]), i(pos[2]), i(numero(e.state)), l(hora), l(azar)]));
        EN_TIC.set(otra);
    }
}

#[derive(Clone, Copy)]
struct Objeto;

#[mod_api::horizon_part]
impl ItemPart for Objeto {
    fn use_on(&self, h: HostSide, e: &mut UseOnEvent<'_>) -> Option<InteractionResult> {
        if !objeto_importa(e.stack, 1) { return None; }
        let h = match h { HostSide::Server(h) => h, HostSide::Client(h) => return predecir(h, 2, e.hand, Some(e.stack), e.pos, e.hit).and_then(resultado) };
        usar_objeto(h, 2, e.player, e.hand, e.pos, e.face, e.hit)
    }

    fn use_item(&self, h: HostSide, e: &mut UseItemEvent<'_>) -> Option<InteractionResult> {
        if !objeto_importa(e.stack, 2) { return None; }
        let nada = BlockHit::new([0.0; 3], [0, 1, 0], false);
        let h = match h { HostSide::Server(h) => h, HostSide::Client(h) => return match predecir(h, 3, e.hand, Some(e.stack), [0; 3], nada)? {
            EMPEZAR => toques::empezar_en_cliente(&*h, e.stack),
            r => resultado(r),
        } };
        usar_objeto(h, 3, e.player, e.hand, [0; 3], [0, 1, 0], nada)
    }

    fn use_duration(&self, h: &dyn Host, e: &mut UseDurationEvent<'_>) { toques::duracion(h, e); }
    fn on_use_tick(&self, h: HostSide, e: &mut OnUseTickEvent<'_>) { toques::uso_tic(h, e); }
    fn release_using(&self, h: HostSide, e: &mut ReleaseUsingEvent<'_>) { toques::soltar_uso(h, e); }
    fn item_bar(&self, h: &dyn ClientHost, e: &mut ItemBarEvent<'_>) { toques::barra(h, e); }
    fn tooltip(&self, h: &dyn ClientHost, e: &mut TooltipEvent<'_>) { toques::globo(h, e); }
    fn tooltip_component(&self, h: &dyn ClientHost, e: &mut TooltipComponentEvent<'_>) -> Option<[f32; 2]> { toques::tamano_del_dibujo(h, e.stack) }
    fn tooltip_component_draw(&self, h: &dyn ClientHost, e: &mut TooltipComponentDrawEvent<'_>) { toques::dibujar_en_globo(h, e); }
    fn item_interact_mob(&self, h: HostSide, e: &mut ItemInteractMobEvent<'_>) -> Option<InteractionResult> { toques::clic_en_criatura(h, 1, e.hand, e.entity, Some(e.stack)) }
    fn hurt_enemy(&self, h: &mut dyn ServerHost, e: &mut HurtEnemyEvent<'_>) { toques::pegar(h, e); }
}

fn objeto_importa(s: &ItemStack, bit: u32) -> bool {
    java();
    OBJETOS.get().and_then(|o| o.get(&s.item())).is_some_and(|b| b & bit != 0)
}

/// Lo que llama `Hooks::use_item_on_block`. Solo importa en el cliente, que tiene que saber ya si el bloque aceptó
/// el clic: si no, prueba con la otra mano. En el servidor contestan las partes de arriba.
pub fn al_usar(h: HostSide, e: &mut UseItemOnBlockEvent<'_>) -> Flow {
    if matches!(e.phase, UsePhase::ItemAfterBlock) { return toques::cualquier_objeto(h, e); }
    let HostSide::Client(h) = h else { return Flow::Continue };
    let c = e.click;
    if !matches!(e.phase, UsePhase::Block) || !aqui(&c.dimension) || JAVA.get().is_none_or(Option::is_none) { return Flow::Continue; }
    let Some(s) = h.client_session().client_level().and_then(|l| l.block_state(&*h, c.pos)) else { return Flow::Continue };
    let mut r = if le_importa(s, CON_OBJETO) { predecir(h, 0, c.hand, c.stack, c.pos, c.hit) } else if le_importa(s, SIN_OBJETO) { Some(5) } else { None };
    if r == Some(5) && c.hand == Hand::Main && le_importa(s, SIN_OBJETO) { r = predecir(h, 1, c.hand, c.stack, c.pos, c.hit); }
    let Some(r) = r.and_then(resultado) else { return Flow::Continue };
    *e.cancellation_result = r;
    Flow::Cancel
}

/// Lo que llama `Hooks::living_entity_use_item_finish`: lo que agrega un objeto del mod al terminar de comerlo.
pub fn al_terminar(h: HostSide, e: &mut LivingEntityUseItemFinishEvent<'_>) {
    let HostSide::Server(h) = h else { return };
    if e.entity.is_some() || !(objeto_importa(e.stack, 4) || termina_en_java(&*h, e.stack)) { return; }
    let Some((m, quien)) = el_que_actua(h) else { return };
    let Some(item) = e.stack.to_nbt(&*h_de(m)).and_then(|n| a_bytes(&n)) else { return };
    QUEDA.set(None);
    let r = mover(m, |j, hora, azar| {
        if !presentar(j, h_de(m), quien)? { bail!("no se encontró al jugador"); }
        j.largo(M::Terminar, &[obj(&bytes(j.vm, Some(&item))?), z(e.hand == Hand::Off), l(hora), l(azar)])
    });
    if let (Some(_), Some(queda)) = (r, QUEDA.take()) { *e.result = queda; }
}

/// Los objetos de Minecraft no están en `OBJETOS`. Un mod puede cambiar en la pila lo que pasa al terminar
/// de usar cualquiera: a Java se le pregunta una vez por cada uno.
fn termina_en_java(h: &dyn Host, s: &ItemStack) -> bool {
    static YA: std::sync::Mutex<Option<HashMap<ItemKey, bool>>> = std::sync::Mutex::new(None);
    let Some(j) = JAVA.get().and_then(Option::as_ref) else { return false };
    *YA.lock().unwrap().get_or_insert_default().entry(s.item()).or_insert_with(|| {
        let id = jvm::entrar(j.vm).and_then(|env| Ok(env.new_string(s.item().id(h).to_string())?));
        id.and_then(|t| j.entero(M::GanchosObjeto, &[obj(&t)])).is_ok_and(|b| b & 4 != 0)
    })
}

/// Lo que llama `Hooks::consume_effect`: los efectos de comer que inventó un mod.
pub fn al_comer(h: &mut dyn ServerHost, e: &mut ConsumeEffectEvent<'_>) {
    if e.kind.starts_with("minecraft:") || java().is_none() { return; }
    let Some((m, quien)) = el_que_actua(h) else { return };
    let Tag::Compound(datos) = e.data else { return };
    let mut datos = datos.clone();
    datos.insert("type".into(), Tag::String(e.kind.into()));
    let Some(datos) = a_bytes(&datos) else { return };
    mover(m, |j, hora, azar| {
        if !presentar(j, h_de(m), quien)? { bail!("no se encontró al jugador"); }
        j.largo(M::AlComer, &[obj(&bytes(j.vm, Some(&datos))?), l(hora), l(azar)])
    });
}

fn el_que_actua(h: &mut dyn ServerHost) -> Option<(Mano, u128)> {
    let p = h.acting_player()?;
    let nivel = p.level(&*h)?;
    en_la_superficie(h, nivel).then(|| (mano_todo(h, nivel), p.uuid()))
}

/// Pregunta en Java qué contestaría el mod, con lo que el cliente sabe del mundo. No cambia nada.
fn predecir(h: &mut dyn ClientHost, que: i32, mano: Hand, item: Option<&ItemStack>, pos: [i32; 3], hit: BlockHit) -> Option<i32> {
    let (j, _) = (JAVA.get()?.as_ref()?, TABLA.get()?);
    let h: &dyn ClientHost = h;
    let r = (|| -> Result<i32> {
        let nivel = h.client_session().client_level().context("no hay mundo")?;
        let p = h.local_player().context("no hay jugador")?;
        let (e, vivo) = (p.entity(), h.living(p.entity()));
        // Al usar un objeto en el aire, lo que importa es lo que hay alrededor del jugador.
        let pos = if que == 3 || que == 5 { e.position(h).unwrap_or_default().map(|v| v.floor() as i32) } else { pos };
        let cubo = crate::vista::vecinos(h, nivel, pos);
        let a_nbt = |s: &ItemStack| s.to_nbt(h).and_then(|t| a_bytes(&t));
        let guarda = h.block_entity(nivel, pos).and_then(|b| b.data(h)).and_then(|c| a_bytes(&c));
        let otro = vivo.and_then(|v| v.hand_item(h, if mano == Hand::Off { Hand::Main } else { Hand::Off }));
        let (donde, giro) = (e.position(h).unwrap_or_default(), e.rotation(h).unwrap_or_default());
        let mut env = jvm::entrar(j.vm)?;
        env.push_local_frame(16)?;
        let r = (|| -> Result<i32> {
            let numeros = env.new_int_array(cubo.len() as i32)?;
            env.set_int_array_region(&numeros, 0, &cubo)?;
            let modo = env.new_string(modo(p.game_mode(h)))?;
            let args = [i(que), i(pos[0]), i(pos[1]), i(pos[2]), obj(&numeros), obj(&bytes(j.vm, guarda.as_deref())?), obj(&bytes(j.vm, item.and_then(a_nbt).as_deref())?),
                obj(&bytes(j.vm, otro.as_ref().and_then(a_nbt).as_deref())?), i(lado_de(hit.face)), d(hit.point[0]), d(hit.point[1]), d(hit.point[2]), z(hit.inside), z(mano == Hand::Off),
                d(donde[0]), d(donde[1]), d(donde[2]), f(giro[0]), f(giro[1]), z(e.is_shift_key_down(h).unwrap_or(false)), obj(&modo), i(p.food(h).map_or(20, |c| c.level))];
            let r = mirando(h, || unsafe { env.call_static_method_unchecked(<&JClass>::from(j.prediccion.0.as_obj()), j.prediccion.1, ReturnType::Primitive(Primitive::Int), &args) });
            Ok(jvm::revisar(&mut env, r)?.i()?)
        })();
        unsafe { env.pop_local_frame(&JObject::null())? };
        r
    })();
    r.map_err(|e| queja(&e.context("al adivinar un clic"))).ok()
}

/// Lo que llama `Hooks::level_tick_post`: lo que quedó pendiente porque en su momento no se podía.
pub fn fin_del_tick(h: &mut dyn ServerHost, nivel: LevelRef) {
    if JAVA.get().is_none_or(Option::is_none) || !en_la_superficie(h, nivel) { return; }
    let m = mano_todo(h, nivel);
    // La primera vez, esto también empareja los bloques y prepara el mundo del cliente, antes de que alguien haga clic.
    toques::fin_del_tick(h_de(m), nivel);
    if entrar(m, true, |j, _| j.sino(M::Pendiente, &[])) == Some(true) { mover(m, |j, hora, azar| j.largo(M::Vaciar, &[l(hora), l(azar)])); }
    medir();
}

/// Cuántas veces se llamó a cada método de Java, y cuánto tardó. Solo si se está midiendo.
static VECES: [AtomicU64; METODOS.len()] = [const { AtomicU64::new(0) }; METODOS.len()];
static TARDA: [AtomicU64; METODOS.len()] = [const { AtomicU64::new(0) }; METODOS.len()];
pub fn midiendo() -> bool {
    static SI: OnceLock<bool> = OnceLock::new();
    *SI.get_or_init(|| std::env::var_os("RUSH_MEDIR_BLOQUES").is_some())
}

/// Cuánto cuesta, cada diez segundos de juego, si se pide con RUSH_MEDIR_BLOQUES. Al final, los ocho métodos que más tardan.
fn medir() {
    static TICKS: AtomicU64 = AtomicU64::new(0);
    if !midiendo() { return; }
    let t = TICKS.fetch_add(1, Ordering::Relaxed) + 1;
    if t % 200 != 0 { return; }
    let [n, ns, en, ens] = [0, 1, 2, 3].map(|k| CUENTA[k].swap(0, Ordering::Relaxed) as f64);
    eprintln!("[rush] bloques de mods, por tick: {:.2} entradas a Java, {:.1} µs; de ellas {:.2} entidades de bloque ({:.1} µs cada una); {} cambiadas por Horizon",
        n / 200.0, ns / 200e3, en / 200.0, ens / 1e3 / en.max(1.0), REHECHAS.swap(0, Ordering::Relaxed));
    let mut m: Vec<_> = METODOS.iter().zip(VECES.iter().zip(&TARDA)).map(|((n, _), (v, t))| (t.swap(0, Ordering::Relaxed) as f64, v.swap(0, Ordering::Relaxed) as f64, n)).collect();
    m.sort_by(|a, b| b.0.total_cmp(&a.0));
    let partes: Vec<_> = m.iter().take(8).filter(|m| m.1 > 0.0).map(|(t, v, n)| format!("{n} {:.2} veces, {:.1} µs cada una", v / 200.0, t / 1e3 / v)).collect();
    eprintln!("[rush]   por tick: {}", partes.join(" · "));
}

fn hecho(r: Option<i32>) -> Flow { if r.is_some() { Flow::Cancel } else { Flow::Continue } }

fn en_la_superficie(h: &dyn ServerHost, n: LevelRef) -> bool { h.level("minecraft:overworld") == Some(n) }

/// El orden de `Direction.get3DDataValue`.
fn lado(d: Direction) -> i32 {
    match d { Direction::Down => 0, Direction::Up => 1, Direction::North => 2, Direction::South => 3, Direction::West => 4, Direction::East => 5 }
}
fn lado_de(c: [i32; 3]) -> i32 {
    match c { [0, -1, 0] => 0, [0, 0, -1] => 2, [0, 0, 1] => 3, [-1, 0, 0] => 4, [1, 0, 0] => 5, _ => 1 }
}

// ---- El jugador que usa algo ----

thread_local! {
    /// Lo que Java ya sabe de cada mochila. Solo se le cuentan las casillas distintas.
    static MOCHILAS: RefCell<HashMap<u128, Vec<Option<ItemStack>>>> = RefCell::new(HashMap::new());
    static QUIEN: Cell<u128> = const { Cell::new(0) };
    static ABRE: Cell<bool> = const { Cell::new(false) };
    /// Quién tiene abierta la pantalla de un bloque de Java.
    static MIRAN: RefCell<HashSet<u128>> = RefCell::new(HashSet::new());
    /// Lo que Java dejó en la mano al terminar de comer.
    static QUEDA: RefCell<Option<Option<ItemStack>>> = const { RefCell::new(None) };
}
const CASILLAS: usize = 41;

fn h_de(m: Mano) -> &'static mut dyn ServerHost {
    match m { Mano::Todo(h, _) => unsafe { &mut *h }, _ => unreachable!("solo se presenta a un jugador con todos los permisos") }
}

fn modo(m: Option<GameMode>) -> &'static str {
    match m { Some(GameMode::Creative) => "creative", Some(GameMode::Adventure) => "adventure", Some(GameMode::Spectator) => "spectator", _ => "survival" }
}

/// Le cuenta a Java dónde está, cómo está y qué lleva. Falso si ya no está.
fn presentar(j: &Java, h: &dyn ServerHost, quien: u128) -> Result<bool> {
    let Some(p) = h.player(quien) else { return Ok(false) };
    let e = p.entity();
    let vivo = h.living(e);
    let (donde, giro) = (e.position(h).unwrap_or_default(), e.rotation(h).unwrap_or_default());
    let comida = p.food(h).context("el jugador no tiene hambre")?;
    let env = jvm::entrar(j.vm)?;
    let modo = env.new_string(modo(p.game_mode(h)))?;
    j.nada(M::Jugador, &[l((quien >> 64) as i64), l(quien as i64), d(donde[0]), d(donde[1]), d(donde[2]), f(giro[0]), f(giro[1]),
        z(e.is_shift_key_down(h).unwrap_or(false)), obj(&modo), i(p.selected_slot(h).unwrap_or(0) as i32),
        i(comida.level), f(comida.saturation), f(comida.exhaustion), f(vivo.and_then(|v| v.health(h)).unwrap_or(20.0)), i(p.permission_level(h).unwrap_or(0) as i32)])?;
    QUIEN.set(quien);
    if let Some(x) = p.experience(h) { j.nada(M::Experiencia, &[i(x.level), f(x.progress), i(x.total)])?; }
    for c in p.item_cooldowns(h).unwrap_or_default() {
        let grupo = env.new_string(&c.group)?;
        j.nada(M::Espera, &[obj(&grupo), i(c.ticks_left)])?;
        env.delete_local_ref(grupo)?;
    }
    for e in vivo.and_then(|v| v.effects(h)).unwrap_or_default() {
        let id = env.new_string(e.id.id(h))?;
        j.nada(M::Efecto, &[obj(&id), i(e.duration), i(e.amplifier), z(e.ambient), z(e.visible), z(e.show_icon)])?;
        env.delete_local_ref(id)?;
    }
    let mut ahora = vec![None; CASILLAS];
    for (n, s) in p.inventory_slots(h).unwrap_or_default() { if let Some(c) = ahora.get_mut(n as usize) { *c = Some(s); } }
    MOCHILAS.with(|m| -> Result<()> {
        let mut m = m.borrow_mut();
        let sabe = m.entry(quien).or_insert_with(|| vec![None; CASILLAS]);
        for (n, s) in ahora.into_iter().enumerate() {
            if sabe[n] == s { continue; }
            let datos = s.as_ref().and_then(|s| s.to_nbt(h)).and_then(|t| a_bytes(&t));
            let datos = bytes(j.vm, datos.as_deref())?;
            j.nada(M::Casilla, &[i(n as i32), obj(&datos)])?;
            env.delete_local_ref(datos)?;
            sabe[n] = s;
        }
        Ok(())
    })?;
    Ok(true)
}

fn usar(h: &mut dyn ServerHost, que: i32, s: BlockState, c: &BlockClick) -> Option<InteractionResult> {
    if !aqui(&c.dimension) { return None; }
    usar_(h, que, numero_o_tabla(s), c.player, c.hand, c.pos, c.hit.face, c.hit)
}

fn usar_objeto(h: &mut dyn ServerHost, que: i32, quien: u128, mano: Hand, pos: [i32; 3], cara: [i32; 3], hit: BlockHit) -> Option<InteractionResult> {
    usar_(h, que, None, quien, mano, pos, cara, hit)
}
fn numero_o_tabla(s: BlockState) -> Option<BlockState> { Some(s) }

fn usar_(h: &mut dyn ServerHost, que: i32, s: Option<BlockState>, quien: u128, mano: Hand, pos: [i32; 3], cara: [i32; 3], hit: BlockHit) -> Option<InteractionResult> {
    let nivel = h.player(quien)?.level(&*h)?;
    if !en_la_superficie(h, nivel) { return None; }
    let m = mano_todo(h, nivel);
    let r = mover(m, |j, hora, azar| {
        if !presentar(j, h_de(m), quien)? { bail!("no se encontró al jugador"); }
        j.largo(M::Usar, &[i(que), i(pos[0]), i(pos[1]), i(pos[2]), i(s.map_or(0, numero)), i(lado_de(cara)), d(hit.point[0]), d(hit.point[1]), d(hit.point[2]),
            z(hit.inside), z(mano == Hand::Off), l(hora), l(azar)])
    })?;
    // La pantalla la abre Horizon al terminar esta pregunta. Si después vuelve a preguntar por el mismo clic, no hay que repetirlo.
    if r == EMPEZAR { return toques::empezar(h_de(m), quien, mano); }
    if r == EDITAR { ABRE.set(que == 0); return None; }
    if r == ABRIR { ABRE.set(que == 0); MIRAN.with(|m| m.borrow_mut().insert(quien)); return None; }
    resultado(r)
}

/// Alguien cerró una pantalla. El mod lo sabe para, por ejemplo, cerrar la puerta de un armario.
pub fn al_cerrar(h: &mut dyn ServerHost, e: &mut PlayerContainerCloseEvent<'_>) {
    if !MIRAN.with(|m| m.borrow_mut().remove(&e.player)) { return; }
    let (Some(p), Some(nivel)) = (e.pos, h.player(e.player).and_then(|j| j.level(&*h))) else { return };
    if !en_la_superficie(h, nivel) { return; }
    let m = mano_todo(h, nivel);
    mover(m, |j, hora, azar| {
        if !presentar(j, h_de(m), e.player)? { bail!("no se encontró al jugador que cerró la pantalla"); }
        j.largo(M::Cerrar, &[i(p[0]), i(p[1]), i(p[2]), l(hora), l(azar)])
    });
}

fn resultado(r: i32) -> Option<InteractionResult> {
    Some(match r {
        1 => InteractionResult::Success,
        2 => InteractionResult::SuccessServer,
        3 => InteractionResult::Consume,
        4 => InteractionResult::Fail,
        5 => InteractionResult::TryWithEmptyHand,
        _ => InteractionResult::Pass,
    })
}

// ---- Los datos, en el formato NBT de red ----

pub fn a_bytes(c: &Compound) -> Option<Vec<u8>> { Tag::from(c).to_network_bytes().ok() }
pub fn de_bytes(b: &[u8]) -> Option<Compound> {
    match Tag::from_network_bytes(b, None).ok()?.0 { Tag::Compound(c) => Some(c), _ => None }
}

pub fn bytes(vm: &'static JavaVM, b: Option<&[u8]>) -> Result<JObject<'static>> {
    let env = jvm::entrar(vm)?;
    let o = match b { Some(b) => env.byte_array_from_slice(b)?.into_raw(), None => std::ptr::null_mut() };
    Ok(unsafe { JObject::from_raw(o) })
}

// Las mismas claves de Entidades.java.
const CASILLAS_DEL_MENU: &str = "rush:casillas";
const NUMEROS: &str = "rush:numeros";
const SOLO_CASILLAS: &str = "rush:solo_casillas";
const AVISAR: &str = "rush:avisar";

/// Los datos de una entidad de bloque, con sus objetos: Horizon los aparta en `items`.
fn completa(h: &dyn Host, v: BlockEntityDataView) -> Compound {
    let mut c = v.nbt().clone();
    let items: Vec<Tag> = (0..v.item_slots()).filter_map(|n| {
        let mut t = v.item_slot(n)?.to_nbt(h)?;
        t.insert("Slot".into(), Tag::Byte(n as i8));
        Some(Tag::Compound(t))
    }).collect();
    if !items.is_empty() { c.insert("Items".into(), Tag::List(items)); }
    c
}

fn lista_de_items(h: &dyn Host, l: Option<&Tag>) -> Vec<(usize, ItemStack)> {
    let Some(Tag::List(l)) = l else { return Vec::new() };
    l.iter().filter_map(|t| {
        let Tag::Compound(t) = t else { return None };
        let n = match t.get(&"Slot".into()) { Some(Tag::Byte(n)) => *n as u8 as usize, _ => 0 };
        let mut t = t.clone();
        t.remove(&"Slot".into());
        Some((n, ItemStack::from_nbt(h, &t)?))
    }).collect()
}

/// Lo que Horizon tiene guardado en ese lugar.
fn guardado(m: Mano, p: [i32; 3]) -> Compound {
    let en_tic = EN_TIC.with(|t| t.borrow().as_ref().filter(|t| t.pos == p).map(|t| t.nuevos.clone().unwrap_or_else(|| t.datos.clone())));
    en_tic.or_else(|| match (m, m.nivel()) {
        (_, Some(n)) => n.block_entity_data_at(p),
        (Mano::Todo(h, l), _) => { let h = unsafe { &*h }; h.block_entity(l, p)?.data(h) }
        _ => None,
    }).unwrap_or_default()
}

thread_local! {
    /// Lo último que Java y Horizon saben los dos de cada entidad de bloque.
    static SABIDAS: RefCell<HashMap<[i32; 3], Compound>> = RefCell::new(HashMap::new());
    /// Los bloques a los que Horizon les lleva las casillas. En ellos, si no hay lista de objetos es que están vacías.
    static CON_CASILLAS: RefCell<HashSet<BlockKey>> = RefCell::new(HashSet::new());
}

// ---- Lo que hace Java (horizon.juego.Salidas) ----

/// El bloque de ese lugar, con el número de Minecraft. `None` si no se está corriendo ningún bloque.
pub fn leer(x: i32, y: i32, z: i32) -> Option<i32> { Some(mano()?.estado([x, y, z]).map_or(0, numero)) }

macro_rules! atiende { () => { match mano() { Some(m) => m, None => return Default::default() } }; }

extern "system" fn poner(_: JNIEnv, _: JClass, x: jint, y: jint, z: jint, estado: jint, banderas: jint, azar: jlong) -> jlong {
    let m = atiende!();
    let Some(s) = de_numero(estado) else { return azar };
    m.poner_azar(azar);
    let b = a_banderas(banderas);
    let cambio = unsafe {
        match m {
            Mano::Todo(h, l) => l.set_block(&mut *h, [x, y, z], s, b).unwrap_or(false),
            Mano::Escribe(h) => (*h).set_block([x, y, z], s, b),
            _ => false,
        }
    };
    let azar = match m.azar() { -1 => azar, a => a };
    (cambio as i64) << 48 | azar
}

fn a_banderas(n: i32) -> BlockUpdateFlags {
    use BlockUpdateFlags as B;
    [B::NEIGHBORS, B::CLIENTS, B::INVISIBLE, B::KNOWN_SHAPE, B::SUPPRESS_DROPS, B::MOVE_BY_PISTON, B::SKIP_SHAPE_UPDATE_ON_WIRE, B::SKIP_BLOCK_ENTITY_SIDE_EFFECTS, B::SKIP_ON_PLACE]
        .into_iter().filter(|b| n & b.bits() != 0).fold(B::NONE, |a, b| a | b)
}

extern "system" fn luz(_: JNIEnv, _: JClass, cual: jint, x: jint, y: jint, z: jint, menos: jint) -> jint {
    let (m, p) = (atiende!(), [x, y, z]);
    if let Some(n) = m.nivel() {
        return match cual {
            0 => n.brightness(LightLayer::Block, p),
            1 => n.brightness(LightLayer::Sky, p),
            2 => n.raw_brightness(p, menos),
            3 => n.can_see_sky(p).unwrap_or(false) as i32,
            _ => n.is_raining_at(p) as i32,
        };
    }
    let (h, l): (&dyn Host, _) = match m { Mano::Todo(h, l) => (unsafe { &*h }, l), Mano::Mira(h, l) => (unsafe { &*h }, l), _ => return 0 };
    let capa = |c| l.brightness(h, c, p).unwrap_or(0);
    match cual {
        0 => capa(LightLayer::Block),
        1 => capa(LightLayer::Sky),
        2 => capa(LightLayer::Block).max(capa(LightLayer::Sky) - menos),
        3 => l.can_see_sky(h, p).unwrap_or(false) as i32,
        _ => l.is_raining_at(h, p).unwrap_or(false) as i32,
    }
}

/// Con todos los permisos se puede todo menos esto. Horizon solo deja programar dentro del tic de un
/// bloque, así que se le pide que haga uno en ese lugar, y ahí adentro se programa.
extern "system" fn programar(mut env: JNIEnv, _: JClass, x: jint, y: jint, z: jint, estado: jint, liquido: JString, demora: jint) -> jboolean {
    let m = atiende!();
    let liquido = texto(&mut env, &liquido);
    let Some(s) = de_numero(estado) else { return 0 };
    let t = Tic { pos: [x, y, z], bloque: s.block(), liquido, demora };
    match m {
        Mano::Programa(h) => programar_uno(unsafe { &mut *h }, &t) as u8,
        Mano::Escribe(h) => programar_uno(unsafe { &mut *h }, &t) as u8,
        Mano::Todo(h, l) => {
            let (p, este, cual) = (t.pos, t.liquido.is_empty().then_some(t.bloque), if t.liquido.is_empty() { t.bloque.id(unsafe { &*h }).to_string() } else { t.liquido.clone() });
            TICS.with(|v| v.borrow_mut().push(t));
            CEDER.set(true);
            l.block_tick(unsafe { &mut *h }, p);
            CEDER.set(false);
            // Si lo que hay en ese lugar no tiene turnos, o no está cargado, el tic no llegó a nosotros.
            let quedaron = TICS.with(|v| std::mem::take(&mut *v.borrow_mut()).len());
            // Y si ahí ya hay otra cosa, en Minecraft ese tic llega y no hace nada.
            let otra = este.is_some_and(|b| l.block_state(unsafe { &*h }, p).is_some_and(|s| s.block() != b));
            if quedaron > 0 && !otra { queja(&anyhow::anyhow!("no se pudo programar un tic para {cual} en {p:?}: lo que hay ahí no tiene turnos")); }
            (quedaron == 0) as u8
        }
        _ => 0,
    }
}

fn programar_uno(h: &mut dyn LevelTicksHost, t: &Tic) -> bool {
    if t.liquido.is_empty() { h.schedule_block_tick(t.pos, t.bloque, t.demora) } else { h.schedule_fluid_tick(t.pos, &t.liquido, t.demora) }
}
fn programar_los_que_esperan(h: &mut dyn LevelWriteHost) {
    for t in TICS.with(|v| std::mem::take(&mut *v.borrow_mut())) { programar_uno(h, &t); }
}

extern "system" fn avisar_vecinos(_: JNIEnv, _: JClass, x: jint, y: jint, z: jint, estado: jint) {
    let (m, Some(s)) = (atiende!(), de_numero(estado)) else { return };
    unsafe {
        match m {
            Mano::Todo(h, l) => { let _ = l.update_neighbors(&mut *h, [x, y, z], s, NeighbourUpdate::Neighbours); }
            Mano::Escribe(h) => { (*h).update_neighbors([x, y, z], s, NeighbourUpdate::Neighbours); }
            _ => {}
        }
    }
}

pub const FUENTES: [SoundSource; 10] = [SoundSource::Master, SoundSource::Music, SoundSource::Records, SoundSource::Weather, SoundSource::Blocks,
    SoundSource::Hostile, SoundSource::Neutral, SoundSource::Players, SoundSource::Ambient, SoundSource::Voice];

extern "system" fn sonar(mut env: JNIEnv, _: JClass, cual: JString, categoria: jint, x: jdouble, y: jdouble, z: jdouble, volumen: jfloat, tono: jfloat) {
    let m = atiende!();
    let cual = texto(&mut env, &cual);
    let de = FUENTES.get(categoria as usize).copied().unwrap_or(SoundSource::Blocks);
    unsafe {
        match m {
            Mano::Todo(h, l) => { l.play_sound(&mut *h, &cual, [x, y, z], de, volumen, tono); }
            Mano::Escribe(h) => { (*h).play_sound(&cual, [x, y, z], categoria as usize, volumen, tono); }
            _ => {}
        }
    }
}

/// Los avisos de Minecraft: puertas, dispensadores, bloques que se rompen... `false` si no se pudo.
/// Los que llevan un bloque lo traen con el número de Minecraft, que no siempre es el de Horizon:
/// pasado tal cual, al romper un tomate sonaba una cadena.
extern "system" fn evento(_: JNIEnv, _: JClass, cual: jint, x: jint, y: jint, z: jint, dato: jint) -> jboolean {
    let bloque = if matches!(cual, 2001 | 2014 | 3008) { let Some(s) = de_numero(dato) else { return 0 }; Some(s) } else { None };
    unsafe {
        match (mano(), bloque) {
            (Some(Mano::Todo(h, l)), Some(s)) if cual == 2001 => l.block_break_effect(&mut *h, [x, y, z], s).is_ok() as u8,
            (Some(Mano::Todo(h, l)), None) => l.level_event(&mut *h, cual, [x, y, z], dato) as u8,
            (Some(Mano::Escribe(h)), None) => (*h).level_event(cual, [x, y, z], dato) as u8,
            _ => 0,
        }
    }
}

extern "system" fn evento_bloque(_: JNIEnv, _: JClass, x: jint, y: jint, z: jint, estado: jint, a: jint, b: jint) {
    if let (Some(Mano::Todo(h, l)), Some(s)) = (mano(), de_numero(estado)) { l.block_event(unsafe { &mut *h }, [x, y, z], s.block(), a, b); }
}

extern "system" fn particulas(mut env: JNIEnv, _: JClass, cual: JString, estado: jint, item: JByteArray, x: jdouble, y: jdouble, z: jdouble,
                              ex: jdouble, ey: jdouble, ez: jdouble, rapidez: jdouble, cuantas: jint) {
    let m = atiende!();
    let cual = texto(&mut env, &cual);
    let Some(k) = PARTICULAS.get().and_then(|p| p.get(&cual)).copied() else { return };
    let o = if item.is_null() { ParticleOptions::simple(k) } else {
        let Mano::Todo(h, _) = m else { return };
        let Some(s) = objeto(&mut env, &item, Some(unsafe { &*h })) else { return };
        ParticleOptions::item_stack(k, s) // los pedacitos de algo, al cortarlo o al comerlo
    };
    let s = if estado > 0 { de_numero(estado) } else { None };
    unsafe {
        match m {
            Mano::Todo(h, l) => { l.send_particles(&mut *h, &o, s, [x, y, z], [ex, ey, ez], rapidez, cuantas); }
            Mano::Escribe(h) => { (*h).send_particles(&o, s, [x, y, z], [ex, ey, ez], rapidez, cuantas); }
            _ => {}
        }
    }
}

extern "system" fn entidad(env: JNIEnv, _: JClass, x: jint, y: jint, z: jint, nueva: jboolean) -> jbyteArray {
    let (Some(m), p) = (mano(), [x, y, z]) else { return std::ptr::null_mut() };
    let mut datos = guardado(m, p);
    let antes = SABIDAS.with(|s| s.borrow_mut().insert(p, datos.clone()));
    if nueva == 0 && antes.as_ref() == Some(&datos) { return std::ptr::null_mut(); }
    if let Some(items) = casillas_del_menu(m, p, &datos) {
        let cambio = antes.filter(|_| nueva == 0).map(|a| que_cambio(a, &datos));
        if cambio == Some(Cambio::Casillas) { datos = Compound::from([(SOLO_CASILLAS.into(), Tag::Byte(1))]); }
        if cambio != Some(Cambio::Datos) { datos.insert(CASILLAS_DEL_MENU.into(), items); }
    }
    REHECHAS.fetch_add((nueva == 0) as u64, Ordering::Relaxed);
    a_java(&env, &datos)
}

#[derive(PartialEq)]
enum Cambio { Casillas, Datos, Todo }

/// Un comando como /data merge cambia lo que guardó el mod y no las casillas. Esa vez vale lo del mod.
fn que_cambio(mut antes: Compound, ahora: &Compound) -> Cambio {
    let mut ahora = ahora.clone();
    // Un contenedor vacío puede venir sin lista o con una lista vacía, según quién lo escribió. Es lo mismo.
    let lista = |c: &mut Compound| c.remove(&"Items".into()).filter(|t| !matches!(t, Tag::List(l) if l.is_empty()));
    let mismas = lista(&mut antes) == lista(&mut ahora);
    if antes == ahora { Cambio::Casillas } else if mismas { Cambio::Datos } else { Cambio::Todo }
}

/// Las casillas de su pantalla son las de Horizon, digan lo que digan los datos del mod.
fn casillas_del_menu(m: Mano, p: [i32; 3], datos: &Compound) -> Option<Tag> {
    let b = m.estado(p)?.block();
    if datos.contains_key(&"Items".into()) { CON_CASILLAS.with(|c| c.borrow_mut().insert(b)); }
    CON_CASILLAS.with(|c| c.borrow().contains(&b)).then(|| datos.get(&"Items".into()).cloned().unwrap_or(Tag::List(Vec::new())))
}

fn a_java(env: &JNIEnv, c: &Compound) -> jbyteArray {
    a_bytes(c).and_then(|b| env.byte_array_from_slice(&b).ok()).map_or(std::ptr::null_mut(), |a| a.into_raw())
}

extern "system" fn leer_entidad(env: JNIEnv, _: JClass, x: jint, y: jint, z: jint) -> jbyteArray {
    let (Some(m), p) = (mano(), [x, y, z]) else { return std::ptr::null_mut() };
    let mut datos = guardado(m, p);
    let de_un_comando = SABIDAS.with(|s| s.borrow().get(&p).cloned()).is_some_and(|a| que_cambio(a, &datos) == Cambio::Datos);
    if let Some(items) = casillas_del_menu(m, p, &datos) && !de_un_comando { datos.insert(CASILLAS_DEL_MENU.into(), items); }
    a_java(&env, &datos)
}

extern "system" fn guardar_entidad(env: JNIEnv, _: JClass, x: jint, y: jint, z: jint, datos: JByteArray) {
    let (Some(Mano::Todo(h, l)), p) = (mano(), [x, y, z]) else { return };
    let h = unsafe { &mut *h };
    let Some(mut c) = env.convert_byte_array(&datos).ok().and_then(|b| de_bytes(&b)) else { return };
    if let Some(casillas) = c.remove(&CASILLAS_DEL_MENU.into()) { c.insert("Items".into(), casillas); }
    let c = match EN_TIC.with(|t| t.borrow_mut().as_mut().filter(|t| t.pos == p).map(|t| t.nuevos = Some(c.clone()))) { Some(()) => return, None => c };
    let Some(e) = h.block_entity(l, p) else { return };
    let mut c = c;
    c.remove(&NUMEROS.into());
    c.remove(&AVISAR.into());
    // Horizon puede guardarlos un poco distinto. Lo que valdrá la próxima vez es lo que él diga.
    if let Err(e) = e.replace_data(h, c) { queja(&anyhow::anyhow!("no se guardaron los datos de un bloque: {e:?}")); }
    h.block_entity_sync(p);
    let queda = e.data(h).unwrap_or_default();
    SABIDAS.with(|s| s.borrow_mut().insert(p, queda));
}

/// Los números que muestra su pantalla. Solo se usa durante su propio turno.
extern "system" fn numeros_de_entidad(env: JNIEnv, _: JClass, x: jint, y: jint, z: jint, cuales: JIntArray) {
    let mut n = vec![0; env.get_array_length(&cuales).unwrap_or(0) as usize];
    if env.get_int_array_region(&cuales, 0, &mut n).is_err() { return; }
    EN_TIC.with(|t| if let Some(t) = t.borrow_mut().as_mut().filter(|t| t.pos == [x, y, z]) { t.numeros = Some(n); });
}

extern "system" fn quitar_entidad(_: JNIEnv, _: JClass, x: jint, y: jint, z: jint) {
    if let Some(Mano::Todo(h, l)) = mano() { l.remove_block_entity(unsafe { &mut *h }, [x, y, z]); }
    SABIDAS.with(|s| s.borrow_mut().remove(&[x, y, z]));
}

fn objeto(env: &mut JNIEnv, b: &JByteArray, h: Option<&dyn Host>) -> Option<ItemStack> {
    if b.is_null() { return None; }
    ItemStack::from_nbt(h?, &de_bytes(&env.convert_byte_array(b).ok()?)?)
}

extern "system" fn soltar(mut env: JNIEnv, _: JClass, item: JByteArray, x: jdouble, y: jdouble, z: jdouble, vx: jdouble, vy: jdouble, vz: jdouble, espera: jint) {
    let Some(Mano::Todo(h, l)) = mano() else { return };
    let h = unsafe { &mut *h };
    let Some(s) = objeto(&mut env, &item, Some(&*h)) else { queja(&anyhow::anyhow!("Horizon no conoce un objeto que soltó un bloque")); return };
    let mut poner = |s: ItemStack| l.spawn_item_with_motion(h, x, y, z, s, [vx, vy, vz], espera.max(0) as u32);
    let r = match poner(s.clone()) {
        // Minecraft deja que en el suelo haya un montón más grande de lo que cabe en una casilla. Horizon no, así que se sueltan varios.
        Err(StackWriteError::CountExceeded { maximum }) if maximum > 0 => (0..s.count()).step_by(maximum as usize).try_for_each(|van| {
            let mut uno = s.clone();
            let _ = uno.set_count(maximum.min(s.count() - van)); // nunca es cero
            poner(uno).map(|_| ())
        }),
        r => r.map(|_| ()),
    };
    if let Err(e) = r { queja(&anyhow::anyhow!("no se pudo soltar un objeto: {e:?}")); }
}

extern "system" fn nacer(mut env: JNIEnv, _: JClass, cual: JString, x: jdouble, y: jdouble, z: jdouble, datos: JByteArray) -> jboolean {
    let Some(Mano::Todo(h, _)) = mano() else { return 0 };
    let cual = texto(&mut env, &cual);
    let Some(datos) = env.convert_byte_array(&datos).ok().and_then(|b| de_bytes(&b)) else { return 0 };
    unsafe { &mut *h }.summon("minecraft:overworld", &cual, [x, y, z], datos).is_some() as jboolean
}

extern "system" fn experiencia(_: JNIEnv, _: JClass, x: jdouble, y: jdouble, z: jdouble, cuanta: jint) {
    if let Some(Mano::Todo(h, l)) = mano() { l.award_experience(unsafe { &mut *h }, x, y, z, cuanta.max(0) as u32); }
}

extern "system" fn casilla(mut env: JNIEnv, _: JClass, cual: jint, item: JByteArray) {
    let Some(Mano::Todo(h, _)) = mano() else { return };
    let (h, quien) = (unsafe { &mut *h }, QUIEN.get());
    let s = objeto(&mut env, &item, Some(&*h));
    let Some(p) = h.player(quien) else { return };
    if let Err(e) = p.set_inventory_slot(h, cual as u32, s.clone()) { queja(&anyhow::anyhow!("no se pudo cambiar la mochila: {e:?}")); return; }
    MOCHILAS.with(|m| if let Some(m) = m.borrow_mut().get_mut(&quien) { m[cual as usize] = s; });
}

extern "system" fn comida(_: JNIEnv, _: JClass, nivel: jint, saturacion: jfloat, cansancio: jfloat, vida: jfloat) {
    let Some(Mano::Todo(h, _)) = mano() else { return };
    let h = unsafe { &mut *h };
    let Some(p) = h.player(QUIEN.get()) else { return };
    p.set_food_level(h, nivel);
    p.set_saturation(h, saturacion);
    p.set_exhaustion(h, cansancio);
    if let Some(v) = h.living(p.entity()) && v.health(&*h) != Some(vida) { v.set_health(h, vida); }
}

extern "system" fn nivel(_: JNIEnv, _: JClass, nivel: jint, avance: jfloat) {
    let Some(Mano::Todo(h, _)) = mano() else { return };
    let h = unsafe { &mut *h };
    let Some(p) = h.player(QUIEN.get()) else { return };
    p.set_experience_levels(h, nivel);
    // Horizon lo cuenta en puntos: los que lleva de los que pide ese nivel.
    let pide = p.xp_needed_for_next_level(&*h).unwrap_or(0);
    p.set_experience_points(h, (avance * pide as f32).round() as i32);
}

extern "system" fn espera(mut env: JNIEnv, _: JClass, grupo: JString, tics: jint) {
    let Some(Mano::Todo(h, _)) = mano() else { return };
    let (h, grupo) = (unsafe { &mut *h }, texto(&mut env, &grupo));
    let Some(p) = h.player(QUIEN.get()) else { return };
    if tics > 0 { p.set_item_cooldown(h, &grupo, tics); } else { p.remove_item_cooldown(h, &grupo); }
}

extern "system" fn teletransportar(_: JNIEnv, _: JClass, x: jdouble, y: jdouble, z: jdouble, giro: jfloat, inclinacion: jfloat) {
    let Some(Mano::Todo(h, _)) = mano() else { return };
    let h = unsafe { &mut *h };
    let Some(p) = h.player(QUIEN.get()) else { return };
    if !p.entity().teleport_to(h, [x, y, z], Some([giro, inclinacion])) { queja(&anyhow::anyhow!("Horizon no pudo llevar al jugador a {x} {y} {z}")); }
}

/// Dónde vuelve a aparecer. Se cargan esos lugares, porque Java va a mirar si la cama sigue ahí y si hay espacio al lado.
extern "system" fn casa(env: JNIEnv, _: JClass) -> jni::sys::jstring {
    let r = (|| {
        let Some(Mano::Todo(h, l)) = mano() else { return None };
        let h = unsafe { &mut *h };
        let cama = h.player(QUIEN.get())?.respawn_config(&*h)?.filter(|c| c.position.dimension().to_string() == "minecraft:overworld");
        let mundo = l.respawn_data(&*h)?;
        let mut t = String::from("-");
        let mut lugares = vec![mundo.pos];
        if let Some(c) = cama {
            let p = c.position.pos();
            t = format!("{} {} {} {} {}", p.x, p.y, p.z, c.yaw, c.forced);
            lugares = vec![[p.x, p.y, p.z], mundo.pos];
        }
        for [x, _, z] in lugares { for (dx, dz) in [(-1, -1), (-1, 1), (1, -1), (1, 1)] { l.load_chunk(h, [(x + dx * 8) >> 4, (z + dz * 8) >> 4]); } }
        Some(format!("{t};{} {} {} {}", mundo.pos[0], mundo.pos[1], mundo.pos[2], mundo.yaw))
    })();
    env.new_string(r.unwrap_or_else(|| "-;0 64 0 0".into())).map_or(std::ptr::null_mut(), JString::into_raw)
}

extern "system" fn efecto(mut env: JNIEnv, _: JClass, cual: JString, dura: jint, fuerza: jint, ambiente: jboolean, se_ve: jboolean, icono: jboolean) {
    let Some(Mano::Todo(h, _)) = mano() else { return };
    let h = unsafe { &mut *h };
    let Some(k) = h.effect_key(&texto(&mut env, &cual)) else { return };
    let Some(v) = h.player(QUIEN.get()).and_then(|p| h.living(p.entity())) else { return };
    let e = ActiveEffect::new(k, dura, fuerza, ambiente != 0, se_ve != 0, icono != 0);
    v.add_effect(h, &e);
}

extern "system" fn quitar_efecto(mut env: JNIEnv, _: JClass, cual: JString) {
    let Some(Mano::Todo(h, _)) = mano() else { return };
    let h = unsafe { &mut *h };
    let Some(k) = h.effect_key(&texto(&mut env, &cual)) else { return };
    if let Some(v) = h.player(QUIEN.get()).and_then(|p| h.living(p.entity())) { v.remove_effect(h, k); }
}

extern "system" fn queda(mut env: JNIEnv, _: JClass, item: JByteArray) {
    let Some(Mano::Todo(h, _)) = mano() else { return };
    let s = objeto(&mut env, &item, Some(unsafe { &*h }));
    QUEDA.set(Some(s));
}

fn texto(env: &mut JNIEnv, s: &JString) -> String { env.get_string(s).map(Into::into).unwrap_or_default() }

fn funciones() -> Vec<NativeMethod> {
    let n = |nombre: &str, firma: &str, f: *mut c_void| NativeMethod { name: nombre.into(), sig: firma.into(), fn_ptr: f };
    vec![
        n("poner", "(IIIIIJ)J", poner as *mut c_void),
        n("luz", "(IIIII)I", luz as *mut c_void),
        n("altura", "(II)I", toques::mapas::altura as *mut c_void),
        n("programar", "(IIIILjava/lang/String;I)Z", programar as *mut c_void),
        n("avisarVecinos", "(IIII)V", avisar_vecinos as *mut c_void),
        n("sonar", "(Ljava/lang/String;IDDDFF)V", sonar as *mut c_void),
        n("evento", "(IIIII)Z", evento as *mut c_void),
        n("eventoBloque", "(IIIIII)V", evento_bloque as *mut c_void),
        n("particulas", "(Ljava/lang/String;I[BDDDDDDDI)V", particulas as *mut c_void),
        n("entidad", "(IIIZ)[B", entidad as *mut c_void),
        n("leerEntidad", "(III)[B", leer_entidad as *mut c_void),
        n("guardarEntidad", "(III[B)V", guardar_entidad as *mut c_void),
        n("numeros", "(III[I)V", numeros_de_entidad as *mut c_void),
        n("quitarEntidad", "(III)V", quitar_entidad as *mut c_void),
        n("soltar", "([BDDDDDDI)V", soltar as *mut c_void),
        n("nacer", "(Ljava/lang/String;DDD[B)Z", nacer as *mut c_void),
        n("experiencia", "(DDDI)V", experiencia as *mut c_void),
        n("casilla", "(I[B)V", casilla as *mut c_void),
        n("comida", "(IFFF)V", comida as *mut c_void),
        n("nivel", "(IF)V", nivel as *mut c_void),
        n("espera", "(Ljava/lang/String;I)V", espera as *mut c_void),
        n("teletransportar", "(DDDFF)V", teletransportar as *mut c_void),
        n("casa", "()Ljava/lang/String;", casa as *mut c_void),
        n("efecto", "(Ljava/lang/String;IIZZZ)V", efecto as *mut c_void),
        n("quitarEfecto", "(Ljava/lang/String;)V", quitar_efecto as *mut c_void),
        n("queda", "([B)V", queda as *mut c_void),
    ]
}

#[cfg(test)]
mod pruebas {
    use super::*;

    fn olla(casillas: Option<Vec<Tag>>, dentro: i8) -> Compound {
        let mut c = Compound::from([("Inventory".into(), Tag::Byte(dentro))]);
        if let Some(l) = casillas { c.insert("Items".into(), Tag::List(l)); }
        c
    }

    #[test]
    fn un_comando_vale_aunque_aparezca_la_lista_vacia() {
        let algo = || Some(vec![Tag::Byte(1)]);
        assert!(que_cambio(olla(None, 0), &olla(Some(vec![]), 1)) == Cambio::Datos);
        assert!(que_cambio(olla(Some(vec![]), 0), &olla(None, 1)) == Cambio::Datos);
        assert!(que_cambio(olla(None, 0), &olla(algo(), 0)) == Cambio::Casillas);
        assert!(que_cambio(olla(algo(), 0), &olla(Some(vec![]), 0)) == Cambio::Casillas);
        assert!(que_cambio(olla(None, 0), &olla(algo(), 1)) == Cambio::Todo);
    }
}
