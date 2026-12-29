//! Quién está en el mundo y quién lo ve (`horizon.juego.Presencia`).
//!
//! Horizon avisa cuando una criatura entra al mundo y cuando se va. Que un jugador empieza a verla solo lo cuenta si la
//! partida está abierta a la red, así que eso se mide aquí, igual para todos los jugadores.
//!
//! Los avisos se anotan y se cuentan al empezar y al terminar el tic: el mundo carga criaturas antes de que Java esté
//! listo, y a veces entran en medio de algo que Java está haciendo.

use super::*;
use super::momentos::{Dato, hay, pasa, quizas};
use mod_api::world::*;

const LLEGA: i32 = 27;
const SE_VA: i32 = 28;
const EMPIEZA_A_VER: i32 = 29;
const DEJA_DE_VER: i32 = 30;
/// Cada cuántos tics se mide quién ve a quién. Minecraft lo hace al cruzar de un trozo de 16 bloques a otro: caminando, cada 70 tics.
const CADA: u32 = 5;

enum Paso { Llega(u32, String, [f64; 3]), SeVa(u32, i32) }
static PASOS: Mutex<Vec<Paso>> = Mutex::new(Vec::new());

/// Cada mundo tiene su hilo, así que uno nuevo empieza sin nada de esto.
#[derive(Default)]
struct Sabe { contadas: HashSet<u32>, ve: HashMap<u128, HashSet<u32>>, tic: u32 }
thread_local! { static SABE: RefCell<Sabe> = RefCell::default(); }

