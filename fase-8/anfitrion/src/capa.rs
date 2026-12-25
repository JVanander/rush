//! El turno de una vaca de Horizon, hecho por el código de Minecraft con sus mods.
//!
//! Horizon presta la vaca, las criaturas que tiene cerca y su mundo, este último
//! solo para leer. Aquí se le prestan a Java, y al terminar se recoge la vaca.

use crate::criaturas::{DESTINO, MUDADA, Prestada, TAMANO, V3, tabla_campos};
use crate::jvm;
use crate::zonas::{Zonas, se_tocan};
use anyhow::{Context, Result, bail};
use horizon_client::health::DamageLevel;
use horizon_client::mobs::{Mob, MobEvent, MobWorld, Who, ai::TickProgress};
use horizon_client::world::World;
use horizon_core::{LevelKey, geometry::Vec3};
use horizon_world::registry::{BlockRegistry, BlockStateId};
use jni::JavaVM;
use jni::objects::{GlobalRef, JClass, JIntArray, JObject, JString, JValue, JValueOwned};
use std::collections::{HashMap, HashSet};
use std::fmt::Write as _;
use std::io::Write as _;
use std::sync::Mutex;
use std::sync::atomic::{AtomicBool, AtomicPtr, Ordering};
use std::time::Instant;

const LUGARES: usize = 4096;
/// Hasta dónde se le muestran otras criaturas a la vaca. Ninguna de sus metas mira más lejos.
const VISTA: f64 = 48.0;
/// Cuánto terreno se vigila alrededor de la primera vaca. Es también lo que recibe el árbitro.
const LADO: i32 = 40;
const ALTO: std::ops::RangeInclusive<i32> = -12..=40;

enum Estado { SinArrancar, Lista(Box<Capa>), Apagada }
static CAPA: Mutex<Estado> = Mutex::new(Estado::SinArrancar);

/// Lo que Horizon llama antes del turno de cada criatura. `None` es "hazlo tú".
pub fn turno(m: &mut Mob, w: &MobWorld, nivel: &mut DamageLevel<'_>, eventos: &mut Vec<MobEvent>) -> Option<TickProgress> {
    if !es_nuestra(m, w) { return None; }
    if std::env::var_os("RUSH_SOLO_MEDIR").is_some() { return medir_horizon(m, w, nivel, eventos); }
    // La prueba avisa con un archivo cuándo empezar, para no tomar una vaca que nació con el mundo.
    static EMPEZAR: std::sync::OnceLock<Option<std::path::PathBuf>> = std::sync::OnceLock::new();
    if let Some(aviso) = EMPEZAR.get_or_init(|| std::env::var_os("RUSH_ESPERA").map(Into::into)) && !aviso.exists() { return None; }
    let mut estado = CAPA.lock().unwrap();
    if let Estado::SinArrancar = *estado {
        *estado = match Capa::arrancar(w) {
            Ok(c) => Estado::Lista(Box::new(c)),
            Err(e) => { eprintln!("[rush] Java no arrancó, las vacas siguen en Rust: {e:#}"); Estado::Apagada }
        };
    }
    let Estado::Lista(capa) = &mut *estado else { return None };
    // Mientras se graba, solo una: el árbitro no tiene el terreno de las demás.
    if capa.guion.as_ref().is_some_and(|g| g.vaca != 0 && g.vaca != m.id) { return None; }
    match capa.turno(m, w, eventos) {
        Ok(()) => Some(TickProgress::Complete(true)),
        Err(e) => {
            eprintln!("[rush] error en el turno de la vaca {}, las vacas vuelven a Rust: {e:#}", m.id);
            *estado = Estado::Apagada;
            None
        }
    }
}

