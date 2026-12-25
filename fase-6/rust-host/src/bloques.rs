//! Los bloques, guardados al estilo de Horizon: secciones de 16x16x16 con una
//! paleta, y números de bloque propios. No es código de Horizon.

use std::collections::HashMap;
use std::hash::{BuildHasherDefault, Hasher};

/// Una mezcla rápida para claves de coordenadas: la de Rust es más lenta de lo que hace falta.
#[derive(Default)]
pub struct Mezcla(u64);
impl Hasher for Mezcla {
    fn finish(&self) -> u64 { self.0 ^ (self.0 >> 32) }
    fn write(&mut self, b: &[u8]) { for &x in b { self.write_i32(x as i32) } }
    fn write_i32(&mut self, v: i32) { self.0 = (self.0.rotate_left(21) ^ v as u32 as u64).wrapping_mul(0x9E37_79B9_7F4A_7C15) }
}
type Mapa<K, V> = HashMap<K, V, BuildHasherDefault<Mezcla>>;

struct Seccion {
    paleta: Vec<u32>,
    datos: Box<[u16; 4096]>,
}

pub struct Bloques {
    secciones: Mapa<(i32, i32, i32), Seccion>,
    pub aire: u32,
    /// Los cambios que pidió Java en este tick. Horizon presta su mundo solo para
    /// leer mientras una criatura se actualiza, así que se anotan y se aplican al final.
    anotados: Mapa<(i32, i32, i32), u32>,
}

fn indice(x: i32, y: i32, z: i32) -> usize { ((y & 15) << 8 | (z & 15) << 4 | (x & 15)) as usize }

impl Bloques {
    pub fn nuevos(aire: u32) -> Self { Bloques { secciones: Mapa::default(), aire, anotados: Mapa::default() } }

    fn guardado(&self, x: i32, y: i32, z: i32) -> u32 {
        match self.secciones.get(&(x >> 4, y >> 4, z >> 4)) {
            Some(s) => s.paleta[s.datos[indice(x, y, z)] as usize],
            None => self.aire,
        }
    }

    /// Lo que hay ahora, contando lo que un mod acaba de cambiar.
    pub fn leer(&self, x: i32, y: i32, z: i32) -> u32 {
        if !self.anotados.is_empty() {
            if let Some(&b) = self.anotados.get(&(x, y, z)) { return b; }
        }
        self.guardado(x, y, z)
    }

    /// Rust cambia un bloque por su cuenta, fuera del tick.
    pub fn poner(&mut self, x: i32, y: i32, z: i32, b: u32) {
        let aire = self.aire;
        let s = self.secciones.entry((x >> 4, y >> 4, z >> 4)).or_insert_with(|| Seccion { paleta: vec![aire], datos: Box::new([0; 4096]) });
        let p = s.paleta.iter().position(|&q| q == b).unwrap_or_else(|| { s.paleta.push(b); s.paleta.len() - 1 });
        s.datos[indice(x, y, z)] = p as u16;
    }

    /// Java cambia un bloque a mitad del tick. Devuelve el que había.
    pub fn anotar(&mut self, x: i32, y: i32, z: i32, b: u32) -> u32 {
        let antes = self.leer(x, y, z);
        self.anotados.insert((x, y, z), b);
        antes
    }

    /// Al terminar el tick. Devuelve qué posiciones cambiaron de verdad.
    pub fn aplicar(&mut self) -> Vec<(i32, i32, i32)> {
        let anotados = std::mem::take(&mut self.anotados);
        let mut v = Vec::new();
        for (p, b) in anotados {
            if self.guardado(p.0, p.1, p.2) != b { self.poner(p.0, p.1, p.2, b); v.push(p); }
        }
        v
    }
}