fn anotar(dimension: &str, p: impl FnOnce() -> Paso) {
    if dimension == SUPERFICIE && [LLEGA, SE_VA, EMPIEZA_A_VER, DEJA_DE_VER].into_iter().any(quizas) { PASOS.lock().unwrap().push(p()); }
}
/// `Hooks::entity_join_level`
pub fn llega(e: &EntityJoinLevelEvent<'_>) { anotar(e.dimension, || Paso::Llega(e.entity, e.kind.into(), e.pos)); }
/// `Hooks::entity_leave_level`
pub fn se_va(e: &EntityLeaveLevelEvent<'_>) {
    anotar(e.dimension, || Paso::SeVa(e.entity, match e.reason {
        LeaveReason::Killed => 0, LeaveReason::UnloadedToChunk => 2, LeaveReason::UnloadedWithPlayer => 3, LeaveReason::ChangedDimension => 4, _ => 1,
    }));
}

/// Desde qué distancia se ve cada clase de criatura.
fn alcance(k: EntityTypeKey, h: &dyn ServerHost) -> f64 {
    static ALCANCES: OnceLock<HashMap<String, f64>> = OnceLock::new();
    static POR_CLASE: Mutex<Option<HashMap<EntityTypeKey, f64>>> = Mutex::new(None);
    *POR_CLASE.lock().unwrap().get_or_insert_default().entry(k).or_insert_with(|| {
        let todos = ALCANCES.get_or_init(|| {
            let t = java().and_then(|j| j.texto(M::Alcances, &[]).map_err(|e| queja(&e)).ok()).unwrap_or_default();
            t.lines().filter_map(|l| { let (a, b) = l.split_once(' ')?; Some((a.to_string(), b.parse().ok()?)) }).collect()
        });
        todos.get(&k.id(h).to_string()).copied().unwrap_or(80.0)
    })
}

/// Los jugadores que están en la superficie, con su número y su lugar.
fn jugadores(h: &dyn ServerHost, nivel: LevelRef) -> Vec<(u128, u32, [f64; 3])> {
    nivel.online_players(h).into_iter().flatten().filter(|p| p.food(h).is_some()).filter_map(|p| Some((p.uuid(), p.entity().id(), p.entity().position(h)?))).collect()
}
fn lejos(a: [f64; 3], b: [f64; 3]) -> f64 { ((a[0] - b[0]).powi(2) + (a[2] - b[2]).powi(2)).sqrt() }

fn empieza_a_ver(h: &mut dyn ServerHost, q: u128, id: u32, clase: &str, p: [f64; 3]) {
    if SABE.with_borrow_mut(|s| s.ve.entry(q).or_default().insert(id)) { pasa(h, Some(q), EMPIEZA_A_VER, Dato { a: id as i32, texto: clase, p, ..Dato::default() }); }
}

/// Les cuenta a los mods lo que pasó desde la última vez.
pub fn contar(h: &mut dyn ServerHost, empieza: bool) {
    let Some(nivel) = h.level(SUPERFICIE) else { return };
    if JAVA.get().is_none_or(Option::is_none) { return; }
    let mide = hay(EMPIEZA_A_VER) || hay(DEJA_DE_VER);
    let pasos = std::mem::take(&mut *PASOS.lock().unwrap());
    let estan = if mide && !pasos.is_empty() { jugadores(&*h, nivel) } else { Vec::new() };
    let vista = h.server_view_distance().unwrap_or(10) as f64 * 16.0;
    for x in pasos {
        match x {
            Paso::Llega(id, clase, p) => {
                // Pudo irse en el mismo tic: una cosa que cayó encima de otra igual.
                let Some(e) = h.entity(id).filter(|e| e.level(&*h) == Some(nivel)) else { continue };
                if !SABE.with_borrow_mut(|s| s.contadas.insert(id)) { continue; }
                let p = e.position(&*h).unwrap_or(p);
                // En el orden de Minecraft: primero los que ya la ven, y después que llegó.
                if let Some(k) = e.kind(&*h) && mide {
                    let hasta = alcance(k, &*h).min(vista);
                    for (q, yo, donde) in &estan { if *yo != id && lejos(*donde, p) <= hasta { empieza_a_ver(h, *q, id, &clase, p); } }
                }
                pasa(h, None, LLEGA, Dato { a: id as i32, texto: &clase, p, ..Dato::default() });
            }
            Paso::SeVa(id, razon) => {
                if !SABE.with_borrow_mut(|s| s.contadas.remove(&id)) { continue; }
                let veian: Vec<u128> = SABE.with_borrow_mut(|s| s.ve.iter_mut().filter_map(|(q, v)| v.remove(&id).then_some(*q)).collect());
                pasa(h, None, SE_VA, Dato { a: id as i32, b: razon, ..Dato::default() });
                for q in veian { pasa(h, Some(q), DEJA_DE_VER, Dato { a: id as i32, ..Dato::default() }); }
            }
        }
    }
    if !mide || !empieza { return; }
    if SABE.with_borrow_mut(|s| { s.tic += 1; s.tic % CADA != 0 }) { return; }
    let estan = jugadores(&*h, nivel);
    // Quien se fue de la partida o a otra dimensión ya no ve nada de aquí.
    SABE.with_borrow_mut(|s| s.ve.retain(|q, _| estan.iter().any(|(e, ..)| e == q)));
    for (q, yo, p) in estan {
        let caja = ([p[0] - vista, -4096.0, p[2] - vista], [p[0] + vista, 4096.0, p[2] + vista]);
        let mut ahora = Vec::new();
        for e in nivel.entities_in(&*h, caja.0, caja.1).into_iter().flatten() {
            if e.id() == yo { continue; }
            let (Some(k), Some(d)) = (e.kind(&*h), e.position(&*h)) else { continue };
            if lejos(p, d) <= alcance(k, &*h).min(vista) { ahora.push((e.id(), k, d)); }
        }
        let ids: HashSet<u32> = ahora.iter().map(|x| x.0).collect();
        let (nuevas, dejo) = SABE.with_borrow_mut(|s| {
            let v = s.ve.entry(q).or_default();
            // Las que ya no están en el mundo tienen su propio aviso, que viene en camino.
            let dejo: Vec<u32> = v.iter().copied().filter(|i| !ids.contains(i) && h.entity(*i).is_some()).collect();
            for i in &dejo { v.remove(i); }
            (ahora.into_iter().filter(|x| !v.contains(&x.0)).collect::<Vec<_>>(), dejo)
        });
        for id in dejo { pasa(h, Some(q), DEJA_DE_VER, Dato { a: id as i32, ..Dato::default() }); }
        for (id, k, d) in nuevas { let clase = k.id(&*h).to_string(); empieza_a_ver(h, q, id, &clase, d); }
    }
}
