//! Las pantallas de los mods de Java.
//!
//! La clase de pantalla original corre en Java con un lápiz que solo anota
//! (capa/java-pantalla). Aquí se lee esa lista de trazos y se le pide a Horizon que la
//! pinte, con sus letras, su idioma y las texturas del jar. Las casillas y los ítems los
//! maneja Horizon: a Java solo se le pregunta dónde van y qué acepta cada una.

use crate::jvm;
use anyhow::{Context, Result, bail};
use jni::JavaVM;
use jni::objects::{GlobalRef, JByteArray, JClass, JIntArray, JString, JValue, JValueOwned};
use mod_api::client::hud_layout::{Blend, PoseOp};
use mod_api::serde_json::{self, Value};
use mod_api::text::TextContent;
use mod_api::{
    BlockEntityPart, BlockMetadata, BlockPart, BlockState, ClientHost, DrawContext, GuiDraw, Host, HostBlockStates, Identifier, ItemStack, MenuContainer, MenuPart,
    MenuSlotRulesEvent, ModContainer, Registrar, Screen, ScreenClickEvent, ScreenDrawV2Event, ScreenEvent, ScreenTooltipEvent, Text,
};
use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};

/// Qué bloques de mods abren una pantalla. Lo averigua fase-11/convertir/menus.sh, y build.sh lo pone junto a este archivo en menus.rs.
struct Menu { id: String, bloques: Vec<(String, [Vec<usize>; 6])>, ranuras: usize }

/// Se llama desde `Hooks::register`, antes de que Java arranque.
pub fn registrar(r: &mut dyn Registrar) {
    for m in menus() {
        // Los menús de Minecraft (un cofre, por ejemplo) ya los sabe dibujar Horizon.
        let propio = !m.id.starts_with("minecraft:");
        for (b, caras) in &m.bloques {
            let llave = r.block_key(b);
            // Si el contenedor solo está en el paquete, Horizon abre el menú sin decir de qué bloque es,
            // y la pantalla no sabría si tiene fuego debajo.
            r.block_container(&llave, ModContainer {
                slots: m.ranuras,
                menu: Some(m.id.clone()),
                // Por abajo un embudo saca; por las otras caras mete.
                inputs: (0..m.ranuras).filter(|n| caras[1..].iter().any(|c| c.contains(n))).collect(),
                outputs: caras[0].clone(),
                faces: caras.clone(),
            });
            if propio { r.block_entity_part_on_block(llave, Ventana); }
        }
        if let Some(b) = m.bloques.first().filter(|_| propio) { r.menu_part(&m.id, Casillas(b.0.clone())); }
    }
}

fn menus() -> Vec<Menu> {
    let v: Value = serde_json::from_str(include!("menus.rs")).expect("menus.rs está mal escrito");
    v.as_array().into_iter().flatten().filter_map(|m| Some(Menu {
        id: m["id"].as_str()?.into(),
        bloques: m["bloques"].as_array()?.iter().filter_map(|b| Some((b.as_str()?.to_owned(), caras(&m["caras"][b.as_str()?])))).collect(),
        ranuras: m["ranuras"].as_u64()? as usize,
    })).collect()
}

/// A qué casillas llega un embudo por cada cara: abajo, arriba, norte, sur, oeste, este.
fn caras(v: &Value) -> [Vec<usize>; 6] {
    std::array::from_fn(|c| v[c].as_array().into_iter().flatten().filter_map(|n| Some(n.as_u64()? as usize)).collect())
}

