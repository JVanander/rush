// Un aldeano al que nunca le han comprado llegó a su puesto: su primera mercancía sale del código de Minecraft, con sus mods.
fn con_los_mods(juego: &mut Game<'_>, aldeano: u32) -> ::core::ops::ControlFlow<()> {
    if !crate::game::native_hooks::base::rush_enlace::repone(juego, aldeano, false) {
        return ::core::ops::ControlFlow::Continue(());
    }
    // Quien tenga la tienda abierta ve los precios nuevos.
    juego.merchant_restocked(aldeano);
    ::core::ops::ControlFlow::Break(())
}
