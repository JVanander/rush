//! La continuación de `bloques.rs`: lo que pasa entre un mod y las criaturas, los objetos que se
//! usan poco a poco, los efectos, los dispensadores, los comparadores y los globos de ayuda.
//!
//! Funciona igual: Horizon avisa, el código del mod corre en Java (`horizon.juego.Toques`), y lo
//! que ese código cambia vuelve por las funciones del final (`horizon.juego.Salidas`).

use super::*;
use crate::pantalla;
use jni::sys::{jdoubleArray, jintArray};
use mod_api::serde_json::Value;
use std::sync::atomic::{AtomicBool, Ordering::Relaxed};
use std::sync::Mutex;
use std::time::Duration;

#[path = "comandos.rs"]
pub mod comandos;
#[path = "tablero.rs"]
pub mod tablero;
#[path = "golpes.rs"]
pub mod golpes;
#[path = "mapas.rs"]
pub mod mapas;
#[path = "mesas.rs"]
pub mod mesas;
#[path = "puertas.rs"]
pub mod puertas;
#[path = "cuerpo.rs"]
pub mod cuerpo;
#[path = "lluvia.rs"]
pub mod lluvia;
#[path = "avisos.rs"]
pub mod avisos;
#[path = "mirada.rs"]
pub mod mirada;
#[path = "momentos.rs"]
pub mod momentos;
#[path = "cuerpos.rs"] pub mod cuerpos;
#[path = "presencia.rs"]
pub mod presencia;

// ---- Lo que hay que saber una sola vez ----

/// Qué escuchan los mods; ver Toques.queEscuchan().
static ESCUCHAN: OnceLock<u32> = OnceLock::new();
const CLIC_BLOQUE: u32 = 1;
const CLIC_CRIATURA: u32 = 2;
const BOTIN: u32 = 4;
const DISPENSADOR: u32 = 8;
const CUALQUIER_OBJETO: u32 = 16;
const COMER: u32 = 32;
const CLIC_OBJETO: u32 = 1 << 6;
const ANTES_DE_ROMPER: u32 = 1 << 7;
const ROTO: u32 = 1 << 8;
const GOLPE_BLOQUE: u32 = 1 << 9;
const GOLPE_CRIATURA: u32 = 1 << 10;
/// Los cuatro momentos del tic, en el orden en que pasan.
const TICS: u32 = 1 << 11;
const TIC_JUGADOR: u32 = 1 << 15;
const VECINOS: u32 = 1 << 16;
const VELOCIDAD: u32 = 1 << 17;
const ORBE: u32 = 1 << 18;
const PONER_OTRO: u32 = 1 << 19;

/// Lo raro de cada estado de bloque, por su número.
#[derive(Default)]
struct Rarezas { camino: HashMap<i32, PathType>, humo: HashSet<i32>, fuego: HashMap<i32, (i32, i32)>, hiere: HashMap<i32, Vec<String>> }
static RAREZAS: OnceLock<Rarezas> = OnceLock::new();
/// Los proyectiles que inventó un mod.
pub static PROYECTILES: OnceLock<HashSet<String>> = OnceLock::new();

/// Las clases de Java que solo se usan aquí, con el candado del cliente adentro.
struct Cliente { vista: GlobalRef, globos: GlobalRef, modelo: GlobalRef, sesion: GlobalRef, comandos: GlobalRef, tablero: GlobalRef, avisos: GlobalRef, mirada: GlobalRef }
#[derive(Clone, Copy)]
enum De { Vista, Globos, Modelo, Sesion, Comandos, Tablero, Prediccion, Avisos, Mirada }
static CLIENTE: OnceLock<Cliente> = OnceLock::new();

pub(super) fn conectar(j: &Java, clase: &impl Fn(&str) -> Result<GlobalRef>) -> Result<()> {
    let quita = if std::env::var_os("RUSH_SIN_BLOQUES").is_some() { PONER_OTRO | mapas::TODO } else { 0 };
    let _ = ESCUCHAN.set(j.entero(M::QueEscuchan, &[])? as u32 & !quita);
    if quita == 0 { momentos::conectar(j)?; }
    cuerpos::conectar(clase)?;
    let _ = TAMBIEN.set(if quita == 0 { j.entero(M::QueMas, &[])? as u32 } else { 0 });
    let mut r = Rarezas::default();
    for linea in j.texto(M::Rarezas, &[])?.lines() {
        let p: Vec<&str> = linea.split(' ').collect();
        let n: i32 = p[0].parse()?;
        match p[1] {
            "humo" => { r.humo.insert(n); }
            "hiere" => r.hiere.entry(n).or_default().push(p[2].to_string()),
            "fuego" => { r.fuego.insert(n, (p[2].parse()?, p[3].parse()?)); }
            _ => if let Some(c) = camino(p[2]) { r.camino.insert(n, c); },
        }
    }
    let _ = RAREZAS.set(r);
    // Los globos son de la parte de cliente de los mods, que solo está cuando hay mods de Fabric.
    if std::env::var_os("RUSH_MODS").is_some() { let _ = CLIENTE.set(Cliente { vista: clase("horizon.juego.Vista")?, globos: clase("horizon.pantalla.Globos")?, modelo: clase("horizon.pantalla.ModeloDeObjeto")?, sesion: clase("horizon.juego.Sesion")?, comandos: clase("horizon.juego.Comandos")?, tablero: clase("horizon.pantalla.Tablero")?, avisos: clase("horizon.juego.Avisos")?, mirada: clase("horizon.juego.Mirada")? }); }
    Ok(())
}

/// Los nombres de Minecraft (DAMAGE_FIRE) no son los de Horizon en todos los casos.
fn camino(n: &str) -> Option<PathType> {
    use PathType as P;
    Some(match n {
        "BLOCKED" => P::Blocked, "OPEN" => P::Open, "WALKABLE" => P::Walkable, "TRAPDOOR" => P::Trapdoor, "POWDER_SNOW" => P::PowderSnow, "FENCE" => P::Fence,
        "LAVA" => P::Lava, "WATER" => P::Water, "RAIL" => P::Rail, "FIRE_IN_NEIGHBOR" | "DANGER_FIRE" => P::FireInNeighbor, "FIRE" | "DAMAGE_FIRE" => P::Fire,
        "DAMAGING_IN_NEIGHBOR" | "DANGER_OTHER" => P::DamagingInNeighbor, "DAMAGING" | "DAMAGE_OTHER" => P::Damaging, "LEAVES" => P::Leaves, "STICKY_HONEY" => P::StickyHoney,
        "COCOA" => P::Cocoa, "DAMAGE_CAUTIOUS" => P::DamageCautious,
        otro => { eprintln!("[rush] un mod marcó un bloque como camino {otro}, y Horizon no lo tiene"); return None; }
    })
}

static TAMBIEN: OnceLock<u32> = OnceLock::new();
/// Lo mismo con los de `mesas.rs`, que ya no cabían en el mismo número.
fn tambien(bit: u32) -> bool { java(); TAMBIEN.get().is_some_and(|e| e & bit != 0) }
fn escuchan(bit: u32) -> bool { java(); ESCUCHAN.get().is_some_and(|e| e & bit != 0) }

impl Java {
    fn texto(&self, m: M, a: &[jvalue]) -> Result<String> {
        let mut env = jvm::entrar(self.vm)?;
        let r = JString::from(self.llamar_(m, ReturnType::Object, a)?.l()?);
        let t = env.get_string(&r)?.into();
        env.delete_local_ref(r)?;
        Ok(t)
    }
    fn bytes(&self, m: M, a: &[jvalue]) -> Result<Option<Vec<u8>>> {
        let env = jvm::entrar(self.vm)?;
        let r = JByteArray::from(self.llamar_(m, ReturnType::Array, a)?.l()?);
        Ok(if r.is_null() { None } else { Some(env.convert_byte_array(&r)?) })
    }
}

fn cadena(j: &Java, s: &str) -> Result<JObject<'static>> { Ok(jvm::entrar(j.vm)?.new_string(s).map(|s| unsafe { JObject::from_raw(s.into_raw()) })?) }
fn cadena_o_nada(j: &Java, s: Option<&str>) -> Result<JObject<'static>> { s.map_or_else(|| Ok(JObject::null()), |s| cadena(j, s)) }
fn en_java(j: &Java, h: &dyn Host, s: Option<&ItemStack>) -> Result<JObject<'static>> { bytes(j.vm, s.and_then(|s| s.to_nbt(h)).and_then(|t| a_bytes(&t)).as_deref()) }

const SUPERFICIE: &str = "minecraft:overworld";

fn jugador_con(h: &dyn ServerHost, nivel: LevelRef, entidad: u32) -> Option<u128> {
    nivel.online_players(h)?.into_iter().find(|p| p.entity().id() == entidad).map(|p| p.uuid())
}

// ---- Clics que un mod escucha ----

/// `Hooks::right_click_block`: antes que el bloque y que el objeto.
pub fn clic_en_bloque(h: HostSide, e: &mut RightClickBlockEvent<'_>) -> Flow {
    let c = e.click;
    // El cliente no espera a que Java arranque.
    if matches!(h, HostSide::Client(_)) && JAVA.get().is_none_or(Option::is_none) { return Flow::Continue; }
    if !escuchan(CLIC_BLOQUE) || !aqui(&c.dimension) { return Flow::Continue; }
    contestar(match h {
        HostSide::Server(h) => usar_(h, 4, None, c.player, c.hand, c.pos, c.hit.face, c.hit),
        HostSide::Client(h) => predecir(h, 4, c.hand, c.stack, c.pos, c.hit).and_then(resultado),
    }, e.cancellation_result)
}

fn contestar(r: Option<InteractionResult>, donde: &mut InteractionResult) -> Flow {
    match r { None | Some(InteractionResult::Pass) => Flow::Continue, Some(r) => { *donde = r; Flow::Cancel } }
}

/// `Hooks::right_click_item`: va a usar lo que lleva en la mano, sin apuntar a un bloque.
pub fn clic_con_objeto(h: HostSide, e: &mut RightClickItemEvent<'_>) -> Flow {
    let c = e.click;
    if matches!(h, HostSide::Client(_)) && JAVA.get().is_none_or(Option::is_none) { return Flow::Continue; }
    if !escuchan(CLIC_OBJETO) || !aqui(&c.dimension) { return Flow::Continue; }
    let nada = BlockHit::new([0.0; 3], [0, 1, 0], false);
    contestar(match h {
        HostSide::Server(h) => usar_(h, 5, None, c.player, c.hand, [0; 3], [0, 1, 0], nada),
        HostSide::Client(h) => predecir(h, 5, c.hand, Some(c.stack), [0; 3], nada).and_then(resultado),
    }, e.cancellation_result)
}

/// `Hooks::break_block`, justo antes de romperlo.
pub fn antes_de_romper(h: &mut dyn ServerHost, e: &mut BreakBlockEvent<'_>) -> Flow {
    if !escuchan(ANTES_DE_ROMPER) { return Flow::Continue; }
    let [x, y, w] = e.pos;
    let n = numero(e.state);
    if con_jugador(h, |j, hora, azar| j.largo(M::AntesDeRomper, &[i(x), i(y), i(w), i(n), l(hora), l(azar)])) == Some(1) { Flow::Cancel } else { Flow::Continue }
}

