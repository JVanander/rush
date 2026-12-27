// Horizon pregunta si un mod se quedó con el turno de esta criatura. Las de una tanda ya lo tuvieron.
fn ya_paso(id: u32) -> ::core::ops::ControlFlow<bool> {
    if crate::game::native_hooks::base::rush_enlace::ya_paso(id) {
        return ::core::ops::ControlFlow::Break(true);
    }
    ::core::ops::ControlFlow::Continue(())
}
