// Horizon acaba de crear el mapa que va a recibir el jugador, y todavía no se lo da.
fn con_los_mods(juego: &mut Game<'_>, nuevo: ItemStack) -> ItemStack {
    rush_mapas::estrenar(juego, nuevo)
}