/// `Hooks::pickup_xp`: si un mod cambió ese momento, lo recoge Java en lugar de Horizon.
pub fn orbe(h: &mut dyn ServerHost, e: &mut PickupXpEvent<'_>) -> Flow {
    if !escuchan(ORBE) { return Flow::Continue; }
    let Some((o, p)) = h.entity(e.orb).and_then(|o| Some((o, o.position(&*h)?))) else { return Flow::Continue };
    let (id, valor, cuenta) = (e.orb as i32, e.value, e.count);
    let Some(r) = con_jugador(h, |j, hora, azar| j.largo(M::Orbe, &[i(id), i(valor), i(cuenta as i32), d(p[0]), d(p[1]), d(p[2]), l(hora), l(azar)])) else { return Flow::Continue };
    if r > 0 {
        if let Some(quien) = h.acting_player() { quien.set_exp_cooldown(h, 2); }
        match r - 1 { 0 => { o.discard(h); } quedan => { o.merge_nbt(h, Compound::from([("Count".into(), Tag::Int(quedan))])); } }
    }
    Flow::Cancel
}

/// `Hooks::player_destroyed_block`. De los bloques de los mods no avisa Horizon: esos los rompe Java, y avisa ahí mismo.
pub fn roto(h: &mut dyn ServerHost, e: &mut PlayerDestroyedBlockEvent) {
    if !escuchan(ROTO) { return; }
    let [x, y, w] = e.pos;
    let (n, guarda) = (numero(e.state), e.block_entity.as_ref().and_then(a_bytes));
    con_jugador(h, |j, hora, azar| j.largo(M::Roto, &[i(x), i(y), i(w), i(n), obj(&bytes(j.vm, guarda.as_deref())?), l(hora), l(azar)]));
}

pub fn golpe_a_bloque(h: &mut dyn ServerHost, e: &mut LeftClickBlockEvent) -> Flow {
    if !escuchan(GOLPE_BLOQUE) { return Flow::Continue; }
    let ([x, y, w], cara) = (e.pos, lado_de(e.face));
    let r = con_jugador(h, |j, hora, azar| j.largo(M::GolpearBloque, &[i(x), i(y), i(w), i(cara), l(hora), l(azar)]));
    if r == Some(1) { Flow::Cancel } else { Flow::Continue }
}

pub fn golpe_a_criatura(h: &mut dyn ServerHost, e: &mut AttackEntityEvent<'_>) -> Flow {
    if !escuchan(GOLPE_CRIATURA) { return Flow::Continue; }
    let id = e.entity;
    let r = con_jugador(h, |j, hora, azar| j.largo(M::GolpearCriatura, &[i(id), l(hora), l(azar)]));
    if r == Some(1) { Flow::Cancel } else { Flow::Continue }
}

/// Los que acaban de entrar. Horizon avisa antes de tenerles un cuerpo, así que el mod se entera en el primer tic que lo tengan.
static ENTRAN: Mutex<Vec<u128>> = Mutex::new(Vec::new());

pub fn entra(quien: u128) { ENTRAN.lock().unwrap().push(quien); }

/// `Hooks::level_tick_pre`.
pub fn empieza_el_tic(h: &mut dyn ServerHost) {
    if JAVA.get().is_some_and(Option::is_some) {
        decir_ambiente(h);
        golpes::aprender_clases(h);
        if !ENTRAN.lock().unwrap().is_empty() { recibir(h); }
        mensajes(h);
        momentos::pendientes(h);
        momentos::contar_recarga(h);
        presencia::contar(h, true);
        if escuchan(TIC_JUGADOR) { tic_de_los_jugadores(h); }
        if HAY_QUE_ANULAR.load(Relaxed) { mirar_alrededor(h); }
    }
    momento(h, 1);
}

/// ¿Algún mod metió algo en lo que un bloque de Minecraft le hace a quien está adentro?
pub(super) static HAY_QUE_ANULAR: AtomicBool = AtomicBool::new(false);
/// Los lugares donde un bloque no le hace nada al jugador de esta partida. El lado del cliente los copia.
static ANULADOS: Mutex<Vec<Caja>> = Mutex::new(Vec::new());
type Caja = [f64; 6];
/// Lo que se decidió para un jugador en este tic: los lugares que no cuentan, y los daños que no le hacen nada, como "minecraft:sweet_berry_bush".
#[derive(Default)]
struct Anulado { cajas: Vec<Caja>, golpes: Vec<String>, numero: i32 }
thread_local! { static ANULADO: RefCell<HashMap<u128, Anulado>> = RefCell::default(); static PUESTOS_AQUI: RefCell<Vec<Caja>> = RefCell::default(); }

/// Horizon frena y lastima mientras mueve al jugador, y ahí no se le puede preguntar nada a Java. Se le pregunta al empezar
/// cada tic, por los bloques que el jugador toca o podría llegar a tocar.
///
/// Si no debe ni frenarlo ni herirlo, Horizon deja de contar ese bloque entre los que el jugador atraviesa: basta con
/// apuntarle al centro, que no cambia por dónde se puede caminar. Si solo no debe herirlo, se cancela el golpe (`sin_golpe`).
fn mirar_alrededor(h: &mut dyn ServerHost) {
    let (Some(nivel), Some(raro)) = (h.level("minecraft:overworld"), RAREZAS.get()) else { return };
    let estan: Vec<_> = nivel.online_players(&*h).into_iter().flatten().filter_map(|p| Some((p.uuid(), p.entity(), p.entity().position(&*h)?))).collect();
    for (quien, cuerpo, donde) in estan {
        let [x, y, z] = donde.map(|v| v.floor() as i32);
        let (mut vistos, mut cajas) = (Vec::<(BlockState, i32)>::new(), Vec::new());
        for (dx, dy, dz) in (-1..=1).flat_map(|a| (-1..=2).flat_map(move |b| (-1..=1).map(move |c| (a, b, c)))) {
            let p = [x + dx, y + dy, z + dz];
            let Some(s) = nivel.block_state(&*h, p) else { continue };
            if !le_importa(s, ANULA) { continue; }
            let r = match vistos.iter().find(|(v, _)| *v == s) {
                Some((_, r)) => *r,
                None => {
                    let r = por(h, nivel, quien, |j, hora, azar| j.largo(M::Anula, &[i(p[0]), i(p[1]), i(p[2]), i(numero(s)), l(hora), l(azar)])).unwrap_or(0);
                    vistos.push((s, r));
                    r
                }
            };
            if r == 3 { let c = p.map(|v| v as f64 + 0.5); cajas.push([c[0] - 0.01, c[1] - 0.01, c[2] - 0.01, c[0] + 0.01, c[1] + 0.01, c[2] + 0.01]); }
        }
        // Un arbusto recién plantado no hiere a nadie, y eso no salva de uno grande que esté al lado.
        let de = |s: BlockState| raro.hiere.get(&numero(s)).into_iter().flatten();
        let hieren: Vec<&String> = vistos.iter().filter(|(_, r)| r & 2 == 0).flat_map(|(s, _)| de(*s)).collect();
        let golpes = vistos.iter().filter(|(_, r)| r & 2 != 0).flat_map(|(s, _)| de(*s)).filter(|g| !hieren.contains(g)).cloned().collect();
        ANULADO.with_borrow_mut(|a| {
            let a = a.entry(quien).or_default();
            (a.golpes, a.numero) = (golpes, cuerpo.id() as i32);
            if a.cajas == cajas { return; }
            if let Err(x) = cuerpo.set_collision_exclusions(h, &cajas) { return eprintln!("[rush] no se pudo anular un bloque: {x:?}"); }
            if DE_AQUI.get().is_none_or(|q| q == quien) { ANULADOS.lock().unwrap().clone_from(&cajas); }
            a.cajas = cajas;
        });
    }
}
/// Lo mismo para el lado del cliente, que mueve a su jugador sin esperar al servidor.
fn anular_aqui(h: &mut dyn ClientHost) {
    if !HAY_QUE_ANULAR.load(Relaxed) { return; }
    let cajas = ANULADOS.lock().unwrap().clone();
    PUESTOS_AQUI.with_borrow_mut(|p| if *p != cajas && h.set_collision_exclusions(&cajas).is_ok() { *p = cajas; });
}
/// `Hooks::living_incoming_damage`: un bloque va a herir a un jugador, y con el mod puesto no debería.
fn sin_golpe(e: &LivingIncomingDamageEvent<'_>) -> Flow {
    if !HAY_QUE_ANULAR.load(Relaxed) || e.kind != "minecraft:player" { return Flow::Continue; }
    let no = ANULADO.with_borrow(|a| a.values().any(|a| a.numero == e.entity && a.golpes.iter().any(|g| *g == e.source.damage_type)));
    if no { Flow::Cancel } else { Flow::Continue }
}

/// Lo que miran los bloques y las criaturas de Java para saber cómo está el mundo: ver NivelServidor.ambiente.
#[derive(Default)]
struct Ambiente { nivel: Option<LevelRef>, reglas: Vec<(String, GameRuleValue)>, dicho: String }
thread_local! { static AMBIENTE: RefCell<Ambiente> = RefCell::default(); }

/// Lo último que se le dijo a Java, para el guion. La primera vez van todas las reglas, porque el árbitro no oyó lo de antes.
pub fn ambiente(todo: bool) -> String {
    AMBIENTE.with_borrow(|a| {
        if !todo { return a.dicho.clone(); }
        let base = a.dicho.split(' ').take(4).collect::<Vec<_>>().join(" ");
        a.reglas.iter().fold(base, |s, (k, v)| s + &regla(k, v))
    })
}
fn regla(k: &str, v: &GameRuleValue) -> String { match v { GameRuleValue::Bool(v) => format!(" {k}={v}"), GameRuleValue::Int(v) => format!(" {k}={v}"), _ => String::new() } }

fn decir_ambiente(h: &mut dyn ServerHost) {
    let Some(n) = h.level("minecraft:overworld") else { return };
    let (Some(dificultad), Some((lluvia, trueno)), Some(dia)) = (n.difficulty(&*h), n.weather(&*h), n.day_time(&*h)) else { return };
    let mut dicho = format!("{dificultad} {lluvia} {trueno} {dia}");
    let nuevo = AMBIENTE.with(|a| {
        let mut a = a.borrow_mut();
        let otro = a.nivel != Some(n);
        // Las reglas cambian muy poco: se miran una vez por segundo.
        if otro || n.game_time(&*h).unwrap_or(0) % 20 == 0 {
            for (k, v) in n.game_rules(&*h).unwrap_or_default() {
                if !otro && a.reglas.iter().any(|r| r.0 == k && r.1 == v) { continue; }
                dicho += &regla(&k, &v);
                a.reglas.retain(|r| r.0 != k);
                a.reglas.push((k, v));
            }
        }
        a.nivel = Some(n);
        std::mem::replace(&mut a.dicho, dicho.clone()) != dicho
    });
    if nuevo { entrar(mano_todo(h, n), true, |j, _| j.nada(M::Ambiente, &[obj(&cadena(j, &dicho)?)])); }
}

