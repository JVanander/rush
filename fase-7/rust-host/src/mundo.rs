//! El mundo de Rust y las respuestas a lo que Java pregunta a mitad del tick.
//! Lo nuevo respecto a la fase 6 es que Java también crea y quita criaturas.

use crate::bloques::Bloques;
use crate::criaturas::{Criatura, Prestada, TAMANO, V3};
use crate::zonas::{se_tocan, Zonas};
use std::alloc::{alloc_zeroed, dealloc, Layout};
use std::collections::HashMap;
use std::sync::atomic::{AtomicPtr, Ordering};

/// El bloque de memoria que ven los dos (ver la fase 5). El lugar 0 es el borrador.
/// Quién ocupa cada lugar lo decide Java, en Nacimientos.
pub struct Mostrador { ptr: *mut u8, forma: Layout, pub lugares: usize }

impl Mostrador {
    fn nuevo(lugares: usize) -> Self {
        let forma = Layout::from_size_align((lugares + 1) * TAMANO + lugares * 16, 64).unwrap();
        Mostrador { ptr: unsafe { alloc_zeroed(forma) }, forma, lugares }
    }
    pub fn base(&self) -> i64 { self.ptr as i64 }
    pub fn bytes(&self) -> i64 { self.forma.size() as i64 }
    pub fn pos(&self, lugar: usize) -> i64 { assert!(lugar < self.lugares); ((lugar + 1) * TAMANO) as i64 }
    /// Donde Rust deja las listas del tick, y después las respuestas a "¿quién está cerca?".
    pub fn pos_lista(&self) -> i64 { ((self.lugares + 1) * TAMANO) as i64 }
    pub fn pos_respuestas(&self) -> i64 { self.pos_lista() + self.lugares as i64 * 12 }

    /// Sin copiarlo. Solo vale mientras Java espera la respuesta.
    fn ver(&self, lugar: usize) -> &Prestada { unsafe { &*(self.ptr.add(self.pos(lugar) as usize) as *const Prestada) } }
    fn poner(&self, lugar: usize, p: Prestada) { unsafe { (self.ptr.add(self.pos(lugar) as usize) as *mut Prestada).write(p) } }
    fn poner_numeros(&self, desde: i64, v: &[i32], max: usize) {
        assert!(v.len() <= max);
        unsafe { (self.ptr.add(desde as usize) as *mut i32).copy_from_nonoverlapping(v.as_ptr(), v.len()) }
    }
}

impl Drop for Mostrador { fn drop(&mut self) { unsafe { dealloc(self.ptr, self.forma) } } }

/// Lo que hizo Java.
#[derive(Clone, Copy, Default, Debug)]
pub struct Cuenta { pub bloques: u64, pub escritos: u64, pub cercanas: u64, pub nacidas: u64, pub idas: u64 }

/// Un bloque que cambió Rust: dónde, cuál había y cuál hay.
pub type Cambio = (i32, i32, i32, u32, u32);

pub struct Mundo {
    pub bloques: Bloques,
    pub criaturas: Vec<Criatura>,
    lugar: HashMap<u32, u32>, // id -> lugar en el mostrador
    donde: Vec<u32>,          // lugar -> sitio en `criaturas`
    zonas: Zonas,
    pub mostrador: Mostrador,
    pub cambios: Vec<Cambio>,
    pub cuenta: Cuenta,
    halladas: Vec<i32>, // se reusa para no pedir memoria en cada pregunta
}

impl Mundo {
    pub fn nuevo(lugares: usize) -> Self {
        Mundo {
            bloques: Bloques::nuevos(0), criaturas: Vec::new(), lugar: HashMap::new(), donde: vec![0; lugares], zonas: Zonas::default(),
            mostrador: Mostrador::nuevo(lugares), cambios: Vec::new(), cuenta: Cuenta::default(), halladas: Vec::new(),
        }
    }

    pub fn una(&self, id: u32) -> Option<&Criatura> { self.lugar.get(&id).map(|&l| &self.criaturas[self.donde[l as usize] as usize]) }

    /// Rust mueve una criatura. Java se entera al empezar el siguiente tick.
    pub fn mudar(&mut self, i: usize, p: V3) {
        let c = &mut self.criaturas[i];
        c.posicion = p;
        self.zonas.ubicar(self.lugar[&c.id], p);
    }

    /// Rust cambia un bloque. Java se entera al empezar el siguiente tick.
    pub fn poner_bloque(&mut self, x: i32, y: i32, z: i32, b: u32) {
        self.cambios.push((x, y, z, self.bloques.leer(x, y, z), b));
        self.bloques.poner(x, y, z, b);
    }

    /// Pone todas las criaturas en el mostrador. Un lobo puede recordar a su presa
    /// de un tick a otro y mirarla sin preguntar, así que no alcanza con prestar solo
    /// las que tienen turno.
    pub fn prestar(&mut self) {
        for c in &self.criaturas { self.mostrador.poner(self.lugar[&c.id] as usize, c.prestar()); }
    }

