//! Lo que un bloque de un mod hace solo para que se vea y se oiga: el vapor de la olla, el
//! chisporroteo de la sartén, y lo que dibuja encima, como la verdura sobre la tabla.
//!
//! En Minecraft eso pasa del lado del cliente, y aquí también. El código original del mod
//! corre en Java (horizon.juego.Vista y horizon.pantalla.Dibujante) y anota lo que hizo;
//! este archivo lee esas notas y se lo pide a Horizon.

use crate::bloques::{self, bytes, d, de_numero, f, i, l, numero, obj, z};
use crate::jvm;
use anyhow::{Context, Result, bail};
use jni::JavaVM;
use jni::objects::{GlobalRef, JByteArray, JClass, JObject, JStaticMethodID};
use jni::signature::ReturnType;
use jni::sys::jvalue;
use mod_api::item::containers::ModRevision;
use mod_api::*;
use std::cell::RefCell;
use std::collections::{HashMap, HashSet};
use std::sync::OnceLock;

struct Java { vm: &'static JavaVM, vista: GlobalRef, animar: JStaticMethodID, dibujante: GlobalRef, dibujar: JStaticMethodID }
static JAVA: OnceLock<Java> = OnceLock::new();
/// Los bloques que tienen algo que dibujar encima.
static DIBUJAN: OnceLock<HashSet<BlockKey>> = OnceLock::new();

/// Se llama una vez, cuando Java ya arrancó los mods.
pub fn conectar(vm: &'static JavaVM, vista: GlobalRef, dibujante: GlobalRef) -> Result<()> {
    let mut env = jvm::entrar(vm)?;
    let animar = env.get_static_method_id(<&JClass>::from(vista.as_obj()), "animar", "(III[I[BZJJZDDDFF)[B").context("falta Vista.animar")?;
    let dibujar = env.get_static_method_id(<&JClass>::from(dibujante.as_obj()), "dibujar", "(III[I[I[BZJFDDDFF)[B").context("falta Dibujante.dibujar")?;
    let r = env.call_static_method(<&JClass>::from(dibujante.as_obj()), "cuales", "()Ljava/lang/String;", &[]);
    let r = jvm::revisar(&mut env, r)?.l()?.into();
    let cuales: String = env.get_string(&r)?.into();
    let _ = DIBUJAN.set(cuales.lines().filter_map(bloques::llave).collect());
    let _ = JAVA.set(Java { vm, vista, animar, dibujante, dibujar });
    Ok(())
}

// ---- Lo que Java necesita saber del mundo ----

/// Un bloque a cada lado, uno arriba y dos abajo (el fuego de una olla puede estar ahí). Es el orden de Vista.java.
pub fn cubo() -> impl Iterator<Item = [i32; 3]> { (-1..=1).flat_map(|x| (-2..=1).flat_map(move |y| (-1..=1).map(move |z| [x, y, z]))) }
pub const CUANTOS: usize = 36;

fn mas(a: [i32; 3], b: [i32; 3]) -> [i32; 3] { [a[0] + b[0], a[1] + b[1], a[2] + b[2]] }

pub fn vecinos(h: &dyn Host, nivel: LevelRef, pos: [i32; 3]) -> [i32; CUANTOS] {
    let mut r = [0; CUANTOS];
    for (n, c) in cubo().enumerate() { r[n] = nivel.block_state(h, mas(pos, c)).map_or(0, numero); }
    r
}

/// Dónde está quien juega en este equipo, y hacia dónde mira. Hay mods que giran lo que dibujan para que le quede de frente.
fn quien_mira(h: &dyn ClientHost) -> ([f64; 3], [f32; 2]) {
    h.local_player().map(|p| p.entity()).map_or_else(Default::default, |e| (e.position(h).unwrap_or_default(), e.rotation(h).unwrap_or_default()))
}

fn luces(h: &dyn Host, nivel: LevelRef, pos: [i32; 3]) -> [i32; CUANTOS] {
    let mut r = [0; CUANTOS];
    for (n, c) in cubo().enumerate() {
        let de = |capa| nivel.brightness(h, capa, mas(pos, c)).unwrap_or(0);
        r[n] = de(LightLayer::Sky) << 16 | de(LightLayer::Block);
    }
    r
}

thread_local! {
    /// La última versión de los datos de cada bloque que se le contó a Java.
    static CONTADO: RefCell<HashMap<[i32; 3], ModRevision>> = RefCell::new(HashMap::new());
    static DIBUJOS: RefCell<HashMap<[i32; 3], Dibujo>> = RefCell::new(HashMap::new());
}

/// Llama a Java contándole los datos del bloque solo si cambiaron. Java contesta con un solo 255 si los necesita y no los tiene.
/// Sin versión no hay cómo saber si cambiaron, y se cuentan siempre.
fn preguntar(j: &Java, pos: [i32; 3], e: Option<(&Compound, Option<ModRevision>)>, f: impl Fn(&Java, &mut jni::JNIEnv, jvalue, jvalue) -> Result<Vec<u8>>) -> Result<Vec<u8>> {
    let mut env = jvm::entrar(j.vm)?;
    let ya = CONTADO.with(|c| c.borrow().get(&pos).copied());
    let mut nuevos = e.is_some_and(|(_, v)| v.is_none() || v != ya);
    loop {
        env.push_local_frame(16)?;
        let r = (|| {
            let datos = e.filter(|_| nuevos).and_then(|(c, _)| bloques::a_bytes(c));
            let b = bytes_de(j, datos.as_deref())?;
            f(j, &mut env, obj(&b), z(nuevos))
        })();
        // Una excepción que nadie recogió haría fallar todo lo que este hilo le pida después a Java.
        if r.is_err() && env.exception_check().unwrap_or(false) { let _ = env.exception_describe(); let _ = env.exception_clear(); }
        unsafe { env.pop_local_frame(&JObject::null())? };
        let r = r?;
        if r == [255] && !nuevos && e.is_some() { nuevos = true; continue; }
        if let Some((_, Some(v))) = e { CONTADO.with(|c| c.borrow_mut().insert(pos, v)); }
        return Ok(r);
    }
}

fn bytes_de(j: &Java, b: Option<&[u8]>) -> Result<JObject<'static>> { bytes(j.vm, b) }

fn enteros<'a>(env: &mut jni::JNIEnv<'a>, v: &[i32]) -> Result<JObject<'a>> {
    let a = env.new_int_array(v.len() as i32)?;
    env.set_int_array_region(&a, 0, v)?;
    Ok(a.into())
}

