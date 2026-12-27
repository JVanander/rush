// Horizon acaba de renovar la mercancía de un aldeano. Si un mod cambió esa parte, se deshace y la renueva Java.
fn otra_vez(juego: &mut Game<'_>, aldeano: u32) -> ::core::ops::ControlFlow<()> {
    crate::game::native_hooks::base::rush_enlace::repone(juego, aldeano, true);
    ::core::ops::ControlFlow::Continue(())
}
