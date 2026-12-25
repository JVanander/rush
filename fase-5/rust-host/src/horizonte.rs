//! Datos guardados al estilo de Horizon, para probar el préstamo.
//!
//! No es código de Horizon: son estructuras nuestras con las mismas dificultades.
//! Rust ordena los campos como quiere, las criaturas se mueven en memoria y los
//! ítems se identifican por texto.

use std::sync::Arc;

/// Una criatura. Horizon guarda más de cien datos en la suya; el relleno hace que
/// esta también sea grande, porque recorrer cosas grandes es más lento.
#[derive(Clone)]
#[allow(dead_code)] // varios campos solo están para que sea grande y desordenada, como la de Horizon
pub struct Criatura {
    pub nombre: Option<String>,
    pub vida: f32,
    pub velocidad: [f64; 3],
    pub hurt_time: i32,
    pub otros: [f64; 100],
    pub death_time: i32,
    pub id: u32,
    pub edad: u32, // Horizon la guarda sin signo; Java la quiere con signo
    pub caida: f64,
    pub relleno: [u64; 60],
}

impl Criatura {
    pub fn nueva(id: u32, vida: f32) -> Self {
        Criatura {
            nombre: None, vida, velocidad: [0.0; 3], hurt_time: 0, otros: [id as f64; 100],
            death_time: 0, id, edad: 0, caida: 0.0, relleno: [0; 60],
        }
    }
}

/// Lo que no es daño ni cantidad: nombre, encantamientos... Lo comparten las copias.
#[derive(Debug, PartialEq)]
pub struct Detalles(pub String);

#[derive(Clone, Debug)]
pub struct Pila {
    pub item: Arc<str>,
    pub cantidad: u32,
    pub dano: u32,
    pub detalles: Option<Arc<Detalles>>,
}

impl Pila {
    pub fn nueva(item: &str, cantidad: u32) -> Self {
        Pila { item: item.into(), cantidad, dano: 0, detalles: None }
    }

    /// El mismo ítem con los mismos detalles, sin mirar la cantidad.
    pub fn misma_clase(&self, otra: &Pila) -> bool {
        self.dano == otra.dano
            && (Arc::ptr_eq(&self.item, &otra.item) || self.item == otra.item)
            && match (&self.detalles, &otra.detalles) {
                (None, None) => true,
                (Some(a), Some(b)) => Arc::ptr_eq(a, b) || a == b,
                _ => false,
            }
    }
}

pub type Cofre = Vec<Option<Pila>>;
