// El cliente está por mover a quien juega. Si un mod lo tiene tirado o agachado, que mida lo que mide así.
fn postura(juego: &mut Game<'_>) {
    use horizon_client::pose::Pose;
    let Some(p) = juego.player.as_mut() else { return };
    let quiere = match rush::postura() { 1 => Some(Pose::Standing), 2 => Some(Pose::Crouching), 3 => Some(Pose::Swimming), _ => None };
    match quiere {
        Some(q) if !p.held_pose || p.pose != q => { let _ = p.set_held_pose(q, true); }
        None if p.held_pose => p.held_pose = false,
        _ => {}
    }
}
