//! Lo que los mods cambian de lo que se ve y se oye fuera de las pantallas (`horizon.juego.Mirada`): la niebla, las
//! manos, el contorno del bloque, los sonidos, y empezar a picar o salir del mundo. Horizon pregunta por casi todo en
//! cada cuadro: si ningún mod cambia ese punto, no se llama a Java.

use super::*;
use super::f as fl;
use mod_api::client::fog::FogType;

const NIEBLA: i32 = 0;
const MANOS: i32 = 1;
const CONTORNO: i32 = 2;
const SONIDO: i32 = 3;
const SONIDO_MUNDO: i32 = 4;
const SALIR: i32 = 5;
const PICAR: i32 = 6;

/// La primera pregunta llega desde el hilo que dibuja, y ahí no se espera a que Java arranque.
fn hay(cual: i32) -> bool {
    static CUALES: OnceLock<i32> = OnceLock::new();
    if JAVA.get().is_none_or(Option::is_none) { return false; }
    CUALES.get_or_init(|| cliente(De::Mirada, "cuales", "()I", |_, f| Ok(f(&[])?.i()?)).unwrap_or(0)) & 1 << cual != 0
}

pub fn niebla(e: &mut RenderFogEvent<'_>) {
    if !hay(NIEBLA) { return; }
    let tipo = match e.fog_type { FogType::Water => 1, FogType::Lava => 2, FogType::PowderSnow => 3, _ => 0 };
    let n = &e.fog;
    let era = [n.color[0], n.color[1], n.color[2], n.color[3], n.environmental_start, n.environmental_end, n.render_distance_start, n.render_distance_end, n.sky_end, n.cloud_end];
    let [x, y, w] = e.camera;
    let r = cliente(De::Mirada, "niebla", "(FDDDI[F)[F", |j, f| {
        let env = jvm::entrar(j.vm)?;
        let datos = env.new_float_array(era.len() as i32)?;
        env.set_float_array_region(&datos, 0, &era)?;
        let a = jni::objects::JFloatArray::from(f(&[fl(e.partial), d(x), d(y), d(w), i(tipo), obj(&datos)])?.l()?);
        let mut queda = era;
        env.get_float_array_region(&a, 0, &mut queda)?;
        Ok(queda)
    });
    let Some(q) = r else { return };
    e.fog.color = [q[0], q[1], q[2], q[3]].map(|v| v.clamp(0.0, 1.0));
    e.fog.environmental_start = q[4];
    e.fog.environmental_end = q[5];
    e.fog.render_distance_start = q[6];
    e.fog.render_distance_end = q[7];
    e.fog.sky_end = q[8];
    e.fog.cloud_end = q[9];
}

/// Una mano en primera persona. Cancel: un mod no quiere que se dibuje.
pub fn mano(h: &dyn ClientHost, e: &mut RenderHandEvent<'_, '_>) -> Flow {
    if !hay(MANOS) { return Flow::Continue; }
    let m = &e.render;
    let (parcial, inclinacion, zurda, golpe, equipo, luz, objeto) = (m.partial, m.interpolated_pitch, m.hand == Hand::Off, m.swing, m.equip, m.packed_light, m.stack);
    let r = cliente(De::Mirada, "mano", "(FFZFFI[B)[F", |j, f| {
        let objeto = en_java(j, h, objeto)?;
        let a = jni::objects::JFloatArray::from(f(&[fl(parcial), fl(inclinacion), z(zurda), fl(golpe), fl(equipo), i(luz as i32), obj(&objeto)])?.l()?);
        if a.is_null() { return Ok(None); }
        let mut q = [0.0; 8];
        jvm::entrar(j.vm)?.get_float_array_region(&a, 0, &mut q)?;
        Ok(Some(q))
    });
    let Some(Some(q)) = r else { return Flow::Continue };
    if q[0] != 0.0 { return Flow::Cancel; }
    for k in 0..3 {
        e.render.translation[k] += q[1 + k];
        e.render.rotation[k] += q[4 + k];
    }
    e.render.scale *= q[7];
    Flow::Continue
}

/// El contorno del bloque al que se apunta. Cancel: un mod no quiere que se marque.
pub fn contorno(pos: [i32; 3]) -> Flow {
    if !hay(CONTORNO) { return Flow::Continue; }
    let [x, y, w] = pos;
    if cliente(De::Mirada, "contorno", "(III)Z", |_, f| Ok(f(&[i(x), i(y), i(w)])?.z()?)).unwrap_or(false) { Flow::Cancel } else { Flow::Continue }
}

pub fn suena(e: &mut PlaySoundEvent<'_>) {
    if !e.starting || e.sound.is_none() || !hay(SONIDO) { return; }
    let s = &e.original;
    let [x, y, w] = s.position;
    let callado = cliente(De::Mirada, "callado", "(Ljava/lang/String;Ljava/lang/String;FFDDDZ)Z", |j, f| {
        Ok(f(&[obj(&cadena(j, &s.identifier)?), obj(&cadena(j, &format!("{:?}", s.source))?), fl(s.volume), fl(s.pitch), d(x), d(y), d(w), z(s.relative)])?.z()?)
    });
    if callado == Some(true) {
        if std::env::var_os("RUSH_OYE").is_some() { eprintln!("[rush] un mod calla {}", s.identifier); }
        *e.sound = None;
    }
}

/// Un sonido en un punto del mundo, del lado de quien juega: un mod lo puede cambiar o cancelar.
pub fn suena_en_el_mundo(e: &mut PlayLevelSoundAtPositionEvent) -> Flow {
    if !hay(SONIDO_MUNDO) { return Flow::Continue; }
    let [x, y, w] = e.position;
    let r = cliente(De::Mirada, "enElMundo", "(Ljava/lang/String;Ljava/lang/String;FFDDD)Ljava/lang/String;", |j, f| {
        a_texto(j, f(&[obj(&cadena(j, &e.sound.to_string())?), obj(&cadena(j, &format!("{:?}", e.source))?), fl(e.volume), fl(e.pitch), d(x), d(y), d(w)])?.l()?)
    });
    // Sin respuesta de Java (se quejó) queda como estaba; una respuesta vacía es que el mod lo canceló.
    let Some(dicho) = r else { return Flow::Continue };
    let Some(dicho) = dicho else { return Flow::Cancel };
    let p: Vec<&str> = dicho.split(' ').collect();
    if let [nombre, volumen, tono] = p[..] {
        if let Ok(nombre) = mod_api::Identifier::parse(nombre) { *e.sound = nombre; }
        e.volume = volumen.parse().unwrap_or(e.volume);
        e.pitch = tono.parse().unwrap_or(e.pitch);
    }
    Flow::Continue
}

pub fn sale() {
    if hay(SALIR) { cliente(De::Mirada, "sale", "()V", |_, f| f(&[]).map(drop)); }
}

pub fn pica(e: &ClientMiningPrediction) -> Flow {
    if !e.starting || !hay(PICAR) { return Flow::Continue; }
    let [x, y, w] = e.pos;
    // La cara, con los números de Direction: abajo, arriba, norte, sur, oeste, este.
    let cara = match e.face { [0, -1, 0] => 0, [0, 0, -1] => 2, [0, 0, 1] => 3, [-1, 0, 0] => 4, [1, 0, 0] => 5, _ => 1 };
    if cliente(De::Mirada, "noPica", "(IIII)Z", |_, f| Ok(f(&[i(x), i(y), i(w), i(cara)])?.z()?)).unwrap_or(false) { Flow::Cancel } else { Flow::Continue }
}
