//! La parte de los mapas que conoce los tipos de Horizon. Se compila dentro de su módulo de mapas, y pasa todo a `mapas.rs` y de vuelta.

use super::{Decoration, Game, HOST, Key, MapData, PLAYER, decoration_sprite, decoration_type, map_id};
use horizon_client::items::ItemStack;
use horizon_client::world::World;
use rush::mapas::{Mapa, Marca, YO};

/// Un puntero y no un préstamo, porque el resto del juego se presta para que Java lea los bloques.
struct Suelo<F: Fn(horizon_world::registry::BlockStateId) -> bool>(*const World, F);
impl<F: Fn(horizon_world::registry::BlockStateId) -> bool> rush::mapas::Suelo for Suelo<F> {
    fn altura(&self, x: i32, z: i32) -> Option<i32> {
        let w = unsafe { &*self.0 };
        w.chunks.contains_key(&(x >> 4, z >> 4)).then(|| w.world_surface(x, z, &self.1))
    }
}

fn mapa(id: i32, m: &MapData) -> Mapa {
    Mapa { id, centro: m.center, escala: m.scale, sigue: m.tracking, sin_limite: m.unlimited, cerrado: m.locked, dimension: m.dimension.clone() }
}

/// El jugador que tiene el turno lleva este mapa en la mano. `false` es "que lo pinte Horizon".
pub(super) fn pintar(juego: &mut Game<'_>, id: i32) -> bool {
    if !rush::mapas::cambian_el_pintado() { return false; }
    let donde = juego.dimension_id();
    let Some((que, revision, colores)) = juego.map(id).filter(|m| !m.locked).map(|m| (mapa(id, &m), m.revision, m.colors.clone())) else { return false };
    let hechos = juego.res.clone();
    let suelo = Suelo(&raw const juego.world, |s| hechos.facts().is_air(s));
    let Some(puntos) = rush::mapas::pintar(juego, donde, &que, revision, &colores, &suelo) else { return false };
    // MapItem.update revisa los estandartes de cada columna que mira. Horizon los conoce y Java no.
    let estandartes = juego.map(id).map(|m| m.banners.iter().map(|b| (b.pos[0], b.pos[2])).collect::<Vec<_>>()).unwrap_or_default();
    for (x, z) in estandartes { if juego.world.chunks.contains_key(&(x >> 4, z >> 4)) { juego.check_banners(id, x, z); } }
    if let Some(mut m) = juego.map(id) {
        for p in puntos { m.update_color(p & 127, p >> 7 & 127, (p >> 14) as u8); }
        rush::mapas::pintado(id, m.revision);
    }
    true
}

/// Lo que hace Horizon en cada tic con los mapas que lleva un jugador, pero las marcas las ubica Java. `false` es "que lo haga Horizon".
pub(super) fn llevar(juego: &mut Game<'_>) -> bool {
    if !rush::mapas::cambian_las_marcas() || juego.player.is_none() { return false; }
    // Un mapa del tesoro que todavía no sabe a dónde apunta: eso lo busca Horizon, y en el próximo tic ya está listo.
    if juego.inventory.iter().flatten().any(horizon_client::structure_blocks::has_pending_map) { return false; }
    let (donde, ahora, yo) = (juego.dimension_id(), juego.world.game_time, juego.lan_acting.unwrap_or(HOST));
    let cuantas = juego.inventory.len();
    let lleva: Vec<(usize, i32)> = (0..=cuantas).filter_map(|k| Some((k, map_id(juego.inventory.get(k).unwrap_or(&juego.offhand).as_ref()?)?))).collect();
    if lleva.is_empty() { return true; }
    let invisible = juego.map_invisibility_worn(&juego.armor);
    for (casilla, id) in lleva {
        let Some(mut m) = juego.map(id) else { continue };
        let h = m.holder(yo);
        (h.carried, h.invisible) = (ahora, invisible);
        m.drop_holders(ahora);
        let (que, habia) = (mapa(id, &m), m.decorations.iter().map(|d| marca(d, yo)).collect::<Vec<_>>());
        drop(m);
        // La otra mano es la casilla 40 de Minecraft.
        let casilla = if casilla == cuantas { 40 } else { casilla as i32 };
        match rush::mapas::llevar(juego, donde, &que, casilla, &habia) {
            // Java no pudo: por esta vez, solo la flecha del jugador, como la pondría Horizon.
            None => {
                let Some((p, giro)) = juego.player.as_ref().map(|p| (p.position, f64::from(juego.yaw))) else { continue };
                if let Some(mut m) = juego.map(id) && m.tracking && m.dimension == donde { m.add_decoration(PLAYER, Some(ahora), Key::Player(yo), p.x, p.z, giro, None); }
            }
            Some(None) => {}
            Some(Some(quedan)) => if let Some(mut m) = juego.map(id) {
                let mut antes: Vec<(String, Decoration)> = m.decorations.drain(..).map(|d| (marca(&d, yo).clave, d)).collect();
                m.decorations = quedan.into_iter().filter_map(|q| {
                    let key = match antes.iter().position(|(k, _)| *k == q.clave) {
                        Some(k) => antes.swap_remove(k).1.key,
                        None if q.clave == YO => Key::Player(yo),
                        None => Key::Item(q.clave.as_str().into()),
                    };
                    Some(Decoration { sprite: decoration_sprite(&q.tipo)?, x: q.x, y: q.y, rot: q.giro, name: q.nombre, key })
                }).collect();
                m.decorations_changed();
            }
        }
        if let Some(mut m) = juego.map(id) { m.hide_invisible(yo); }
    }
    for k in [juego.selected, super::super::shield::OFFHAND_SLOT] {
        if let Some(id) = juego.stack_in(k).and_then(map_id) { juego.update_map(id); }
    }
    true
}

fn marca(d: &Decoration, yo: u32) -> Marca {
    let clave = match &d.key {
        Key::Player(q) if *q == yo => YO.to_string(),
        Key::Player(q) => format!("otro {q}"),
        Key::Item(n) => n.to_string_lossy().to_string(),
        Key::Remote => "servidor".to_string(),
        Key::Banner([x, y, z]) => format!("banner-{x},{y},{z}"),
        Key::Frame(id) => format!("frame-{id}"),
    };
    let tipo = decoration_type(d.sprite).unwrap_or("player");
    Marca { clave, tipo: if tipo.contains(':') { tipo.into() } else { format!("minecraft:{tipo}") }, x: d.x, y: d.y, giro: d.rot, nombre: d.name.clone() }
}

/// Horizon hizo un mapa nuevo: los mods le agregan lo suyo. El número se lo pone Horizon después.
pub(super) fn estrenar(juego: &mut Game<'_>, mut nuevo: ItemStack) -> ItemStack {
    let (donde, id) = (juego.dimension_id(), juego.maps.last_id.unwrap_or(0)); // es el último que se repartió
    if let Some(c) = rush::mapas::estrenar(juego, donde, id) { nuevo.extra = horizon_client::item_data::decode_components(Some(&c)).1; }
    nuevo
}