    /// Deja las tres listas que lee ServidorRust.tick: movidas, bloques y turnos. Devuelve cuántas hay de cada una.
    pub fn listas(&mut self, turnos: &[u32]) -> [i32; 3] {
        let mut v: Vec<i32> = self.criaturas.iter().filter(|c| c.vista != c.posicion).map(|c| self.lugar[&c.id] as i32).collect();
        let movidas = v.len() as i32;
        let cambios = std::mem::take(&mut self.cambios);
        for &(x, y, z, antes, ahora) in &cambios { v.extend([x, y, z, antes as i32, ahora as i32]); }
        v.extend(turnos.iter().map(|id| self.lugar[id] as i32));
        self.mostrador.poner_numeros(self.mostrador.pos_lista(), &v, self.mostrador.lugares * 3);
        [movidas, cambios.len() as i32, turnos.len() as i32]
    }

    /// Recoge todo, saca a las que ya no están y aplica los bloques anotados.
    pub fn recoger(&mut self) -> Vec<(i32, i32, i32)> {
        let (m, lugar) = (&self.mostrador, &self.lugar);
        self.criaturas.retain(|c| !c.ida);
        for (i, c) in self.criaturas.iter_mut().enumerate() {
            let l = lugar[&c.id] as usize;
            c.recoger(m.ver(l));
            self.donde[l] = i as u32;
        }
        self.bloques.aplicar()
    }

    fn cercanas(&mut self, c: [f64; 6]) -> i32 {
        self.cuenta.cercanas += 1;
        let mut h = std::mem::take(&mut self.halladas);
        h.clear();
        if c[0] == f64::NEG_INFINITY {
            // "Todas": en el orden en que nacieron, como Minecraft.
            h.extend(self.criaturas.iter().filter(|c| !c.ida).map(|c| self.lugar[&c.id] as i32));
        } else {
            self.zonas.cerca(c, |l| if se_tocan(&self.mostrador.ver(l as usize).caja, &c) { h.push(l as i32) });
        }
        self.mostrador.poner_numeros(self.mostrador.pos_respuestas(), &h, self.mostrador.lugares);
        let n = h.len() as i32;
        self.halladas = h;
        n
    }

    fn nacio(&mut self, l: u32, id: u32, tipo: u32) {
        let c = Criatura::nacida(id, tipo, self.mostrador.ver(l as usize));
        assert!(self.lugar.insert(id, l).is_none(), "ya había una criatura {id}");
        self.donde[l as usize] = self.criaturas.len() as u32;
        self.zonas.ubicar(l, c.posicion);
        self.criaturas.push(c);
        self.cuenta.nacidas += 1;
    }

    /// Desaparece de las respuestas ya mismo. Rust la saca de su lista al terminar el tick.
    fn murio(&mut self, l: u32) {
        let c = &mut self.criaturas[self.donde[l as usize] as usize];
        c.ida = true;
        self.lugar.remove(&c.id);
        self.zonas.quitar(l);
        self.cuenta.idas += 1;
    }
}

// ---- Las funciones que llama Java ----

/// El mundo que puede responder ahora mismo. Vacío fuera de un tick.
static ACTUAL: AtomicPtr<Mundo> = AtomicPtr::new(std::ptr::null_mut());

/// Corre `f`, que llama a Java, con este mundo listo para responder preguntas.
/// Mientras tanto nadie más lo usa: Rust está esperando a que Java termine.
pub fn respondiendo<T>(m: &mut Mundo, f: impl FnOnce() -> T) -> T {
    ACTUAL.store(m, Ordering::Relaxed);
    let r = f();
    ACTUAL.store(std::ptr::null_mut(), Ordering::Relaxed);
    r
}

/// Cada pregunta termina antes de que Java siga, así que nunca hay dos a la vez.
/// Si no hay mundo, el programa se detiene con este mensaje en vez de leer basura.
fn actual() -> &'static mut Mundo {
    let p = ACTUAL.load(Ordering::Relaxed);
    assert!(!p.is_null(), "Java preguntó algo fuera de un tick");
    unsafe { &mut *p }
}

extern "C" fn bloque(x: i32, y: i32, z: i32) -> i32 {
    let m = actual();
    m.cuenta.bloques += 1;
    m.bloques.leer(x, y, z) as i32
}

extern "C" fn poner_bloque(x: i32, y: i32, z: i32, b: i32) -> i32 {
    let m = actual();
    m.cuenta.escritos += 1;
    m.bloques.anotar(x, y, z, b as u32) as i32
}

extern "C" fn cercanas(x0: f64, y0: f64, z0: f64, x1: f64, y1: f64, z1: f64) -> i32 { actual().cercanas([x0, y0, z0, x1, y1, z1]) }
extern "C" fn por_id(id: i32) -> i32 { actual().lugar.get(&(id as u32)).map_or(-1, |&l| l as i32) }
extern "C" fn nacio(lugar: i32, id: i32, tipo: i32) { actual().nacio(lugar as u32, id as u32, tipo as u32) }
extern "C" fn murio(lugar: i32) { actual().murio(lugar as u32) }

extern "C" fn se_movio(lugar: i32) {
    let m = actual();
    let p = m.mostrador.ver(lugar as usize).posicion;
    m.zonas.ubicar(lugar as u32, p);
}

/// En el orden de PreguntasRust.Direcciones.
pub fn funciones() -> [i64; 7] {
    [bloque as *const () as i64, poner_bloque as *const () as i64, cercanas as *const () as i64, por_id as *const () as i64,
     se_movio as *const () as i64, nacio as *const () as i64, murio as *const () as i64]
}
