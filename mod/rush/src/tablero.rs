//! Lo que los mods dibujan encima del juego: sobre la vida, la comida, la mira, los avisos.
//!
//! Horizon avisa antes y después de pintar cada parte, en cada cuadro. Java contesta una vez por
//! tic (`horizon.pantalla.Tablero`), y aquí se guardan esos trazos y se van poniendo en su turno.

use super::*;
use crate::pantalla::{self, Lector};
use mod_api::client::hud_layout::{HealthInputs, HeartKind};

/// Las partes, en el orden en que las pinta Horizon. El mismo de `Tablero.CAPAS`, que tiene una más antes y otra después.
const CAPAS: [&str; 16] = ["crosshair", "hotbar", "effects", "boss_overlay", "vehicle_health", "player_health", "contextual_info_bar", "selected_item_name",
    "spectator_tooltip", "sleep_overlay", "overlay_message", "title", "scoreboard_sidebar", "subtitle_overlay", "chat", "tab_list"];
const SALUD: i32 = 6;

const BARRAS: i32 = 1;
const OTRAS: i32 = 2;
/// Qué dibujan los mods. No se sabe hasta que hay un mundo: antes de eso no hay nada encima de qué dibujar.
static CUALES: OnceLock<i32> = OnceLock::new();
static TIC: AtomicU64 = AtomicU64::new(0);

/// Los trazos de cada turno, y cuáles se han pintado ya en este cuadro.
struct Tablero { de: Medida, tapadas: i32, trazos: Vec<(i32, Vec<u8>)>, barras_de: Medida, barras: Option<Vec<u8>>, van: usize, a_medias: bool }
static TABLERO: Mutex<Tablero> = Mutex::new(Tablero { de: NUNCA, tapadas: 0, trazos: Vec::new(), barras_de: NUNCA, barras: None, van: 0, a_medias: false });

/// De cuándo es un dibujo y para qué tamaño de ventana: ancho, alto y cuántos puntos mide cada cuadrito.
type Medida = (u64, i32, i32, i32);
const NUNCA: Medida = (u64::MAX, 0, 0, 0);
fn medida(h: &dyn ClientHost, ancho: i32, alto: i32) -> Medida { (TIC.load(Ordering::Relaxed), ancho, alto, h.gui_scale().map_or(1, |e| e as i32)) }

/// Un tic del cliente: lo dibujado ya no vale. La primera vez pregunta qué dibujan los mods.
pub fn tic() -> bool {
    TIC.fetch_add(1, Ordering::Relaxed);
    *CUALES.get_or_init(|| cliente(De::Tablero, "cuales", "()I", |_, f| Ok(f(&[])?.i()?)).unwrap_or(0)) != 0
}
fn hay(cual: i32) -> bool { CUALES.get().is_some_and(|c| c & cual != 0) }

/// `Hooks::health_hud`: Horizon dice cómo están las barras justo antes de pintarlas. Las suyas las
/// arma igual, por si a Java no le salen; `antes` decide cuáles se ven.
pub fn salud(h: &dyn ClientHost, e: &HealthInputs, ancho: i32, alto: i32) {
    if !hay(BARRAS) { return; }
    let de = medida(h, ancho, alto);
    let mut t = TABLERO.lock().unwrap();
    if t.barras_de == de { return; }
    let como = match e.kind { HeartKind::Poisoned => 1, HeartKind::Withered => 2, HeartKind::Frozen => 16, _ => 0 } | (e.regeneration as i32) << 2 | (e.hunger as i32) << 3
        | (e.hardcore as i32) << 5 | (e.damage_cooldown as i32) << 6 | (e.under_water as i32) << 7;
    t.barras = mirando(h, || cliente(De::Tablero, "barras", "(IIIIFFFIIFIII)[B", |j, llamar| {
        let r = llamar(&[i(ancho), i(alto), i(de.3), i(e.tick), f(e.health), f(e.max_health), f(e.absorption), i(e.armor), i(e.food), f(e.saturation), i(e.air), i(e.vehicle_hearts), i(como)])?.l()?;
        Ok(if r.is_null() { None } else { Some(a_vec(j, r)?) })
    })).flatten();
    t.barras_de = de;
}

/// `Hooks::render_gui_pre`: empieza un cuadro.
pub fn empieza() { if hay(OTRAS) { let mut t = TABLERO.lock().unwrap(); (t.van, t.a_medias) = (0, false); } }

