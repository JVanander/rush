// Un jugador tiene un mapa en la mano, y Horizon va a pintar lo que hay alrededor.
fn con_java(juego: &mut Game<'_>, mapa: i32) -> ::core::ops::ControlFlow<()> {
    if rush_mapas::pintar(juego, mapa) { ::core::ops::ControlFlow::Break(()) } else { ::core::ops::ControlFlow::Continue(()) }
}