struct Java { vm: &'static JavaVM, clase: GlobalRef }
static JAVA: OnceLock<Java> = OnceLock::new();

/// Se llama una vez, cuando Java ya arrancó los mods. `clase` es horizon.pantalla.Pantallas, ya conectada.
pub fn conectar(vm: &'static JavaVM, clase: GlobalRef) { let _ = JAVA.set(Java { vm, clase }); }

/// Llama a una función de Pantallas. Si Java se queja, se muestra una vez y esa pantalla sale vacía.
fn java<T>(que: &str, f: impl FnOnce(&Java, &mut jni::JNIEnv) -> Result<T>) -> Option<T> {
    let j = JAVA.get()?;
    java_estatico(j.vm, que, |env| f(j, env))
}

pub(crate) fn java_estatico<T>(vm: &'static JavaVM, que: &str, f: impl FnOnce(&mut jni::JNIEnv) -> Result<T>) -> Option<T> {
    static QUEJAS: Mutex<Vec<String>> = Mutex::new(Vec::new());
    let r = jvm::entrar(vm)
        // Todo lo que Java devuelva se suelta al salir: estos hilos no vuelven nunca a Java.
        .and_then(|mut env| env.with_local_frame(16, |env| f(env)));
    match r {
        Ok(v) => Some(v),
        Err(e) => {
            let e = format!("[rush] la pantalla de Java falló en {que}: {e:#}");
            let mut quejas = QUEJAS.lock().unwrap();
            if !quejas.contains(&e) { eprintln!("{e}"); quejas.push(e); }
            None
        }
    }
}

fn llamar<'a>(j: &Java, env: &mut jni::JNIEnv<'a>, metodo: &str, firma: &str, args: &[JValue]) -> Result<JValueOwned<'a>> {
    let r = env.call_static_method(<&JClass>::from(j.clase.as_obj()), metodo, firma, args);
    jvm::revisar(env, r)
}

/// Tamaño de la ventana, mochila y casillas de ese bloque; ver Pantalla.forma().
fn forma(bloque: &str) -> Option<Vec<i32>> {
    static SABIDAS: Mutex<Option<HashMap<String, Vec<i32>>>> = Mutex::new(None);
    if let Some(f) = SABIDAS.lock().unwrap().get_or_insert_default().get(bloque) { return Some(f.clone()); }
    let f = java("forma", |j, env| {
        let b = env.new_string(bloque)?;
        let r = JIntArray::from(llamar(j, env, "forma", "(Ljava/lang/String;)[I", &[JValue::Object(&b)])?.l()?);
        let mut v = vec![0; env.get_array_length(&r)? as usize];
        env.get_int_array_region(&r, 0, &mut v)?;
        Ok(v)
    })?;
    if f.len() < 4 { return None; }
    SABIDAS.lock().unwrap().get_or_insert_default().insert(bloque.into(), f.clone());
    Some(f)
}

/// Un ítem como lo entiende Java: "minecraft:carrot 5", o nada.
pub(crate) fn escribir(host: &dyn Host, s: Option<&ItemStack>) -> String {
    s.map(|s| format!("{} {}", s.item().id(host), s.count())).unwrap_or_default()
}

/// La pantalla que está abierta: lo último que se le contó a Java, para no repetirlo en cada cuadro.
struct Abierta { pos: [i32; 3], cerca: Vec<Option<BlockState>>, globo: Vec<Text> }
static ABIERTA: Mutex<Option<Abierta>> = Mutex::new(None);

/// Los bloques que ve la pantalla: el suyo, lo de alrededor y hasta dos debajo (el fuego de una olla puede estar ahí).
fn vecinos() -> impl Iterator<Item = [i32; 3]> { (-2..=1).flat_map(|y| (-1..=1).flat_map(move |x| (-1..=1).map(move |z| [x, y, z]))) }

fn nombre(host: &dyn Host, s: BlockState) -> Option<String> {
    let datos = host.block_states();
    let mut t = datos.name(s.block()).ok()?.to_owned();
    let mut sep = '[';
    s.visit_properties(&datos, |k, v| { t.push(sep); t.push_str(k); t.push('='); t.push_str(v); sep = ','; }).ok()?;
    if sep == ',' { t.push(']'); }
    Some(t)
}

struct Ventana;

#[mod_api::horizon_part]
impl BlockPart for Ventana {}

#[mod_api::horizon_part]
impl BlockEntityPart for Ventana {
    fn screen(&self, _: &dyn Host, e: &mut ScreenEvent<'_>) -> Option<Screen> {
        // Mientras Java arranca no se sabe cómo es la pantalla, y Horizon no la abre.
        let f = forma(e.block)?;
        let n = |i: usize| f[i] as f32;
        *ABIERTA.lock().unwrap() = None;
        Some(Screen {
            width: n(0), height: n(1), inventory_x: n(2), inventory_y: n(3),
            slots: f[4..].chunks(2).map(|p| (p[0] > -1000).then_some([p[0] as f32, p[1] as f32])).collect(),
            own_labels: true, own_background: true,
            ..Default::default()
        })
    }

