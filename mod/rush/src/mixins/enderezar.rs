// Horizon va a dibujar un cuadro. Las criaturas que un mod dibuja giradas (una araña en la pared) llevan ese giro en su modelo.
fn enderezar(juego: &mut Game<'_>, parte: f32) {
    crate::game::native_hooks::base::rush_enlace::enderezar(juego, parte);
}
