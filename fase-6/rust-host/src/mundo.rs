//! El mundo de Rust, y las respuestas a lo que Java pregunta a mitad del tick.

use crate::bloques::Bloques;
use crate::criaturas::{Criatura, Prestada, TAMANO, V3};
use crate::zonas::{se_tocan, Zonas};
use std::alloc::{alloc_zeroed, dealloc, Layout};
use std::collections::HashMap;
use std::sync::atomic::{AtomicPtr, Ordering};

/// El bloque de memoria que ven los dos (ver la fase 5). El lugar 0 es el borrador.
pub struct Mostrador { ptr: *mut u8, forma: Layout, pub lugares: usize }

impl Mostrador {
    pub fn nuevo(lugares: usize) -> Self {
        let forma = Layout::from_size_align((lugares + 1) * TAMANO + lugares * 8, 64).unwrap();
        Mostrador { ptr: unsafe { alloc_zeroed(forma) }, forma, lugares }
    }
    pub fn base(&self) -> i64 { self.ptr as i64 }
    pub fn bytes(&self) -> i64 { self.forma.size() as i64 }
    pub fn pos(&self, lugar: usize) -> i64 { assert!(lugar < self.lugares); ((lugar + 1) * TAMANO) as i64 }
    /// Las criaturas a las que les toca tick, y después las respuestas a "¿cuáles hay cerca?".
    pub fn pos_lista(&self) -> i64 { ((self.lugares + 1) * TAMANO) as i64 }
    pub fn pos_respuestas(&self) -> i64 { self.pos_lista() + self.lugares as i64 * 4 }

    pub fn leer(&self, lugar: usize) -> Prestada { unsafe { (self.ptr.add(self.pos(lugar) as usize) as *const Prestada).read() } }
    /// Sin copiarlo. Solo vale mientras Java espera la respuesta.
    fn ver(&self, lugar: usize) -> &Prestada { unsafe { &*(self.ptr.add(self.pos(lugar) as usize) as *const Prestada) } }
    pub fn poner(&self, lugar: usize, p: Prestada) { unsafe { (self.ptr.add(self.pos(lugar) as usize) as *mut Prestada).write(p) } }
    pub fn poner_numero(&self, desde: i64, i: usize, v: i32) {
        assert!(i < self.lugares);
        unsafe { (self.ptr.add(desde as usize) as *mut i32).add(i).write(v) }
    }
}

impl Drop for Mostrador { fn drop(&mut self) { unsafe { dealloc(self.ptr, self.forma) } } }

/// Cuántas veces preguntó Java.
#[derive(Clone, Copy, Default)]
pub struct Cuenta { pub bloques: u64, pub escritos: u64, pub cercanas: u64, pub halladas: u64, pub al_vuelo: u64 }

pub struct Mundo {
    pub bloques: Bloques,
    pub criaturas: Vec<Criatura>,
    lugar: HashMap<u32, u32>, // id -> lugar en el mostrador
    donde: Vec<u32>,          // lugar -> sitio en `criaturas`
    libres: Vec<u32>,
    zonas: Zonas,
    pub mostrador: Mostrador,
    esta_prestada: Vec<bool>,
    prestadas: Vec<u32>, // lugares, para recoger solo esos
    pub cuenta: Cuenta,
}

impl Mundo {
    pub fn nuevo(lugares: usize, aire: u32) -> Self {
        Mundo {
            bloques: Bloques::nuevos(aire), criaturas: Vec::new(), lugar: HashMap::new(),
            donde: vec![0; lugares], libres: (0..lugares as u32).rev().collect(), zonas: Zonas::default(),
            mostrador: Mostrador::nuevo(lugares), esta_prestada: vec![false; lugares], prestadas: Vec::new(), cuenta: Cuenta::default(),
        }
    }

    pub fn agregar(&mut self, c: Criatura) -> usize {
        let l = self.libres.pop().expect("no quedan lugares en el mostrador");
        self.lugar.insert(c.id, l);
        self.donde[l as usize] = self.criaturas.len() as u32;
        self.zonas.ubicar(l, c.posicion);
        self.criaturas.push(c);
        l as usize
    }