    fn screen_draw_v2(&self, host: &dyn ClientHost, e: &mut ScreenDrawV2Event<'_>) {
        let Some(pos) = e.pos else { return };
        let mut abierta = ABIERTA.lock().unwrap();
        if abierta.as_ref().is_none_or(|a| a.pos != pos) { *abierta = Some(Abierta { pos, cerca: Vec::new(), globo: Vec::new() }); }
        let a = abierta.as_mut().unwrap();

        // Lo que cambió alrededor desde el cuadro anterior.
        let Some(nivel) = host.client_session().client_level() else { return };
        let ahora: Vec<_> = vecinos().map(|d| nivel.block_state(host, [pos[0] + d[0], pos[1] + d[1], pos[2] + d[2]])).collect();
        let mut cambios = String::new();
        for (i, d) in vecinos().enumerate() {
            if a.cerca.get(i) == Some(&ahora[i]) { continue; }
            if let Some(t) = ahora[i].and_then(|s| nombre(host, s)) { cambios += &format!("{} {} {} {t}\n", d[0], d[1], d[2]); }
        }
        a.cerca = ahora;

        let casillas = forma(e.block).map_or(0, |f| f.len() / 2 - 2);
        let menu = host.screen_menu();
        let dentro: Vec<String> = (0..casillas).map(|i| escribir(host, menu.and_then(|m| m.slot(host, i)).flatten().as_ref())).collect();
        let raton = host.cursor();
        let [rx, ry] = [0, 1].map(|i| (raton[i] - e.origin[i]).floor() as i32);
        let [ancho, alto] = e.draw.size();

        crate::toques::al_dia(host);
        let Some(trazos) = java("cuadro", |j, env| {
            let (cambios, dentro) = (env.new_string(&cambios)?, env.new_string(dentro.join("\n"))?);
            let datos = env.new_int_array(e.data.len() as i32)?;
            env.set_int_array_region(&datos, 0, e.data)?;
            let args = [JValue::Int(pos[0]), JValue::Int(pos[1]), JValue::Int(pos[2]), JValue::Int(ancho as i32), JValue::Int(alto as i32),
                JValue::Object(&cambios), JValue::Object(&datos), JValue::Object(&dentro), JValue::Int(rx), JValue::Int(ry)];
            let r = llamar(j, env, "cuadro", "(IIIIILjava/lang/String;[ILjava/lang/String;II)[B", &args)?.l()?;
            Ok(env.convert_byte_array(JByteArray::from(r))?)
        }) else { return };
        a.globo.clear();
        if let Err(error) = pintar(&trazos, host, &mut *e.draw, e.origin, &mut a.globo) { eprintln!("[rush] no se entendió lo que dibujó Java: {error:#}"); }
    }

    fn screen_tooltip(&self, host: &dyn ClientHost, e: &mut ScreenTooltipEvent<'_>) {
        if let Some(a) = &*ABIERTA.lock().unwrap() { e.lines.extend(a.globo.iter().map(|t| en_palabras(t, host))); }
    }

    fn screen_click(&self, _: &dyn ClientHost, e: &mut ScreenClickEvent<'_>) -> Option<i32> {
        let boton = java("clic", |j, env| {
            Ok(llamar(j, env, "clic", "(III)I", &[JValue::Int(e.at[0] as i32), JValue::Int(e.at[1] as i32), JValue::Int(e.right as i32)])?.i()?)
        })?;
        (boton != i32::MIN).then_some(boton)
    }
}

/// Lo que cada casilla acepta. Horizon lo pregunta en el servidor y también en el cliente.
struct Casillas(String);