fn llamar(env: &mut jni::JNIEnv, clase: &GlobalRef, m: JStaticMethodID, args: &[jvalue]) -> Result<Vec<u8>> {
    let r = unsafe { env.call_static_method_unchecked(<&JClass>::from(clase.as_obj()), m, ReturnType::Array, args) };
    let r = JByteArray::from(jvm::revisar(env, r)?.l()?);
    Ok(if r.is_null() { Vec::new() } else { env.convert_byte_array(&r)? })
}

// ---- El turno del bloque en el cliente ----

/// Horizon eligió este bloque para que eche humo o suene, si quiere. Llega más de mil veces por tic: hay que contestar rápido.
pub fn adorno(h: &mut dyn ClientHost, e: &mut BlockAnimateTickEvent<'_>) {
    if !bloques::ya_se_sabe_que(e.state, bloques::ADORNO) { return; }
    let Some(nivel) = h.client_session().client_level() else { return };
    let datos = h.block_entity(nivel, e.pos).and_then(|b| b.data(&*h));
    animar(h, nivel, e.pos, datos.as_ref().map(|c| (c, None)), e.random.next_long(), true);
}

pub fn tic(h: &mut dyn ClientHost, e: &mut BlockEntityClientTickEvent<'_>) {
    if !bloques::ya_se_sabe_que(e.state, bloques::TIC_CLIENTE) { return; }
    let Some(nivel) = h.client_session().client_level() else { return };
    animar(h, nivel, e.pos, Some(version(e.entity)), 0, false);
}

