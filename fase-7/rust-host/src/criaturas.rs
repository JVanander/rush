//! Las criaturas de Rust: animales, monstruos, flechas, objetos en el suelo...

use std::mem::{offset_of, size_of};

pub type V3 = [f64; 3];

/// Guardada a la manera de Rust. Java solo ve lo que se presta de ella.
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
    /// Qué es: un zombi, una vaca, una flecha. Es el número que le da Minecraft.
    pub tipo: u32,
    pub edad: u32,
    /// Negativo si es una cría: los ticks que le faltan para crecer.
    pub crecer: i32,
    /// Ticks que le quedan ardiendo.
    pub fuego: i32,
    /// Hacia dónde gira y mira: cuerpo (horizontal y vertical), cabeza y torso.
    pub giros: [f32; 4],
    pub posicion: V3,
    pub en_suelo: bool,
    pub caida: f64,
    pub caja: [f64; 6],
    /// Dónde la vio Java por última vez. Si no coincide, Rust la movió y hay que avisarle.
    pub vista: V3,
    /// Java la quitó del mundo en este tick.
    pub ida: bool,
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
    pub fuego: i32,
    pub crecer: i32,
    pub giros: [f32; 4],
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
    let giro = |i: usize| offset_of!(Prestada, giros) + 4 * i;
    [
        format!("raiz|{E}"),
        "cuna".into(),
        format!("sinc|{L}|DATA_HEALTH_ID|F|{}", offset_of!(Prestada, vida)),
        c(L, "hurtTime", "I", offset_of!(Prestada, hurt_time)),
        c(L, "deathTime", "I", offset_of!(Prestada, death_time)),
        c(E, "tickCount", "I", offset_of!(Prestada, tick_count)),
        c(E, "fallDistance", "D", offset_of!(Prestada, caida)),
        c(E, "onGround", "Z", offset_of!(Prestada, en_suelo)),
        c(E, "remainingFireTicks", "I", offset_of!(Prestada, fuego)),
        c("net/minecraft/world/entity/AgeableMob", "age", "I", offset_of!(Prestada, crecer)),
        c(E, "yRot", "F", giro(0)),
        c(E, "xRot", "F", giro(1)),
        c(L, "yHeadRot", "F", giro(2)),
        c(L, "yBodyRot", "F", giro(3)),
        c(E, "position", V, offset_of!(Prestada, posicion)),
        c(E, "deltaMovement", V, offset_of!(Prestada, velocidad)),
        c(E, "bb", "Lnet/minecraft/world/phys/AABB;", offset_of!(Prestada, caja)),
    ]
    .join("\n")
}

impl Criatura {
    /// Una que acaba de crear Java.
    pub fn nacida(id: u32, tipo: u32, p: &Prestada) -> Self {
        let mut c = Criatura {
            nombre: None, vida: 0.0, velocidad: [0.0; 3], hurt_time: 0, otros: [0.0; 100], death_time: 0, id, tipo, edad: 0, crecer: 0, fuego: 0,
            giros: [0.0; 4], posicion: [0.0; 3], en_suelo: false, caida: 0.0, caja: [0.0; 6], vista: [0.0; 3], ida: false,
        };
        c.recoger(p);
        c
    }

    pub fn prestar(&self) -> Prestada {
        Prestada {
            vida: self.vida, hurt_time: self.hurt_time, death_time: self.death_time, tick_count: self.edad as i32, caida: self.caida,
            en_suelo: self.en_suelo as i32, mudada: (self.vista != self.posicion) as i32, fuego: self.fuego, crecer: self.crecer, giros: self.giros,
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
        self.fuego = p.fuego;
        self.crecer = p.crecer;
        self.giros = p.giros;
        self.posicion = p.posicion;
        self.vista = p.posicion;
        self.velocidad = p.velocidad;
        self.caja = p.caja;
    }
}
