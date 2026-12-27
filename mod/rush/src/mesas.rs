//! El yunque, la mesa de encantar, los orbes que se juntan y lo que lanza el jugador (`horizon.juego.Mesas`).
//!
//! En todos pasa lo mismo: Horizon avisa, Java corre ese pedazo de Minecraft con los mods, y aquí se pone lo que conteste.

use super::*;

const YUNQUE: u32 = 1;
const SACA: u32 = 2;
const ENCANTA: u32 = 4;
const ORBES: u32 = 8;
const LANZA: u32 = 16;

thread_local! {
    /// Lo que pedía cada opción de la mesa de encantar, por jugador.
    static PEDIAN: RefCell<HashMap<u128, [i32; 3]>> = RefCell::default();
}

/// Entra a Java con ese jugador ya contado, para preguntarle algo. Solo en la superficie.
pub fn con<T>(h: &mut dyn ServerHost, quien: u128, f: impl FnOnce(&Java, &dyn Host, i64) -> Result<T>) -> Option<T> {
    let nivel = h.level(SUPERFICIE)?;
    if h.player(quien)?.level(&*h)? != nivel { return None; }
    let m = mano_todo(h, nivel);
    entrar(m, true, |j, hora| {
        if !presentar(j, h_de(m), quien)? { bail!("no se encontró al jugador"); }
        f(j, &*h_de(m), hora)
    })
}
/// Lo mismo, pero lo que cambie en el jugador vuelve a Horizon.
fn mueve(h: &mut dyn ServerHost, quien: u128, f: impl FnOnce(&Java, i64, i64) -> Result<i64>) -> Option<i32> {
    let nivel = h.level(SUPERFICIE)?;
    if h.player(quien)?.level(&*h)? != nivel { return None; }
    por(h, nivel, quien, f)
}

/// `Hooks::anvil_update`: Horizon ya calculó qué sale. Si un mod cambió esa cuenta, la hace Java.
pub fn yunque(h: HostSide, e: &mut AnvilUpdateEvent<'_>) -> Flow {
    if !tambien(YUNQUE) { return Flow::Continue; }
    let leer = |h: &dyn Host, r: Vec<u8>| {
        let n = |k: usize| i32::from_be_bytes([r[k], r[k + 1], r[k + 2], r[k + 3]]);
        (n(0), n(4), if r.len() > 8 { de_bytes(&r[8..]).and_then(|c| ItemStack::from_nbt(h, &c)) } else { None })
    };
    let u = &e.update;
    let r = match h {
        HostSide::Server(h) => con(h, e.player, |j, h, hora| {
            let (a, b, nombre) = (en_java(j, h, Some(&u.left))?, en_java(j, h, u.right.as_ref())?, cadena_o_nada(j, u.name.as_deref())?);
            Ok(leer(h, j.bytes(M::Yunque, &[obj(&a), obj(&b), obj(&nombre), l(hora)])?.context("el yunque no contestó")?))
        }),
        // El precio que muestra la pantalla lo calcula quien juega, por su lado y en su propio hilo.
        HostSide::Client(h) => h.local_player().and_then(|p| {
            let (niveles, creativo) = (p.experience(&*h).map_or(0, |x| x.level), modo(p.game_mode(&*h)) == "creative");
            mirando(h, || cliente(De::Prediccion, "yunque", "([B[BLjava/lang/String;IZ)[B", |j, llamar| {
                let (a, b, nombre) = (en_java(j, h, Some(&u.left))?, en_java(j, h, u.right.as_ref())?, cadena_o_nada(j, u.name.as_deref())?);
                a_vec(j, llamar(&[obj(&a), obj(&b), obj(&nombre), i(niveles), z(creativo)])?.l()?)
            })).map(|r| leer(h, r))
        }),
    };
    let Some((niveles, materiales, sale)) = r else { return Flow::Continue };
    (e.update.xp_cost, e.update.material_cost, e.update.output) = (niveles, materiales, sale);
    Flow::Continue
}

/// `Hooks::anvil_craft_post`: se llevó lo que salió, y ya pagó.
pub fn saca(h: &mut dyn ServerHost, e: &AnvilCraftPostEvent<'_>) {
    if !tambien(SACA) || e.craft.xp_cost <= 0 { return; }
    let cosas = [e.craft.left.as_ref(), e.craft.right.as_ref(), Some(&e.craft.output)].map(|s| s.and_then(|s| s.to_nbt(&*h)).and_then(|t| a_bytes(&t)));
    if cosas[0].is_none() { return; }
    mueve(h, e.player, |j, hora, azar| {
        let [a, b, c] = [bytes(j.vm, cosas[0].as_deref())?, bytes(j.vm, cosas[1].as_deref())?, bytes(j.vm, cosas[2].as_deref())?];
        j.largo(M::SacaDelYunque, &[obj(&a), obj(&b), obj(&c), i(e.craft.xp_cost), l(hora), l(azar)])
    });
}