fn version(e: &ModBlockEntity) -> (&Compound, Option<ModRevision>) { (e.data_view().nbt(), Some(e.revision())) }

fn animar(h: &mut dyn ClientHost, nivel: LevelRef, pos: [i32; 3], e: Option<(&Compound, Option<ModRevision>)>, azar: i64, adorno: bool) {
    let Some(j) = JAVA.get() else { return };
    let r = (|| -> Result<()> {
        let (cerca, hora) = (vecinos(&*h, nivel, pos), nivel.game_time(&*h).unwrap_or(0));
        let (jugador, giro) = quien_mira(&*h);
        let hecho = preguntar(j, pos, e, |j, env, datos, nuevos| {
            let cerca = enteros(env, &cerca)?;
            llamar(env, &j.vista, j.animar, &[i(pos[0]), i(pos[1]), i(pos[2]), obj(&cerca), datos, nuevos, l(hora), l(azar), z(adorno), d(jugador[0]), d(jugador[1]), d(jugador[2]), f(giro[0]), f(giro[1])])
        })?;
        hacer(h, &hecho)
    })();
    if let Err(e) = r { bloques::queja(&e.context("en el turno de un bloque en el cliente")); }
}

/// Hace sonar y volar lo que anotó Java.
pub fn hacer(h: &mut dyn ClientHost, hecho: &[u8]) -> Result<()> {
    let mut t = Lector(hecho);
    while !t.0.is_empty() {
        match t.b()? {
            1 => {
                let (cual, de, donde, volumen, tono) = (t.s()?, t.b()?, t.tres()?, t.f()?, t.f()?);
                let de = bloques::FUENTES.get(de as usize).copied().unwrap_or(mod_api::SoundSource::Blocks);
                h.play_local_sound(&SoundPlay::at(&cual, de, donde).with_volume(volumen).with_pitch(tono), 0);
            }
            2 => {
                let (cual, estado) = (t.s()?, t.n()?);
                let item = t.bytes()?;
                let color = [t.f()?, t.f()?, t.f()?, t.f()?];
                let (tamano, donde, hacia) = (t.f()?, t.tres()?, t.tres()?);
                let o = if !item.is_empty() { bloques::de_bytes(item).and_then(|c| ItemStack::from_nbt(&*h, &c)).and_then(|s| h.item_particle_options(&s)) }
                    else if estado != 0 { None } // los pedacitos de un bloque los hace Horizon al romperlo
                    else { bloques::particula(&cual).map(|k| ParticleOptions { color, scale: tamano, ..ParticleOptions::simple(k) }) };
                if let Some(o) = o { h.add_particle(&o, donde, hacia); }
            }
            n => bail!("nota desconocida: {n}"),
        }
    }
    Ok(())
}

// ---- Lo que se dibuja encima ----

struct Lugar { mover: [f32; 3], eje: [f32; 3], grados: f32, tamano: [f32; 3] }
impl Lugar {
    /// Lo mismo en una tabla de 3 filas por 4 columnas: girar y agrandar, y al final de cada fila cuánto se mueve.
    fn tabla(&self) -> [f32; 12] {
        let ([x, y, z], (s, c)) = (self.eje, self.grados.to_radians().sin_cos());
        let k = 1.0 - c;
        let giro = [[x * x * k + c, x * y * k - z * s, x * z * k + y * s], [y * x * k + z * s, y * y * k + c, y * z * k - x * s], [z * x * k - y * s, z * y * k + x * s, z * z * k + c]];
        std::array::from_fn(|n| if n % 4 == 3 { self.mover[n / 4] } else { giro[n / 4][n % 4] * self.tamano[n % 4] })
    }
}
enum Trazo {
    Objeto { lugar: Lugar, luz: Option<u32>, item: ItemStack, como: ItemDisplayContext, semilla: i32 },
    Bloque { lugar: Lugar, luz: Option<u32>, estado: BlockState },
    Modelo { lugar: Lugar, luz: Option<u32>, cual: String, tintes: Vec<u32> },
    Cara { luz: Option<u32>, textura: String, color: u32, esquinas: [[f32; 3]; 4], uv: [f32; 4] },
}
struct Dibujo { version: ModRevision, estado: BlockState, hora: i64, se_mueve: bool, trazos: Vec<Trazo> }

