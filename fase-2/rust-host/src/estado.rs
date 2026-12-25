//! Las entidades del lado de Rust, y la tabla que le dice a Java dónde está cada dato.

use std::mem::{offset_of, size_of};

/// Los datos de una entidad que son dueños de Rust.
///
/// `#[repr(C)]` fija el orden de los campos en memoria, para que Java pueda
/// leer "posición de la entidad + offset" y caer justo en el dato.
#[repr(C)]
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct EntidadEstado {
    pub vida: f32,
    pub hurt_time: i32,
    pub death_time: i32,
    pub tick_count: i32,
    pub fall_distance: f64,
}

/// Una línea por dato: qué clase de Java lo declara, cómo se llama y dónde vive aquí.
pub fn tabla_campos() -> String {
    const ENTITY: &str = "net/minecraft/world/entity/Entity";
    const LIVING: &str = "net/minecraft/world/entity/LivingEntity";
    [
        format!("raiz|{ENTITY}"),
        // La vida no es un campo: es un dato sincronizado con su llave.
        format!("sinc|{LIVING}|DATA_HEALTH_ID|F|{}", offset_of!(EntidadEstado, vida)),
        format!("campo|{LIVING}|hurtTime|I|{}", offset_of!(EntidadEstado, hurt_time)),
        format!("campo|{LIVING}|deathTime|I|{}", offset_of!(EntidadEstado, death_time)),
        format!("campo|{ENTITY}|tickCount|I|{}", offset_of!(EntidadEstado, tick_count)),
        format!("campo|{ENTITY}|fallDistance|D|{}", offset_of!(EntidadEstado, fall_distance)),
    ]
    .join("\n")
}

/// El bloque de memoria que comparten Rust y Java.
///
/// El primer struct es el "borrador": ahí escriben los constructores de Java
/// mientras corren. Las entidades de verdad empiezan en el segundo.
///
/// Se usa un puntero crudo porque Java escribe aquí mientras Rust lo llama; un
/// `&mut` vivo durante esa llamada sería incorrecto.
pub struct Mundo {
    ptr: *mut EntidadEstado,
    len: usize,
}

impl Mundo {
    pub fn nuevo(len: usize, f: impl Fn(usize) -> EntidadEstado) -> Self {
        let caja: Box<[EntidadEstado]> =
            std::iter::once(EntidadEstado::default()).chain((0..len).map(f)).collect();
        Mundo { ptr: Box::into_raw(caja) as *mut EntidadEstado, len }
    }

    pub fn len(&self) -> usize {
        self.len
    }

    pub fn base(&self) -> i64 {
        self.ptr as i64
    }

    pub fn bytes(&self) -> i64 {
        ((self.len + 1) * size_of::<EntidadEstado>()) as i64
    }

    /// Posición en bytes de la entidad `i` dentro del bloque.
    pub fn posicion(&self, i: usize) -> i64 {
        ((i + 1) * size_of::<EntidadEstado>()) as i64
    }

    pub fn leer(&self, i: usize) -> EntidadEstado {
        assert!(i < self.len);
        unsafe { self.ptr.add(i + 1).read() }
    }

    pub fn poner_vida(&mut self, i: usize, vida: f32) {
        assert!(i < self.len);
        unsafe { (*self.ptr.add(i + 1)).vida = vida }
    }
}

impl Drop for Mundo {
    fn drop(&mut self) {
        unsafe { drop(Box::from_raw(std::ptr::slice_from_raw_parts_mut(self.ptr, self.len + 1))) }
    }
}