/// Para comparar: el turno de la vaca lo hace Horizon, y solo se mira cuánto tarda.
fn medir_horizon(m: &mut Mob, w: &MobWorld, nivel: &mut DamageLevel<'_>, eventos: &mut Vec<MobEvent>) -> Option<TickProgress> {
    static DENTRO: AtomicBool = AtomicBool::new(false); // el turno de Horizon vuelve a pasar por el gancho
    static TIEMPOS: Mutex<Vec<f64>> = Mutex::new(Vec::new());
    if DENTRO.swap(true, Ordering::Relaxed) { return None; }
    let antes = Instant::now();
    let r = m.tick_until_consumption(w, nivel, eventos);
    let t = antes.elapsed().as_secs_f64() * 1e6;
    DENTRO.store(false, Ordering::Relaxed);
    let mut v = TIEMPOS.lock().unwrap();
    v.push(t);
    if v.len() == 200 { eprintln!("[rush] turno de la vaca en Horizon, sin Java: {:.1} µs", medio(&mut v)); v.clear(); }
    Some(r)
}

fn medio(v: &mut [f64]) -> f64 { v.sort_unstable_by(f64::total_cmp); v[v.len() / 2] }

/// Solo las vacas sin nada especial. Lo que Java todavía no sabría hacer se queda en Rust.
fn es_nuestra(m: &Mob, w: &MobWorld) -> bool {
    let e = &m.extra;
    m.kind.id == "minecraft:cow" && w.level == LevelKey::OVERWORLD && m.alive() && !m.removed && !e.client_side && !m.no_ai
        && e.mount.is_none() && e.rider.is_none() && m.rider.is_none() && e.leash.is_none() && e.leash_pending.is_none()
        && e.effects.is_empty() && e.in_love == 0
}

fn v3(v: Vec3) -> V3 { [v.x, v.y, v.z] }

/// Una criatura que Java ya conoce, y cómo quedó la última vez que la vimos.
struct Conocida { lugar: u32, orden: u64, ultima: Prestada }

struct Capa {
    vm: &'static JavaVM,
    puente: GlobalRef,
    servidor: GlobalRef,
    respuestas: Box<Respuestas>,
    conocidas: HashMap<u32, Conocida>,
    guion: Option<Guion>,
    terreno: Option<Terreno>,
    turnos: u64,
    tiempos: Vec<f64>, // de los últimos turnos, en microsegundos
}

struct Guion { archivo: std::io::BufWriter<std::fs::File>, vaca: u32, a_minecraft: Vec<i32>, retoques: u64 }

/// El terreno alrededor de la primera vaca, para notar qué bloques cambia Horizon.
struct Terreno { centro: [i32; 3], bloques: Vec<BlockStateId>, revision: u64 }

/// Lo que necesitan las funciones que llama Java.
struct Respuestas {
    mostrador: Vec<[u64; 8]>,
    mundo: *const World,
    zonas: Zonas,
    lugar: HashMap<u32, u32>, // número de criatura -> lugar
    nacidas: Vec<(u32, u32)>, // lugar y número, de las que agregó Java
    bloques: u64,
    escritos: u64,
}
// El puntero solo vale durante un turno, y todo pasa detrás del candado de CAPA.
unsafe impl Send for Respuestas {}

impl Respuestas {
    fn base(&self) -> *mut u8 { self.mostrador.as_ptr() as *mut u8 }
    fn pos(lugar: usize) -> usize { (lugar + 1) * TAMANO }
    fn pos_lista() -> usize { (LUGARES + 1) * TAMANO }
    fn pos_halladas() -> usize { Self::pos_lista() + 4 * LUGARES }
    fn ver(&self, lugar: u32) -> Prestada { unsafe { (self.base().add(Self::pos(lugar as usize)) as *const Prestada).read() } }
    fn poner(&mut self, lugar: u32, p: Prestada) { unsafe { (self.base().add(Self::pos(lugar as usize)) as *mut Prestada).write(p) } }
    fn numeros(&mut self, desde: usize, v: &[i32]) {
        assert!(v.len() <= LUGARES);
        unsafe { (self.base().add(desde) as *mut i32).copy_from_nonoverlapping(v.as_ptr(), v.len()) }
    }
}