/// `Hooks::prepare_item_enchant`: las tres opciones que va a ver.
pub fn opciones(e: &PrepareItemEnchantEvent<'_>) { if tambien(ENCANTA) { PEDIAN.with_borrow_mut(|p| p.insert(e.player, *e.costs)); } }

/// `Hooks::enchant_item`: eligió una, y ya pagó.
pub fn encanta(h: &mut dyn ServerHost, e: &EnchantItemEvent<'_>) {
    if !tambien(ENCANTA) || !(1..=3).contains(&e.levels) { return; }
    let Some(p) = PEDIAN.with_borrow(|p| p.get(&e.player).copied()) else { return };
    let que = e.item.to_nbt(&*h).and_then(|t| a_bytes(&t));
    mueve(h, e.player, |j, hora, azar| {
        let que = bytes(j.vm, que.as_deref())?;
        j.largo(M::Encanta, &[obj(&que), i(e.levels), i(p[0]), i(p[1]), i(p[2]), l(hora), l(azar)])
    });
}

/// `Hooks::experience_orb_can_merge`.
pub fn se_juntan(h: &mut dyn ServerHost, e: &mut ExperienceOrbCanMergeEvent<'_>) {
    if !tambien(ORBES) || e.dimension != SUPERFICIE { return; }
    let Some(nivel) = h.level(SUPERFICIE) else { return };
    let r = entrar(mano_todo(h, nivel), true, |j, hora| Ok(j.llamar_(M::SeJuntan, ReturnType::Primitive(Primitive::Boolean), &[i(e.into as i32), i(e.from as i32), i(e.into_value), i(e.from_value), l(hora)])?.z()?));
    if let Some(r) = r { e.can_merge = r; }
}

/// `Hooks::experience_orb_merge`.
pub fn junta(h: &mut dyn ServerHost, e: &mut ExperienceOrbMergeEvent<'_>) -> Flow {
    if !tambien(ORBES) || e.dimension != SUPERFICIE { return Flow::Continue; }
    let Some(nivel) = h.level(SUPERFICIE) else { return Flow::Continue };
    let r = entrar(mano_todo(h, nivel), true, |j, hora| {
        let r = j.llamar_(M::Junta, ReturnType::Array, &[i(e.into as i32), i(e.into_value), i(e.into_count as i32), i(e.from as i32), i(e.from_value), i(e.from_count as i32), l(hora)])?.l()?;
        if r.is_null() { return Ok(None); }
        let mut v = [0; 2];
        jvm::entrar(j.vm)?.get_int_array_region(JIntArray::from(r), 0, &mut v)?;
        Ok(Some(v))
    });
    match r {
        // Valen distinto, y Horizon solo los sumaría como si valieran igual: mejor que sigan separados.
        None | Some(None) => if e.into_value == e.from_value { Flow::Continue } else { Flow::Cancel },
        Some(Some([valor, cuenta])) => if h.set_experience_orb(SUPERFICIE, e.into, Some(valor), Some(cuenta.max(1) as u32), None) { Flow::Continue } else { Flow::Cancel },
    }
}

/// `Hooks::item_toss`: lo lanzó, y todavía no ha entrado al mundo.
pub fn lanza(h: &mut dyn ServerHost, e: &mut ItemTossEvent) -> Flow {
    if !tambien(LANZA) { return Flow::Continue; }
    let cosa = e.item.entity();
    let Some(que) = e.item.stack(&*h) else { return Flow::Continue };
    let r = con(h, e.player, |j, h, hora| {
        let que = en_java(j, h, Some(&que))?;
        let r = j.llamar_(M::Lanza, ReturnType::Array, &[obj(&que), z(true), l(hora)])?.l()?;
        if r.is_null() { return Ok(None); }
        let mut v = [0.0; 5];
        jvm::entrar(j.vm)?.get_double_array_region(jni::objects::JDoubleArray::from(r), 0, &mut v)?;
        Ok(Some(v))
    });
    match r {
        None => Flow::Continue,
        Some(None) => Flow::Cancel,
        Some(Some([x, y, w, ..])) => { cosa.set_velocity(h, [x, y, w]); Flow::Continue }
    }
}