fn recibir(h: &mut dyn ServerHost) {
    let Some(nivel) = h.level("minecraft:overworld") else { return };
    let listos: Vec<u128> = ENTRAN.lock().unwrap().extract_if(.., |q| h.player(*q).is_some_and(|p| p.food(&*h).is_some() && p.level(&*h) == Some(nivel))).collect();
    for quien in listos {
        let m = mano_todo(h, nivel);
        mover(m, |j, hora, azar| {
            if !presentar(j, h_de(m), quien)? { bail!("no se encontró al jugador que entró"); }
            let h = h_de(m);
            let p = h.player(quien).context("ya no está")?;
            let de_aqui = p.is_singleplayer_owner(&*h);
            if de_aqui { DE_AQUI.set(Some(quien)); }
            j.largo(M::Entra, &[obj(&cadena(j, &p.name(&*h).unwrap_or_default())?), i(p.entity().id() as i32), z(de_aqui), l(hora), l(azar)])
        });
    }
}

thread_local! { /// Quien juega en este equipo. Es el único que puede mandarle mensajes al servidor de un mod.
    static DE_AQUI: Cell<Option<u128>> = const { Cell::new(None) }; }

/// Los mensajes que mandó la parte de cliente de un mod. Solo los que ya estaban: los que lleguen mientras tanto son del próximo tic.
fn mensajes(h: &mut dyn ServerHost) {
    let (Some(quien), Some(Some(j)), Some(nivel)) = (DE_AQUI.get(), JAVA.get(), h.level("minecraft:overworld")) else { return };
    if h.player(quien).and_then(|p| p.level(&*h)) != Some(nivel) { return; } // en otra dimensión los mensajes esperan
    for _ in 0..j.entero(M::Mensajes, &[]).unwrap_or(0) { por(h, nivel, quien, |j, hora, azar| j.largo(M::Recibe, &[l(hora), l(azar)])); }
}

/// Lo que un mod mete en el tic de cada jugador.
fn tic_de_los_jugadores(h: &mut dyn ServerHost) {
    let Some(nivel) = h.level("minecraft:overworld") else { return };
    let estan: Vec<u128> = nivel.online_players(&*h).into_iter().flatten().filter(|p| p.food(&*h).is_some()).map(|p| p.uuid()).collect();
    cuerpo::siguen(&estan);
    for quien in estan {
        let como = cuerpo::como(h, quien);
        if let Some(r) = por(h, nivel, quien, |j, hora, azar| j.largo(M::TicJugador, &[i(como), l(hora), l(azar)])) { cuerpo::poner(h, quien, r as i64); }
    }
}

/// Algo que le toca a un jugador, aunque ahora no sea su turno.
fn por(h: &mut dyn ServerHost, nivel: LevelRef, quien: u128, f: impl FnOnce(&Java, i64, i64) -> Result<i64>) -> Option<i32> {
    let m = mano_todo(h, nivel);
    mover(m, |j, hora, azar| {
        if !presentar(j, h_de(m), quien)? { bail!("no se encontró al jugador"); }
        f(j, hora, azar)
    })
}

/// Se fue: Horizon ya no lo tiene.
pub fn sale(h: &mut dyn ServerHost, quien: u128) {
    ENTRAN.lock().unwrap().retain(|q| *q != quien);
    MOCHILAS.with(|m| m.borrow_mut().remove(&quien));
    ANULADO.with_borrow_mut(|a| a.remove(&quien));
    if DE_AQUI.get() == Some(quien) { DE_AQUI.set(None); }
    if JAVA.get().is_none_or(Option::is_none) { return; }
    let Some(nivel) = h.level("minecraft:overworld") else { return };
    mover(mano_todo(h, nivel), |j, hora, azar| j.largo(M::Sale, &[l((quien >> 64) as i64), l(quien as i64), l(hora), l(azar)]));
}

/// Uno de los cuatro momentos del tic: 0 y 3 son del servidor, 1 y 2 del mundo.
pub fn momento(h: &mut dyn ServerHost, cual: u32) {
    // No espera a Java: el mundo puede avanzar antes de que alguien lo necesite.
    if JAVA.get().is_none_or(Option::is_none) || !escuchan(TICS << cual) { return; }
    let Some(nivel) = h.level("minecraft:overworld") else { return };
    mover(mano_todo(h, nivel), |j, hora, azar| j.largo(M::TicGeneral, &[i(cual as i32), l(hora), l(azar)]));
}

/// Un mod puede cambiar lo que hace cualquier objeto sobre un bloque, también los de Minecraft (un mixin en Item.useOn).
/// Solo se nota en los que no tienen un uso propio.
pub fn cualquier_objeto(h: HostSide, e: &mut UseItemOnBlockEvent<'_>) -> Flow {
    static USOS: Mutex<Option<HashMap<ItemKey, bool>>> = Mutex::new(None);
    let c = e.click;
    let (Some(j), Some(s)) = (JAVA.get().and_then(Option::as_ref), c.stack) else { return Flow::Continue };
    if !escuchan(CUALQUIER_OBJETO | PONER_OTRO) || !aqui(&c.dimension) { return Flow::Continue; }
    let host: &dyn Host = match &h { HostSide::Server(h) => &**h, HostSide::Client(h) => &**h };
    let sin_uso = *USOS.lock().unwrap().get_or_insert_default().entry(s.item()).or_insert_with(|| {
        cadena(j, &s.item().id(host)).and_then(|t| j.entero(M::GanchosObjeto, &[obj(&t)])).is_ok_and(|b| b as u32 & USO_PROPIO == 0)
    });
    // Los que ponen un bloque tienen su propio uso. Java solo los usa si un mod quiere que quede otro: ver Toques.poneOtro.
    let que = if sin_uso { 2 } else { 6 };
    if !escuchan(if sin_uso { CUALQUIER_OBJETO } else { PONER_OTRO }) { return Flow::Continue; }
    contestar(match h {
        HostSide::Server(h) => usar_(h, que, None, c.player, c.hand, c.pos, c.hit.face, c.hit),
        HostSide::Client(h) => predecir(h, que, c.hand, c.stack, c.pos, c.hit).and_then(resultado),
    }, e.cancellation_result)
}

/// Algo que hace el jugador que tiene el turno.
fn con_jugador(h: &mut dyn ServerHost, f: impl FnOnce(&Java, i64, i64) -> Result<i64>) -> Option<i32> {
    let (m, quien) = el_que_actua(h)?;
    let Mano::Todo(_, nivel) = m else { return None };
    por(h_de(m), nivel, quien, f)
}

/// `Hooks::client_tick_post`: la parte de cliente de los mods recibe sus mensajes y hace lo que hace en cada tic.
pub fn tic_del_cliente(h: &mut dyn ClientHost) {
    static HAY: OnceLock<bool> = OnceLock::new();
    if JAVA.get().is_none_or(Option::is_none) || CLIENTE.get().is_none() { return; }
    anular_aqui(h);
    let Some(p) = h.local_player() else { return };
    let apretaron = cuerpo::teclas(h);
    let conteste = |que| cliente(De::Sesion, que, "()Z", |_, f| Ok(f(&[])?.z()?)).unwrap_or(false);
    let dibujan = tablero::tic(); // sus mods también leen al jugador que se pone al día aquí
    let tics = *HAY.get_or_init(|| conteste("hayTics")) || dibujan;
    if !tics && !apretaron && !conteste("hayMensajes") { return; }
    let quien = h; // al final hay que hablarle
    let h = &*quien;
    let (e, vivo, comida) = (p.entity(), h.living(p.entity()), p.food(h));
    let (donde, giro) = (e.position(h).unwrap_or_default(), e.rotation(h).unwrap_or_default());
    let hora = h.client_session().client_level().and_then(|n| n.game_time(h)).unwrap_or(0);
    let mano = |m| vivo.and_then(|v| v.hand_item(h, m));
    let (llueve, truena) = h.client_session().client_level().and_then(|n| n.weather(h)).unwrap_or_default();
    if tics { lluvia::contar(); }
    let efectos: Vec<String> = vivo.filter(|_| tics).and_then(|v| v.effects(h)).into_iter().flatten().map(|x| (x.id.id(h).to_string(), x.amplifier, x.duration))
        .filter(|x| !x.0.starts_with("minecraft:")).map(|(id, fuerza, dura)| format!("{id},{fuerza},{dura}")).collect();
    let efectos = efectos.join("\n");
    let dicho = mirando(h, || cliente(De::Sesion, "tic", "(DDDFFZLjava/lang/String;IFF[B[BLjava/lang/String;FFZJ)Ljava/lang/String;", |j, llamar| a_texto(j, llamar(&[d(donde[0]), d(donde[1]), d(donde[2]), f(giro[0]), f(giro[1]), z(e.is_shift_key_down(h).unwrap_or(false)),
        obj(&cadena(j, modo(p.game_mode(h)))?), i(comida.map_or(20, |c| c.level)), f(comida.map_or(5.0, |c| c.saturation)), f(vivo.and_then(|v| v.health(h)).unwrap_or(20.0)),
        obj(&en_java(j, h, mano(Hand::Main).as_ref())?), obj(&en_java(j, h, mano(Hand::Off).as_ref())?), obj(&cadena(j, &efectos)?), f(llueve), f(truena), z(tics), l(hora)])?.l()?)));
    if let Some(Some(dicho)) = dicho { comandos::decir(quien, &dicho); }
    if let Some(suena) = cliente(De::Sesion, "suena", "()[B", |j, f| { let b = f(&[])?.l()?; if b.is_null() { Ok(Vec::new()) } else { a_vec(j, b) } }) { lluvia::tocar(quien, &suena); }
    if tics { cuerpo::aprender(); }
}

/// Lo que el cliente sabe de una criatura, escrito como la guardaría Minecraft: qué es, dónde está, su nombre y su oficio.
fn la_que_se_ve(h: &dyn ClientHost, id: u32) -> Option<Compound> {
    let e = h.entity(id)?;
    let texto = |s: &str| Tag::String(s.into());
    let mut c = Compound::from([("id".into(), texto(&e.kind(h)?.id(h).to_string())),
        ("Pos".into(), Tag::List(e.position(h)?.map(|v| Tag::Double(v.to_bits())).into())), ("Rotation".into(), Tag::List(e.rotation(h).unwrap_or_default().map(|v| Tag::Float(v.to_bits())).into()))]);
    if let Some(t) = e.custom_name(h).ok().flatten().and_then(|t| h.text_to_nbt(&t).ok()) { c.insert("CustomName".into(), t); }
    if let Some(m) = h.client_merchant(e) && let Some(oficio) = m.profession(h) {
        c.insert("VillagerData".into(), Tag::Compound(Compound::from([("profession".into(), texto(&oficio)), ("level".into(), Tag::Int(m.level(h).unwrap_or(1))),
            ("type".into(), texto(&m.villager_type(h).unwrap_or_else(|| "minecraft:plains".into())))])));
    }
    Some(c)
}

