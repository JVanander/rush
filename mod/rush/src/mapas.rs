//! Los mapas, con lo que los mods les cambian (`horizon.juego.Mapas`).
//!
//! El mapa es de Horizon. Java tiene una copia, corre sobre ella el código de Minecraft y contesta qué cambió.
//! Para no mandar 16 000 puntos en cada tic, aquí se recuerda cómo quedó la copia la última vez.
//!
//! Quien llama es `mapas_enlace.rs`, que se compila dentro del juego porque los mapas de Horizon son privados.

use super::*;

const PINTAR: u32 = 1 << 27;
const MARCAS: u32 = 1 << 28;
const ESTRENAR: u32 = 1 << 29;
pub(super) const TODO: u32 = PINTAR | MARCAS | ESTRENAR;

pub struct Mapa { pub id: i32, pub centro: [i32; 2], pub escala: u8, pub sigue: bool, pub sin_limite: bool, pub cerrado: bool, pub dimension: String }

/// Algo dibujado sobre el mapa: un jugador, un estandarte, un tesoro.
#[derive(Clone, PartialEq)]
pub struct Marca { pub clave: String, pub tipo: String, pub x: i8, pub y: i8, pub giro: u8, pub nombre: Option<Tag> }
/// Cómo se llama en Java la marca de quien tiene el turno.
pub const YO: &str = "jugador";

/// El terreno que se está leyendo. `None` es que esa columna no está cargada.
pub trait Suelo { fn altura(&self, x: i32, z: i32) -> Option<i32>; }

#[derive(Default)]
struct Copia { revision: Option<u64>, marcas: Option<Vec<Marca>> }
thread_local! {
    static SUELO: Cell<Option<*const dyn Suelo>> = const { Cell::new(None) };
    static COPIAS: RefCell<HashMap<i32, Copia>> = RefCell::default();
}
/// Se abrió otro mundo.
pub(in super::super) fn olvidar() { COPIAS.with_borrow_mut(|c| c.clear()); }

/// El cliente también lleva mapas, y a veces antes de que Java arranque: ahí decide Horizon.
fn cambian(bit: u32) -> bool { JAVA.get().is_some_and(Option::is_some) && escuchan(bit) }
pub fn cambian_el_pintado() -> bool { cambian(PINTAR) }
pub fn cambian_las_marcas() -> bool { cambian(MARCAS) }

impl Mapa {
    fn como(&self) -> String {
        format!("{},{},{},{},{},{},{}", self.centro[0], self.centro[1], self.escala, self.sigue as u8, self.sin_limite as u8, self.cerrado as u8, self.dimension)
    }
}

/// Entra a Java con el jugador que tiene el turno, esté en la dimensión que esté.
fn con_quien_actua<T>(h: &mut dyn ServerHost, donde: &str, f: impl FnOnce(&Java, &JObject, i64) -> Result<T>) -> Option<T> {
    let (nivel, quien) = (h.level(donde)?, h.acting_player()?.uuid());
    let m = mano_todo(h, nivel);
    entrar(m, true, |j, hora| {
        if !presentar(j, h_de(m), quien)? { bail!("no se encontró al jugador del mapa"); }
        f(j, &cadena(j, donde)?, hora)
    })
}

/// `MapItem.update`: los puntos que cambiaron, como los manda Mapas.pintar. `None` es "que lo haga Horizon".
pub fn pintar(h: &mut dyn ServerHost, donde: &str, mapa: &Mapa, revision: u64, colores: &[u8], suelo: &dyn Suelo) -> Option<Vec<i32>> {
    // Solo se usa hasta que Java contesta, unas líneas más abajo.
    SUELO.set(Some(unsafe { std::mem::transmute::<*const (dyn Suelo + '_), *const (dyn Suelo + 'static)>(suelo) }));
    let r = con_quien_actua(h, donde, |j, donde, hora| {
        let sabe = COPIAS.with_borrow(|c| c.get(&mapa.id).is_some_and(|c| c.revision == Some(revision)));
        let (como, puntos) = (cadena(j, &mapa.como())?, bytes(j.vm, (!sabe).then_some(colores))?);
        let r = JIntArray::from(j.llamar_(M::Pintar, ReturnType::Array, &[i(mapa.id), obj(&como), obj(donde), obj(&puntos), l(hora)])?.l()?);
        let env = jvm::entrar(j.vm)?;
        let mut v = vec![0; env.get_array_length(&r)? as usize];
        env.get_int_array_region(&r, 0, &mut v)?;
        Ok(v)
    });
    SUELO.set(None);
    if r.is_none() { COPIAS.with_borrow_mut(|c| c.remove(&mapa.id)); }
    r
}
/// Horizon ya puso esos puntos, y quedó en esta revisión.
pub fn pintado(id: i32, revision: u64) { COPIAS.with_borrow_mut(|c| c.entry(id).or_default().revision = Some(revision)); }