    /// Las que estaban después cambian de sitio en memoria, como en Horizon.
    pub fn quitar(&mut self, i: usize) -> usize {
        let c = self.criaturas.remove(i);
        let l = self.lugar.remove(&c.id).unwrap();
        for (j, c) in self.criaturas.iter().enumerate().skip(i) { self.donde[self.lugar[&c.id] as usize] = j as u32; }
        self.zonas.quitar(l);
        self.libres.push(l);
        l as usize
    }

    pub fn mudar(&mut self, i: usize, p: V3) {
        self.criaturas[i].mudar(p);
        self.zonas.ubicar(self.lugar[&self.criaturas[i].id], p);
    }

    /// Deja a la criatura en el mostrador, si no estaba ya.
    fn prestar(&mut self, l: u32) {
        if self.esta_prestada[l as usize] { return; }
        self.mostrador.poner(l as usize, self.criaturas[self.donde[l as usize] as usize].prestar());
        self.esta_prestada[l as usize] = true;
        self.prestadas.push(l);
    }

    /// Presta las criaturas a las que les toca tick y deja la lista lista para Java.
    pub fn prestar_lista(&mut self, ids: &[u32]) {
        for (i, &id) in ids.iter().enumerate() {
            let l = self.lugar[&id];
            self.prestar(l);
            self.mostrador.poner_numero(self.mostrador.pos_lista(), i, l as i32);
        }
    }

    /// Recoge todo lo prestado, también lo que se prestó al vuelo, y aplica los bloques anotados.
    pub fn recoger(&mut self) -> Vec<(i32, i32, i32)> {
        for l in std::mem::take(&mut self.prestadas) {
            self.esta_prestada[l as usize] = false;
            let c = &mut self.criaturas[self.donde[l as usize] as usize];
            c.recoger(&self.mostrador.leer(l as usize));
        }
        self.bloques.aplicar()
    }

    fn cercanas(&mut self, c: [f64; 6]) -> i32 {
        let mut halladas = Vec::new();
        self.zonas.cerca(c, |l| {
            // Si está prestada, lo más nuevo es lo que hay en el mostrador.
            let toca = if self.esta_prestada[l as usize] {
                let p = self.mostrador.ver(l as usize);
                if p.mudada != 0 { se_tocan(&crate::criaturas::caja_en(p.destino), &c) } else { se_tocan(&p.caja, &c) }
            } else {
                se_tocan(&self.criaturas[self.donde[l as usize] as usize].caja, &c)
            };
            if toca { halladas.push(l); }
        });
        for (i, &l) in halladas.iter().enumerate() {
            self.cuenta.al_vuelo += !self.esta_prestada[l as usize] as u64;
            self.prestar(l);
            self.mostrador.poner_numero(self.mostrador.pos_respuestas(), i, l as i32);
        }
        self.cuenta.cercanas += 1;
        self.cuenta.halladas += halladas.len() as u64;
        halladas.len() as i32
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

extern "C" fn por_id(id: i32) -> i32 {
    let m = actual();
    let Some(&l) = m.lugar.get(&(id as u32)) else { return -1 };
    m.prestar(l);
    l as i32
}

extern "C" fn se_movio(lugar: i32) {
    // Al crear un objeto de Java también se mueve; ahí Rust ya sabe dónde está.
    let p = ACTUAL.load(Ordering::Relaxed);
    if p.is_null() { return; }
    let m = unsafe { &mut *p };
    m.zonas.ubicar(lugar as u32, m.mostrador.ver(lugar as usize).posicion);
}

/// En el orden de PreguntasRust.Direcciones.
pub fn funciones() -> [i64; 5] {
    [bloque as *const () as i64, poner_bloque as *const () as i64, cercanas as *const () as i64, por_id as *const () as i64, se_movio as *const () as i64]
}