/// El mismo clic del lado de quien juega, que en Minecraft corre primero: ahí un mod prepara lo que va a mostrar en la pantalla que se abre.
fn criatura_en_el_cliente(h: &dyn ClientHost, mano: Hand, entidad: i32, item: Option<&ItemStack>) -> Option<InteractionResult> {
    let (p, c) = (h.local_player()?, la_que_se_ve(h, u32::try_from(entidad).ok()?)?);
    let (e, vivo) = (p.entity(), h.living(p.entity()));
    let otro = vivo.and_then(|v| v.hand_item(h, if mano == Hand::Off { Hand::Main } else { Hand::Off }));
    let (donde, giro) = (e.position(h).unwrap_or_default(), e.rotation(h).unwrap_or_default());
    let r = mirando(h, || cliente(De::Prediccion, "criatura", "([BIZ[B[BDDDFFZLjava/lang/String;I)I", |j, llamar| Ok(llamar(&[obj(&bytes(j.vm, a_bytes(&c).as_deref())?), i(entidad), z(mano == Hand::Off),
        obj(&en_java(j, h, item)?), obj(&en_java(j, h, otro.as_ref())?), d(donde[0]), d(donde[1]), d(donde[2]), f(giro[0]), f(giro[1]), z(e.is_shift_key_down(h).unwrap_or(false)),
        obj(&cadena(j, modo(p.game_mode(h)))?), i(p.food(h).map_or(20, |c| c.level))])?.i()?)))?;
    resultado(r).filter(|r| *r != InteractionResult::Pass)
}

/// `Hooks::entity_interact` y `ItemPart::item_interact_mob`.
pub fn clic_en_criatura(h: HostSide, que: i32, mano: Hand, entidad: i32, item: Option<&ItemStack>) -> Option<InteractionResult> {
    let h = match h {
        HostSide::Server(h) => h,
        HostSide::Client(h) => return if que == 0 && escuchan(CLIC_CRIATURA) { criatura_en_el_cliente(h, mano, entidad, item) } else { None },
    };
    if que == 0 && !escuchan(CLIC_CRIATURA) || que == 1 && !item.is_some_and(|s| objeto_importa(s, TOCAR)) { return None; }
    let r = con_jugador(h, |j, hora, azar| j.largo(M::TocarCriatura, &[i(que), i(entidad), z(mano == Hand::Off), l(hora), l(azar)]))?;
    resultado(r).filter(|r| *r != InteractionResult::Pass)
}

pub fn pegar(h: &mut dyn ServerHost, e: &HurtEnemyEvent<'_>) {
    if objeto_importa(e.stack, PEGAR) { con_jugador(h, |j, hora, azar| j.largo(M::Pegar, &[i(e.entity as i32), l(hora), l(azar)])); }
}

// ---- Los objetos ----
// Los bits de Bloques.ganchosObjeto(), después de los tres de bloques.rs.

const DURACION: u32 = 1 << 3;
const USO_TIC: u32 = 1 << 4;
const SOLTAR: u32 = 1 << 5;
const BARRA: u32 = 1 << 6;
const LINEAS: u32 = 1 << 7;
const DIBUJO: u32 = 1 << 8;
const TOCAR: u32 = 1 << 9;
const PEGAR: u32 = 1 << 10;
const USO_PROPIO: u32 = 1 << 11;

/// Lo que ya contestó Java de un objeto. Horizon pregunta en cada cuadro, y casi siempre es el mismo.
struct Memoria<T>(Mutex<Vec<(ItemStack, u64, Instant, T)>>);

impl<T: Clone> Memoria<T> {
    const fn nueva() -> Self { Memoria(Mutex::new(Vec::new())) }
    /// `ademas` es lo otro de lo que depende la respuesta, y `vale` cuánto dura.
    fn pedir(&self, s: &ItemStack, ademas: u64, vale: Duration, f: impl FnOnce() -> Option<T>) -> Option<T> {
        let mut v = self.0.lock().unwrap();
        if let Some(n) = v.iter().position(|(t, a, cuando, _)| *a == ademas && cuando.elapsed() < vale && t == s) { return Some(v[n].3.clone()); }
        let r = f()?;
        v.retain(|(t, a, ..)| *a != ademas || t != s);
        if v.len() >= 64 { v.remove(0); }
        v.push((s.clone(), ademas, Instant::now(), r.clone()));
        Some(r)
    }
}
const SIEMPRE: Duration = Duration::from_secs(3600);
const UN_RATO: Duration = Duration::from_millis(300);