#[mod_api::horizon_part]
impl MenuPart for Casillas {
    fn menu_slot_rules(&self, host: &dyn Host, e: &mut MenuSlotRulesEvent<'_>) {
        if e.container != MenuContainer::Main { return; }
        let item = e.stack.item().id(host);
        let Some(tope) = java("acepta", |j, env| {
            let (b, o) = (env.new_string(&self.0)?, env.new_string(item)?);
            let args = [JValue::Object(&b), JValue::Int(e.slot as i32), JValue::Object(&o)];
            Ok(llamar(j, env, "acepta", "(Ljava/lang/String;ILjava/lang/String;)I", &args)?.i()?)
        }) else { return };
        e.may_place &= tope > 0;
        if tope > 0 { e.max_stack = e.max_stack.min(tope as u32); }
    }
}

/// Shift + clic desde la mochila: a qué casillas va el objeto lo decide el código del mod.
///
/// `dentro` es lo que hay en las casillas y `objeto` lo que se mueve. Devuelve cuántos quedan en cada
/// casilla y cuántos sobran, o `None` para que lo resuelva Horizon. Quien llama es src/mixins/guardar.rs.
pub fn guardar(bloque: &str, dentro: &[Option<(&str, u32)>], objeto: (&str, u32)) -> Option<(Vec<u32>, u32)> {
    let escrito: Vec<String> = dentro.iter().map(|s| s.map_or(String::new(), |(i, n)| format!("{i} {n}"))).collect();
    let r = java("guardar", |j, env| {
        let t = [env.new_string(bloque)?, env.new_string(escrito.join("\n"))?, env.new_string(format!("{} {}", objeto.0, objeto.1))?];
        let args = [JValue::Object(&t[0]), JValue::Object(&t[1]), JValue::Object(&t[2])];
        let r = llamar(j, env, "guardar", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", &args)?.l()?;
        Ok(String::from(env.get_string(&JString::from(r))?))
    })?;
    repartir(&r, dentro, objeto)
}

fn repartir(r: &str, dentro: &[Option<(&str, u32)>], objeto: (&str, u32)) -> Option<(Vec<u32>, u32)> {
    if r.is_empty() { return None; }
    let mut quedan = Vec::new();
    for (i, l) in r.split('\n').enumerate() {
        let (item, n) = l.split_once(' ').map_or(("", 0), |(a, b)| (a, b.parse().unwrap_or(0)));
        // Lo que había no puede cambiarse por otra cosa, y lo nuevo solo puede ser lo que se movió.
        let habia = dentro.get(i).copied().flatten();
        if item != habia.map_or(if n == 0 { "" } else { objeto.0 }, |h| h.0) { return None; }
        quedan.push(n);
    }
    let sobra = quedan.pop()?;
    let antes: u32 = dentro.iter().flatten().map(|h| h.1).sum();
    // Ni aparecen ni se pierden objetos.
    (quedan.len() == dentro.len() && sobra < objeto.1 && antes + objeto.1 == quedan.iter().sum::<u32>() + sobra).then_some((quedan, sobra))
}

// ---- Leer los trazos: el mismo formato que escribe Apunte.java ----

pub struct Lector<'a>(pub &'a [u8]);

impl Lector<'_> {
    fn b(&mut self) -> Result<u8> { let (&b, r) = self.0.split_first().context("faltan datos")?; self.0 = r; Ok(b) }
    pub fn n(&mut self) -> Result<i32> { let (b, r) = self.0.split_first_chunk().context("faltan datos")?; self.0 = r; Ok(i32::from_be_bytes(*b)) }
    pub fn bytes(&mut self, n: usize) -> Result<&[u8]> { let (t, r) = self.0.split_at_checked(n).context("trazos cortados")?; self.0 = r; Ok(t) }
    fn f(&mut self) -> Result<f32> { Ok(f32::from_bits(self.n()? as u32)) }
    fn color(&mut self) -> Result<u32> { Ok(self.n()? as u32) }
    fn s(&mut self) -> Result<String> {
        let n = self.n()? as usize;
        let (t, r) = self.0.split_at_checked(n).context("texto cortado")?;
        self.0 = r;
        Ok(std::str::from_utf8(t)?.to_owned())
    }
    pub fn texto(&mut self) -> Result<Text> {
        let mut t = if self.b()? == 1 {
            let (clave, repuesto) = (self.s()?, self.s()?);
            let args = (0..self.n()?).map(|_| self.texto()).collect::<Result<_>>()?;
            if repuesto.is_empty() { Text::translate(clave, args) } else { Text::translate_with_fallback(clave, repuesto, args) }
        } else { Text::literal(self.s()?) };
        let color = self.s()?;
        if !color.is_empty() { t.style.color = Some(color); }
        let e = self.b()?;
        let si = |bit: u8| (e & bit != 0).then_some(true);
        (t.style.bold, t.style.italic, t.style.underlined, t.style.strikethrough, t.style.obfuscated) = (si(1), si(2), si(4), si(8), si(16));
        for _ in 0..self.n()? { t = t.append(self.texto()?); }
        Ok(t)
    }
}

