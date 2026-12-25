//! La parte que sí conoce los tipos internos de Horizon. Se compila dentro del
//! juego, en el módulo del aviso, y traduce en las dos direcciones.

use super::Game;
use horizon_client::mobs::Mob;
use horizon_core::{LevelKey, geometry::Vec3};
use horizon_world::registry::{BlockRegistry, BlockStateId};
use horizon_client::world::World;

struct Mundo<'a>(&'a World, &'a BlockRegistry);

impl rush::Mundo for Mundo<'_> {
    fn bloque(&self, x: i32, y: i32, z: i32) -> u32 { self.0.block(x, y, z).0 }
    fn revision(&self) -> u64 { self.0.revision }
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
    let m = &juego.mobs[cual];
    if juego.level_key() != LevelKey::OVERWORLD || !es_nuestra(m) { return false; }
    rush::cronometro(hora);
    if rush::solo_medir() { return false; }

    let otras: Vec<rush::Otra> = juego.mobs.iter().filter(|o| !o.removed && o.id != id).map(|o| rush::Otra {
        id: o.id, tipo: &o.kind.id, cria: o.is_baby(), vida: o.health, posicion: v3(o.position), velocidad: v3(o.velocity), giro: o.yaw,
    }).collect();
    let datos = rush::Prestada {
        vida: m.health, hurt_time: m.hurt_time, death_time: m.death_time, tick_count: m.age as i32, caida: m.fall_distance,
        en_suelo: m.on_ground as i32, fuego: m.fire_ticks, crecer: m.extra.age, giros: [m.yaw, m.head_pitch, m.head_yaw, m.body_yaw],
        posicion: v3(m.position), velocidad: v3(m.velocity), ..Default::default()
    };
    let hecho = rush::turno(&rush::Turno {
        id, tipo: &m.kind.id, datos, hora, mundo: &Mundo(&juego.world, juego.pack.assets.registry), otras: &otras,
        jugador_cerca: juego.level_players().iter().any(|p| p.alive && !p.spectator && m.distance_sqr(p.position) < 32.0 * 32.0),
    });
    let Some(hecho) = hecho else { return false };

    recoger(&mut juego.mobs[cual], &hecho.datos);
    // Como Entity.push: el empujón se nota en el turno de la otra.
    for (otra, v) in hecho.empujones {
        if let Some(o) = juego.mobs.iter_mut().find(|o| o.id == otra) {
            o.velocity = Vec3::new(o.velocity.x + v[0], o.velocity.y + v[1], o.velocity.z + v[2]);
            o.needs_sync = true;
        }
    }
    juego.creatures.ticked.insert(id);
    true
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
    m.invulnerable = if p.vida < m.health { 20 } else { (m.invulnerable - 1).max(0) };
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