/// Llama a una función de esas clases. Se sueltan sus objetos al salir: el hilo que dibuja no vuelve nunca a Java.
fn cliente<T>(de: De, que: &str, firma: &str, f: impl FnOnce(&Java, &dyn Fn(&[jvalue]) -> Result<jni::objects::JValueOwned<'static>>) -> Result<T>) -> Option<T> {
    let (j, c) = (JAVA.get()?.as_ref()?, CLIENTE.get()?);
    let clase = match de { De::Vista => &c.vista, De::Globos => &c.globos, De::Modelo => &c.modelo, De::Sesion => &c.sesion, De::Comandos => &c.comandos, De::Tablero => &c.tablero, De::Avisos => &c.avisos, De::Mirada => &c.mirada, De::Prediccion => &j.prediccion.0 };
    let r = (|| {
        let mut env = jvm::entrar(j.vm)?;
        env.push_local_frame(16)?;
        let r = (|| {
            let clase = <&JClass>::from(clase.as_obj());
            let m = env.get_static_method_id(clase, que, firma).with_context(|| { let _ = env.exception_clear(); format!("falta {que}{firma}") })?;
            let tipo = jni::signature::TypeSignature::from_str(firma)?;
            f(j, &|args| {
                let mut env = jvm::entrar(j.vm)?;
                let r = unsafe { env.call_static_method_unchecked(clase, m, tipo.ret.clone(), args) };
                jvm::revisar(&mut env, r)
            })
        })();
        unsafe { env.pop_local_frame(&JObject::null())? };
        r
    })();
    r.map_err(|e: anyhow::Error| queja(&e.context(format!("en {que}")))).ok()
}

fn a_texto(j: &Java, o: JObject) -> Result<Option<String>> {
    let s = JString::from(o);
    Ok(if s.is_null() { None } else { Some(jvm::entrar(j.vm)?.get_string(&s)?.into()) })
}

fn a_vec(j: &Java, o: JObject) -> Result<Vec<u8>> {
    let r = JByteArray::from(o);
    Ok(if r.is_null() { Vec::new() } else { jvm::entrar(j.vm)?.convert_byte_array(&r)? })
}

fn cuanto_dura(h: &dyn Host, s: &ItemStack) -> Option<i32> {
    static MEMORIA: Memoria<i32> = Memoria::nueva();
    MEMORIA.pedir(s, 0, SIEMPRE, || cliente(De::Vista, "cuantoDura", "([B)I", |j, f| Ok(f(&[obj(&en_java(j, h, Some(s))?)])?.i()?)))
}

/// Al cliente no le contesta nadie si Java todavía está arrancando.
fn ya_importa(s: &ItemStack, bit: u32) -> bool { OBJETOS.get().and_then(|o| o.get(&s.item())).is_some_and(|b| b & bit != 0) }

pub fn duracion(h: &dyn Host, e: &mut UseDurationEvent<'_>) {
    if ya_importa(e.stack, DURACION) && let Some(n) = cuanto_dura(h, e.stack) { e.duration = n; }
}

/// El mod dijo "empieza a usarlo". Horizon lleva el reloj, y desde ahí avisa en cada tic.
pub(super) fn empezar(h: &mut dyn ServerHost, quien: u128, mano: Hand) -> Option<InteractionResult> {
    let vivo = h.player(quien).and_then(|p| h.living(p.entity()))?;
    vivo.start_using_item(h, mano);
    Some(InteractionResult::Consume)
}

/// Lo mismo en el cliente. Si ya se sabe cuánto dura, lo empieza Horizon solo; si no, lo dirá el servidor, y
/// mientras tanto hay que contestar que sí para que no pruebe con la otra mano.
pub(super) fn empezar_en_cliente(h: &dyn Host, s: &ItemStack) -> Option<InteractionResult> {
    if cuanto_dura(h, s).unwrap_or(0) > 0 { None } else { Some(InteractionResult::Consume) }
}

pub fn uso_tic(h: HostSide, e: &OnUseTickEvent<'_>) {
    if e.entity.is_some() || !ya_importa(e.stack, USO_TIC) { return; }
    match h {
        HostSide::Server(h) => {
            let otra = mano_en_uso(h);
            con_jugador(h, |j, hora, azar| j.largo(M::UsoTic, &[z(otra), i(e.remaining), l(hora), l(azar)]));
        }
        HostSide::Client(h) => {
            let Some(p) = h.local_player() else { return };
            let (de, hora) = (p.entity(), h.client_session().client_level().and_then(|n| n.game_time(&*h)).unwrap_or(0));
            let (donde, giro) = (de.position(&*h).unwrap_or_default(), de.rotation(&*h).unwrap_or_default());
            let notas = cliente(De::Vista, "usoTic", "([BZIDDDFFJ)[B", |j, llamar| {
                a_vec(j, llamar(&[obj(&en_java(j, &*h, Some(e.stack))?), z(false), i(e.remaining), d(donde[0]), d(donde[1]), d(donde[2]), f(giro[0]), f(giro[1]), l(hora)])?.l()?)
            });
            if let Some(n) = notas && let Err(x) = crate::vista::hacer(h, &n) { queja(&x.context("al usar algo poco a poco")); }
        }
    }
}

fn mano_en_uso(h: &dyn ServerHost) -> bool { h.acting_player().and_then(|p| h.living(p.entity())).and_then(|v| v.used_item_hand(h)) == Some(Hand::Off) }

pub fn soltar_uso(h: HostSide, e: &mut ReleaseUsingEvent<'_>) {
    let HostSide::Server(h) = h else { return };
    if e.entity.is_some() || !objeto_importa(e.stack, SOLTAR) { return; }
    let otra = mano_en_uso(h);
    if con_jugador(h, |j, hora, azar| j.largo(M::SoltarUso, &[z(otra), i(e.time_left), l(hora), l(azar)])) == Some(1) { e.used = true; }
}

pub fn barra(h: &dyn ClientHost, e: &mut ItemBarEvent<'_>) {
    static MEMORIA: Memoria<i64> = Memoria::nueva();
    if !ya_importa(e.stack, BARRA) { return; }
    // Algunas cuentan cuánto falta para terminar de usarlo, como la de la sartén.
    let quedan = h.local_player().and_then(|p| h.living(p.entity())?.item_use_remaining(h)).unwrap_or(0);
    let n = MEMORIA.pedir(e.stack, quedan as u64, SIEMPRE, || cliente(De::Globos, "barra", "([BI)J", |j, f| Ok(f(&[obj(&en_java(j, h, Some(e.stack))?), i(quedan)])?.j()?)));
    if let Some(n) = n { *e.bar = (n >= 0).then_some(((n >> 32) as i32, n as u32)); }
}

/// La respuesta de un mod a una pregunta de sí o no sobre el dibujo de su objeto. Se hace en cada cuadro.
pub fn pregunta(h: &dyn ClientHost, e: &mut ItemModelPropertyEvent<'_>) {
    static MEMORIA: Memoria<bool> = Memoria::nueva();
    if e.property.starts_with("minecraft:") || !JAVA.get().is_some_and(Option::is_some) { return; }
    let cual = { use std::hash::{DefaultHasher, Hash, Hasher}; let mut x = DefaultHasher::new(); e.property.hash(&mut x); x.finish() };
    if let Some(si) = MEMORIA.pedir(e.stack, cual, UN_RATO, || cliente(De::Modelo, "pregunta", "(Ljava/lang/String;[B)Z", |j, f| Ok(f(&[obj(&cadena(j, e.property)?), obj(&en_java(j, h, Some(e.stack))?)])?.z()?))) { e.value = si; }
}

/// Un objeto que el mod dibuja con código. Horizon guarda la respuesta mientras el objeto no cambie.
pub struct ModeloDeJava;
pub const MODELO_DE_JAVA: &str = "rush:dibujo";
impl SpecialModelRenderer for ModeloDeJava {
    fn extract(&self, h: &dyn ClientHost, s: &ItemStack, config: &Tag) -> Result<Vec<SpecialModelPart>, String> {
        let Tag::Compound(c) = config else { return Err("sin datos".into()) };
        let Some(original) = c.iter().find_map(|(k, v)| match v { Tag::String(v) if k.to_string().is_ok_and(|k| k == "original") => v.to_string().ok(), _ => None }) else { return Err("falta \"original\"".into()) };
        let hora = h.client_session().client_level().and_then(|n| n.game_time(h)).unwrap_or(0);
        let trazos = cliente(De::Modelo, "dibujar", "(Ljava/lang/String;[BJ)[B", |j, f| a_vec(j, f(&[obj(&cadena(j, &original)?), obj(&en_java(j, h, Some(s))?), l(hora)])?.l()?));
        crate::vista::piezas(h, &trazos.unwrap_or_default()).map_err(|e| format!("{e:#}"))
    }
}

/// Las líneas que el objeto agrega a su globo.
pub fn globo(h: &dyn ClientHost, e: &mut TooltipEvent<'_>) {
    static MEMORIA: Memoria<Vec<Text>> = Memoria::nueva();
    if !ya_importa(e.stack, LINEAS) { return; }
    let v = MEMORIA.pedir(e.stack, al_dia(h), UN_RATO, || cliente(De::Globos, "lineas", "([BZ)[B", |j, f| {
        let r = a_vec(j, f(&[obj(&en_java(j, h, Some(e.stack))?), z(false)])?.l()?)?;
        let mut t = pantalla::Lector(&r);
        (0..t.n()?).map(|_| t.texto()).collect()
    }));
    e.lines.extend(v.into_iter().flatten().map(|t| (t, u32::MAX)));
}

/// El globo de cualquier objeto, ya completo. Un mod le explica, por ejemplo, que esa comida les gusta a los perros.
/// Una línea del globo: ya estaba, la escribió un mod, o el mod la dibuja a su manera y mide eso.
#[derive(Clone)]
enum Linea { Era(usize), Texto(Text), Dibujo([f32; 2]) }

/// Horizon arma el globo en dos pasos: primero los textos y después las imágenes. En el primero, cada
/// línea dibujada deja su marca y su medida aquí; en el segundo, la marca se cambia por la imagen.
static DIBUJADAS: Mutex<Option<(ItemStack, bool, bool, Vec<[f32; 2]>)>> = Mutex::new(None);
const MARCA: char = '\u{e52d}';
/// Una imagen la pinta la pieza de algún objeto. Esta va en uno que nadie tiene en la mochila, y la cantidad dice cuál línea es.
pub(super) const MENSAJERO: &str = "minecraft:barrier";
pub(super) struct LineaDibujada;
#[mod_api::horizon_part]
impl ItemPart for LineaDibujada {
    fn tooltip_component_draw(&self, h: &dyn ClientHost, e: &mut TooltipComponentDrawEvent<'_>) {
        static MEMORIA: Memoria<Vec<u8>> = Memoria::nueva();
        let Some((s, avanzado, creativo, _)) = &*DIBUJADAS.lock().unwrap() else { return };
        let (cual, [ancho, alto]) = (e.stack.count() as i32 - 1, e.size.map(|n| n as i32));
        let huella = al_dia(h) << 40 | (ancho as u64 & 0xffff) << 24 | (alto as u64 & 0xffff) << 8 | (cual as u64 & 63) << 2 | u64::from(*avanzado) << 1 | u64::from(*creativo);
        let trazos = MEMORIA.pedir(s, huella, UN_RATO, || cliente(De::Globos, "dibujarLinea", "([BIZZII)[B", |j, f| {
            a_vec(j, f(&[obj(&en_java(j, h, Some(s))?), i(cual), z(*avanzado), z(*creativo), i(ancho), i(alto)])?.l()?)
        }));
        if let Some(t) = trazos && let Err(x) = pantalla::pintar(&t, h, &mut *e.draw, e.origin, &mut Vec::new()) { queja(&x.context("al dibujar una línea de un globo de ayuda")); }
    }
}

/// `Hooks::render_tooltip_gather_components`: el segundo paso.
pub fn armar_globo(h: &dyn ClientHost, e: &mut RenderTooltipGatherComponentsEvent<'_>) {
    let v = DIBUJADAS.lock().unwrap();
    let Some((s, .., medidas)) = &*v else { return };
    if s != e.stack { return; }
    let Some(quien) = Identifier::parse(MENSAJERO).ok().and_then(|n| h.item_key(&n)) else { return };
    let mut cual = 0;
    for x in e.elements.iter_mut() {
        if !matches!(x, TooltipElement::Text(t, _) if pantalla::en_palabras(t, h).contains(MARCA)) { continue; }
        if let (Some(size), Some(s)) = (medidas.get(cual), ItemStack::new(quien, cual as u32 + 1)) { *x = TooltipElement::Image(TooltipImage { source: TooltipImageSource::ItemPart(s), size: *size }); }
        cual += 1;
    }
}

pub fn retocar_globo(h: &dyn ClientHost, e: &mut ItemTooltipEvent<'_>) {
    static MEMORIA: Memoria<Vec<Linea>> = Memoria::nueva();
    static HAY: OnceLock<bool> = OnceLock::new();
    if JAVA.get().is_none_or(Option::is_none) { return; }
    if !*HAY.get_or_init(|| cliente(De::Globos, "hayRetoques", "()Z", |_, f| Ok(f(&[])?.z()?)).unwrap_or(false)) { return; }
    let van: Vec<String> = e.lines.iter().map(|(t, _)| pantalla::en_palabras(t, h).replace('\n', " ")).collect();
    let van = van.join("\n");
    let huella = { use std::hash::{DefaultHasher, Hash, Hasher}; let mut x = DefaultHasher::new(); (&van, e.advanced, e.creative, al_dia(h)).hash(&mut x); x.finish() };
    let v = MEMORIA.pedir(e.stack, huella, UN_RATO, || cliente(De::Globos, "retocar", "([BLjava/lang/String;ZZ)[B", |j, f| {
        let r = a_vec(j, f(&[obj(&en_java(j, h, Some(e.stack))?), obj(&cadena(j, &van)?), z(e.advanced), z(e.creative)])?.l()?)?;
        if r.is_empty() { return Ok(Vec::new()); }
        let mut t = pantalla::Lector(&r);
        (0..t.n()?).map(|_| Ok(match t.n()? { -1 => Linea::Texto(t.texto()?), -2 => Linea::Dibujo([t.n()? as f32, t.n()? as f32]), n => Linea::Era(n as usize) })).collect()
    }));
    let Some(v) = v.filter(|v| !v.is_empty()) else { *DIBUJADAS.lock().unwrap() = None; return };
    let eran = std::mem::take(e.lines);
    let mut medidas = Vec::new();
    *e.lines = v.into_iter().filter_map(|l| match l {
        Linea::Era(n) => eran.get(n).cloned(),
        Linea::Texto(t) => Some((t, u32::MAX)),
        Linea::Dibujo(m) => { medidas.push(m); Some((Text::literal(MARCA), u32::MAX)) }
    }).collect();
    *DIBUJADAS.lock().unwrap() = (!medidas.is_empty()).then(|| (e.stack.clone(), e.advanced, e.creative, medidas));
}

/// Le cuenta a Java en qué idioma juega y si tiene apretada Mayúsculas, Control o Alt, cuando cambian.
/// Devuelve un número para cada situación: lo que un mod contestó en una no sirve en otra.
pub fn al_dia(h: &dyn ClientHost) -> u64 {
    static ANTES: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
    let teclas = h.modifiers().bits & 15;
    if CLIENTE.get().is_some() && ANTES.swap(teclas, Ordering::Relaxed) != teclas { cliente(De::Globos, "teclas", "(I)V", |_, f| f(&[i(teclas as i32)]).map(drop)); }
    idioma(h) << 4 | u64::from(teclas)
}

/// Lo mismo para quien juega en este equipo: el cliente también cuenta cuánto le falta al bloque, y es quien avisa que terminó.
fn velocidad_cliente(h: &dyn ClientHost, e: &mut PlayerBreakSpeedEvent) {
    let (Some(nivel), Some(p)) = (h.client_session().client_level(), h.local_player()) else { return };
    let ([x, y, w], ahora, quien) = (e.pos, e.new_speed, p.entity());
    let Some(s) = nivel.block_state(h, e.pos) else { return };
    let item = h.living(quien).and_then(|v| v.hand_item(h, Hand::Main));
    let (donde, giro) = (quien.position(h).unwrap_or_default(), quien.rotation(h).unwrap_or_default());
    let r = mirando(h, || cliente(De::Prediccion, "velocidad", "(IIIIF[BDDDFFZLjava/lang/String;I)F", |j, llamar| Ok(llamar(&[i(x), i(y), i(w), i(numero(s)), f(ahora),
        obj(&en_java(j, h, item.as_ref())?), d(donde[0]), d(donde[1]), d(donde[2]), f(giro[0]), f(giro[1]), z(quien.is_shift_key_down(h).unwrap_or(false)),
        obj(&cadena(j, modo(p.game_mode(h)))?), i(p.food(h).map_or(20, |c| c.level))])?.f()?)));
    if let Some(r) = r { e.new_speed = r; }
}

/// Una tecla, por su nombre, o un botón del ratón, por su número: el jugador lo apretó o lo soltó.
pub fn aprieta(tecla: Option<&str>, boton: i32, abajo: bool) {
    if CLIENTE.get().is_none() { return; }
    cliente(De::Globos, "aprieta", "(Ljava/lang/String;IZ)V", |j, f| {
        let nombre = match tecla { Some(t) => JObject::from(cadena(j, t)?), None => JObject::null() };
        f(&[obj(&nombre), i(boton), z(abajo)]).map(drop)
    });
}

fn idioma(h: &dyn ClientHost) -> u64 {
    static ULTIMO: Mutex<(String, u64)> = Mutex::new((String::new(), 0));
    let mut u = ULTIMO.lock().unwrap();
    if CLIENTE.get().is_some() && let Some(c) = h.client_session().client_language().filter(|c| *c != u.0) {
        cliente(De::Globos, "idioma", "(Ljava/lang/String;)V", |j, f| f(&[obj(&cadena(j, &c)?)]).map(drop));
        *u = (c, u.1 + 1);
    }
    u.1
}

pub fn tamano_del_dibujo(h: &dyn ClientHost, s: &ItemStack) -> Option<[f32; 2]> {
    static MEMORIA: Memoria<i64> = Memoria::nueva();
    if !ya_importa(s, DIBUJO) { return None; }
    let n = MEMORIA.pedir(s, al_dia(h), SIEMPRE, || cliente(De::Globos, "tamano", "([B)J", |j, f| Ok(f(&[obj(&en_java(j, h, Some(s))?)])?.j()?)))?;
    let t = [(n >> 32) as f32, n as i32 as f32];
    (n >= 0 && t[0] > 0.0 && t[1] > 0.0).then_some(t)
}

pub fn dibujar_en_globo(h: &dyn ClientHost, e: &mut TooltipComponentDrawEvent<'_>) {
    static MEMORIA: Memoria<Vec<u8>> = Memoria::nueva();
    if !ya_importa(e.stack, DIBUJO) { return; }
    let trazos = MEMORIA.pedir(e.stack, al_dia(h), SIEMPRE, || cliente(De::Globos, "dibujar", "([BII)[B", |j, f| {
        a_vec(j, f(&[obj(&en_java(j, h, Some(e.stack))?), i(e.size[0] as i32), i(e.size[1] as i32)])?.l()?)
    }));
    if let Some(t) = trazos && let Err(x) = pantalla::pintar(&t, h, &mut *e.draw, e.origin, &mut Vec::new()) { queja(&x.context("al dibujar en un globo de ayuda")); }
}

/// ¿Puede comer sin hambre? Un efecto de un mod puede permitirlo.
pub fn puede_comer(h: &dyn Host, e: &CanEatWithPlayerEvent<'_>) -> Option<bool> {
    if e.vanilla_can_eat || ESCUCHAN.get().is_none_or(|b| b & COMER == 0) { return None; }
    let efectos: Vec<String> = h.living(e.player.entity())?.effects(h)?.iter().map(|x| x.id.id(h).to_string()).filter(|x| !x.starts_with("minecraft:")).collect();
    if efectos.is_empty() { return None; }
    cliente(De::Vista, "puedeComer", "(Ljava/lang/String;Z)Z", |j, f| Ok(f(&[obj(&cadena(j, &efectos.join(" "))?), z(false)])?.z()?)).filter(|si| *si)
}

// ---- Los bloques ----

pub fn comparador(h: &dyn LevelHost, e: &mut AnalogOutputEvent) {
    if !aqui(&e.dimension) || !le_importa(e.state, COMPARADOR) { return; }
    if let Some(n) = entrar(mano_lee(h), false, |j, hora| j.entero(M::Comparador, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), i(lado(e.face)), l(hora)])) { e.output = n; }
}