/// Pinta una lista de trazos con la esquina en `origen`. Las líneas del globo de ayuda no se pintan: quedan en `globo`.
pub fn pintar(trazos: &[u8], host: &dyn ClientHost, draw: &mut dyn DrawContext, origen: [f32; 2], globo: &mut Vec<Text>) -> Result<()> {
    let mut l = Lector(trazos);
    let [ox, oy] = origen;
    let empezar = || vec![GuiDraw::Push(vec![PoseOp::Translate(ox, oy)])];
    let mut lista = empezar();
    // Los ítems y los recortes no caben en la lista: antes de cada uno se pinta lo que haya.
    let soltar = |lista: &mut Vec<GuiDraw>, draw: &mut dyn DrawContext| -> Result<()> {
        let mut v = std::mem::replace(lista, empezar());
        if v.len() > 1 { v.push(GuiDraw::Pop); draw.gui_paint_checked(&v).map_err(|x| anyhow::anyhow!("Horizon no aceptó el dibujo: {x:?}"))?; }
        Ok(())
    };
    while !l.0.is_empty() {
        match l.b()? {
            1 => {
                let id = Identifier::parse(&l.s()?).map_err(|x| anyhow::anyhow!("{x:?}"))?;
                let (x, y, w, h) = (l.n()?, l.n()?, l.n()?, l.n()?);
                lista.push(GuiDraw::Texture { id, x, y, w, h, uv: [l.f()?, l.f()?], src: [l.n()?, l.n()?], tex: [l.n()?, l.n()?], color: l.color()? });
            }
            2 => {
                let sprite = l.s()?.into();
                let (x, y, w, h, color) = (l.n()?, l.n()?, l.n()?, l.n()?, l.color()?);
                let region = if l.b()? == 1 { Some([l.n()?, l.n()?, l.n()?, l.n()?]) } else { None };
                lista.push(GuiDraw::Sprite { sprite, x, y, w, h, region, color, blend: Blend::Textured });
            }
            3 => lista.push(GuiDraw::Fill { x0: l.n()?, y0: l.n()?, x1: l.n()?, y1: l.n()?, color: l.color()? }),
            4 => lista.push(GuiDraw::FillGradient { x0: l.n()?, y0: l.n()?, x1: l.n()?, y1: l.n()?, top: l.color()?, bottom: l.color()? }),
            5 => lista.push(GuiDraw::Text { text: l.texto()?, x: l.n()?, y: l.n()?, color: l.color()?, shadow: l.b()? == 1 }),
            6 => {
                let (id, n, x, y) = (l.s()?, l.n()?, l.n()?, l.n()?);
                soltar(&mut lista, draw)?;
                if let Some(s) = Identifier::parse(&id).ok().and_then(|i| host.item_key(&i)).and_then(|k| ItemStack::new(k, n as u32)) { draw.item_stack(&s, [ox + x as f32, oy + y as f32], 16.0); }
            }
            7 => {
                let (x, y, giro, ex, ey) = (l.f()?, l.f()?, l.f()?, l.f()?, l.f()?);
                lista.push(GuiDraw::Push(vec![PoseOp::Translate(x, y), PoseOp::Rotate(giro), PoseOp::Scale(ex, ey)]));
            }
            8 => lista.push(GuiDraw::Pop),
            9 => {
                let r = [ox + l.n()? as f32, oy + l.n()? as f32, l.n()? as f32, l.n()? as f32];
                soltar(&mut lista, draw)?;
                let _ = draw.push_clip(r);
            }
            10 => { soltar(&mut lista, draw)?; let _ = draw.pop_clip(); }
            11 => for _ in 0..l.n()? { globo.push(l.texto()?); },
            t => bail!("trazo {t} desconocido"),
        }
    }
    soltar(&mut lista, draw)
}

