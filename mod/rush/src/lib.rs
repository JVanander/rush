//! rush como mod nativo de Horizon: las vacas ejecutan el código de Minecraft, con mods de Java.

mod capa;
// Estos tres vienen de fases anteriores. build.sh los copia aquí antes de compilar.
#[allow(dead_code)]
mod criaturas;
mod jvm;
mod zonas;

pub use capa::{Golpe, Hecho, Herida, Jugador, Mundo, Otra, Sonido, Turno, cronometro, encendido, solo_medir, turno};
pub use criaturas::{Prestada, V3};

#[derive(Default)]
struct Mod;

#[mod_api::horizon_mod]
impl mod_api::Hooks for Mod {
    /// Horizon llama a esto mientras carga, mucho antes de abrir un mundo.
    fn register(&self, r: &mut dyn mod_api::Registrar, _: &mod_api::RegistrationContext) {
        // Un aviso justo antes de cada vaca, en el orden de Minecraft. Juntos salen más baratos, pero van antes que las demás criaturas.
        if std::env::var_os("RUSH_JUNTAS").is_none() { r.entity_tick_each("minecraft:cow"); }
        capa::arrancar();
    }

    /// Pide los avisos. Quien responde es src/mixins/turno.rs.
    fn entity_tick_listened(&self, _: &mut dyn mod_api::ServerHost, e: &mut mod_api::EntityTickListenedEvent) {
        e.listened |= capa::encendido();
    }
}