impl Capa {
    fn arrancar(w: &MobWorld) -> Result<Self> {
        let antes = Instant::now();
        let var = |n: &str| std::env::var(n).with_context(|| format!("falta la variable {n}"));
        let build = var("RUSH_BUILD")?;
        let classpath = std::fs::read_to_string(format!("{build}/classpath.txt")).context("falta classpath.txt")?;
        let mut jars = format!("{};{build}/prueba.jar", var("RUSH_MINECRAFT")?);
        let mut mixins = "azar.mixins.json".to_string();
        if let Ok(mod_) = std::env::var("RUSH_MOD") {
            let (jar, config) = mod_.split_once(';').context("RUSH_MOD se escribe jar;config")?;
            jars = format!("{jars};{jar}");
            mixins = format!("{mixins};{config}");
        }
        let vm: &'static JavaVM = Box::leak(Box::new(jvm::arrancar(classpath.trim())?)); // la JVM no se cierra nunca
        let respuestas = Box::new(Respuestas {
            mostrador: vec![[0; 8]; (Respuestas::pos_halladas() + 4 * LUGARES).div_ceil(64)],
            mundo: std::ptr::null(), zonas: Zonas::default(), lugar: HashMap::new(), nacidas: Vec::new(),
            bloques: 0, escritos: 0, 
        });
        let base = respuestas.base() as i64;
        ACTUAL.store(&raw const *respuestas as *mut Respuestas, Ordering::Relaxed);
        let mut env = vm.attach_current_thread_permanently()?;
        let textos: Vec<JObject> = [jars, mixins, tabla_campos(), String::new()].iter()
            .map(|s| env.new_string(s).map(JObject::from)).collect::<jni::errors::Result<_>>()?;
        let mut args: Vec<JValue> = textos.iter().map(JValue::Object).collect();
        args.extend([JValue::Long(base), JValue::Long(respuestas.mostrador.len() as i64 * 64)]);
        let c = env.find_class("horizon/capa/Puente")?;
        let puente = env.new_global_ref(&c)?;
        let r = env.call_static_method(&c, "iniciar", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;JJ)V", &args);
        jvm::revisar(&mut env, r)?;
        let c = env.find_class("horizon/capa/PreguntasRust$Direcciones")?;
        let r = env.call_static_method(&c, "poner", "(JJJJJJJ)V", &funciones().map(JValue::Long));
        jvm::revisar(&mut env, r)?;

        let mut capa = Capa { servidor: puente.clone(), puente, vm, respuestas, conocidas: HashMap::new(), guion: None, terreno: None, turnos: 0, tiempos: Vec::new() };
        capa.servidor = capa.clase("horizon.prueba.ServidorRust")?;
        capa.llamar(&capa.servidor.clone(), "crear", "()V", &[])?;
        let seccion = capa.clase("horizon.juego.SeccionRust")?;
        let nombres = capa.llamar(&seccion, "nombres", "()Ljava/lang/String;", &[])?.l()?;
        let nombres: String = env.get_string(&JString::from(nombres))?.into();
        let a_horizon = traducir(&nombres, w.registry)?;
        let numeros: JIntArray = env.new_int_array(a_horizon.len() as i32)?;
        env.set_int_array_region(&numeros, 0, &a_horizon)?;
        capa.llamar(&seccion, "traduccion", "([I)V", &[JValue::Object(&numeros)])?;
        let args = [JValue::Int(LUGARES as i32), JValue::Long(Respuestas::pos_halladas() as i64), JValue::Long(Respuestas::pos(0) as i64),
            JValue::Long(TAMANO as i64), JValue::Int(MUDADA as i32), JValue::Int(DESTINO as i32)];
        capa.llamar(&capa.servidor.clone(), "conectar", "(IJJJII)V", &args)?;
        if let Ok(ruta) = std::env::var("RUSH_GUION") {
            let mut a_minecraft = vec![0; a_horizon.len()];
            for (i, &h) in a_horizon.iter().enumerate() { a_minecraft[h as usize] = i as i32; }
            capa.guion = Some(Guion { archivo: std::io::BufWriter::new(std::fs::File::create(ruta)?), vaca: 0, a_minecraft, retoques: 0 });
        }
        eprintln!("[rush] Java está listo en {:.1} s: las vacas ejecutan el código de Minecraft", antes.elapsed().as_secs_f64());
        Ok(capa)
    }

