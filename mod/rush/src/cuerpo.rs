//! Las teclas que agregan los mods, y el cuerpo del jugador cuando un mod lo pone de otra manera (`horizon.juego.Cuerpo`).

use super::*;
use std::sync::atomic::{AtomicI32, Ordering::Relaxed};

const MOD: &str = "rush";

// ---- Las teclas ----

/// Cómo se llama cada una, y si estaba apretada en el tic anterior.
static TECLAS: Mutex<Vec<(String, bool)>> = Mutex::new(Vec::new());

/// `tecla|key.crawl|key.keyboard.left.alt|key.category.minecraft.movement`. Quedan en Opciones > Controles, y ahí se cambian.
pub fn registrar(r: &mut dyn Registrar, lista: &str) {
    let mut v = Vec::new();
    for l in lista.lines() {
        let &["tecla", nombre, tecla, grupo] = &l.split('|').collect::<Vec<_>>()[..] else { continue };
        r.register_key_mapping(KeyRegistration::new(nombre, tecla).label(nombre).category(grupo).context(KeyConflictContext::InGame));
        v.push((nombre.to_string(), false));
    }
    *TECLAS.lock().unwrap() = v;
}

/// Le cuenta a Java las que cambiaron. Horizon ya descuenta las que se aprietan con una pantalla abierta.
pub fn teclas(h: &mut dyn ClientHost) -> bool {
    let mut algo = false;
    for (nombre, antes) in TECLAS.lock().unwrap().iter_mut() {
        let abajo = h.is_down(MOD, nombre);
        let mut veces = 0;
        while veces < 16 && h.consume_click(MOD, nombre) { veces += 1; }
        if abajo == *antes && veces == 0 { continue; }
        (*antes, algo) = (abajo, true);
        // Se apretó y se soltó entre un tic y otro: hay que contar las dos cosas, o una tecla que se prende y se apaga no se entera.
        if !abajo && veces > 0 { decir(nombre, true, veces); veces = 0; }
        decir(nombre, abajo, veces);
    }
    algo
}
fn decir(nombre: &str, abajo: bool, veces: i32) {
    cliente(De::Globos, "tecla", "(Ljava/lang/String;ZI)V", |j, f| f(&[obj(&cadena(j, nombre)?), z(abajo), i(veces)]).map(drop));
}

// ---- El cuerpo de quien juega aquí ----

/// Lo que los mods no lo dejan hacer: 1 correr, 2 saltar. Del bit 2 en adelante, cómo lo tienen puesto: ver Cuerpo.cual.
static NO: AtomicI32 = AtomicI32::new(0);

pub fn aprender() { NO.store(cliente(De::Sesion, "cuerpo", "()I", |_, f| Ok(f(&[])?.i()?)).unwrap_or(0), Relaxed); }

/// Cómo tienen los mods a quien juega aquí: 0 como quiera Horizon, 1 parado, 2 agachado, 3 tirado. Lo pregunta mixins/postura.rs,
/// porque Horizon guarda la postura que pide un mod solo del lado del servidor, y quien se mueve es el cliente.
pub fn postura() -> i32 { NO.load(Relaxed) >> 2 }

/// `Hooks::movement_input`: lo que va a hacer en este tic.
pub fn moverse(e: &mut MovementInputEvent) {
    let no = NO.load(Relaxed);
    if no & 1 != 0 { e.sprint = false; }
    if no & 2 != 0 { e.jump = false; }
}

// ---- La postura, en el servidor ----

thread_local! {
    /// A quiénes un mod los tiene en otra postura, y en cuál.
    static POSAN: RefCell<HashMap<u128, i64>> = RefCell::default();
}
pub fn siguen(estan: &[u128]) { POSAN.with_borrow_mut(|p| p.retain(|q, _| estan.contains(q))); }

/// Lo que Java necesita para decidir su postura, un bit por cosa: ver Toques.ticJugador.
pub fn como(h: &dyn ServerHost, quien: u128) -> i32 {
    let Some(p) = h.player(quien) else { return 0 };
    let e = p.entity();
    let hoy = e.pose(h).unwrap_or("standing");
    let posa = POSAN.with_borrow(|p| p.get(&quien).copied()).unwrap_or(0);
    let agua = e.is_in_water(h) == Some(true);
    let vuela = p.abilities(h).is_some_and(|a| a.flying);
    [agua, hoy == "swimming" && posa == 0 && agua, hoy == "fall_flying", vuela, e.is_passenger(h) == Some(true), e.on_ground(h) == Some(true)].iter().enumerate().map(|(k, s)| (*s as i32) << k).sum()
}

/// Lo deja como dijo Java. No hace nada si ya estaba así.
pub fn poner(h: &mut dyn ServerHost, quien: u128, r: i64) {
    let posa = POSAN.with_borrow(|p| p.get(&quien).copied()).unwrap_or(0);
    if r == posa { return; }
    let Some(e) = h.player(quien).map(|p| p.entity()) else { return };
    let hoy = e.pose(&*h).unwrap_or("standing");
    if hoy == "sleeping" || hoy == "dying" { return; }
    // Al soltarlo, Horizon vuelve a decidir en el tic siguiente. Si no cabe parado, se queda como está.
    e.set_pose(h, match r { 1 => Pose::Standing, 2 => Pose::Crouching, 3 => Pose::Swimming, _ => if hoy == "crouching" { Pose::Crouching } else { Pose::Swimming } }, r != 0);
    POSAN.with_borrow_mut(|p| p.insert(quien, r));
}