pub fn dibujar(h: &dyn ClientHost, e: &mut BlockEntitySubmitEvent<'_>) {
    let Some(j) = JAVA.get().filter(|_| DIBUJAN.get().is_some_and(|b| b.contains(&e.state.block()))) else { return };
    let (hora, version) = (e.draw.game_time(), e.entity.revision());
    DIBUJOS.with(|todos| {
        let mut todos = todos.borrow_mut();
        // Uno que tiene turno en el cliente puede cambiar en cada tic, y uno que se mueve solo, en cada cuadro.
        let con_turno = bloques::ya_se_sabe_que(e.state, bloques::TIC_CLIENTE);
        let sirve = todos.get(&e.pos).is_some_and(|d| d.version == version && d.estado == e.state && !d.se_mueve && (d.hora == hora || !con_turno));
        if !sirve {
            if todos.len() > 4096 { todos.clear(); }
            let (se_mueve, trazos) = pedir(j, h, e, hora).unwrap_or_else(|x| { bloques::queja(&x.context("al dibujar un bloque")); (false, Vec::new()) });
            todos.insert(e.pos, Dibujo { version, estado: e.state, hora, se_mueve, trazos });
        }
        let d = &todos[&e.pos];
        let luz = e.draw.light();
        for t in &d.trazos { trazar(h, e, t, luz); }
        // Horizon lo guarda y no vuelve a preguntar hasta que cambie algo del bloque.
        if !d.se_mueve && !con_turno { e.draw.keep(); }
    });
}

fn pedir(j: &Java, h: &dyn ClientHost, e: &BlockEntitySubmitEvent<'_>, hora: i64) -> Result<(bool, Vec<Trazo>)> {
    let nivel = h.client_session().client_level().context("no hay mundo")?;
    let (pos, parcial) = (e.pos, e.draw.partial());
    let (cerca, luz) = (vecinos(h, nivel, pos), luces(h, nivel, pos));
    let (ojo, giro) = quien_mira(h);
    let r = preguntar(j, pos, Some(version(e.entity)), |j, env, datos, nuevos| {
        let (cerca, luz) = (enteros(env, &cerca)?, enteros(env, &luz)?);
        llamar(env, &j.dibujante, j.dibujar, &[i(pos[0]), i(pos[1]), i(pos[2]), obj(&cerca), obj(&luz), datos, nuevos, l(hora), f(parcial), d(ojo[0]), d(ojo[1] + 1.62), d(ojo[2]), f(giro[0]), f(giro[1])])
    })?;
    leer_trazos(h, &r)
}

