//! Lo que los mods cambian en las pantallas del juego: un cofre, la mochila, un comerciante.
//!
//! Horizon dibuja esas pantallas. Detrás se abre la misma pantalla de Java (Espejo.java), con los
//! mismos ítems: de ella salen los botones y dibujos de los mods, y los clics que ellos hacen se
//! repiten aquí.

use crate::jvm;
use crate::pantalla::{java_estatico, escribir, pintar, en_palabras};
use anyhow::Result;
use jni::JavaVM;
use jni::objects::{GlobalRef, JByteArray, JString, JValue};
use mod_api::{ClientHost, DrawContext, Flow, MenuClick, MouseButton, ScreenView, SwapWith};
use std::sync::OnceLock;
use std::sync::atomic::{AtomicBool, Ordering};

static JAVA: OnceLock<(&'static JavaVM, GlobalRef)> = OnceLock::new();
static ABIERTO: AtomicBool = AtomicBool::new(false);

/// Se llama una vez, cuando Java ya arrancó los mods. `clase` es horizon.pantalla.Espejo.
pub fn conectar(vm: &'static JavaVM, clase: GlobalRef) { let _ = JAVA.set((vm, clase)); }

fn java<T>(que: &str, f: impl FnOnce(&GlobalRef, &mut jni::JNIEnv) -> Result<T>) -> Option<T> {
    let (vm, clase) = JAVA.get()?;
    java_estatico(vm, que, |env| f(clase, env))
}

/// Las pantallas del juego: las de los bloques de los mods ya las hace pantalla.rs.
fn del_juego(s: &ScreenView<'_>) -> bool { s.id == "inventory" && s.menu.is_none_or(|m| m.starts_with("minecraft:")) }

/// Se llama después de que Horizon dibujó la pantalla y sus globos.
pub fn dibujar(host: &dyn ClientHost, draw: &mut dyn DrawContext, s: &ScreenView<'_>) {
    if JAVA.get().is_none() || !del_juego(s) { return; }
    let Some(menu) = host.screen_menu() else { return };
    let casillas: Vec<String> = (0..menu.slot_count(host).unwrap_or(0)).map(|i| escribir(host, menu.slot(host, i).flatten().as_ref())).collect();
    let llevado = escribir(host, menu.carried(host).flatten().as_ref());
    let titulo = s.title.map(|t| en_palabras(t, host)).unwrap_or_default();
    let tipo = s.menu.unwrap_or("").to_string();
    let [x, y] = [s.rect[0] as i32, s.rect[1] as i32];
    let [ancho, alto] = draw.size();
    crate::toques::al_dia(host);
    ABIERTO.store(true, Ordering::Relaxed);
    let Some(trazos) = java("el dibujo de la pantalla", |clase, env| {
        let [t, n, c, l] = [env.new_string(&tipo)?, env.new_string(&titulo)?, env.new_string(casillas.join("\n"))?, env.new_string(&llevado)?];
        let args = [JValue::Object(&t), JValue::Object(&n), JValue::Int(x), JValue::Int(y), JValue::Int(ancho as i32), JValue::Int(alto as i32),
            JValue::Object(&c), JValue::Object(&l), JValue::Int(s.mouse[0] as i32), JValue::Int(s.mouse[1] as i32)];
        let firma = "(Ljava/lang/String;Ljava/lang/String;IIIILjava/lang/String;Ljava/lang/String;II)[B";
        let r = env.call_static_method(<&jni::objects::JClass>::from(clase.as_obj()), "cuadro", firma, &args);
        let r = jvm::revisar(env, r)?.l()?;
        Ok(env.convert_byte_array(JByteArray::from(r))?)
    }) else { return };
    let mut globo = Vec::new();
    if let Err(e) = pintar(&trazos, host, draw, [0.0, 0.0], &mut globo) { eprintln!("[rush] no se entendió lo que dibujó Java: {e:#}"); }
    // El globo de algo que puso un mod: Horizon no sabe que está ahí.
    if !globo.is_empty() && let Err(e) = draw.gui_tooltip(&globo, s.mouse) { eprintln!("[rush] no se pudo mostrar el globo de un mod: {e:?}"); }
}

/// Un clic sobre algo que puso un mod no le llega a Horizon.
pub fn clic(s: &ScreenView<'_>, boton: i32, juntas: u32) -> Flow {
    if !ABIERTO.load(Ordering::Relaxed) || !del_juego(s) { return Flow::Continue; }
    let suyo = java("un clic en la pantalla", |clase, env| {
        let args = [JValue::Int(s.mouse[0] as i32), JValue::Int(s.mouse[1] as i32), JValue::Int(boton), JValue::Int(juntas as i32)];
        let r = env.call_static_method(<&jni::objects::JClass>::from(clase.as_obj()), "clic", "(IIII)Z", &args);
        Ok(jvm::revisar(env, r)?.z()?)
    });
    if suyo == Some(true) { Flow::Cancel } else { Flow::Continue }
}

pub fn tecla(s: &ScreenView<'_>, nombre: &str, juntas: u32) -> Flow {
    if !ABIERTO.load(Ordering::Relaxed) || !del_juego(s) { return Flow::Continue; }
    let suya = java("una tecla en la pantalla", |clase, env| {
        let n = env.new_string(nombre)?;
        let r = env.call_static_method(<&jni::objects::JClass>::from(clase.as_obj()), "tecla", "(Ljava/lang/String;I)Z", &[JValue::Object(&n), JValue::Int(juntas as i32)]);
        Ok(jvm::revisar(env, r)?.z()?)
    });
    if suya == Some(true) { Flow::Cancel } else { Flow::Continue }
}

pub fn cerrar() {
    if !ABIERTO.swap(false, Ordering::Relaxed) { return; }
    java("al cerrar la pantalla", |clase, env| {
        let r = env.call_static_method(<&jni::objects::JClass>::from(clase.as_obj()), "cerrar", "()V", &[]);
        jvm::revisar(env, r)?;
        Ok(())
    });
}

/// En cada tic: los clics que un mod pidió desde Java se hacen en el menú de verdad.
pub fn tic(host: &mut dyn ClientHost) {
    if !ABIERTO.load(Ordering::Relaxed) { return; }
    let Some(menu) = host.screen_menu() else { return cerrar() };
    let Some(lista) = java("los clics de un mod", |clase, env| {
        let r = env.call_static_method(<&jni::objects::JClass>::from(clase.as_obj()), "clics", "()Ljava/lang/String;", &[]);
        let r = JString::from(jvm::revisar(env, r)?.l()?);
        Ok(String::from(env.get_string(&r)?))
    }) else { return };
    let clics: Vec<MenuClick> = lista.lines().filter_map(clic_de).collect();
    if !clics.is_empty() && !menu.click(host, &clics) { eprintln!("[rush] Horizon no aceptó los clics que pidió un mod: {clics:?}"); }
}

/// "casilla botón tipo", como lo anota Espejo.java, pasado a la forma de Horizon.
fn clic_de(linea: &str) -> Option<MenuClick> {
    let mut p = linea.split(' ');
    let (casilla, boton, tipo) = (p.next()?.parse::<i32>().ok()?, p.next()?.parse::<u8>().ok()?, p.next()?);
    let slot = usize::try_from(casilla).ok(); // -999 es afuera de la ventana
    Some(match tipo {
        "PICKUP" => MenuClick::Pickup { slot, button: if boton == 1 { MouseButton::Right } else { MouseButton::Left } },
        "QUICK_MOVE" => MenuClick::QuickMove { slot: slot? },
        "SWAP" => MenuClick::Swap { slot: slot?, with: if boton == 40 { SwapWith::Offhand } else { SwapWith::Hotbar(boton) } },
        "THROW" => MenuClick::Throw { slot: slot?, whole_stack: boton == 1 },
        "CLONE" => MenuClick::Clone { slot: slot? },
        "PICKUP_ALL" => MenuClick::PickupAll { slot: slot? },
        _ => return None, // QUICK_CRAFT: arrastrar no es algo que un mod pida por aquí
    })
}
