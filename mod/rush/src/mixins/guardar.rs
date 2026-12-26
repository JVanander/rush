// Shift + clic desde la mochila en el menú de un mod: el código del mod dice a qué casilla va.
// Va aquí y no en `menu_quick_move` porque ahí no se puede decir "no sobró nada".
fn al_guardar(
    juego: &mut super::Game<'_>,
    pos: [i32; 3],
    entidad: &mut horizon_client::containers::ModBlockEntity,
    casillas: usize,
    slot: usize,
    pila: &mut horizon_client::items::ItemStack,
    hecho: &mut bool,
) -> ::core::ops::ControlFlow<()> {
    let seguir = ::core::ops::ControlFlow::Continue(());
    if slot < casillas || *hecho {
        return seguir;
    }
    let mut items = entidad.items.clone();
    items.resize(items.len().max(casillas), None);
    let bloque = juego.res.facts().get(juego.world.block(pos[0], pos[1], pos[2])).name.to_string();
    let dentro: Vec<_> = items.iter().map(|s| s.as_ref().map(|s| (&*s.item, s.count))).collect();
    let Some((quedan, sobra)) = rush::guardar(&bloque, &dentro, (&pila.item, pila.count)) else {
        return seguir;
    };
    // Java solo sabe el nombre y la cantidad: dos objetos con encantamientos distintos no se juntan.
    let distinto = |s: &horizon_client::items::ItemStack| s.damage != pila.damage || !s.same_extra(pila);
    if items.iter().zip(&quedan).any(|(s, n)| s.as_ref().is_some_and(|s| s.count != *n && distinto(s))) {
        return seguir;
    }
    for (s, n) in items.iter_mut().zip(quedan) {
        match s {
            Some(s) => s.count = n,
            None if n > 0 => *s = Some(horizon_client::items::ItemStack { count: n, ..pila.clone() }),
            None => {}
        }
    }
    entidad.items = items;
    pila.count = sobra;
    *hecho = true;
    ::core::ops::ControlFlow::Break(())
}
