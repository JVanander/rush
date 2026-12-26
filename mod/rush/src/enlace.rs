//! La parte que sí conoce los tipos internos de Horizon. Se compila dentro del
//! juego, en el módulo del aviso, y traduce en las dos direcciones.

use super::Game;
use horizon_client::lan::playerdata::uuid_ints;
use horizon_client::mobs::{Damage, DamageKind, Mob, PlayerView, Who};
use horizon_core::{LevelKey, geometry::Vec3};
use horizon_world::registry::{BlockRegistry, BlockStateId};
use horizon_client::world::World;
use std::cell::RefCell;
use std::rc::Rc;

struct Mundo<'a>(&'a World, &'a BlockRegistry);

impl rush::Mundo for Mundo<'_> {
    fn bloque(&self, x: i32, y: i32, z: i32) -> u32 { self.0.block(x, y, z).0 }
    fn revision(&self) -> u64 { self.0.revision }
    fn trozo(&self, x: i32, y: i32, z: i32) -> Option<rush::Trozo> {
        let c = self.0.chunks.get_chunk(x >> 4, z >> 4)?;
        Some(c.sections.get(c.section_index(y)?)?.clone())
    }
    fn aire(&self) -> u32 { self.0.air.0 }
    fn nombres(&self) -> Vec<String> {
        (0..self.1.len() as u32).map(|i| self.1.state(BlockStateId(i)).map_or(String::new(), |b| {
            let p: Vec<String> = b.properties.iter().map(|(k, v)| format!("{k}={v}")).collect();
            format!("{}[{}]", b.name, p.join(","))
        })).collect()
    }
}

fn v3(v: Vec3) -> rush::V3 { [v.x, v.y, v.z] }

/// El turno de una vaca, en Java. `false` es "que lo haga Horizon".
pub fn turno(juego: &mut Game<'_>, id: u32) -> bool {
    let hora = juego.world.game_time;
    let Some(cual) = juego.mobs.iter().position(|m| m.id == id) else { return false };
    if juego.level_key() != LevelKey::OVERWORLD || !es_nuestra(&juego.mobs[cual]) { return false; }
    rush::cronometro(hora);
    if rush::solo_medir() { return false; }

    let jugadores = jugadores(juego, hora);
    let m = &juego.mobs[cual];
    let otras: Vec<rush::Otra> = juego.mobs.iter().filter(|o| !o.removed && o.id != id).map(|o| rush::Otra {
        id: o.id, tipo: &o.kind.id, cria: o.is_baby(), vida: o.health, posicion: v3(o.position), velocidad: v3(o.velocity), giro: o.yaw,
    }).collect();
    let datos = rush::Prestada {
        vida: m.health, hurt_time: m.hurt_time, death_time: m.death_time, tick_count: m.age as i32, caida: m.fall_distance,
        en_suelo: m.on_ground as i32, fuego: m.fire_ticks, crecer: m.extra.age, giros: [m.yaw, m.head_pitch, m.head_yaw, m.body_yaw],
        posicion: v3(m.position), velocidad: v3(m.velocity), ..Default::default()
    };
    let hecho = rush::turno(&rush::Turno {
        id, tipo: &m.kind.id, datos, hora, golpe: golpe(juego, m), otras: &otras, jugadores: &jugadores,
        mundo: &Mundo(&juego.world, juego.pack.assets.registry),
    });
    let Some(hecho) = hecho else { return false };

    let m = &mut juego.mobs[cual];
    recoger(m, &hecho.datos);
    if let Some(h) = &hecho.herida {
        // La marca del turno anterior evita que el próximo la tome por un golpe nuevo.
        m.last_damage = Some((Damage::of(Game::damage_kind(&juego.health_resources.damage, &h.tipo)), i64::from(m.age) - 1));
        (m.invulnerable, m.last_hurt) = (h.inmune, h.cuanto);
    }
    if !m.silent {
        for s in &hecho.sonidos { juego.audio.play_on(s.categoria, &s.cual, Some(s.donde), s.volumen, s.tono); }
    }
    // Como Entity.push: el empujón se nota en el turno de la otra.
    for (otra, v) in hecho.empujones {
        if let Some(o) = juego.mobs.iter_mut().find(|o| o.id == otra) {
            o.velocity = Vec3::new(o.velocity.x + v[0], o.velocity.y + v[1], o.velocity.z + v[2]);
            o.needs_sync = true;
        } else if juego.player_identity().is_some_and(|(_, yo)| yo == otra) && let Some(p) = juego.player.as_mut() {
            p.velocity = Vec3::new(p.velocity.x + v[0], p.velocity.y + v[1], p.velocity.z + v[2]);
        }
    }
    juego.creatures.ticked.insert(id);
    true
}

/// Horizon anota cada golpe con la edad que tenía la criatura. Si es la de ahora, pasó después de su último turno.
fn golpe(juego: &Game<'_>, m: &Mob) -> Option<rush::Golpe> {
    let (d, edad) = m.last_damage?;
    if edad != i64::from(m.age) { return None; }
    let quien = d.attacker.and_then(|q| match q {
        Who::Mob(id) => Some(id),
        // De un jugador solo dice que fue uno. Cuál, lo recuerda aparte para el botín.
        Who::Player => {
            let c = juego.last_hurt_by_player.get(&m.id).map(|c| uuid_ints(c.0));
            jugadores_ya().iter().find(|j| c.is_none_or(|c| escribir_uuid(c) == j.quien)).map(|j| j.id)
        }
    });
    Some(rush::Golpe {
        tipo: nombre(d.kind), quien, con_la_mano: !d.is_projectile(),
        desde: d.from.unwrap_or(v3(m.position)), inmune: m.invulnerable, cuanto: m.last_hurt,
    })
}

