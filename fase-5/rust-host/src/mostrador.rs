//! El mostrador: el único bloque de memoria que ven Rust y Java a la vez.
//!
//! Aquí no vive nada. Rust deja una copia, Java trabaja con ella y Rust la recoge.

use crate::estado::EntidadEstado;
use std::alloc::{alloc_zeroed, dealloc, Layout};
use std::mem::size_of;

/// Una casilla de inventario. La forma es la de Ligados.java (ver la fase 4).
#[repr(C)]
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Casilla {
    pub objeto: i32,
    pub cantidad: i32,
    pub ficha: i32,
    pub version: i32,
    pub repetida: i32,
}

pub struct Mostrador {
    ptr: *mut u8, // crudo: Java también escribe aquí mientras corre
    forma: Layout,
    lugares: usize,
    casillas: usize,
}

const E: usize = size_of::<EntidadEstado>();

impl Mostrador {
    /// El lugar 0 de las criaturas es el borrador de los constructores (ver la fase 2).
    pub fn nuevo(lugares: usize, casillas: usize) -> Self {
        let bytes = (lugares + 1) * E + lugares * 4 + casillas * size_of::<Casilla>();
        let forma = Layout::from_size_align(bytes, 64).unwrap();
        Mostrador { ptr: unsafe { alloc_zeroed(forma) }, forma, lugares, casillas }
    }

    pub fn base(&self) -> i64 { self.ptr as i64 }
    pub fn bytes(&self) -> i64 { self.forma.size() as i64 }

    pub fn pos_criatura(&self, lugar: usize) -> i64 {
        assert!(lugar < self.lugares);
        ((lugar + 1) * E) as i64
    }
    pub fn pos_lista(&self) -> i64 { ((self.lugares + 1) * E) as i64 }
    pub fn pos_casilla(&self, i: usize) -> i64 {
        assert!(i < self.casillas);
        self.pos_lista() + (self.lugares * 4 + i * size_of::<Casilla>()) as i64
    }

    fn en<T>(&self, pos: i64) -> *mut T { unsafe { self.ptr.add(pos as usize) as *mut T } }

    pub fn criatura(&self, lugar: usize) -> EntidadEstado { unsafe { self.en::<EntidadEstado>(self.pos_criatura(lugar)).read() } }
    pub fn poner_criatura(&mut self, lugar: usize, e: EntidadEstado) { unsafe { self.en::<EntidadEstado>(self.pos_criatura(lugar)).write(e) } }
    pub fn poner_en_lista(&mut self, i: usize, lugar: i32) {
        assert!(i < self.lugares);
        unsafe { self.en::<i32>(self.pos_lista()).add(i).write(lugar) }
    }
    pub fn casilla(&self, i: usize) -> Casilla { unsafe { self.en::<Casilla>(self.pos_casilla(i)).read() } }
    pub fn poner_casilla(&mut self, i: usize, c: Casilla) { unsafe { self.en::<Casilla>(self.pos_casilla(i)).write(c) } }
}

impl Drop for Mostrador {
    fn drop(&mut self) { unsafe { dealloc(self.ptr, self.forma) } }
}
