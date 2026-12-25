//! Dónde buscar a las criaturas.

use std::collections::BTreeMap;

type V3 = [f64; 3];

/// Qué criaturas hay en cada zona de 16x16x16, para no revisarlas todas. Cada una
/// se anota por su lugar en el mostrador, que no cambia mientras existe.
///
/// Responde en el mismo orden que Minecraft, porque el orden en que se empujan
/// las criaturas cambia el resultado: por zona, y dentro de la zona por llegada.
#[derive(Default)]
pub struct Zonas {
    por_zona: BTreeMap<i64, Vec<u32>>,
    de: Vec<Option<i64>>, // lugar -> su zona
}

fn zona(v: f64) -> i64 { (v.floor() as i64) >> 4 }

/// Las tres coordenadas en un solo número, ordenadas igual que en Minecraft.
fn clave(x: i64, y: i64, z: i64) -> i64 { (x & 0x3F_FFFF) << 42 | (z & 0x3F_FFFF) << 20 | (y & 0xF_FFFF) }
fn de_clave(k: i64) -> (i64, i64) { (k << 44 >> 44, k << 22 >> 42) } // y, z

impl Zonas {
    /// La criatura está en `p`. Si no cambió de zona no pasa nada.
    pub fn ubicar(&mut self, lugar: u32, p: V3) {
        let k = clave(zona(p[0]), zona(p[1]), zona(p[2]));
        if self.de.len() <= lugar as usize { self.de.resize(lugar as usize + 1, None); }
        if self.de[lugar as usize] == Some(k) { return; }
        self.quitar(lugar);
        self.de[lugar as usize] = Some(k);
        self.por_zona.entry(k).or_default().push(lugar);
    }

    pub fn quitar(&mut self, lugar: u32) {
        let Some(k) = self.de[lugar as usize].take() else { return };
        let v = self.por_zona.get_mut(&k).unwrap();
        v.retain(|&x| x != lugar);
        if v.is_empty() { self.por_zona.remove(&k); }
    }

    /// Las que podrían tocar esa caja. Los márgenes son los de Minecraft.
    pub fn cerca(&self, c: [f64; 6], mut ver: impl FnMut(u32)) {
        if c[0] == f64::NEG_INFINITY {
            self.por_zona.values().flatten().for_each(|&l| ver(l));
            return;
        }
        let (y0, y1, z0, z1) = (zona(c[1] - 4.0), zona(c[4]), zona(c[2] - 2.0), zona(c[5] + 2.0));
        for x in zona(c[0] - 2.0)..=zona(c[3] + 2.0) {
            for (&k, lugares) in self.por_zona.range(clave(x, 0, 0)..=clave(x, -1, -1)) {
                let (y, z) = de_clave(k);
                if (y0..=y1).contains(&y) && (z0..=z1).contains(&z) { lugares.iter().for_each(|&l| ver(l)); }
            }
        }
    }
}

pub fn se_tocan(a: &[f64; 6], b: &[f64; 6]) -> bool {
    a[0] < b[3] && a[3] > b[0] && a[1] < b[4] && a[4] > b[1] && a[2] < b[5] && a[5] > b[2]
}
