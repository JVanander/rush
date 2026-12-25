//! Prestar y recoger: copiar entre los datos de Rust y el mostrador.

use crate::estado::EntidadEstado;
use crate::horizonte::{Cofre, Criatura, Detalles, Pila};
use crate::mostrador::{Casilla, Mostrador};
use crate::Java;
use anyhow::Result;
use std::collections::HashMap;
use std::sync::Arc;

// ---- Criaturas ----

/// Qué lugar del mostrador usa cada criatura. Se busca por su id porque la
/// criatura cambia de sitio en memoria, pero su objeto de Java no.
#[derive(Default)]
pub struct Lugares {
    de: HashMap<u32, u32>,
    libres: Vec<u32>,
    siguiente: u32,
}

impl Lugares {
    pub fn asignar(&mut self, id: u32) -> usize {
        let l = self.libres.pop().unwrap_or_else(|| { self.siguiente += 1; self.siguiente - 1 });
        assert!(self.de.insert(id, l).is_none());
        l as usize
    }
    pub fn soltar(&mut self, id: u32) -> usize {
        let l = self.de.remove(&id).expect("esa criatura no tenía lugar");
        self.libres.push(l);
        l as usize
    }
    pub fn de(&self, id: u32) -> usize { self.de[&id] as usize }
}

pub fn prestar_criaturas(criaturas: &[Criatura], l: &Lugares, m: &mut Mostrador) {
    for (i, c) in criaturas.iter().enumerate() {
        let lugar = l.de(c.id);
        m.poner_criatura(lugar, estado(c));
        m.poner_en_lista(i, lugar as i32);
    }
}

pub fn estado(c: &Criatura) -> EntidadEstado {
    EntidadEstado { vida: c.vida, hurt_time: c.hurt_time, death_time: c.death_time, tick_count: c.edad as i32, fall_distance: c.caida }
}

pub fn recoger_criaturas(criaturas: &mut [Criatura], l: &Lugares, m: &Mostrador) {
    for c in criaturas {
        let e = m.criatura(l.de(c.id));
        c.vida = e.vida;
        c.hurt_time = e.hurt_time;
        c.death_time = e.death_time;
        c.edad = e.tick_count as u32;
        c.caida = e.fall_distance;
    }
}

// ---- Inventarios ----

/// Los ítems: Horizon usa su nombre y Java un número.
pub struct Nombres {
    pub por_numero: Vec<Arc<str>>,
    numero: HashMap<Arc<str>, i32>,
}

impl Nombres {
    pub fn nuevos(lineas: &str) -> Self {
        let por_numero: Vec<Arc<str>> = lineas.lines().map(Arc::from).collect();
        let numero = por_numero.iter().enumerate().map(|(i, n)| (n.clone(), i as i32)).collect();
        Nombres { por_numero, numero }
    }
    pub fn numero(&self, item: &str) -> i32 { self.numero[item] }
}

/// Un inventario que se presta. Recuerda lo último en lo que Rust y Java estaban
/// de acuerdo, para tocar solo lo que cambió.
pub struct Prestamo {
    desde: usize,
    copia: Cofre,
    casillas: Vec<Casilla>,
}

impl Prestamo {
    pub fn nuevo(desde: usize, n: usize) -> Self {
        Prestamo { desde, copia: vec![None; n], casillas: vec![Casilla::default(); n] }
    }

    pub fn prestar(&mut self, cofre: &Cofre, m: &mut Mostrador, j: &mut Java) -> Result<()> {
        assert_eq!(cofre.len(), self.copia.len());
        for (i, ahora) in cofre.iter().enumerate() {
            let misma_clase = match (ahora, &self.copia[i]) {
                (None, None) => continue,
                (Some(a), Some(b)) => a.misma_clase(b),
                _ => false,
            };
            if misma_clase && ahora.as_ref().unwrap().cantidad == self.copia[i].as_ref().unwrap().cantidad {
                continue;
            }
            let mut c = m.casilla(self.desde + i);
            if misma_clase && c.repetida == 0 {
                c.cantidad = ahora.as_ref().unwrap().cantidad as i32; // sigue siendo la misma pila para Java
            } else {
                j.liberar_ficha(c.ficha)?;
                c = Casilla { version: c.version.wrapping_add(1), ..Default::default() };
                if let Some(p) = ahora {
                    c.objeto = j.nombres.numero(&p.item);
                    c.cantidad = p.cantidad as i32;
                    c.ficha = j.crear_ficha(c.objeto, p)?;
                }
            }
            m.poner_casilla(self.desde + i, c);
            self.casillas[i] = c;
            self.copia[i] = ahora.clone();
        }
        Ok(())
    }

    /// Java ya debe haber llamado a InventarioRust.sincronizar().
    pub fn recoger(&mut self, cofre: &mut Cofre, m: &Mostrador, j: &mut Java) -> Result<()> {
        for (i, sitio) in cofre.iter_mut().enumerate() {
            let (c, antes) = (m.casilla(self.desde + i), self.casillas[i]);
            if c == antes {
                continue;
            }
            self.casillas[i] = c;
            let igual = c.objeto == antes.objeto && c.ficha == antes.ficha;
            *sitio = match sitio.take() {
                _ if c.objeto == 0 || c.cantidad <= 0 => None,
                Some(p) if igual => Some(Pila { cantidad: c.cantidad as u32, ..p }),
                _ => {
                    let (dano, detalles) = j.leer_ficha(c.ficha)?;
                    Some(Pila { item: j.nombres.por_numero[c.objeto as usize].clone(), cantidad: c.cantidad as u32, dano, detalles })
                }
            };
            self.copia[i] = sitio.clone();
        }
        Ok(())
    }
}

/// El "daño texto" que manda Detalles.java.
pub fn leer_detalles(t: &str) -> (u32, Option<Arc<Detalles>>) {
    let (dano, texto) = t.split_once(' ').expect("daño y texto");
    (dano.parse().expect("daño"), (!texto.is_empty()).then(|| Arc::new(Detalles(texto.into()))))
}
