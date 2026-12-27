fn antes_del_turno(
    juego: &mut Game<'_>,
    dimension: &str,
    id: u32,
    tipo: &str,
    cancelado: &mut bool,
) -> ::core::ops::ControlFlow<()> {
    if rush::tiene_momento(tipo, "repone") {
        rush_enlace::mirar_mercancia(juego, id);
    }
    if !rush::encendido() || !rush::la_mueve_java(tipo) {
        return ::core::ops::ControlFlow::Continue(());
    }
    // Primero los demás mods nativos: ellos también pueden cancelar el turno.
    juego.fire_entity_tick_pre(dimension, id, tipo, cancelado);
    if !*cancelado && rush_enlace::turno(juego, id) {
        // Ya lo hizo Java: Horizon no lo repite, y los demás mods se enteran de que terminó.
        *cancelado = true;
        juego.native_entity_tick_post(dimension, id, tipo);
    }
    ::core::ops::ControlFlow::Break(())
}
