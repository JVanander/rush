//! Lo que los mods cambian de cómo se usan las puertas; ver Puertas.java. Lo preguntan los dos cerebros de Horizon.

use super::tambien;

/// ¿Se apunta para cerrar la puerta del paso siguiente aunque ya estuviera abierta?
pub fn apunta_siempre() -> bool { tambien(32) }
/// ¿Se decide al revés si la criatura sigue en el mismo punto del camino?
pub fn al_reves() -> bool { tambien(64) }
