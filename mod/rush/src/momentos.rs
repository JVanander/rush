//! Los momentos de los que un mod quiere enterarse y que hace Horizon (`horizon.juego.Momentos`): usar algo poco a poco,
//! montarse, acostarse, revivir, recoger, colocar, una explosión, un pistón.
//!
//! Todos entran a Java por la misma puerta, con un número que dice cuál es. A los que no escucha ningún mod, ni se les llama.

use super::*;

const EMPIEZA: i32 = 0;
const SIGUE: i32 = 1;
const SUELTA: i32 = 2;
const TERMINA: i32 = 3;
const PIERDE_EFECTO: i32 = 4;
const MONTA: i32 = 5;
const BAJA: i32 = 6;
const REVIVE: i32 = 7;
const SE_ACUESTA: i32 = 8;
const SE_LEVANTA: i32 = 9;
const ABRE: i32 = 10;
const VA_A_RECOGER: i32 = 11;
const RECOGIO: i32 = 12;
const PONE: i32 = 13;
const ROMPE: i32 = 14;
const EXPLOTA: i32 = 15;
const DETONA: i32 = 16;
const GUARDA: i32 = 17;
const COMANDO: i32 = 18;
const VUELVE: i32 = 19;
const MUNICION: i32 = 20;
const TENSA: i32 = 21;
const DISPARA: i32 = 22;
const USO: i32 = 23;
const PISTON: i32 = 24;
const AVANZA_LOGRO: i32 = 25;
const LOGRO: i32 = 26;
pub(super) const RECARGA: i32 = 31;

static MOMENTOS: OnceLock<u32> = OnceLock::new();
pub fn conectar(j: &Java) -> Result<()> { let _ = MOMENTOS.set(j.entero(M::QueMomentos, &[])? as u32); Ok(()) }
/// No espera a Java: el mundo puede hacer todo esto antes de que haga falta.
pub(super) fn hay(cual: i32) -> bool { MOMENTOS.get().is_some_and(|m| m & 1 << cual != 0) }
/// Lo mismo, pero mientras Java arranca dice que sí: es para lo que se anota y se cuenta después.
pub(super) fn quizas(cual: i32) -> bool { MOMENTOS.get().map_or_else(|| crate::encendido() && std::env::var_os("RUSH_MODS").is_some() && JAVA.get().is_none_or(Option::is_some), |m| m & 1 << cual != 0) }

/// Lo que depende de cada momento. Ver Momentos.pasa.
#[derive(Default)]
pub(super) struct Dato<'a> { pub a: i32, pub b: i32, pub texto: &'a str, pub cosa: Option<&'a ItemStack>, pub p: [f64; 3] }

const NO: i32 = 1;
const DISTINTO: i32 = 2;

/// Le cuenta a Java que pasó. `quien` es el jugador al que le pasó, si fue a uno. Devuelve qué contestó y qué dejó distinto.
pub(super) fn pasa(h: &mut dyn ServerHost, quien: Option<u128>, cual: i32, t: Dato<'_>) -> (i32, Option<Vec<u8>>) {
    if !hay(cual) { return (0, None); }
    let Some(nivel) = h.level(SUPERFICIE) else { return (0, None) };
    if let Some(q) = quien && h.player(q).and_then(|p| p.level(&*h)) != Some(nivel) { return (0, None); }
    let mut queda = None;
    let correr = |j: &Java, hora, azar| {
        let (texto, cosa) = (cadena(j, t.texto)?, en_java(j, h_de(mano().context("sin permiso")?), t.cosa)?);
        let r = j.largo(M::Pasa, &[i(cual), z(quien.is_some()), i(t.a), i(t.b), obj(&texto), obj(&cosa), d(t.p[0]), d(t.p[1]), d(t.p[2]), l(hora), l(azar)])?;
        if (r >> 48) as i32 == DISTINTO { queda = j.bytes(M::Queda, &[])?; }
        Ok(r)
    };
    let r = match quien { Some(q) => por(h, nivel, q, correr), None => mover(mano_todo(h, nivel), correr) };
    (r.unwrap_or(0), queda)
}
fn flujo(r: (i32, Option<Vec<u8>>)) -> Flow { if r.0 == NO { Flow::Cancel } else { Flow::Continue } }
fn objeto(h: &dyn Host, b: &[u8]) -> Option<ItemStack> { de_bytes(b).and_then(|c| ItemStack::from_nbt(h, &c)) }
fn mano_n(m: Hand) -> i32 { (m == Hand::Off) as i32 }
/// Horizon no le pone número al jugador que tiene el turno: el aviso llega vacío.
fn jugador_n(h: &dyn ServerHost, id: Option<i32>) -> Option<u128> {
    match id {
        Some(id) => jugador_con(h, h.level(SUPERFICIE)?, id as u32),
        None => h.acting_player().or_else(|| h.level(SUPERFICIE)?.online_players(h)?.into_iter().next()).map(|p| p.uuid()),
    }
}
fn bloque(p: [i32; 3]) -> [f64; 3] { p.map(|n| n as f64) }

