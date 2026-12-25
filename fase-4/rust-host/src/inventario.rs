//! Casillas de inventario que son dueñas Rust, compartidas con Java.

use std::mem::size_of;

/// Una casilla. Java la lee y escribe con estos mismos offsets (ver Ligados.java).
#[repr(C)]
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Casilla {
    /// Qué ítem es: su número en el registro de Minecraft. 0 es "aire", o sea, vacía.
    pub objeto: i32,
    pub cantidad: i32,
    /// Detalles que Rust no entiende (un nombre, un encantamiento). El número
    /// representa un objeto que guarda Java. 0 es "sin detalles".
    pub ficha: i32,
    /// Sube cada vez que Rust cambia el contenido por otro. Así Java sabe que
    /// sus referencias a lo que había antes ya no valen.
    version: i32,
    /// Java la pone en 1 si la misma pila está también en otra casilla.
    repetida: i32,
}

impl Casilla {
    pub fn vacia(&self) -> bool {
        self.objeto == 0 || self.cantidad <= 0
    }
}

/// Un bloque de casillas. La primera se reserva: la posición 0 significa "suelto" en Java.
///
/// Se usa un puntero crudo porque Java también escribe aquí (ver la fase 2).
pub struct Casillas {
    ptr: *mut Casilla,
    len: usize,
    /// Fichas de ítems que Rust destruyó. Java debe soltar sus detalles.
    pub basura: Vec<i32>,
}

impl Casillas {
    pub fn nuevas(len: usize) -> Self {
        let caja = vec![Casilla::default(); len + 1].into_boxed_slice();
        Casillas { ptr: Box::into_raw(caja) as *mut Casilla, len, basura: Vec::new() }
    }

    pub fn base(&self) -> i64 {
        self.ptr as i64
    }

    pub fn bytes(&self) -> i64 {
        ((self.len + 1) * size_of::<Casilla>()) as i64
    }

    pub fn posicion(&self, i: usize) -> i64 {
        ((i + 1) * size_of::<Casilla>()) as i64
    }

    pub fn leer(&self, i: usize) -> Casilla {
        assert!(i < self.len);
        unsafe { self.ptr.add(i + 1).read() }
    }

    fn cambiar(&mut self, i: usize, objeto: i32, cantidad: i32, ficha: i32) {
        assert!(i < self.len);
        let version = self.leer(i).version.wrapping_add(1);
        unsafe { self.ptr.add(i + 1).write(Casilla { objeto, cantidad, ficha, version, repetida: 0 }) }
    }

    fn tirar_ficha(&mut self, i: usize) {
        let f = self.leer(i).ficha;
        if f != 0 {
            self.basura.push(f);
        }
    }

    /// Mueve todo a otra casilla vacía, con sus detalles.
    ///
    /// La ficha se mueve, nunca se copia: dos ítems no pueden compartir detalles.
    /// Por eso no hay una función para partir una pila con ficha: eso lo hace Java.
    pub fn mover(&mut self, de: usize, a: usize) -> bool {
        let c = self.leer(de);
        if de == a || c.vacia() || !self.leer(a).vacia() {
            return false;
        }
        self.tirar_ficha(a); // puede quedar una de una pila que llegó a cero
        self.cambiar(a, c.objeto, c.cantidad, c.ficha);
        self.cambiar(de, 0, 0, 0);
        true
    }

    /// Quita hasta `n` y devuelve cuántos quitó.
    pub fn quitar(&mut self, i: usize, n: i32) -> i32 {
        let c = self.leer(i);
        if c.vacia() {
            return 0;
        }
        if n >= c.cantidad {
            self.tirar_ficha(i);
            self.cambiar(i, 0, 0, 0);
            return c.cantidad;
        }
        if c.repetida != 0 {
            self.cambiar(i, c.objeto, c.cantidad - n, c.ficha); // se separa de su copia
        } else {
            unsafe { (*self.ptr.add(i + 1)).cantidad = c.cantidad - n } // sigue siendo la misma pila
        }
        n
    }

    /// Pone un ítem sin detalles en una casilla vacía.
    pub fn poner(&mut self, i: usize, objeto: i32, cantidad: i32) -> bool {
        if !self.leer(i).vacia() {
            return false;
        }
        self.tirar_ficha(i);
        self.cambiar(i, objeto, cantidad, 0);
        true
    }
}

impl Drop for Casillas {
    fn drop(&mut self) {
        unsafe { drop(Box::from_raw(std::ptr::slice_from_raw_parts_mut(self.ptr, self.len + 1))) }
    }
}
