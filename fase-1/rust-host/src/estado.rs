//! El estado del "juego" del lado de Rust.
//!
//! `HornoEstado` es el gemelo en Rust de la clase vanilla
//! `vanilla.simulado.FurnaceBlockEntity`. En Horizon real esto sería un
//! struct de un block entity ya portado a Rust.
//!
//! `#[repr(C)]` es la clave: le promete a todos (incluida la JVM) que los
//! campos van en este orden y con estos offsets, sin que Rust los reordene.
//! Así Java puede leer `dirección + offset` y caer justo en el campo.

use std::mem::{offset_of, size_of};

#[repr(C)]
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct HornoEstado {
    pub lit_time: i32,
    pub cooking_progress: i32,
    pub cooking_total_time: i32,
    pub items_cooked: i32,
}

impl HornoEstado {
    pub fn nuevo(combustible: i32) -> Self {
        HornoEstado { lit_time: combustible, cooking_progress: 0, cooking_total_time: 200, items_cooked: 0 }
    }

    /// La versión Rust de `FurnaceBlockEntity.tick()`: el código que Horizon
    /// ya tiene portado. Se usa cuando NINGÚN mod parcheó el método.
    #[inline(never)]
    pub fn tick(&mut self) {
        if self.lit_time > 0 {
            self.lit_time -= 1;
            self.cooking_progress += 1; // getCookSpeed() de vanilla
            if self.cooking_progress >= self.cooking_total_time {
                self.cooking_progress = 0;
                self.items_cooked += 1;
            }
        }
    }
}

pub const CLASE_HORNO: &str = "vanilla.simulado.FurnaceBlockEntity";

/// La "tabla de campos": para cada campo de la clase Java, dónde vive en Rust.
/// La genera Rust a partir de su propio struct (offset_of!), así nunca se
/// desincroniza con el layout real. Esta es la tabla que el diseño dice que
/// hay que mantener con cada versión de Horizon.
pub fn tabla_campos() -> String {
    let c = CLASE_HORNO.replace('.', "/");
    format!(
        "{c}|litTime|I|{}\n{c}|cookingProgress|I|{}\n{c}|cookingTotalTime|I|{}\n{c}|itemsCooked|I|{}\n",
        offset_of!(HornoEstado, lit_time),
        offset_of!(HornoEstado, cooking_progress),
        offset_of!(HornoEstado, cooking_total_time),
        offset_of!(HornoEstado, items_cooked),
    )
}

pub const TAM_HORNO: usize = size_of::<HornoEstado>();

/// Un arreglo de hornos cuya memoria comparten Rust y Java.
///
/// Por qué un puntero crudo y no un `Vec` normal: Java va a escribir en esta
/// memoria mientras Rust lo llama. Si Rust tuviera un `&mut` vivo durante esa
/// llamada, el compilador podría asumir que nadie más cambia los datos. Con el
/// puntero crudo, cada lectura después de volver de Java lee la memoria de
/// verdad. La dirección nunca cambia mientras exista el `Mundo`.
pub struct Mundo {
    ptr: *mut HornoEstado,
    len: usize,
}

impl Mundo {
    pub fn nuevo(len: usize, f: impl Fn(usize) -> HornoEstado) -> Self {
        let caja: Box<[HornoEstado]> = (0..len).map(f).collect();
        Mundo { ptr: Box::into_raw(caja) as *mut HornoEstado, len }
    }

    pub fn len(&self) -> usize {
        self.len
    }

    /// Dirección del primer horno, para dársela a Java.
    pub fn dir_base(&self) -> i64 {
        self.ptr as i64
    }

    pub fn leer(&self, i: usize) -> HornoEstado {
        assert!(i < self.len);
        unsafe { self.ptr.add(i).read() }
    }

    /// Tick en Rust de un horno. El `&mut` solo vive dentro de esta función,
    /// nunca mientras corre código de Java.
    pub fn tick_rust(&mut self, i: usize) {
        assert!(i < self.len);
        unsafe { (*self.ptr.add(i)).tick() }
    }
}

impl Drop for Mundo {
    fn drop(&mut self) {
        unsafe { drop(Box::from_raw(std::ptr::slice_from_raw_parts_mut(self.ptr, self.len))) }
    }
}