/// Lo que anotó horizon.pantalla.Lienzo. Lo primero es si el dibujo cambia solo.
fn leer_trazos(h: &dyn ClientHost, r: &[u8]) -> Result<(bool, Vec<Trazo>)> {
    let mut t = Lector(r);
    let (se_mueve, mut v) = (t.b()? != 0, Vec::new());
    while !t.0.is_empty() {
        match t.b()? {
            1 => {
                let (lugar, luz, item, como, semilla) = (t.lugar()?, t.luz()?, t.bytes()?, t.b()?, t.n()?);
                let Some(item) = bloques::de_bytes(item).and_then(|c| ItemStack::from_nbt(h, &c)) else { continue };
                v.push(Trazo::Objeto { lugar, luz, item, como: ItemDisplayContext::ALL.get(como as usize).copied().unwrap_or(ItemDisplayContext::None), semilla });
            }
            2 => {
                let (lugar, luz, estado) = (t.lugar()?, t.luz()?, t.n()?);
                if let Some(estado) = de_numero(estado) { v.push(Trazo::Bloque { lugar, luz, estado }); }
            }
            3 => {
                let (luz, textura, color) = (t.luz()?, t.s()?, t.n()? as u32);
                let mut esquinas = [[0.0; 3]; 4];
                for e in &mut esquinas { for n in e { *n = t.f()?; } }
                v.push(Trazo::Cara { luz, textura: textura.trim_start_matches("minecraft:").into(), color, esquinas, uv: [t.f()?, t.f()?, t.f()?, t.f()?] });
            }
            4 => {
                let (lugar, luz, cual) = (t.lugar()?, t.luz()?, t.s()?);
                let tintes = (0..t.b()?).map(|_| Ok(t.n()? as u32)).collect::<Result<_>>()?;
                v.push(Trazo::Modelo { lugar, luz, cual, tintes });
            }
            n => bail!("trazo desconocido: {n}"),
        }
    }
    Ok((se_mueve, v))
}

/// Los mismos trazos, para un objeto que se lleva en la mano. Ahí Horizon solo acepta modelos y otros objetos.
pub fn piezas(h: &dyn ClientHost, r: &[u8]) -> Result<Vec<SpecialModelPart>> {
    if r.is_empty() { return Ok(Vec::new()); }
    Ok(leer_trazos(h, r)?.1.into_iter().filter_map(|t| match t {
        Trazo::Objeto { lugar, item, como, .. } => Some(SpecialModelPart::stack(item, como).with_transform(lugar.tabla())),
        Trazo::Modelo { lugar, cual, tintes, .. } => Some(SpecialModelPart::new(cual).with_transform(lugar.tabla()).with_tints(tintes)),
        _ => { bloques::queja(&anyhow::anyhow!("un objeto de un mod lleva un dibujo que en la mano no sabemos poner")); None }
    }).collect())
}

fn trazar(h: &dyn ClientHost, e: &mut BlockEntitySubmitEvent<'_>, t: &Trazo, normal: u32) {
    let (Trazo::Objeto { luz, .. } | Trazo::Bloque { luz, .. } | Trazo::Modelo { luz, .. } | Trazo::Cara { luz, .. }) = t;
    let draw = &mut *e.draw;
    if let Some(l) = luz { draw.set_light(*l); }
    draw.push();
    if let Trazo::Objeto { lugar, .. } | Trazo::Bloque { lugar, .. } = t {
        draw.translate(lugar.mover);
        if lugar.grados != 0.0 { draw.rotate_about(lugar.eje, lugar.grados, [0.0; 3]); }
        draw.scale(lugar.tamano);
    }
    let bien = match t {
        Trazo::Objeto { item, como, semilla, .. } => draw.item(item, *como, None, *semilla),
        Trazo::Bloque { estado, .. } => {
            let (datos, mut p) = (h.block_states(), Vec::new());
            let _ = estado.visit_properties(&datos, |k, v| p.push((k.to_owned(), v.to_owned())));
            draw.block(estado.block(), &p.iter().map(|(k, v)| (&**k, &**v)).collect::<Vec<_>>())
        }
        Trazo::Modelo { .. } => false,
        Trazo::Cara { textura, color, esquinas, uv, .. } => draw.quad(textura, *esquinas, *uv, color & 0xff_ffff),
    };
    draw.pop();
    if luz.is_some() { draw.set_light(normal); }
    if !bien {
        let que = match t { Trazo::Objeto { item, .. } => item.item().id(h).to_string(), Trazo::Bloque { .. } => "un bloque".into(), Trazo::Modelo { cual, .. } => format!("el modelo {cual}"), Trazo::Cara { textura, .. } => format!("la textura {textura}") };
        bloques::queja(&anyhow::anyhow!("Horizon no pudo dibujar {que} sobre {}", e.block));
    }
}

