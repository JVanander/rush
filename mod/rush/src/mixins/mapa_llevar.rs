// En cada tic, Horizon ubica las marcas de los mapas que lleva un jugador.
fn con_java(juego: &mut Game<'_>) -> ::core::ops::ControlFlow<()> {
    if rush_mapas::llevar(juego) { ::core::ops::ControlFlow::Break(()) } else { ::core::ops::ControlFlow::Continue(()) }
}
