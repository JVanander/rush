//! Cómo se dibujan las criaturas que un mod cambia (`horizon.pantalla.Criaturas`).
//!
//! Horizon dibuja cada criatura en cada cuadro, y cruzar a Java cada vez costaría demasiado. Una vez por tic se le
//! pregunta a Java por las que hay cerca de alguien; al dibujar solo se lee lo que quedó anotado. Si ningún mod
//! cambia los dibujantes, no se cruza nunca.

use super::*;
use jni::objects::JValue;
use std::sync::{RwLock, atomic::{AtomicBool, Ordering::Relaxed}};

/// A qué distancia de un jugador se calcula el dibujo.
const CERCA: f64 = 48.0;

#[derive(Clone, Copy)]
struct Dibujo { tinte: u32, postura: Option<[f32; 16]> }

static CLASE: OnceLock<GlobalRef> = OnceLock::new();
static HACE: OnceLock<bool> = OnceLock::new();
/// Para no tomar el candado en cada cuadro cuando no hay nada anotado.
static HAY: AtomicBool = AtomicBool::new(false);
static DIBUJOS: RwLock<Option<HashMap<u32, Dibujo>>> = RwLock::new(None);

pub(super) fn conectar(clase: &impl Fn(&str) -> Result<GlobalRef>) -> Result<()> {
    // Para comparar: con RUSH_SIN_CUERPOS=1 las criaturas se dibujan como las dibuja Horizon.
    if std::env::var_os("RUSH_MODS").is_some() && std::env::var_os("RUSH_SIN_CUERPOS").is_none() { let _ = CLASE.set(clase("horizon.pantalla.Criaturas")?); }
    Ok(())
}

fn hace(j: &Java, clase: &GlobalRef) -> bool {
    *HACE.get_or_init(|| {
        let r = (|| -> Result<bool> {
            let mut env = jvm::entrar(j.vm)?;
            let v = env.call_static_method(<&JClass>::from(clase.as_obj()), "hace", "()Z", &[]);
            Ok(jvm::revisar(&mut env, v)?.z()?)
        })();
        r.map_err(|e| queja(&e.context("en Criaturas.hace"))).unwrap_or(false)
    })
}

/// Al final de cada tic del servidor.
pub fn tic(h: &mut dyn ServerHost) {
    let (Some(Some(j)), Some(clase)) = (JAVA.get(), CLASE.get()) else { return };
    if !hace(j, clase) { return; }
    let Some(nivel) = h.level("minecraft:overworld") else { return };
    let jugadores: Vec<[f64; 3]> = nivel.online_players(&*h).unwrap_or_default().into_iter().filter_map(|p| p.entity().position(&*h)).collect();
    let Some(&ojo) = jugadores.first() else { return };
    let mut ids: Vec<i32> = Vec::new();
    for p in jugadores {
        let desde = [p[0] - CERCA, p[1] - CERCA, p[2] - CERCA];
        let hasta = [p[0] + CERCA, p[1] + CERCA, p[2] + CERCA];
        for e in nivel.entities_in(&*h, desde, hasta).unwrap_or_default() {
            let id = e.id() as i32;
            if !ids.contains(&id) && e.kind(&*h).is_some_and(|k| crate::la_mueve_java(&k.id(&*h))) { ids.push(id); }
        }
    }
    let nuevos = if ids.is_empty() { HashMap::new() } else {
        let r = con_todo(h, nivel, || mirar(j, clase, &ids, ojo).map_err(|e| queja(&e.context("en Criaturas.mirar"))).ok()).flatten();
        match r { Some(r) => leer(&r), None => return }
    };
    HAY.store(!nuevos.is_empty(), Relaxed);
    *DIBUJOS.write().unwrap() = Some(nuevos);
}

fn mirar(j: &Java, clase: &GlobalRef, ids: &[i32], ojo: [f64; 3]) -> Result<Vec<u8>> {
    let mut env = jvm::entrar(j.vm)?;
    env.push_local_frame(8)?;
    let r = (|| -> Result<Vec<u8>> {
        let a = env.new_int_array(ids.len() as i32)?;
        env.set_int_array_region(&a, 0, ids)?;
        let v = env.call_static_method(<&JClass>::from(clase.as_obj()), "mirar", "([IDDD)[B", &[JValue::Object(&a), JValue::Double(ojo[0]), JValue::Double(ojo[1]), JValue::Double(ojo[2])]);
        let o = JByteArray::from(jvm::revisar(&mut env, v)?.l()?);
        Ok(env.convert_byte_array(&o)?)
    })();
    unsafe { env.pop_local_frame(&JObject::null())? };
    r
}

fn leer(mut b: &[u8]) -> HashMap<u32, Dibujo> {
    fn cuatro(b: &mut &[u8]) -> Option<[u8; 4]> { let (a, resto) = b.split_first_chunk()?; *b = resto; Some(*a) }
    let mut r = HashMap::new();
    while let (Some(id), Some(tinte), Some((&hay, resto))) = (cuatro(&mut b), cuatro(&mut b), b.split_first()) {
        b = resto;
        let postura = (hay != 0).then(|| std::array::from_fn(|_| cuatro(&mut b).map_or(0.0, f32::from_be_bytes)));
        r.insert(u32::from_be_bytes(id), Dibujo { tinte: u32::from_be_bytes(tinte), postura });
    }
    r
}

fn dibujo(id: u32) -> Option<Dibujo> {
    if !HAY.load(Relaxed) { return None; }
    DIBUJOS.read().unwrap().as_ref()?.get(&id).copied()
}

/// Anota la primera vez que el dibujo de una criatura usa algo de un mod, para las pruebas y para diagnosticar.
fn avisar(id: u32, que: &str) {
    static DICHOS: std::sync::Mutex<Vec<(u32, u8)>> = std::sync::Mutex::new(Vec::new());
    let clave = (id, que.as_bytes()[0]);
    let mut d = DICHOS.lock().unwrap();
    if d.len() < 64 && !d.contains(&clave) { d.push(clave); eprintln!("[rush] la criatura {id} se dibuja con {que} de un mod"); }
}

/// El color (ARGB) con el que un mod pinta el modelo de esa criatura; blanco si ninguno.
pub fn tinte(id: u32) -> u32 {
    let t = dibujo(id).map_or(u32::MAX, |d| d.tinte);
    if t != u32::MAX { avisar(id, "el tinte"); }
    t
}

/// Si hay algo anotado de alguna criatura.
pub fn hay() -> bool { HAY.load(Relaxed) }

/// Lo que un mod le hace a la postura, medido desde los pies; la matriz va por columnas. Lo usa `enlace.rs`.
pub fn postura(id: u32) -> Option<[f32; 16]> {
    let p = dibujo(id)?.postura;
    if p.is_some() { avisar(id, "la postura"); }
    p
}