/// `PlayerAttack` se llama `minecraft:player_attack` en Minecraft, y así casi todos.
fn nombre(k: DamageKind) -> String {
    if let DamageKind::Named(n) = k { return n.name.into(); }
    let mut s = String::from("minecraft:");
    for (i, c) in format!("{k:?}").chars().enumerate() {
        if c.is_ascii_uppercase() && i > 0 { s.push('_'); }
        s.push(c.to_ascii_lowercase());
    }
    s
}

thread_local! {
    /// Los jugadores no se mueven mientras se mueven las criaturas, así que se miran una vez por tick.
    static JUGADORES: RefCell<(i64, Rc<Vec<rush::Jugador>>)> = RefCell::new((i64::MIN, Rc::default()));
}
fn jugadores_ya() -> Rc<Vec<rush::Jugador>> { JUGADORES.with_borrow(|j| j.1.clone()) }

fn jugadores(juego: &mut Game<'_>, hora: i64) -> Rc<Vec<rush::Jugador>> {
    if JUGADORES.with_borrow(|j| j.0) != hora {
        let mut v = Vec::new();
        if let (Some(p), Some((_, id))) = (juego.player_view(), juego.player_identity()) { v.extend(jugador(&p, id)); }
        if juego.lan.as_ref().is_some_and(|l| !l.hub.guests.is_empty()) {
            for (conexion, p) in juego.lan_guest_views() {
                if let Some((_, id)) = juego.guest_identity(conexion) { v.extend(jugador(&p, id)); }
            }
        }
        JUGADORES.set((hora, Rc::new(v)));
    }
    jugadores_ya()
}

fn jugador(p: &PlayerView, id: u32) -> Option<rush::Jugador> {
    if p.hidden { return None; }
    let modo = if p.spectator { "spectator" } else if p.creative { "creative" } else { "survival" };
    let alto = p.bounds.max.y - p.bounds.min.y;
    let postura = if p.sleeping { "SLEEPING" } else if alto < 1.0 { "SWIMMING" } else if alto < 1.6 { "CROUCHING" } else { "STANDING" };
    let mut estado = format!("{modo} {postura} {} {} {}", p.sneaking as i32, p.sprinting as i32, p.invisible as i32);
    for cosa in [&p.main_hand, &p.off_hand, &p.head, &p.chest, &p.legs, &p.feet] {
        estado.push(' ');
        estado.push_str(cosa.as_deref().unwrap_or("-"));
    }
    // De la mirada sale hacia dónde inclina la cabeza.
    let arriba = -(p.look[1].clamp(-1.0, 1.0).asin().to_degrees()) as f32;
    Some(rush::Jugador { id, quien: escribir_uuid(p.uuid), estado, datos: rush::Prestada {
        vida: if p.alive { p.health } else { 0.0 }, en_suelo: 1, giros: [p.yaw, arriba, p.yaw, p.yaw],
        posicion: v3(p.position), velocidad: v3(p.velocity), ..Default::default()
    } })
}

fn escribir_uuid(u: [i32; 4]) -> String {
    let s = u.iter().fold(String::new(), |s, x| s + &format!("{x:08x}"));
    format!("{}-{}-{}-{}-{}", &s[..8], &s[8..12], &s[12..16], &s[16..20], &s[20..])
}

/// Solo las vacas sin nada especial. Lo que Java todavía no sabría hacer se queda en Rust.
fn es_nuestra(m: &Mob) -> bool {
    let e = &m.extra;
    m.alive() && !m.removed && !e.client_side && !m.no_ai
        && e.mount.is_none() && e.rider.is_none() && m.rider.is_none() && e.leash.is_none() && e.leash_pending.is_none()
        && e.effects.is_empty() && e.in_love == 0
}

/// Pasa a la vaca de Horizon lo que hizo Java, y lo que Horizon calcula en cada turno por su cuenta.
fn recoger(m: &mut Mob, p: &rush::Prestada) {
    m.invulnerable_time = (m.invulnerable_time - 1).max(0);
    m.invulnerable = (m.invulnerable - 1).max(0);
    m.ai.last_hurt_by_player = (m.ai.last_hurt_by_player - 1).max(0);
    m.anim.begin_tick();
    m.previous = m.position;
    (m.previous_yaw, m.previous_head_pitch, m.previous_head_yaw, m.previous_body_yaw) = (m.yaw, m.head_pitch, m.head_yaw, m.body_yaw);

    m.health = p.vida;
    m.hurt_time = p.hurt_time;
    m.death_time = p.death_time;
    m.age = p.tick_count as u32;
    m.fall_distance = p.caida;
    m.on_ground = p.en_suelo != 0;
    m.fire_ticks = p.fuego;
    m.extra.age = p.crecer;
    [m.yaw, m.head_pitch, m.head_yaw, m.body_yaw] = p.giros;
    m.position = Vec3::new(p.posicion[0], p.posicion[1], p.posicion[2]);
    m.velocity = Vec3::new(p.velocidad[0], p.velocidad[1], p.velocidad[2]);
    m.first_tick = false;
    m.update_walk_animation(); // mueve las patas según lo que avanzó
}
