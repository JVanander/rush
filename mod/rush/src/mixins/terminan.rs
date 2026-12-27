// Todas las criaturas de este mundo ya tuvieron su turno: lo anotado de las tandas deja de valer.
fn terminaron() {
    crate::game::native_hooks::base::rush_enlace::termina_la_pasada();
}
