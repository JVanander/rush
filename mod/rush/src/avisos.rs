//! Lo que pasa del lado de quien juega y un mod quiere saber (`horizon.juego.Avisos`): un clic al aire, volver a
//! aparecer, una línea en el chat, dónde va la cámara. Si ningún mod lo escucha, no se llama a Java.

use super::*;
use super::f as fl;
use std::sync::atomic::{AtomicU32, Ordering};

const PEGA_AL_AIRE: i32 = 0;
const USA_AL_AIRE: i32 = 1;
const REAPARECE: i32 = 2;
const RECETAS: i32 = 3;
const CHAT: i32 = 4;
const CAMARA: i32 = 5;
const VISTA: i32 = 6;

/// La primera pregunta llega desde el hilo que dibuja, y ahí no se espera a que Java arranque.
fn hay(cual: i32) -> bool {
    static CUALES: OnceLock<i32> = OnceLock::new();
    if JAVA.get().is_none_or(Option::is_none) { return false; }
    CUALES.get_or_init(|| cliente(De::Avisos, "cuales", "()I", |_, f| Ok(f(&[])?.i()?)).unwrap_or(0)) & 1 << cual != 0
}
fn pasa(cual: i32, otra: bool) { if hay(cual) { cliente(De::Avisos, "pasa", "(IZ)V", |_, f| f(&[i(cual), z(otra)]).map(drop)); } }

pub fn pega_al_aire() { pasa(PEGA_AL_AIRE, false); }
pub fn usa_al_aire(e: &RightClickEmptyEvent) { pasa(USA_AL_AIRE, e.hand == Hand::Off); }
pub fn reaparece() { pasa(REAPARECE, false); }
pub fn recetas() { pasa(RECETAS, false); }

/// Lo que dice el juego, no lo que escribe otro jugador. A Java va sin colores; si no lo cambia, queda como estaba.
pub fn chat(e: &mut ClientChatReceivedEvent<'_>) -> Flow {
    if !e.system || !hay(CHAT) { return Flow::Continue; }
    let r = cliente(De::Avisos, "chat", "(Ljava/lang/String;Z)Ljava/lang/String;", |j, f| a_texto(j, f(&[obj(&cadena(j, &e.message.plain())?), z(e.overlay)])?.l()?));
    match r.flatten() {
        None => Flow::Continue,
        Some(t) if t.is_empty() => Flow::Cancel,
        Some(t) => { *e.message = texto_de(&t); Flow::Continue }
    }
}

pub fn camara(e: &mut CameraPoseEvent<'_>) {
    if !hay(CAMARA) { return; }
    let [x, y, w] = *e.position;
    let r = cliente(De::Avisos, "camara", "(DDDFFF)[D", |j, f| {
        let a = jni::objects::JDoubleArray::from(f(&[d(x), d(y), d(w), fl(e.yaw), fl(e.pitch), fl(e.partial)])?.l()?);
        if a.is_null() { return Ok(None); }
        let mut p = [0.0; 6];
        jvm::entrar(j.vm)?.get_double_array_region(&a, 0, &mut p)?;
        Ok(Some(p))
    });
    let p = r.flatten();
    LADEO.store(p.map_or(0.0, |p| p[5] as f32).to_bits(), Ordering::Relaxed);
    if let Some([x, y, w, giro, inclinacion, _]) = p {
        *e.position = [x, y, w];
        e.yaw = giro as f32;
        e.pitch = inclinacion as f32;
    }
}

/// Horizon pregunta el ladeo justo después de la posición, así que se calcula junto con ella.
static LADEO: AtomicU32 = AtomicU32::new(0);
pub fn ladeo(e: &mut CameraRollEvent) { e.roll += f32::from_bits(LADEO.load(Ordering::Relaxed)); }

fn vista(del_jugador: bool, era: f32, parcial: f32) -> f32 {
    if !hay(VISTA) { return era; }
    cliente(De::Avisos, "vista", "(ZFF)F", |_, f| Ok(f(&[z(del_jugador), fl(era), fl(parcial)])?.f()?)).unwrap_or(era)
}
pub fn vista_del_jugador(e: &mut ComputeFovModifierEvent<'_>) { e.modifier = vista(true, e.modifier, 0.0); }
pub fn grados(e: &mut ComputeFovEvent) { e.degrees = vista(false, e.degrees, e.partial); }
