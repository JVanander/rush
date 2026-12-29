// Horizon acaba de decidir dónde y cómo va el modelo de una criatura. Si un mod la dibuja girada (una araña en la
// pared), su giro se aplica desde los pies, por encima del de Horizon.
fn enderezar(base: glam::Mat4, m: &Mob) -> glam::Mat4 {
    let Some(d) = rush::enderezar(m.id) else { return base };
    let pies = base.w_axis.truncate();
    glam::Mat4::from_translation(pies) * glam::Mat4::from_cols_array(&d) * glam::Mat4::from_translation(-pies) * base
}