    fn clase(&self, nombre: &str) -> Result<GlobalRef> {
        let env = self.vm.attach_current_thread_permanently()?;
        let n: JObject = env.new_string(nombre)?.into();
        let c = self.llamar(&self.puente, "clase", "(Ljava/lang/String;)Ljava/lang/Class;", &[JValue::Object(&n)])?.l()?;
        Ok(env.new_global_ref(c)?)
    }

    fn llamar(&self, clase: &GlobalRef, metodo: &str, firma: &str, args: &[JValue]) -> Result<JValueOwned<'static>> {
        let mut env = self.vm.attach_current_thread_permanently()?;
        let r = env.call_static_method(<&JClass>::from(clase.as_obj()), metodo, firma, args);
        jvm::revisar(&mut env, r)
    }

    /// Crea en Java la pareja de una criatura de Horizon.
    fn llegar(&mut self, id: u32, tipo: &str, edad: i32, p: V3) -> Result<()> {
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "llega {tipo} {id} {edad}{}", hex(&p))?; }
        let env = self.vm.attach_current_thread_permanently()?;
        let t: JObject = env.new_string(tipo)?.into();
        let args = [JValue::Object(&t), JValue::Int(id as i32), JValue::Int(edad), JValue::Double(p[0]), JValue::Double(p[1]), JValue::Double(p[2])];
        self.llamar(&self.servidor, "llegar", "(Ljava/lang/String;IIDDD)V", &args)?;
        env.delete_local_ref(t)?;
        let nacidas = std::mem::take(&mut self.respuestas.nacidas);
        let &[(lugar, quien)] = nacidas.as_slice() else { bail!("llegaron {} criaturas en vez de una", nacidas.len()) };
        if quien != id { bail!("llegó la criatura {quien} en vez de la {id}"); }
        let orden = self.conocidas.len() as u64 + self.turnos;
        self.conocidas.insert(id, Conocida { lugar, orden, ultima: self.respuestas.ver(lugar) });
        Ok(())
    }

    fn quitar(&mut self, id: u32) -> Result<()> {
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "quita {id}")?; }
        self.llamar(&self.servidor, "quitar", "(I)V", &[JValue::Int(id as i32)])?;
        self.conocidas.remove(&id);
        Ok(())
    }

    /// Deja los datos de Horizon en el mostrador. Devuelve si Java debe enterarse de que se movió.
    fn prestar(&mut self, id: u32, mut p: Prestada, es_vaca: bool) -> Result<bool> {
        let c = self.conocidas.get_mut(&id).unwrap();
        let mudada = p.posicion != c.ultima.posicion;
        // La caja y la posición las cambia Java cuando la mueve, con su propio código.
        p.caja = c.ultima.caja;
        p.destino = p.posicion;
        p.posicion = c.ultima.posicion;
        p.mudada = mudada as i32;
        if let Some(g) = &mut self.guion {
            let mut antes = c.ultima;
            antes.destino = antes.posicion;
            if antes != p {
                writeln!(g.archivo, "presta {id}{}", hex(&datos(&p, p.destino)))?;
                g.retoques += es_vaca as u64;
            }
        }
        self.respuestas.poner(c.lugar, p);
        c.ultima = p;
        if mudada { self.respuestas.zonas.ubicar(c.lugar, p.destino); }
        Ok(mudada)
    }

    fn turno(&mut self, m: &mut Mob, w: &MobWorld, eventos: &mut Vec<MobEvent>) -> Result<()> {
        let antes = Instant::now();
        self.respuestas.mundo = w.world;
        let r = self.turno_(m, w, eventos);
        self.respuestas.mundo = std::ptr::null();
        self.turnos += 1;
        self.tiempos.push(antes.elapsed().as_secs_f64() * 1e6);
        if self.turnos % 200 == 0 {
            let medio = medio(&mut self.tiempos);
            self.tiempos.clear();
            let q = &mut self.respuestas;
            eprintln!("[rush] {} turnos en Java; en los últimos 200: {medio:.0} µs cada uno, {} bloques preguntados, {} cambios de bloque sin aplicar; {} criaturas prestadas{}",
                self.turnos, std::mem::take(&mut q.bloques) / 200, q.escritos, self.conocidas.len(),
                self.guion.as_ref().map_or(String::new(), |g| format!("; guion: {} retoques de Horizon a la vaca", g.retoques)));
        }
        r
    }

    fn turno_(&mut self, m: &mut Mob, w: &MobWorld, eventos: &mut Vec<MobEvent>) -> Result<()> {
        let cambios = self.cambios(m, w)?;
        // Las que ya no existen en Horizon.
        let hay: HashSet<u32> = w.others.iter().filter(|o| !o.removed).map(|o| o.id).collect();
        let mut idas: Vec<u32> = self.conocidas.keys().copied().filter(|id| !hay.contains(id)).collect();
        idas.sort_unstable();
        for id in idas { self.quitar(id)?; }

        // La vaca y las demás criaturas.
        let aqui = v3(m.position);
        let mut movidas = Vec::new();
        for o in w.others {
            if o.removed || o.id == m.id { continue; }
            let p = v3(o.position);
            if !self.conocidas.contains_key(&o.id) {
                let lejos: f64 = (0..3).map(|i| (p[i] - aqui[i]).powi(2)).sum();
                if lejos > VISTA * VISTA || !o.kind.id.starts_with("minecraft:") { continue; }
                self.llegar(o.id, &o.kind.id, if o.baby { -24000 } else { 0 }, p)?;
            }
            // De las demás, Horizon solo muestra una parte. El resto queda como lo tenga Java.
            let mut l = self.conocidas[&o.id].ultima;
            (l.vida, l.posicion, l.velocidad, l.giros[0]) = (o.health, p, v3(o.velocity), o.yaw);
            if self.prestar(o.id, l, false)? { movidas.push(self.conocidas[&o.id].lugar as i32); }
        }
        if !self.conocidas.contains_key(&m.id) { self.llegar(m.id, &m.kind.id, m.extra.age, aqui)?; }
        let vida = m.health;
        let prestada = Prestada {
            vida, hurt_time: m.hurt_time, death_time: m.death_time, tick_count: m.age as i32, caida: m.fall_distance,
            en_suelo: m.on_ground as i32, fuego: m.fire_ticks, crecer: m.extra.age, giros: [m.yaw, m.head_pitch, m.head_yaw, m.body_yaw],
            posicion: aqui, velocidad: v3(m.velocity), ..Default::default()
        };
        if self.prestar(m.id, prestada, true)? { movidas.push(self.conocidas[&m.id].lugar as i32); }

        // El turno.
        let (cuantas, lugar) = (movidas.len() as i32, self.conocidas[&m.id].lugar);
        let bloques = cambios.len() as i32 / 5;
        movidas.extend(cambios);
        movidas.push(lugar as i32);
        // En Minecraft, un animal solo pasea si tiene un jugador cerca. Los jugadores los ve Horizon.
        if w.nearest_player.is_some_and(|p| m.distance_sqr(p) < 32.0 * 32.0) {
            if let Some(g) = &mut self.guion { writeln!(g.archivo, "acompaña {}", m.id)?; }
            self.llamar(&self.servidor, "acompañar", "(I)V", &[JValue::Int(m.id as i32)])?;
        }
        self.respuestas.numeros(Respuestas::pos_lista(), &movidas);
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "hora {}\ntick {}", w.game_time, m.id)?; }
        let args = [JValue::Long(Respuestas::pos_lista() as i64), JValue::Int(cuantas), JValue::Int(bloques), JValue::Int(1), JValue::Long(w.game_time)];
        self.llamar(&self.servidor, "tick", "(JIIIJ)V", &args)?;
        // Lo que suelte o cree la vaca lo hace Horizon a su manera; aquí no se duplica.
        for (_, id) in std::mem::take(&mut self.respuestas.nacidas) {
            self.llamar(&self.servidor, "quitar", "(I)V", &[JValue::Int(id as i32)])?;
        }

        // A quién empujó. Horizon suma esos empujones cuando le toque a cada una.
        let mut empujadas = Vec::new();
        for (&id, c) in &mut self.conocidas {
            let p = self.respuestas.ver(c.lugar);
            if p.mudada != 0 { bail!("Java no recibió la criatura {id}"); }
            let v: V3 = std::array::from_fn(|i| p.velocidad[i] - c.ultima.velocidad[i]);
            if id != m.id && v != [0.0; 3] { empujadas.push((c.orden, id, v)); }
            c.ultima = p;
        }
        empujadas.sort_unstable_by_key(|e| e.0);
        eventos.extend(empujadas.into_iter().map(|(_, id, velocity)| MobEvent::Push { target: Who::Mob(id), velocity }));

        let p = self.respuestas.ver(lugar);
        if let Some(g) = &mut self.guion { writeln!(g.archivo, "criatura {}{}", m.id, hex(&datos(&p, p.posicion)))?; g.archivo.flush()?; }
        recoger(m, &p, vida);
        Ok(())
    }

    /// Los bloques que cambió Horizon desde el turno anterior: dónde, cuál había y cuál hay.
    /// Java tiene que enterarse, porque recuerda por dónde se puede caminar.
    fn cambios(&mut self, m: &Mob, w: &MobWorld) -> Result<Vec<i32>> {
        let sitios = |c: [i32; 3]| (-LADO..=LADO).flat_map(move |x| (-LADO..=LADO).flat_map(move |z| ALTO.map(move |y| (c[0] + x, c[1] + y, c[2] + z))));
        let aqui = v3(m.position).map(|v| v.floor() as i32);
        let Some(t) = &mut self.terreno else {
            let bloques: Vec<BlockStateId> = sitios(aqui).map(|(x, y, z)| w.world.block(x, y, z)).collect();
            if let Some(g) = &mut self.guion {
                g.vaca = m.id;
                for ((x, y, z), b) in sitios(aqui).zip(&bloques) {
                    if *b != w.world.air { writeln!(g.archivo, "bloque {x} {y} {z} {}", g.a_minecraft[b.0 as usize])?; }
                }
                writeln!(g.archivo, "listo")?;
            }
            self.terreno = Some(Terreno { centro: aqui, bloques, revision: w.world.revision });
            return Ok(Vec::new());
        };
        if self.guion.is_some() && (aqui[0] - t.centro[0]).abs().max((aqui[2] - t.centro[2]).abs()) > LADO - 20 {
            eprintln!("[rush] el guion termina aquí: la vaca se alejó del terreno copiado");
            self.guion = None;
        }
        let mut v = Vec::new();
        if t.revision == w.world.revision { return Ok(v); }
        t.revision = w.world.revision;
        for ((x, y, z), b) in sitios(t.centro).zip(&mut t.bloques) {
            let ahora = w.world.block(x, y, z);
            if ahora == *b { continue; }
            if v.len() >= 5 * 500 { bail!("cambiaron demasiados bloques a la vez"); }
            if let Some(g) = &mut self.guion { writeln!(g.archivo, "bloque {x} {y} {z} {}", g.a_minecraft[ahora.0 as usize])?; }
            v.extend([x, y, z, b.0 as i32, ahora.0 as i32]);
            *b = ahora;
        }
        Ok(v)
    }
}

