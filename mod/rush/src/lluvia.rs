//! La lluvia, cuando un mod cambia cómo suena, y lo que los mods del cliente hacen sonar y volar en cada tic.

use super::*;
use std::sync::atomic::{AtomicBool, Ordering::Relaxed};

/// Dónde iba a sonar, y si era en el techo de quien la oye.
static GOTAS: Mutex<Vec<([i32; 3], bool)>> = Mutex::new(Vec::new());
/// Lo que suena ahora lo pidió Java: no hay que volver a preguntarle.
static DE_JAVA: AtomicBool = AtomicBool::new(false);
static CAMBIA: OnceLock<bool> = OnceLock::new();

/// `Hooks::play_sound`. Ahí no se puede mirar el mundo, así que se calla la de Horizon y Java decide en el tic siguiente.
pub fn al_sonar(e: &mut PlaySoundEvent<'_>) {
    if !e.starting || CAMBIA.get() != Some(&true) || DE_JAVA.load(Relaxed) { return; }
    let arriba = match e.original.identifier.as_str() { "minecraft:weather.rain" => false, "minecraft:weather.rain.above" => true, _ => return };
    GOTAS.lock().unwrap().push((e.original.position.map(|v| v.floor() as i32), arriba));
    *e.sound = None;
}

/// Le pasa a Java las que faltan. Las hace sonar `Sesion.clima`.
pub fn contar() {
    CAMBIA.get_or_init(|| cliente(De::Sesion, "cambiaLaLluvia", "()Z", |_, f| Ok(f(&[])?.z()?)).unwrap_or(false));
    for (p, arriba) in std::mem::take(&mut *GOTAS.lock().unwrap()) {
        cliente(De::Sesion, "gota", "(IIIZ)V", |_, f| f(&[i(p[0]), i(p[1]), i(p[2]), z(arriba)]).map(drop));
    }
}

/// Lo que anotó Java en este tic: ver `Vista.anotando`.
pub fn tocar(h: &mut dyn ClientHost, nota: &[u8]) {
    if nota.is_empty() { return; }
    // Para las pruebas: lo que suena no se ve en ninguna captura.
    if nota[0] == 1 && std::env::var_os("RUSH_OYE").is_some() {
        let n = u16::from_be_bytes([nota[1], nota[2]]) as usize;
        eprintln!("[rush] suena por un mod: {}", String::from_utf8_lossy(&nota[3..3 + n]));
    }
    DE_JAVA.store(true, Relaxed);
    let r = crate::vista::hacer(h, nota);
    DE_JAVA.store(false, Relaxed);
    if let Err(e) = r { queja(&e.context("al hacer sonar lo de un mod")); }
}
