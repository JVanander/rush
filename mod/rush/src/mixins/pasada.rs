// Horizon va a empezar los turnos de todas las criaturas de un mundo.
fn va_a_empezar(juego: &mut Game<'_>) {
    // Una nube de poción actúa en medio de los turnos, así que con una no se pueden juntar.
    let nubes = !juego.potions.cloud_doses.due.is_empty();
    crate::game::native_hooks::base::rush_enlace::empieza_la_pasada(juego.mobs.iter().map(|m| m.id).max(), nubes);
    crate::game::native_hooks::base::rush_enlace::puertas(juego);
}
