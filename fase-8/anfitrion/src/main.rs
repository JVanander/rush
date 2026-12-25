//! Fase 8: el Horizon de verdad, con el turno de las vacas en Java.
//!
//! Es el juego completo. Solo registra nuestra función en el gancho que pone
//! preparar.sh y arranca Horizon como siempre, con sus mismas opciones.

mod capa;
#[path = "../../../fase-7/rust-host/src/criaturas.rs"]
#[allow(dead_code)]
mod criaturas;
#[path = "../../../fase-2/rust-host/src/jvm.rs"]
mod jvm;
#[path = "../../../fase-6/rust-host/src/zonas.rs"]
mod zonas;

/// Horizon busca esta marca para reconocer que el programa es el juego.
static MARCA: [u8; horizon_game::GAME_IDENTITY.len()] = horizon_game::GAME_IDENTITY;

fn main() {
    horizon_guest_stack::run_main(|| {
        std::hint::black_box(&MARCA);
        if std::env::var_os("RUSH_BUILD").is_some() {
            let _ = horizon_client::mobs::GANCHO_RUSH.set(capa::turno);
        }
        horizon_game::main();
    });
}