/// `Hooks::neighbor_notify`: pasa con cada cambio del mundo, así que lo primero es ver si a alguien le importa.
pub fn avisa_vecinos(h: &dyn LevelHost, e: &NeighborNotifyEvent) {
    if ESCUCHAN.get().is_none_or(|b| b & VECINOS == 0) || !aqui(&e.dimension) { return; }
    entrar(mano_lee(h), false, |j, hora| j.nada(M::AvisaVecinos, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), i(e.skipped_side.map_or(-1, lado)), l(hora)]));
}

/// `Hooks::player_break_speed`: en cada tic que alguien pica. En una partida de un jugador lo pregunta solo el servidor.
pub fn velocidad(h: HostSide, e: &mut PlayerBreakSpeedEvent) {
    if ESCUCHAN.get().is_none_or(|b| b & VELOCIDAD == 0) { return; }
    let h = match h { HostSide::Server(h) => h, HostSide::Client(h) => return velocidad_cliente(h, e) };
    let Some((m, quien)) = el_que_actua(h) else { return };
    let Mano::Todo(_, nivel) = m else { return };
    let ([x, y, w], ahora) = (e.pos, e.new_speed);
    let Some(s) = nivel.block_state(h_de(m), e.pos.into()) else { return };
    let r = entrar(m, true, |j, hora| {
        if !presentar(j, h_de(m), quien)? { bail!("no se encontró al que pica"); }
        Ok(j.llamar(M::Velocidad, Primitive::Float, &[i(x), i(y), i(w), i(numero(s)), f(ahora), l(hora)])?.f()?)
    });
    if let Some(r) = r { e.new_speed = r; }
}

pub fn copiar(h: &dyn Host, e: &CloneItemStackEvent<'_>) -> Option<ItemStack> {
    if !aqui(&e.dimension) || !le_importa(e.state, COPIAR) { return None; }
    let nivel = h.level(SUPERFICIE)?;
    entrar(mano_mira(h, nivel), false, |j, hora| j.bytes(M::Copiar, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), z(e.include_data), l(hora)]))?
        .and_then(|b| de_bytes(&b)).and_then(|c| ItemStack::from_nbt(h, &c))
}

/// El daño de la caída llega calculado, y el bloque lo cambia. Lo que el bloque le haga al mundo queda para el final del tic.
pub fn caer(h: &mut dyn LevelRandomHost, e: &mut FallOnEvent<'_>) {
    if e.dimension != SUPERFICIE || !le_importa(e.state, CAER) { return; }
    let r = entrar(mano_azar(h), false, |j, hora| {
        let quien = cadena(j, e.kind)?;
        Ok(j.llamar(M::Caer, Primitive::Float, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), obj(&quien), d(e.distance), f(e.damage), l(hora)])?.f()?)
    });
    if let Some(n) = r { e.damage = n; }
}

pub fn dentro(h: &mut dyn LevelRandomHost, e: &mut EntityInsideEvent<'_>) {
    if e.dimension != SUPERFICIE || !le_importa(e.state, DENTRO) { return; }
    let r = entrar(mano_azar(h), false, |j, hora| {
        let env = jvm::entrar(j.vm)?;
        let quien = cadena(j, e.kind)?;
        let r = jni::objects::JFloatArray::from(j.llamar_(M::Dentro, ReturnType::Array, &[i(e.pos.x), i(e.pos.y), i(e.pos.z), i(numero(e.state)), obj(&quien), z(e.precise), l(hora)])?.l()?);
        if r.is_null() { return Ok(Vec::new()); }
        let mut v = vec![0.0; env.get_array_length(&r)? as usize];
        env.get_float_array_region(&r, 0, &mut v)?;
        Ok(v)
    });
    for v in r.unwrap_or_default().chunks_exact(4) {
        let tres = [v[1] as f64, v[2] as f64, v[3] as f64];
        e.effects.run_before(InsideEffect::Freeze, match v[0] as i32 {
            1 => EntityWrite::StuckIn(tres),
            2 => EntityWrite::Hurt { source: None, amount: v[1] },
            3 => EntityWrite::SetMovement(tres),
            _ => EntityWrite::ResetFallDistance,
        });
    }
}

/// Alguien parado sobre un bloque. Ese aviso llega con el juego ocupado moviéndolo, así que se atiende al final del tic.
static PISADAS: Mutex<Vec<(i32, bool, BlockState, [i32; 3])>> = Mutex::new(Vec::new());
pub fn pisar(e: &BlockStepOnEvent<'_>) {
    if e.dimension == SUPERFICIE && le_importa(e.state, PISAR) { PISADAS.lock().unwrap().push((e.entity, e.kind == "minecraft:player", e.state, e.position)); }
}

pub(super) fn fin_del_tick(h: &mut dyn ServerHost, nivel: LevelRef) {
    recordar_efectos(h, nivel);
    golpes::fin_del_tic(h, nivel);
    presencia::contar(h, false);
    for (id, es_jugador, s, p) in std::mem::take(&mut *PISADAS.lock().unwrap()) {
        let quien = if es_jugador { let Some(q) = jugador_con(h, nivel, id as u32) else { continue }; Some(q) } else { None };
        let m = mano_todo(h, nivel);
        mover(m, |j, hora, azar| {
            if let Some(q) = quien && !presentar(j, h_de(m), q)? { bail!("no se encontró al jugador"); }
            j.largo(M::Pisar, &[i(p[0]), i(p[1]), i(p[2]), i(numero(s)), i(if es_jugador { -1 } else { id }), l(hora), l(azar)])
        });
    }
}

fn rareza<T>(s: BlockState, f: impl FnOnce(&Rarezas, i32) -> Option<T>) -> Option<T> {
    java();
    f(RAREZAS.get()?, TABLA.get()?.a_minecraft.get(&s.block())?.get(s.ordinal() as usize).copied()?)
}
pub fn fuego(e: &FireOddsEvent) -> Option<(i32, i32)> { rareza(e.state, |r, n| r.fuego.get(&n).copied()) }
pub fn por_donde(e: &BlockPathTypeEvent) -> Option<PathType> { rareza(e.state, |r, n| r.camino.get(&n).copied()) }
pub fn humo(e: &SmokeSourceEvent) -> Option<bool> { rareza(e.state, |r, n| r.humo.contains(&n).then_some(true)) }

/// ¿Se une esa cerca al bloque? No depende del lugar, así que se pregunta una vez por cada combinación.
pub fn se_une(e: &CanBeConnectedToEvent) -> Option<bool> {
    static SABIDAS: Mutex<Option<HashMap<(i32, i32, i32, bool), i32>>> = Mutex::new(None);
    let j = java()?;
    TABLA.get()?;
    let k = (numero(e.connector), numero(e.state), lado(e.direction), e.face_solid);
    let n = *SABIDAS.lock().unwrap().get_or_insert_default().entry(k)
        .or_insert_with(|| j.entero(M::SeUne, &[i(k.0), i(k.1), i(k.2), z(k.3)]).unwrap_or_else(|x| { queja(&x); -1 }));
    (n >= 0).then_some(n == 1)
}

pub fn dispensador(h: &mut dyn ServerHost, e: &DispenserActsEvent<'_>) -> Option<Dispensed> {
    if !escuchan(DISPENSADOR) || e.dimension != SUPERFICIE { return None; }
    let nivel = h.level(SUPERFICIE)?;
    let m = mano_todo(h, nivel);
    let r = entrar(m, true, |j, hora| { let s = en_java(j, h_de(m), Some(e.stack))?; j.bytes(M::Dispensador, &[i(e.pos[0]), i(e.pos[1]), i(e.pos[2]), obj(&s), l(hora)]) })??;
    // Lo que haya sonado ya lo mandó el código del mod.
    Some((if r.len() > 1 { de_bytes(&r[1..]).and_then(|c| ItemStack::from_nbt(&*h_de(m), &c)) } else { None }, 0))
}