/// `MapItemSavedData.tickCarriedBy`: cómo quedan las marcas. `None` es que siguen iguales.
pub fn llevar(h: &mut dyn ServerHost, donde: &str, mapa: &Mapa, casilla: i32, hay: &[Marca]) -> Option<Option<Vec<Marca>>> {
    let r = con_quien_actua(h, donde, |j, donde, hora| {
        let sabe = COPIAS.with_borrow(|c| c.get(&mapa.id).and_then(|c| c.marcas.as_deref()) == Some(hay));
        let (como, marcas) = (cadena(j, &mapa.como())?, bytes(j.vm, if sabe { None } else { a_bytes(&escribir(hay)) }.as_deref())?);
        let r = j.bytes(M::Llevar, &[i(mapa.id), obj(&como), obj(donde), i(casilla), obj(&marcas), l(hora)])?;
        r.map(|b| de_bytes(&b).map(|c| leer_marcas(&c)).context("marcas que no se entienden")).transpose()
    });
    COPIAS.with_borrow_mut(|c| match &r {
        Some(q) => c.entry(mapa.id).or_default().marcas = Some(q.clone().unwrap_or_else(|| hay.to_vec())),
        None => { c.remove(&mapa.id); }
    });
    r
}

/// `EmptyMapItem.use`: los detalles que le ponen los mods al mapa recién hecho.
pub fn estrenar(h: &mut dyn ServerHost, donde: &str, id: i32) -> Option<Tag> {
    if !cambian(ESTRENAR) { return None; }
    let b = con_quien_actua(h, donde, |j, donde, hora| j.bytes(M::Nuevo, &[i(id), obj(donde), l(hora)]))??;
    de_bytes(&b)?.remove(&"components".into())
}

pub extern "system" fn altura(_: JNIEnv, _: JClass, x: jint, z: jint) -> jint {
    SUELO.get().and_then(|s| unsafe { &*s }.altura(x, z)).unwrap_or(i32::MIN)
}

fn escribir(m: &[Marca]) -> Compound {
    let l = m.iter().map(|m| {
        let mut c = Compound::from([("k".into(), Tag::String(m.clave.as_str().into())), ("t".into(), Tag::String(m.tipo.as_str().into())),
            ("x".into(), Tag::Byte(m.x)), ("y".into(), Tag::Byte(m.y)), ("r".into(), Tag::Byte(m.giro as i8))]);
        if let Some(n) = &m.nombre { c.insert("n".into(), n.clone()); }
        Tag::Compound(c)
    });
    Compound::from([("d".into(), Tag::List(l.collect()))])
}
fn leer_marcas(c: &Compound) -> Vec<Marca> {
    let Some(Tag::List(l)) = c.get(&"d".into()) else { return Vec::new() };
    let texto = |t: Option<&Tag>| match t { Some(Tag::String(s)) => s.to_string_lossy().to_string(), _ => String::new() };
    let byte = |t: Option<&Tag>| match t { Some(Tag::Byte(b)) => *b, _ => 0 };
    l.iter().map(|t| Marca { clave: texto(t.get("k")), tipo: texto(t.get("t")), x: byte(t.get("x")), y: byte(t.get("y")), giro: byte(t.get("r")) as u8, nombre: t.get("n").cloned() }).collect()
}
