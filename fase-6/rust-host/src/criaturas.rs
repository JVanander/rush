//! Las criaturas de Rust, dónde buscarlas y cómo se prestan.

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