/// `Hooks::gui_layer_pre`. Contesta si Horizon tiene que pintar esa parte.
pub fn antes(h: &dyn ClientHost, e: &mut GuiLayerPreEvent<'_>) -> Flow {
    if !hay(BARRAS | OTRAS) { return Flow::Continue; }
    let Some(lugar) = lugar(e.layer) else { return Flow::Continue };
    let mut t = TABLERO.lock().unwrap();
    if hay(OTRAS) {
        let [ancho, alto] = e.draw.size();
        let de = medida(h, ancho as i32, alto as i32);
        if t.de != de {
            t.de = de;
            match mirando(h, || cliente(De::Tablero, "capas", "(III)[B", |j, f| a_vec(j, f(&[i(de.1), i(de.2), i(de.3)])?.l()?))).map_or_else(|| Ok(Default::default()), |b| turnos(&b)) {
                Ok(n) => (t.tapadas, t.trazos) = n,
                Err(x) => queja(&x),
            }
        }
        t.a_medias = true;
        t.hasta(2 * lugar, h, e.draw);
    }
    if lugar == SALUD && hay(BARRAS) && let Some(b) = &t.barras { pintar(b, h, e.draw); return Flow::Cancel; }
    if hay(OTRAS) && t.tapadas & 1 << lugar != 0 { Flow::Cancel } else { Flow::Continue }
}

/// `Hooks::gui_layer_post`.
pub fn despues(h: &dyn ClientHost, e: &mut GuiLayerPostEvent<'_>) {
    if !hay(OTRAS) { return; }
    if let Some(l) = lugar(e.layer) { TABLERO.lock().unwrap().hasta(2 * l + 1, h, e.draw); }
}

/// `Hooks::render_gui_post`: lo que falte va encima de todo.
pub fn termina(h: &dyn ClientHost, e: &mut RenderGuiPostEvent<'_>) {
    if !hay(OTRAS) { return; }
    let mut t = TABLERO.lock().unwrap();
    if std::mem::take(&mut t.a_medias) { t.hasta(i32::MAX, h, e.draw); }
}

fn lugar(capa: &str) -> Option<i32> { let capa = capa.strip_prefix("minecraft:")?; CAPAS.iter().position(|c| *c == capa).map(|n| n as i32 + 1) }

impl Tablero {
    /// Pinta lo que falte hasta ese turno. Horizon se salta las partes que no hacen falta, como la mira en
    /// tercera persona; lo que un mod puso junto a ellas sale con la siguiente.
    fn hasta(&mut self, turno: i32, h: &dyn ClientHost, draw: &mut dyn DrawContext) {
        while let Some((n, t)) = self.trazos.get(self.van) && *n <= turno { pintar(t, h, draw); self.van += 1; }
    }
}

fn pintar(t: &[u8], h: &dyn ClientHost, draw: &mut dyn DrawContext) {
    if let Err(x) = pantalla::pintar(t, h, draw, [0.0, 0.0], &mut Vec::new()) { queja(&x.context("al dibujar encima del juego")); }
}

/// Lo que contesta `Tablero.capas`.
fn turnos(b: &[u8]) -> Result<(i32, Vec<(i32, Vec<u8>)>)> {
    let mut l = Lector(b);
    let (tapadas, mut r) = (l.n()?, Vec::new());
    while !l.0.is_empty() { let (turno, n) = (l.n()?, l.n()? as usize); r.push((turno, l.bytes(n)?.to_vec())); }
    r.sort_by_key(|(turno, _)| *turno);
    Ok((tapadas, r))
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn los_turnos_salen_en_orden() {
        let n = |v: i32| v.to_be_bytes();
        let b = [n(4), n(35), n(1)].concat().into_iter().chain([7]).chain([n(0), n(2)].concat()).chain([8, 9]).collect::<Vec<u8>>();
        assert_eq!(turnos(&b).unwrap(), (4, vec![(0, vec![8, 9]), (35, vec![7])]));
        assert!(turnos(&b[..b.len() - 1]).is_err());
    }

    #[test]
    fn cada_parte_tiene_su_lugar() {
        assert_eq!(lugar("minecraft:player_health"), Some(SALUD));
        assert_eq!(lugar("minecraft:tab_list"), Some(16));
        assert_eq!(lugar("otro:cosa"), None);
    }
}
