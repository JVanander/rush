//! La parte que sí conoce los tipos internos de Horizon. Se compila dentro del
//! juego, en el módulo del aviso, y traduce en las dos direcciones.

use super::Game;
use horizon_client::lan::playerdata::uuid_ints;
use horizon_client::mobs::{Damage, DamageKind, Mob, PlayerView, Species, Who, aquatic, rabbit, sync};
use horizon_core::{LevelKey, geometry::Vec3};
use horizon_world::registry::{BlockRegistry, BlockStateId};
use horizon_client::chunk::Section;
use horizon_client::world::World;
use std::cell::RefCell;
use std::collections::{HashMap, HashSet};
use std::rc::Rc;

/// Punteros y no préstamos, porque a mitad del turno la criatura puede cambiar un bloque de este mismo mundo.
struct Mundo(*const World, *const BlockRegistry);

impl Mundo { fn mundo(&self) -> &World { unsafe { &*self.0 } } }

impl rush::Mundo for Mundo {
    fn bloque(&self, x: i32, y: i32, z: i32) -> u32 { self.mundo().block(x, y, z).0 }
    fn revision(&self) -> u64 { self.mundo().revision }
    fn trozo(&self, x: i32, y: i32, z: i32) -> Option<rush::Trozo> {
        let c = self.mundo().chunks.get_chunk(x >> 4, z >> 4)?;
        Some(c.sections.get(c.section_index(y)?)?.clone())
    }
    fn distintos(&self, antes: Option<&rush::Trozo>, ahora: Option<&rush::Trozo>, f: &mut dyn FnMut(usize, u32, u32)) {
        let abrir = |t: Option<&rush::Trozo>| {
            let mut v = [self.aire(); 4096];
            if let Some(s) = t.and_then(|t| t.downcast_ref::<Section>()) { s.unpack(&mut v); }
            v
        };
        for (i, (a, b)) in abrir(antes).into_iter().zip(abrir(ahora)).enumerate() { if a != b { f(i, a, b); } }
    }
    fn aire(&self) -> u32 { self.mundo().air.0 }
    fn nombres(&self) -> Vec<String> {
        let registro = unsafe { &*self.1 };
        (0..registro.len() as u32).map(|i| registro.state(BlockStateId(i)).map_or(String::new(), |b| {
            let p: Vec<String> = b.properties.iter().map(|(k, v)| format!("{k}={v}")).collect();
            format!("{}[{}]", b.name, p.join(","))
        })).collect()
    }
}

/// Las criaturas de Horizon, y el número de la que tiene el turno. Solo se miran antes de que empiece.
struct Otras(*const [Mob], u32);

impl rush::Otras for Otras {
    fn cada(&self, f: &mut dyn FnMut(usize, rush::Otra)) {
        for (k, o) in unsafe { &*self.0 }.iter().enumerate() {
            if o.removed || o.id == self.1 { continue; }
            f(k, rush::Otra { id: o.id, cria: o.is_baby(), vida: o.health, posicion: v3(o.position), velocidad: v3(o.velocity), giro: o.yaw });
        }
    }
    fn tipo(&self, lugar: usize) -> &'static str { especie(&unsafe { &*self.0 }[lugar].kind.id) }
}

fn v3(v: Vec3) -> rush::V3 { [v.x, v.y, v.z] }

