//! Las criaturas de Rust, dónde buscarlas y cómo se prestan.

use std::collections::BTreeMap;
use std::mem::{offset_of, size_of};

pub type V3 = [f64; 3];

/// Como en la fase 5, guardada a la manera de Rust. Ahora también tiene posición y velocidad.
#[derive(Clone)]
#[allow(dead_code)]
pub struct Criatura {
    pub nombre: Option<String>,
    pub vida: f32,
    pub velocidad: V3,
    pub hurt_time: i32,
    pub otros: [f64; 100],
    pub death_time: i32,
    pub id: u32,
    pub edad: u32,
    pub posicion: V3,
    pub en_suelo: bool,
    pub caida: f64,
    pub caja: [f64; 6],
    /// Dónde la vio Java por última vez. Si no coincide, Rust la movió y hay que avisarle.
    pub vista: V3,
}

/// Lo que se presta de cada una. Java lee y escribe esto directamente.
#[repr(C)]
#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Prestada {
    pub vida: f32,
    pub hurt_time: i32,
    pub death_time: i32,
    pub tick_count: i32,
    pub caida: f64,
    pub en_suelo: i32,
    /// 1 si Rust la movió: Java debe llevarla a `destino` antes de usarla.
    pub mudada: i32,
    pub posicion: V3,
    pub velocidad: V3,
    pub caja: [f64; 6],
    pub destino: V3,
}

pub const TAMANO: usize = size_of::<Prestada>();
pub const MUDADA: usize = offset_of!(Prestada, mudada);
pub const DESTINO: usize = offset_of!(Prestada, destino);

pub fn tabla_campos() -> String {
    const E: &str = "net/minecraft/world/entity/Entity";
    const L: &str = "net/minecraft/world/entity/LivingEntity";
    const V: &str = "Lnet/minecraft/world/phys/Vec3;";
    let c = |clase: &str, n: &str, t: &str, o: usize| format!("campo|{clase}|{n}|{t}|{o}");
    [
        format!("raiz|{E}"),
        format!("sinc|{L}|DATA_HEALTH_ID|F|{}", offset_of!(Prestada, vida)),
        c(L, "hurtTime", "I", offset_of!(Prestada, hurt_time)),
        c(L, "deathTime", "I", offset_of!(Prestada, death_time)),
        c(E, "tickCount", "I", offset_of!(Prestada, tick_count)),
        c(E, "fallDistance", "D", offset_of!(Prestada, caida)),
        c(E, "onGround", "Z", offset_of!(Prestada, en_suelo)),
        c(E, "position", V, offset_of!(Prestada, posicion)),
        c(E, "deltaMovement", V, offset_of!(Prestada, velocidad)),
        c(E, "bb", "Lnet/minecraft/world/phys/AABB;", offset_of!(Prestada, caja)),
    ]
    .join("\n")
}

/// El tamaño de un zombi.
const ANCHO: f32 = 0.6;
const ALTO: f32 = 1.95;

pub fn caja_en(p: V3) -> [f64; 6] {
    let r = (ANCHO / 2.0) as f64;
    [p[0] - r, p[1], p[2] - r, p[0] + r, p[1] + ALTO as f64, p[2] + r]
}

impl Criatura {
    pub fn nueva(id: u32, vida: f32, p: V3) -> Self {
        Criatura {
            nombre: None, vida, velocidad: [0.0; 3], hurt_time: 0, otros: [0.0; 100], death_time: 0, id, edad: 0,
            posicion: p, en_suelo: false, caida: 0.0, caja: caja_en(p), vista: [0.0; 3],
        }
    }

    pub fn mudar(&mut self, p: V3) { self.posicion = p; self.caja = caja_en(p); }

    pub fn prestar(&self) -> Prestada {
        Prestada {
            vida: self.vida, hurt_time: self.hurt_time, death_time: self.death_time, tick_count: self.edad as i32, caida: self.caida,
            en_suelo: self.en_suelo as i32, mudada: (self.vista != self.posicion) as i32,
            posicion: self.vista, velocidad: self.velocidad, caja: self.caja, destino: self.posicion,
        }
    }

    pub fn recoger(&mut self, p: &Prestada) {
        assert!(p.mudada == 0, "Java no recibió la criatura {}", self.id);
        self.vida = p.vida;
        self.hurt_time = p.hurt_time;
        self.death_time = p.death_time;
        self.edad = p.tick_count as u32;
        self.caida = p.caida;
        self.en_suelo = p.en_suelo != 0;
        self.posicion = p.posicion;
        self.vista = p.posicion;
        self.velocidad = p.velocidad;
        self.caja = p.caja;
    }
}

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