pub fn botin(h: &mut dyn ServerHost, e: &mut LootDropsEvent<'_>) {
    let c = e.context;
    if !escuchan(BOTIN) || c.dimension != SUPERFICIE { return; }
    let Some(nivel) = h.level(SUPERFICIE) else { return };
    let m = mano_todo(h, nivel);
    let r = entrar(m, true, |j, hora| {
        let h = h_de(m);
        let conocido = match c.player { Some(q) => presentar(j, h, q)?, None => false };
        let mut cosas = Vec::new();
        for s in e.drops.iter() { let b = s.to_nbt(&*h).and_then(|t| a_bytes(&t)).context("un botín que Java no entiende")?; cosas.extend((b.len() as i32).to_be_bytes()); cosas.extend(b); }
        let args = [cadena(j, c.table)?, cadena_o_nada(j, c.entity.map(|x| x.1))?, cadena_o_nada(j, c.damage_source.as_ref().map(|x| x.damage_type))?,
            en_java(j, &*h, c.tool.or(c.weapon))?, bytes(j.vm, Some(&cosas))?];
        j.bytes(M::Botin, &[obj(&args[0]), obj(&args[1]), i(c.block.map_or(0, |b| numero(b.1))), z(conocido), obj(&args[2]),
            d(c.origin[0]), d(c.origin[1]), d(c.origin[2]), obj(&args[3]), obj(&args[4]), l(hora)])
    });
    let Some(Some(r)) = r else { return };
    let (mut resto, mut v) = (&r[..], Vec::new());
    while let Some((n, r)) = resto.split_first_chunk::<4>() {
        let Some((b, r)) = r.split_at_checked(i32::from_be_bytes(*n) as usize) else { break };
        v.extend(de_bytes(b).and_then(|c| ItemStack::from_nbt(&*h_de(m), &c)));
        resto = r;
    }
    *e.drops = v;
}

// ---- Lo que les pasa a las criaturas ----

/// Un aldeano decide si renueva su mercancía. `false` es que Java no está.
pub fn repone(h: &mut dyn ServerHost, quien: u32, dia_visto: i64) -> bool {
    let Some(nivel) = h.level(SUPERFICIE) else { return false };
    mover(mano_todo(h, nivel), |j, hora, azar| j.largo(M::Repone, &[i(quien as i32), l(dia_visto), l(hora), l(azar)])).is_some()
}

// ---- Los proyectiles ----

pub fn escuchar_proyectiles(e: &mut HearsProjectileImpactsEvent) { e.hears |= PROYECTILES.get().is_some_and(|p| !p.is_empty()); }

pub fn impacto(h: &mut dyn ServerHost, e: &ProjectileImpactEvent<'_>) {
    if e.dimension != SUPERFICIE || !PROYECTILES.get().is_some_and(|p| p.contains(e.kind)) { return; }
    let Some(nivel) = h.level(SUPERFICIE) else { return };
    let victima = e.entity.filter(|_| e.entity_kind == "minecraft:player").and_then(|n| jugador_con(h, nivel, n));
    let lanzo = jugador_con(h, nivel, e.owner);
    let m = mano_todo(h, nivel);
    mover(m, |j, hora, azar| {
        // Java recibe a un solo jugador. Si uno le pegó a otro, importa a quién.
        if let Some(q) = victima.or(lanzo) && !presentar(j, h_de(m), q)? { bail!("no se encontró al jugador"); }
        let clase = cadena(j, e.kind)?;
        j.largo(M::Impacto, &[obj(&clase), i(e.entity.map_or(0, |n| n as i32)), z(victima.is_some()), z(lanzo.is_some() && (victima.is_none() || victima == lanzo)),
            i(e.block[0]), i(e.block[1]), i(e.block[2]), i(lado_de(e.face)), d(e.at[0]), d(e.at[1]), d(e.at[2]), l(hora), l(azar)])
    });
}

// ---- Los efectos ----

struct Efecto { id: String, dura: i32, fuerza: i32, ambiente: bool, se_ve: bool, icono: bool }
thread_local! {
    /// Los efectos de cada jugador, como estaban al final del tic anterior: en el turno de un efecto no se pueden leer.
    static TIENEN: RefCell<HashMap<u128, Vec<Efecto>>> = RefCell::new(HashMap::new());
    static CAMBIOS: RefCell<Vec<(i32, String, f32, f32)>> = const { RefCell::new(Vec::new()) };
}

fn recordar_efectos(h: &dyn ServerHost, nivel: LevelRef) {
    let mut todos = HashMap::new();
    for p in nivel.online_players(h).unwrap_or_default() {
        let v = h.living(p.entity()).and_then(|v| v.effects(h)).unwrap_or_default();
        if v.is_empty() { continue; }
        todos.insert(p.uuid(), v.iter().map(|e| Efecto { id: e.id.id(h).to_string(), dura: e.duration, fuerza: e.amplifier, ambiente: e.ambient, se_ve: e.visible, icono: e.show_icon }).collect());
    }
    TIENEN.set(todos);
}

pub fn efecto_toca(h: &dyn Host, e: &mut ShouldApplyEffectTickThisTickEvent) {
    let Some(j) = java() else { return };
    let r = cadena(j, &e.effect.id(h)).and_then(|id| {
        let r = j.sino(M::EfectoToca, &[obj(&id), i(e.tick_count), i(e.amplifier)]);
        jvm::entrar(j.vm)?.delete_local_ref(id)?;
        r
    });
    match r { Ok(si) => e.apply |= si, Err(x) => queja(&x) }
}

pub fn efecto_tic(h: &dyn Host, e: &mut ApplyEffectTickEvent<'_>) {
    if e.dimension != SUPERFICIE { return; }
    let Some(nivel) = h.level(SUPERFICIE) else { return };
    let jugador = if e.entity.is_none() { let Some(p) = h.acting_player() else { return }; Some(p) } else { None };
    let clase = match e.entity { Some(n) => match h.entity(n as u32).and_then(|x| x.kind(h)) { Some(k) => Some(k.id(h).to_string()), None => return }, None => None };
    CAMBIOS.with(|c| c.borrow_mut().clear());
    let r = entrar(mano_mira(h, nivel), true, |j, hora| {
        if let Some(p) = jugador {
            let (q, c) = (p.uuid(), e.food.map_or((20, 5.0, 0.0), |c| (c.level, c.saturation, c.exhaustion)));
            let donde = p.entity().position(h).unwrap_or_default();
            let modo = cadena(j, modo(p.game_mode(h)))?;
            j.nada(M::Jugador, &[l((q >> 64) as i64), l(q as i64), d(donde[0]), d(donde[1]), d(donde[2]), f(0.0), f(0.0), z(false), obj(&modo), i(0),
                i(c.0), f(c.1), f(c.2), f(e.health)])?;
            TIENEN.with(|t| -> Result<()> {
                for x in t.borrow().get(&q).into_iter().flatten() {
                    let id = cadena(j, &x.id)?;
                    j.nada(M::Efecto, &[obj(&id), i(x.dura), i(x.fuerza), z(x.ambiente), z(x.se_ve), z(x.icono)])?;
                }
                Ok(())
            })?;
        }
        let (cual, clase) = (cadena(j, &e.effect.id(h))?, cadena_o_nada(j, clase.as_deref())?);
        j.sino(M::EfectoTic, &[obj(&cual), i(e.amplifier), obj(&clase), f(e.health), l(hora)])
    });
    if r == Some(false) { e.keep = false; }
    for (que, tipo, a, b) in CAMBIOS.take() {
        match que { 0 => e.heal(a), 1 => e.hurt(&tipo, a), 2 => e.add_exhaustion(a), _ => e.eat(a as i32, b) }
    }
}

// ---- Lo que hace Java (horizon.juego.Salidas) ----