/// Pasa a la vaca de Horizon lo que hizo Java, y lo que Horizon calcula en cada turno por su cuenta.
fn recoger(m: &mut Mob, p: &Prestada, vida: f32) {
    m.invulnerable_time = (m.invulnerable_time - 1).max(0);
    m.invulnerable = if p.vida < vida { 20 } else { (m.invulnerable - 1).max(0) };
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

/// Los números de la fase 7, en su mismo orden.
fn datos(p: &Prestada, posicion: V3) -> Vec<f64> {
    let mut v = vec![p.vida as f64, p.hurt_time as f64, p.death_time as f64, p.tick_count as f64, p.caida, p.en_suelo as f64, p.fuego as f64];
    v.extend(p.giros.map(f64::from));
    v.push(p.crecer as f64);
    v.extend(posicion);
    v.extend(p.velocidad);
    v.extend(p.caja);
    v
}

fn hex(v: &[f64]) -> String { v.iter().fold(String::new(), |mut s, x| { write!(s, " {:x}", x.to_bits()).unwrap(); s }) }

/// Para cada bloque de Minecraft, el número que le da Horizon. Se emparejan por su nombre y sus propiedades.
fn traducir(nombres: &str, registro: &BlockRegistry) -> Result<Vec<i32>> {
    let clave = |nombre: &str, mut p: Vec<String>| { p.sort(); format!("{nombre}[{}]", p.join(",")) };
    let mut de_horizon = HashMap::new();
    for i in 0..registro.len() as u32 {
        let b = registro.state(BlockStateId(i)).context("bloque sin nombre")?;
        de_horizon.insert(clave(&b.name, b.properties.iter().map(|(k, v)| format!("{k}={v}")).collect()), i as i32);
    }
    let r: Vec<i32> = nombres.lines().map(|n| {
        let (nombre, p) = n.trim_end_matches(']').split_once('[').unwrap_or((n, ""));
        let k = clave(nombre, p.split(',').filter(|x| !x.is_empty()).map(String::from).collect());
        de_horizon.get(&k).copied().with_context(|| format!("Horizon no tiene {k}"))
    }).collect::<Result<_>>()?;
    if r.len() != registro.len() { bail!("Minecraft tiene {} bloques y Horizon {}", r.len(), registro.len()); }
    let iguales = r.iter().enumerate().filter(|&(i, &h)| i as i32 == h).count();
    eprintln!("[rush] {} estados de bloque emparejados, {iguales} con el mismo número en los dos", r.len());
    Ok(r)
}

// ---- Las funciones que llama Java, siempre dentro de un turno ----

/// Corre `f` con las respuestas del turno actual. El hilo que llamó a Java está esperando, con el candado puesto.
fn responder<T>(f: impl FnOnce(&mut Respuestas) -> T) -> T {
    let p = ACTUAL.load(Ordering::Relaxed);
    assert!(!p.is_null(), "Java preguntó algo antes de tiempo");
    f(unsafe { &mut *p })
}
static ACTUAL: AtomicPtr<Respuestas> = AtomicPtr::new(std::ptr::null_mut());

extern "C" fn bloque(x: i32, y: i32, z: i32) -> i32 {
    responder(|r| {
        r.bloques += 1;
        assert!(!r.mundo.is_null(), "Java preguntó por un bloque fuera de un turno");
        unsafe { &*r.mundo }.block(x, y, z).0 as i32
    })
}

/// Horizon presta su mundo solo para leer. Se cuenta, y el bloque queda como estaba.
extern "C" fn poner_bloque(x: i32, y: i32, z: i32, _: i32) -> i32 {
    responder(|r| r.escritos += 1);
    bloque(x, y, z)
}

extern "C" fn cercanas(x0: f64, y0: f64, z0: f64, x1: f64, y1: f64, z1: f64) -> i32 {
    responder(|r| {
        let c = [x0, y0, z0, x1, y1, z1];
        let mut h = Vec::new();
        r.zonas.cerca(c, |l| if x0 == f64::NEG_INFINITY || se_tocan(&r.ver(l).caja, &c) { h.push(l as i32) });
        r.numeros(Respuestas::pos_halladas(), &h);
        h.len() as i32
    })
}

extern "C" fn por_id(id: i32) -> i32 { responder(|r| r.lugar.get(&(id as u32)).map_or(-1, |&l| l as i32)) }

extern "C" fn se_movio(lugar: i32) {
    responder(|r| { let p = r.ver(lugar as u32).posicion; r.zonas.ubicar(lugar as u32, p); })
}

extern "C" fn nacio(lugar: i32, id: i32, _tipo: i32) {
    se_movio(lugar);
    responder(|r| { r.lugar.insert(id as u32, lugar as u32); r.nacidas.push((lugar as u32, id as u32)); })
}

extern "C" fn murio(lugar: i32) {
    responder(|r| { r.zonas.quitar(lugar as u32); r.lugar.retain(|_, &mut l| l != lugar as u32); })
}

/// En el orden de PreguntasRust.Direcciones.
fn funciones() -> [i64; 7] {
    [bloque as *const () as i64, poner_bloque as *const () as i64, cercanas as *const () as i64, por_id as *const () as i64,
     se_movio as *const () as i64, nacio as *const () as i64, murio as *const () as i64]
}