/// Un texto en el idioma del jugador, con los códigos de color de siempre (§).
pub fn en_palabras(t: &Text, host: &dyn ClientHost) -> String {
    const COLORES: [&str; 16] = ["black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray",
        "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"];
    let mut r = String::new();
    if let Some(i) = t.style.color.as_deref().and_then(|c| COLORES.iter().position(|x| *x == c)) { r += &format!("§{i:x}"); }
    for (si, letra) in [(t.style.bold, 'l'), (t.style.italic, 'o'), (t.style.underlined, 'n'), (t.style.strikethrough, 'm')] {
        if si == Some(true) { r.push('§'); r.push(letra); }
    }
    match &t.content {
        TextContent::Literal(s) => r += s,
        TextContent::Translatable { key, fallback, arguments } => {
            let molde = host.translate(key).or_else(|| fallback.clone()).unwrap_or_else(|| key.clone());
            let args: Vec<String> = arguments.iter().map(|a| en_palabras(a, host)).collect();
            r += &rellenar(&molde, &args);
        }
        _ => {}
    }
    for h in &t.children { r += &en_palabras(h, host); }
    r
}

/// Los huecos de las traducciones de Minecraft: %s, %1$s y %%.
fn rellenar(molde: &str, args: &[String]) -> String {
    let (mut r, mut siguiente, mut resto) = (String::new(), 0, molde);
    while let Some(i) = resto.find('%') {
        r += &resto[..i];
        resto = &resto[i + 1..];
        let cifras = resto.bytes().take_while(u8::is_ascii_digit).count();
        if let Some(x) = resto.strip_prefix('%') { r.push('%'); resto = x; }
        else if let Some(x) = resto.strip_prefix(['s', 'd']) { r += args.get(siguiente).map_or("", |s| s); siguiente += 1; resto = x; }
        else if cifras > 0 && let Some(x) = resto[cifras..].strip_prefix("$s").or_else(|| resto[cifras..].strip_prefix("$d")) {
            r += resto[..cifras].parse::<usize>().ok().and_then(|n| args.get(n.wrapping_sub(1))).map_or("", |s| s);
            resto = x;
        } else { r.push('%'); }
    }
    r + resto
}

#[cfg(test)]
mod pruebas {
    use super::*;
    #[test]
    fn reparto() {
        let dentro = [Some(("a:zanahoria", 5)), None, None];
        assert_eq!(repartir("a:zanahoria 5\n\na:tazon 3\n", &dentro, ("a:tazon", 3)), Some((vec![5, 0, 3], 0)));
        assert_eq!(repartir("a:zanahoria 64\n\n\na:zanahoria 1", &dentro, ("a:zanahoria", 60)), Some((vec![64, 0, 0], 1)));
        assert_eq!(repartir("a:zanahoria 5\n\n\na:tazon 3", &dentro, ("a:tazon", 3)), None, "no se movió nada");
        assert_eq!(repartir("a:zanahoria 5\n\na:tazon 4\n", &dentro, ("a:tazon", 3)), None, "salió uno de más");
        assert_eq!(repartir("a:tazon 5\n\na:tazon 3\n", &dentro, ("a:tazon", 3)), None, "cambió lo que había");
        assert_eq!(repartir("", &dentro, ("a:tazon", 3)), None);
    }
    #[test]
    fn huecos() {
        let a = ["olla".to_string(), "5".to_string()];
        assert_eq!(rellenar("%s tiene %s", &a), "olla tiene 5");
        assert_eq!(rellenar("%2$s en la %1$s, 100%%", &a), "5 en la olla, 100%");
        assert_eq!(rellenar("nada", &a), "nada");
    }
}