fn todo() -> Option<(&'static mut dyn ServerHost, LevelRef)> { match mano()? { Mano::Todo(h, l) => Some((unsafe { &mut *h }, l)), _ => None } }

/// -1 es el jugador que está usando algo, y 0 nadie.
fn cual(h: &dyn ServerHost, id: i32) -> Option<EntityRef> { if id < 0 { h.player(QUIEN.get()).map(|p| p.entity()) } else if id == 0 { None } else { h.entity(id as u32) } }

extern "system" fn criatura(env: JNIEnv, _: JClass, id: jint) -> jbyteArray {
    let r = todo().and_then(|(h, _)| {
        let e = h.entity(id as u32)?;
        let clase = e.kind(&*h)?.id(&*h).to_string();
        let mut c = e.nbt(h)?;
        c.insert("id".into(), Tag::String(clase.as_str().into()));
        Some(c)
    });
    r.map_or(std::ptr::null_mut(), |c| a_java(&env, &c))
}

extern "system" fn cerca(env: JNIEnv, _: JClass, x0: jdouble, y0: jdouble, z0: jdouble, x1: jdouble, y1: jdouble, z1: jdouble, solo_cosas: jboolean) -> jintArray {
    let v: Vec<i32> = todo().and_then(|(h, n)| {
        let v = n.entities_in(&*h, [x0, y0, z0], [x1, y1, z1])?;
        Some(v.into_iter().filter(|e| if solo_cosas != 0 { h.item_entity(*e).is_some() } else { e.kind(&*h).is_some_and(|k| k.id(&*h) != "minecraft:player") }).map(|e| e.id() as i32).collect())
    }).unwrap_or_default();
    let Ok(a) = env.new_int_array(v.len() as i32) else { return std::ptr::null_mut() };
    let _ = env.set_int_array_region(&a, 0, &v);
    a.into_raw()
}

extern "system" fn herir(mut env: JNIEnv, _: JClass, id: jint, tipo: JString, cuanto: jfloat, directo: jint, quien: jint) {
    let (tipo, Some((h, _))) = (texto(&mut env, &tipo), todo()) else { return };
    let (directo, quien) = (cual(h, directo), cual(h, quien));
    if let Some(e) = cual(h, id) { e.hurt(h, &tipo, cuanto, directo, quien); }
}

extern "system" fn vida(_: JNIEnv, _: JClass, id: jint, cuanta: jfloat) {
    let Some((h, _)) = todo() else { return };
    if let Some(v) = cual(h, id).and_then(|e| h.living(e)) { v.set_health(h, cuanta); }
}

extern "system" fn empujar(_: JNIEnv, _: JClass, id: jint, x: jdouble, y: jdouble, z: jdouble) {
    let Some((h, _)) = todo() else { return };
    if let Some(e) = cual(h, id) { e.set_velocity(h, [x, y, z]); }
}

extern "system" fn efecto_en(mut env: JNIEnv, _: JClass, id: jint, nombre: JString, dura: jint, fuerza: jint, ambiente: jboolean, se_ve: jboolean, icono: jboolean) {
    let (nombre, Some((h, _))) = (texto(&mut env, &nombre), todo()) else { return };
    let (Some(k), Some(v)) = (h.effect_key(&nombre), cual(h, id).and_then(|e| h.living(e))) else { return };
    if dura == 0 { v.remove_effect(h, k); } else { v.add_effect(h, &ActiveEffect::new(k, dura, fuerza, ambiente != 0, se_ve != 0, icono != 0)); }
}

extern "system" fn datos_de(env: JNIEnv, _: JClass, id: jint, datos: JByteArray) {
    let Some((h, _)) = todo() else { return };
    let Some(c) = env.convert_byte_array(&datos).ok().and_then(|b| de_bytes(&b)) else { return };
    if let Some(e) = cual(h, id) { e.merge_nbt(h, c); }
}

extern "system" fn desaparecer(_: JNIEnv, _: JClass, id: jint) {
    let Some((h, _)) = todo() else { return };
    if let Some(e) = cual(h, id) { e.discard(h); }
}

extern "system" fn en_el_suelo(mut env: JNIEnv, _: JClass, id: jint, item: JByteArray) {
    let Some((h, _)) = todo() else { return };
    let Some(e) = cual(h, id) else { return };
    match objeto(&mut env, &item, Some(&*h)) {
        Some(s) => if let Some(i) = h.item_entity(e) && let Err(x) = i.set_stack(h, s) { queja(&anyhow::anyhow!("no se pudo cambiar una cosa del suelo: {x:?}")); },
        None => { e.discard(h); }
    }
}

extern "system" fn lanzar(mut env: JNIEnv, _: JClass, clase: JString, item: JByteArray, x: jdouble, y: jdouble, z: jdouble) -> jboolean {
    let (clase, Some((h, _))) = (texto(&mut env, &clase), todo()) else { return 0 };
    let (Some(s), Ok(clase)) = (objeto(&mut env, &item, Some(&*h)), Identifier::parse(&clase)) else { return 0 };
    let Some(v) = h.player(QUIEN.get()).and_then(|p| h.living(p.entity())) else { return 0 };
    let Some(p) = h.spawn_projectile_from_rotation(v, &clase, &s, 0.0, (x * x + y * y + z * z).sqrt() as f32, 0.0) else { return 0 };
    p.entity().set_velocity(h, [x, y, z]); // el azar del tiro ya lo puso el mod
    1
}

extern "system" fn cambio_de_efecto(mut env: JNIEnv, _: JClass, que: jint, tipo: JString, a: jfloat, b: jfloat) {
    let tipo = texto(&mut env, &tipo);
    CAMBIOS.with(|c| c.borrow_mut().push((que, tipo, a, b)));
}

extern "system" fn avisar_comparadores(_: JNIEnv, _: JClass, x: jint, y: jint, z: jint, estado: jint) {
    if let (Some((h, l)), Some(s)) = (todo(), de_numero(estado)) { let _ = l.update_neighbors(h, [x, y, z], s, NeighbourUpdate::OutputSignal); }
}

/// Java parte en dos el número de cada quien.
fn uuid(alto: jlong, bajo: jlong) -> u128 { (alto as u64 as u128) << 64 | bajo as u64 as u128 }

extern "system" fn donde(env: JNIEnv, _: JClass, alto: jlong, bajo: jlong) -> jdoubleArray {
    let quien = uuid(alto, bajo);
    let r = todo().and_then(|(h, nivel)| {
        let p = h.player(quien).filter(|p| p.level(&*h) == Some(nivel))?.entity();
        let ([x, y, w], [giro, inclinacion]) = (p.position(&*h)?, p.rotation(&*h)?);
        let a = env.new_double_array(5).ok()?;
        env.set_double_array_region(&a, 0, &[x, y, w, giro as f64, inclinacion as f64]).ok()?;
        Some(a.into_raw())
    });
    r.unwrap_or(std::ptr::null_mut())
}

extern "system" fn aviso(mut env: JNIEnv, _: JClass, alto: jlong, bajo: jlong, json: JString, sobre_la_barra: jboolean) {
    let (json, Some((h, _))) = (texto(&mut env, &json), todo()) else { return };
    let Some(p) = h.player(uuid(alto, bajo)) else { return };
    let t = texto_de(&json);
    let _ = if sobre_la_barra != 0 { p.action_bar(h, t) } else { p.tell(h, t) };
}

fn texto_de(json: &str) -> Text { mod_api::serde_json::from_str(json).map(|v| de_json(&v)).unwrap_or_else(|_| Text::literal(json)) }

/// Un texto de Minecraft escrito en JSON.
fn de_json(v: &Value) -> Text {
    let s = |k: &str| v[k].as_str().map(str::to_owned);
    if let Some(t) = v.as_str() { return Text::literal(t); }
    if let Some(l) = v.as_array() { return l.iter().map(de_json).reduce(Text::append).unwrap_or_else(|| Text::literal("")); }
    let mut t = match s("translate") {
        Some(k) => {
            let args = v["with"].as_array().into_iter().flatten().map(|a| if a.is_object() || a.is_string() { de_json(a) } else { Text::literal(a.to_string()) }).collect();
            match s("fallback") { Some(f) => Text::translate_with_fallback(k, f, args), None => Text::translate(k, args) }
        }
        None => Text::literal(s("text").unwrap_or_default()),
    };
    t.style.color = s("color");
    let si = |k: &str| v[k].as_bool();
    (t.style.bold, t.style.italic, t.style.underlined, t.style.strikethrough, t.style.obfuscated) = (si("bold"), si("italic"), si("underlined"), si("strikethrough"), si("obfuscated"));
    v["extra"].as_array().into_iter().flatten().map(de_json).fold(t, Text::append)
}

pub(super) fn funciones() -> Vec<NativeMethod> {
    let n = |nombre: &str, firma: &str, f: *mut c_void| NativeMethod { name: nombre.into(), sig: firma.into(), fn_ptr: f };
    vec![
        n("criatura", "(I)[B", criatura as *mut c_void),
        n("cerca", "(DDDDDDZ)[I", cerca as *mut c_void),
        n("herir", "(ILjava/lang/String;FII)V", herir as *mut c_void),
        n("vida", "(IF)V", vida as *mut c_void),
        n("empujar", "(IDDD)V", empujar as *mut c_void),
        n("efectoEn", "(ILjava/lang/String;IIZZZ)V", efecto_en as *mut c_void),
        n("datosDe", "(I[B)V", datos_de as *mut c_void),
        n("desaparecer", "(I)V", desaparecer as *mut c_void),
        n("enElSuelo", "(I[B)V", en_el_suelo as *mut c_void),
        n("lanzar", "(Ljava/lang/String;[BDDD)Z", lanzar as *mut c_void),
        n("cambioDeEfecto", "(ILjava/lang/String;FF)V", cambio_de_efecto as *mut c_void),
        n("avisarComparadores", "(IIII)V", avisar_comparadores as *mut c_void),
        n("aviso", "(JJLjava/lang/String;Z)V", aviso as *mut c_void),
        n("contestar", "(Ljava/lang/String;Z)V", comandos::contestar as *mut c_void),
        n("donde", "(JJ)[D", donde as *mut c_void),
    ]
}

// ---- Recetas de la mesa que un mod resuelve con código ----

/// A una receta Horizon no le dice en qué partida está, así que los nombres de los objetos se aprenden al empezar.
static NOMBRES: OnceLock<(HashMap<ItemKey, String>, HashMap<String, ItemKey>)> = OnceLock::new();
pub fn aprender_nombres(h: &dyn Host) {
    NOMBRES.get_or_init(|| {
        let v: Vec<_> = h.item_keys().into_iter().map(|k| (k, k.id(h))).collect();
        (v.iter().cloned().collect(), v.into_iter().map(|(k, n)| (n, k)).collect())
    });
}

fn escribir_objeto(s: &ItemStack) -> Option<Vec<u8>> {
    let mut c = Compound::new();
    c.insert("id".into(), Tag::String(NOMBRES.get()?.0.get(&s.item())?.as_str().into()));
    c.insert("count".into(), Tag::Int(s.count() as i32));
    let mut p = s.components().map(|p| p.as_nbt().clone()).unwrap_or_default();
    if let Some(d) = s.damage_component() { p.insert("minecraft:damage".into(), Tag::Int(d as i32)); }
    if !p.is_empty() { c.insert("components".into(), Tag::Compound(p)); }
    a_bytes(&c)
}
fn leer_objeto(b: &[u8]) -> Option<ItemStack> {
    let c = de_bytes(b)?;
    let Tag::String(id) = c.get(&"id".into())? else { return None };
    let cuantos = match c.get(&"count".into()) { Some(Tag::Int(n)) => *n as u32, Some(Tag::Byte(n)) => *n as u32, _ => 1 };
    let mut s = ItemStack::new(*NOMBRES.get()?.1.get(&*id.to_string_lossy())?, cuantos)?;
    if let Some(Tag::Compound(p)) = c.get(&"components".into()) { s.set_components(p.clone()).ok()?; }
    Some(s)
}

/// Un formato de receta propio de un mod (`mod:masa`). Quien decide si sirve, qué sale y qué queda es el mod.
pub struct RecetaDeJava(pub String);
impl RecetaDeJava {
    fn preguntar(&self, que: i32, json: &str, g: &CraftingGrid) -> Option<Vec<u8>> {
        let mut v: serde_json::Value = serde_json::from_str(json).ok()?;
        v["type"] = self.0.clone().into();
        let mut casillas = Vec::new();
        for c in &g.cells {
            let b = match c { Some(s) => escribir_objeto(s)?, None => Vec::new() };
            casillas.extend((b.len() as i32).to_be_bytes());
            casillas.extend(b);
        }
        cliente(De::Vista, "receta", "(ILjava/lang/String;II[B)[B", |j, f| a_vec(j, f(&[i(que), obj(&cadena(j, &v.to_string())?), i(g.width as i32), i(g.height as i32), obj(&bytes(j.vm, Some(&casillas))?)])?.l()?))
            .filter(|b| !b.is_empty())
    }
}
impl CraftingRecipeKindV2 for RecetaDeJava {
    type Value = String;
    fn codec(&self) -> Option<CraftingRecipeCodec<String>> { Some(CraftingRecipeCodec::wire()) }
    fn decode(&self, json: &str) -> Result<String, String> { Ok(json.to_string()) }
    fn write(&self, v: &String) -> Result<String, String> { Ok(v.clone()) }
    fn matches(&self, _: &dyn LoopContext, v: &String, g: CraftingGrid) -> bool { g.cells.iter().any(Option::is_some) && self.preguntar(0, v, &g).is_some() }
    fn assemble(&self, _: &dyn LoopContext, v: &String, g: CraftingGrid) -> Option<ItemStack> { leer_objeto(&self.preguntar(1, v, &g)?) }
    fn remaining_items(&self, _: &dyn CraftingRemainders, v: &String, g: CraftingGrid) -> Option<Vec<Option<ItemStack>>> {
        let b = self.preguntar(2, v, &g)?;
        let mut r = &b[..];
        g.cells.iter().map(|_| {
            let (n, resto) = r.split_first_chunk::<4>()?;
            let (o, resto) = resto.split_at_checked(i32::from_be_bytes(*n) as usize)?;
            r = resto;
            Some(if o.is_empty() { None } else { Some(leer_objeto(o)?) })
        }).collect()
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn texto_en_json() {
        let v = mod_api::serde_json::from_str(r#"{"translate":"a.b","with":["x",3],"color":"red","extra":[{"text":"fin","bold":true}]}"#).unwrap();
        let t = de_json(&v);
        assert_eq!(t.style.color.as_deref(), Some("red"));
        assert_eq!(t.children.len(), 1);
        assert_eq!(t.children[0].style.bold, Some(true));
    }

    #[test]
    fn caminos_con_su_nombre_de_minecraft() {
        assert!(matches!(camino("DAMAGE_FIRE"), Some(PathType::Fire)));
        assert!(camino("NO_EXISTE").is_none());
    }
}