/// El nombre de cada especie, guardado para siempre: Horizon puede quitar una criatura a mitad del turno, y su nombre con ella.
fn especie(tipo: &str) -> &'static str {
    thread_local! { static NOMBRES: RefCell<HashSet<&'static str>> = RefCell::default(); }
    NOMBRES.with_borrow_mut(|n| n.get(tipo).copied().unwrap_or_else(|| { let t: &'static str = Box::leak(tipo.into()); n.insert(t); t }))
}

/// El turno de una criatura, en Java. `false` es "que lo haga Horizon".
pub fn turno(juego: &mut Game<'_>, id: u32) -> bool {
    let hora = juego.world.game_time;
    let Some(cual) = juego.mobs.iter().position(|m| m.id == id) else { return false };
    if juego.level_key() != LevelKey::OVERWORLD || !es_nuestra(&juego.mobs[cual]) { return false; }
    rush::cronometro(hora);
    if rush::solo_medir() { return false; }

    rush::empieza_a_medir();
    let jugadores = jugadores(juego, hora);
    let Some(nivel) = (&*juego as &dyn mod_api::ServerHost).level("minecraft:overworld") else { return false };
    let m = &juego.mobs[cual];
    let datos = rush::Prestada {
        vida: m.health, hurt_time: m.hurt_time, death_time: m.death_time, tick_count: m.age as i32, caida: m.fall_distance,
        en_suelo: m.on_ground as i32, fuego: m.fire_ticks, crecer: m.extra.age, giros: [m.yaw, m.head_pitch, m.head_yaw, m.body_yaw],
        posicion: v3(m.position), velocidad: v3(m.velocity), ..Default::default()
    };
    let (tipo, golpe) = (especie(&m.kind.id), golpe(juego, m));
    let mundo = Mundo(&raw const juego.world, juego.pack.assets.registry);
    // Solo se usa mientras dura el turno.
    let host: *mut (dyn mod_api::ServerHost + '_) = juego;
    let host = unsafe { std::mem::transmute::<*mut (dyn mod_api::ServerHost + '_), *mut (dyn mod_api::ServerHost + 'static)>(host) };
    let hecho = rush::turno(&rush::Turno { id, tipo, datos, hora, nivel, juego: host, golpe, otras: &Otras(&raw const *juego.mobs, id), jugadores: &jugadores, mundo: &mundo });
    let Some(hecho) = hecho else { return false };

    // Lo que hizo pudo agregar o quitar criaturas, así que se busca otra vez.
    if let Some(m) = juego.mobs.iter_mut().find(|m| m.id == id && !m.removed).filter(|_| !hecho.se_fue) {
        // Lo que se ve va primero: la vida, la edad y el fuego que valen son los de los números.
        if let Some(b) = &hecho.se_vio { ver(m, b); }
        recoger(m, &hecho.datos);
        if let Some(h) = &hecho.herida {
            // La marca del turno anterior evita que el próximo la tome por un golpe nuevo.
            m.last_damage = Some((Damage::of(Game::damage_kind(&juego.health_resources.damage, &h.tipo)), i64::from(m.age) - 1));
            (m.invulnerable, m.last_hurt) = (h.inmune, h.cuanto);
        }
        if let Some(a) = hecho.agua { m.fluids.in_water = a; }
        animar(m, hora);
    }
    for (quien, cual) in hecho.gestos { gesto(juego, quien, cual); }
    for (quien, accion) in hecho.brazos {
        // ClientboundAnimatePacket: 0 es la mano derecha y 3 la otra.
        if let Some(m) = juego.mobs.iter_mut().find(|m| m.id == quien) && matches!(accion, 0 | 3) { m.swing_hand(accion == 3, 6); }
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
    rush::parte(7);
    true
}

/// La ronda de turnos que está haciendo Horizon en un mundo.
#[derive(Default)]
struct Pasada {
    /// El número más alto que había al empezar. Las que nacen durante la ronda tienen uno mayor, y esperan a la siguiente.
    hasta: Option<u32>,
    /// Las que ya tuvieron su turno dentro de una tanda.
    hechas: HashSet<u32>,
    /// La que recibió su aviso en una tanda, pero no la movió Java.
    avisada: Option<u32>,
}
thread_local! { static PASADA: RefCell<Pasada> = RefCell::default(); }

pub fn empieza_la_pasada(hasta: Option<u32>, nubes: bool) {
    PASADA.with_borrow_mut(|p| { p.hechas.clear(); p.avisada = None; p.hasta = hasta.filter(|_| !nubes); });
}
/// Terminó el tick: lo anotado ya no vale.
pub fn termina_la_pasada() { empieza_la_pasada(None, true); }
pub fn ya_paso(id: u32) -> bool { PASADA.with_borrow(|p| !p.hechas.is_empty() && p.hechas.contains(&id)) }
pub fn ya_avisada(id: u32) -> bool { PASADA.with_borrow_mut(|p| p.avisada.take_if(|a| *a == id).is_some()) }

/// Acaba de pasar `id`. Si las que siguen también son de Java, pasan ahora, en el mismo orden y con los mismos avisos.
/// Se detiene en la primera que tenga algo distinto, y esa recibe su propio aviso, como siempre.
pub fn tanda(juego: &mut Game<'_>, mundo: &str, mut id: u32) {
    let Some(hasta) = PASADA.with_borrow(|p| p.hasta) else { return };
    let corre = juego.entity_ticking_area();
    let mut k = 0;
    loop {
        // Su lugar cambia si en el turno anterior nació o se fue alguna.
        if juego.mobs.get(k).is_none_or(|m| m.id != id) {
            let Some(n) = juego.mobs.iter().position(|m| m.id == id) else { return };
            k = n;
        }
        k += 1;
        let Some(m) = juego.mobs.get(k) else { return };
        let (x, z) = (m.position.x.floor() as i32, m.position.z.floor() as i32);
        if m.id > hasta || !es_nuestra(m) || !rush::la_mueve_java(&m.kind.id) || !juego.world.loaded(x, z) || !corre(x, z) { return; }
        let tipo = especie(&m.kind.id);
        id = m.id;
        if rush::tiene_momento(tipo, "repone") { mirar_mercancia(juego, id); }
        let mut cancelado = false;
        juego.fire_entity_tick_pre(mundo, id, tipo, &mut cancelado);
        if !cancelado {
            if !turno(juego, id) { return PASADA.with_borrow_mut(|p| p.avisada = Some(id)); }
            juego.native_entity_tick_post(mundo, id, tipo);
        }
        PASADA.with_borrow_mut(|p| p.hechas.insert(id));
    }
}

/// Lo que Minecraft les manda a los clientes cuando cambia cómo se ve una criatura. Horizon ya sabe leerlo, de cuando
/// entra a un servidor de Minecraft.
fn ver(m: &mut Mob, bytes: &[u8]) {
    use horizon_protocol::buf::Codec;
    match horizon_protocol::packets::play::SetEntityData::read(&mut horizon_protocol::buf::Reader::new(bytes)) {
        Ok(d) => { crate::game::remote_mob_data::apply(m, &d.values, &Default::default(), -1); }
        Err(e) => eprintln!("[rush] Horizon no entendió cómo se ve {}: {e:?}", m.kind.id),
    }
    m.needs_sync = true;
}

/// Lo que en Minecraft calcula el cliente para dibujarla: los brazos del gólem, los tentáculos del calamar, el salto del conejo.
fn animar(m: &mut Mob, hora: i64) {
    let mut avisos = Vec::new();
    aquatic::squid_client_step(m, &mut avisos);
    if m.species() == Species::Rabbit { rabbit::post_tick(m); }
    sync::client_tick(m, hora, &mut avisos);
    m.outbox.extend(avisos);
}

/// `Entity.handleEntityEvent`, en este equipo y en los de quienes entraron por la red.
fn gesto(juego: &mut Game<'_>, quien: u32, cual: u8) {
    let Some(m) = juego.mobs.iter_mut().find(|m| m.id == quien) else { return };
    let donde = v3(m.position);
    sync::entity_event(m, cual);
    match (m.species(), cual) {
        (Species::Rabbit, 1) => rabbit::hop_event(m),
        (Species::Squid | Species::GlowSquid, 19) => aquatic::squid_cycle_event(m),
        _ => {}
    }
    juego.lan_entity_event(quien as i32, cual as i8, donde);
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

/// Solo las que no tienen nada especial. Lo que Java todavía no sabría hacer se queda en Rust.
fn es_nuestra(m: &Mob) -> bool {
    let e = &m.extra;
    m.alive() && !m.removed && !e.client_side && !m.no_ai
        && e.mount.is_none() && e.rider.is_none() && m.rider.is_none() && e.leash.is_none() && e.leash_pending.is_none()
        && e.in_love == 0
}

thread_local! {
    /// Cómo estaba la mercancía de cada aldeano al empezar su turno: Horizon avisa que la renovó cuando ya lo hizo.
    static MERCANCIA: RefCell<HashMap<u32, Box<horizon_client::merchant::Trader>>> = RefCell::default();
}

/// Antes del turno de un aldeano que mueve Horizon.
pub fn mirar_mercancia(juego: &Game<'_>, id: u32) {
    let trade = juego.mobs.iter().find(|m| m.id == id).and_then(|m| m.extra.trade.as_ref()).filter(|t| !t.unset).cloned();
    MERCANCIA.with_borrow_mut(|m| { m.clear(); if let Some(t) = trade { m.insert(id, t); } });
}

/// Un aldeano renueva su mercancía, y algún mod cambió cómo: lo decide Java. `false` es "que lo haga Horizon".
/// Con `ya_repuso`, Horizon ya la renovó: primero se deja como estaba.
pub fn repone(juego: &mut Game<'_>, id: u32, ya_repuso: bool) -> bool {
    if juego.level_key() != LevelKey::OVERWORLD { return false; }
    let Some(m) = juego.mobs.iter_mut().find(|m| m.id == id) else { return false };
    if !rush::tiene_momento(&m.kind.id, "repone") { return false; }
    let mut puso = None;
    if ya_repuso {
        let Some(antes) = MERCANCIA.with_borrow_mut(|m| m.remove(&id)) else { return false };
        puso = m.extra.trade.replace(antes);
    }
    // Minecraft no guarda el último día en que miró, y Horizon tampoco lo entrega con los demás datos.
    let (visto, hoy) = (m.extra.trade.as_ref().map_or(0, |t| t.check_day), juego.world.day_time.div_euclid(24000));
    let bien = rush::repone(juego, id, visto);
    if let Some(m) = juego.mobs.iter_mut().find(|m| m.id == id) {
        if !bien && puso.is_some() { m.extra.trade = puso; }
        else if let Some(t) = m.extra.trade.as_mut() { t.check_day = hoy; }
    }
    bien
}

/// Pasa a la criatura de Horizon lo que hizo Java, y lo que Horizon calcula en cada turno por su cuenta.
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