/// Lee lo que escribió un DataOutputStream de Java.
struct Lector<'a>(&'a [u8]);

impl<'a> Lector<'a> {
    fn trozo<const N: usize>(&mut self) -> Result<[u8; N]> { let (b, r) = self.0.split_first_chunk().context("faltan datos")?; self.0 = r; Ok(*b) }
    fn b(&mut self) -> Result<u8> { Ok(self.trozo::<1>()?[0]) }
    fn n(&mut self) -> Result<i32> { Ok(i32::from_be_bytes(self.trozo()?)) }
    fn f(&mut self) -> Result<f32> { Ok(f32::from_be_bytes(self.trozo()?)) }
    fn d(&mut self) -> Result<f64> { Ok(f64::from_be_bytes(self.trozo()?)) }
    fn tres(&mut self) -> Result<[f64; 3]> { Ok([self.d()?, self.d()?, self.d()?]) }
    fn varios(&mut self, n: usize) -> Result<&'a [u8]> { let (b, r) = self.0.split_at_checked(n).context("faltan datos")?; self.0 = r; Ok(b) }
    fn s(&mut self) -> Result<String> { let n = u16::from_be_bytes(self.trozo()?); Ok(String::from_utf8_lossy(self.varios(n as usize)?).into()) }
    fn bytes(&mut self) -> Result<&'a [u8]> { let n = self.n()?; self.varios(n as usize) }
    fn lugar(&mut self) -> Result<Lugar> {
        let mut v = [0.0; 10];
        for x in &mut v { *x = self.f()?; }
        Ok(Lugar { mover: [v[0], v[1], v[2]], eje: [v[3], v[4], v[5]], grados: v[6], tamano: [v[7], v[8], v[9]] })
    }
    /// Java guarda la luz de bloques en los bits de abajo y la del cielo en los de arriba. Horizon, al revés. -1 es la de siempre.
    fn luz(&mut self) -> Result<Option<u32>> { let n = self.n()? as u32; Ok((n != u32::MAX).then_some((n >> 16 & 0xff) | (n & 0xff) << 8)) }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn luz_al_reves() {
        // Bloques 7 y cielo 15, como los escribe Minecraft.
        let n = (15 << 20 | 7 << 4) as i32;
        assert_eq!(Lector(&n.to_be_bytes()).luz().unwrap(), Some(15 * 16 | (7 * 16) << 8));
        assert_eq!(Lector(&(-1i32).to_be_bytes()).luz().unwrap(), None);
    }

    #[test]
    fn la_tabla_gira_como_debe() {
        // Un cuarto de vuelta alrededor de Y manda el eje X hacia -Z. El doble de grande y corrido.
        let t = Lugar { mover: [1.0, 2.0, 3.0], eje: [0.0, 1.0, 0.0], grados: 90.0, tamano: [2.0, 2.0, 2.0] }.tabla();
        let va = |p: [f32; 3]| -> [f32; 3] { std::array::from_fn(|f| (0..3).map(|c| t[f * 4 + c] * p[c]).sum::<f32>() + t[f * 4 + 3]) };
        for (a, b) in [([1.0, 0.0, 0.0], [1.0, 2.0, 1.0]), ([0.0, 1.0, 0.0], [1.0, 4.0, 3.0]), ([0.0, 0.0, 1.0], [3.0, 2.0, 3.0])] {
            assert!(va(a).iter().zip(b).all(|(x, y)| (x - y).abs() < 1e-5), "{a:?} fue a {:?}", va(a));
        }
    }

    #[test]
    fn el_cubo_empieza_abajo_y_tiene_su_centro() {
        let c: Vec<_> = cubo().collect();
        assert_eq!((c.len(), c[0]), (CUANTOS, [-1, -2, -1]));
        assert_eq!(c[(4 + 2) * 3 + 1], [0, 0, 0]); // el número que usa Vista.luz para el centro
    }
}