// ---- /reload ----

/// Horizon avisa en medio de la recarga, cuando todavía no se puede tocar el mundo: se anota y se cuenta en el tic que sigue.
static RECARGADO: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
pub fn recarga(e: &TagsUpdatedEvent) {
    if matches!(e.cause, TagsUpdateCause::ServerDataLoad { reload: true }) { RECARGADO.store(true, std::sync::atomic::Ordering::Relaxed); }
}
pub(super) fn contar_recarga(h: &mut dyn ServerHost) {
    if RECARGADO.swap(false, std::sync::atomic::Ordering::Relaxed) { pasa(h, None, RECARGA, Dato::default()); }
}

// ---- Usar algo poco a poco ----

pub fn empieza_uso(h: HostSide, e: &LivingEntityUseItemStartEvent<'_>) -> Flow { uso(h, EMPIEZA, e.entity, e.hand, e.duration) }
pub fn sigue_uso(h: HostSide, e: &LivingEntityUseItemTickEvent<'_>) -> Flow { uso(h, SIGUE, e.entity, e.hand, e.duration) }
pub fn suelta_uso(h: HostSide, e: &LivingEntityUseItemStopEvent<'_>) -> Flow { uso(h, SUELTA, e.entity, e.hand, e.duration) }
fn uso(h: HostSide, cual: i32, quien: Option<i32>, m: Hand, quedan: i32) -> Flow {
    let HostSide::Server(h) = h else { return Flow::Continue };
    if !hay(cual) { return Flow::Continue; }
    let Some(q) = jugador_n(&*h, quien) else { return Flow::Continue };
    flujo(pasa(h, Some(q), cual, Dato { a: mano_n(m), b: quedan, ..Dato::default() }))
}
pub fn termina_uso(h: HostSide, e: &mut LivingEntityUseItemFinishEvent<'_>) {
    let HostSide::Server(h) = h else { return };
    if !hay(TERMINA) { return; }
    let Some(q) = jugador_n(&*h, e.entity) else { return };
    let era = e.stack.item().id(&*h).to_string();
    if let (DISTINTO, Some(b)) = pasa(h, Some(q), TERMINA, Dato { a: mano_n(e.hand), texto: &era, cosa: e.result.as_ref(), ..Dato::default() }) { *e.result = objeto(&*h, &b); }
}

/// `Hooks::right_click_item`, cuando nadie lo impidió.
pub fn uso_de_minecraft(h: HostSide, e: &RightClickItemEvent<'_>) {
    let HostSide::Server(h) = h else { return };
    if hay(USO) && aqui(&e.click.dimension) { pasa(h, Some(e.click.player), USO, Dato { a: mano_n(e.click.hand), cosa: Some(e.click.stack), ..Dato::default() }); }
}

pub fn municion(h: HostSide, e: &mut LivingGetProjectileEvent<'_>) {
    let (HostSide::Server(h), Some(q)) = (h, e.player) else { return };
    if let (DISTINTO, Some(b)) = pasa(h, Some(q), MUNICION, Dato { cosa: e.projectile.as_ref(), ..Dato::default() }) { *e.projectile = objeto(&*h, &b); }
}
pub fn tensa(h: &mut dyn ServerHost, e: &ArrowNockEvent<'_>) -> Flow { flujo(pasa(h, Some(e.player), TENSA, Dato { a: mano_n(e.hand), ..Dato::default() })) }
pub fn dispara(h: &mut dyn ServerHost, e: &ArrowLooseEvent<'_>) -> Flow {
    let Some(q) = h.acting_player().map(|p| p.uuid()) else { return Flow::Continue };
    flujo(pasa(h, Some(q), DISPARA, Dato { a: e.charge, ..Dato::default() }))
}

// ---- El cuerpo ----

pub fn pierde_efecto(h: &mut dyn ServerHost, e: &MobEffectRemoveEvent) -> Flow {
    if !hay(PIERDE_EFECTO) { return Flow::Continue; }
    let (cual, id) = (e.effect.id(&*h).to_string(), e.entity.entity().id() as i32);
    flujo(pasa(h, None, PIERDE_EFECTO, Dato { a: id, b: e.amplifier, texto: &cual, ..Dato::default() }))
}
pub fn monta(h: &mut dyn ServerHost, e: &EntityMountEvent<'_>) -> Flow {
    if e.dimension != SUPERFICIE { return Flow::Continue; }
    flujo(pasa(h, None, if e.mounting { MONTA } else { BAJA }, Dato { a: e.entity as i32, b: e.vehicle as i32, ..Dato::default() }))
}
pub fn se_acuesta(h: &mut dyn ServerHost, e: &PlayerBedEnterEvent<'_>) { pasa(h, Some(e.player), SE_ACUESTA, Dato { p: bloque(e.pos), ..Dato::default() }); }
pub fn se_levanta(h: &mut dyn ServerHost, e: &PlayerBedLeaveEvent<'_>) {
    pasa(h, Some(e.player), SE_LEVANTA, Dato { a: e.wake_immediately as i32, b: e.update_level as i32, p: bloque(e.pos), ..Dato::default() });
}
/// Los que revivieron. En el momento del aviso todavía no tienen cuerpo: se les cuenta a los mods en el tic que sigue.
static REVIVEN: Mutex<Vec<(u128, bool)>> = Mutex::new(Vec::new());
pub fn revive(e: &PlayerCloneEvent<'_>) { if hay(REVIVE) { REVIVEN.lock().unwrap().push((e.player, !e.was_death)); } }
pub fn vuelve(h: &mut dyn ServerHost, e: &PlayerChangedDimensionEvent<'_>) { if e.to == SUPERFICIE { pasa(h, Some(e.player), VUELVE, Dato { texto: e.from, ..Dato::default() }); } }
pub fn pendientes(h: &mut dyn ServerHost) {
    let todos = std::mem::take(&mut *REVIVEN.lock().unwrap());
    for (q, vivo) in todos {
        let Some(p) = h.player(q) else { continue };
        if p.food(&*h).is_none() { REVIVEN.lock().unwrap().push((q, vivo)); continue; }
        pasa(h, Some(q), REVIVE, Dato { a: vivo as i32, ..Dato::default() });
    }
}

// ---- Las cosas ----

pub fn abre(h: &mut dyn ServerHost, e: &PlayerContainerOpenEvent<'_>) { if e.dimension == SUPERFICIE { pasa(h, Some(e.player), ABRE, Dato { texto: e.menu, ..Dato::default() }); } }
pub fn va_a_recoger(h: &mut dyn ServerHost, e: &mut ItemPickedUpEvent<'_>) {
    if !hay(VA_A_RECOGER) { return; }
    let (Some(que), Some(p)) = (e.item.stack(&*h), e.item.entity().position(&*h)) else { return };
    if pasa(h, Some(e.player), VA_A_RECOGER, Dato { a: e.item.entity().id() as i32, cosa: Some(&que), p, ..Dato::default() }).0 == NO { *e.can_pickup = TriState::False; }
}
pub fn recogio(h: &mut dyn ServerHost, e: &ItemPickedUpPostEvent<'_>) {
    if !hay(RECOGIO) { return; }
    let p = e.item.entity().position(&*h).unwrap_or_default();
    let quedan = e.remaining.as_ref().map_or(0, |s| s.count() as i32);
    pasa(h, Some(e.player), RECOGIO, Dato { a: e.item.entity().id() as i32, b: quedan, cosa: Some(e.original), p, ..Dato::default() });
}
pub fn pone(h: &mut dyn ServerHost, e: &EntityPlaceEvent) -> Flow {
    if !hay(PONE) { return Flow::Continue; }
    let Some(q) = e.placer.and_then(|p| jugador_n(&*h, Some(p.id() as i32))) else { return Flow::Continue };
    flujo(pasa(h, Some(q), PONE, Dato { b: numero(e.state), p: bloque([e.pos.x, e.pos.y, e.pos.z]), ..Dato::default() }))
}
pub fn rompe(h: &mut dyn ServerHost, e: &BreakBlockEvent<'_>) -> Flow {
    if !hay(ROMPE) { return Flow::Continue; }
    let Some((_, q)) = el_que_actua(h) else { return Flow::Continue };
    flujo(pasa(h, Some(q), ROMPE, Dato { b: numero(e.state), p: bloque(e.pos), ..Dato::default() }))
}

// ---- El mundo ----

/// Cómo son las explosiones que acaban de empezar. Al romper los bloques, Horizon ya solo dice dónde fue.
static EXPLOSIONES: Mutex<Vec<([f64; 3], String, i32)>> = Mutex::new(Vec::new());

pub fn explota(h: &mut dyn ServerHost, e: &ExplosionStartEvent<'_>) -> Flow {
    let x = e.explosion;
    if x.dimension != SUPERFICIE || !hay(EXPLOTA) && !hay(DETONA) { return Flow::Continue; }
    let como = format!("{},{},{},{}", x.fire as i32, x.radius, x.interaction as i32, x.damage_type);
    let quien = x.source.unwrap_or(0) as i32;
    { let mut v = EXPLOSIONES.lock().unwrap(); if v.len() > 64 { v.remove(0); } v.push((x.center, como.clone(), quien)); }
    flujo(pasa(h, None, EXPLOTA, Dato { a: quien, texto: &como, p: x.center, ..Dato::default() }))
}
pub fn detona(h: &mut dyn ServerHost, e: &mut ExplosionDetonateEvent<'_>) {
    if e.dimension != SUPERFICIE || !hay(DETONA) { return; }
    let sabida = { let mut v = EXPLOSIONES.lock().unwrap(); v.iter().rposition(|x| x.0 == e.center).map(|n| v.remove(n)) };
    let (_, como, quien) = sabida.unwrap_or((e.center, "0,4,1,minecraft:explosion".into(), 0));
    let bloques: Vec<String> = e.blocks.iter().map(|[x, y, z]| format!("{x},{y},{z}")).collect();
    let ids: Vec<String> = e.entities.iter().map(|q| q.id().to_string()).collect();
    let texto = format!("{como}|{}|{}", bloques.join(";"), ids.join(","));
    let (DISTINTO, Some(b)) = pasa(h, None, DETONA, Dato { a: quien, texto: &texto, p: e.center, ..Dato::default() }) else { return };
    let n: Vec<i32> = b.chunks_exact(4).map(|c| i32::from_be_bytes([c[0], c[1], c[2], c[3]])).collect();
    let Some((&cuantos, resto)) = n.split_first() else { return };
    let (a, c) = resto.split_at((cuantos as usize * 3).min(resto.len()));
    *e.blocks = a.chunks_exact(3).map(|c| [c[0], c[1], c[2]]).collect();
    e.entities.retain(|q| c.contains(&(q.id() as i32)));
}
/// Cumplió una de las condiciones de un logro, y después el logro entero.
pub fn avanza_logro(h: &mut dyn ServerHost, e: &PlayerAdvancementProgressEvent<'_>) {
    if e.progress_type != ProgressType::Grant { return; }
    let texto = format!("{}|{}", e.advancement, e.criterion);
    pasa(h, Some(e.player), AVANZA_LOGRO, Dato { a: e.progress.done as i32, texto: &texto, ..Dato::default() });
}
pub fn logro(h: &mut dyn ServerHost, e: &PlayerAdvancementDoneEvent<'_>) { pasa(h, Some(e.player), LOGRO, Dato { texto: e.advancement, ..Dato::default() }); }
pub fn guarda(h: &mut dyn ServerHost, e: &LevelSaveEvent<'_>) { if e.dimension == SUPERFICIE { pasa(h, None, GUARDA, Dato::default()); } }
pub fn comando(h: &mut dyn ServerHost, e: &PlayerCommandEvent<'_>) -> Flow { flujo(pasa(h, Some(e.player), COMANDO, Dato { texto: e.command.trim_start_matches('/'), ..Dato::default() })) }

/// Va a moverse, o ya se movió. A mitad de eso Horizon solo presta el mundo para leerlo.
pub fn piston(h: &dyn LevelHost, despues: bool, dimension: &LevelDimension, p: BlockPos, lado: [i32; 3], sale: bool) -> Flow {
    if !hay(PISTON) || !aqui(dimension) { return Flow::Continue; }
    let Some(s) = h.block_state([p.x, p.y, p.z]) else { return Flow::Continue };
    let r = entrar(mano_lee(h), false, |j, hora| j.sino(M::Piston, &[z(despues), i(p.x), i(p.y), i(p.z), i(numero(s)), z(sale), i(lado_de(lado)), l(hora)]));
    if r == Some(true) { Flow::Cancel } else { Flow::Continue }
}
