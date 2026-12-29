//! Los golpes y las muertes, con lo que los mods les cambian (`horizon.juego.Golpes`).
//!
//! Horizon avisa en cada momento de un golpe y espera la respuesta. A mitad del golpe solo presta la
//! criatura herida y a quien la hirió: su vida, su armadura, dónde está. Con eso Java arma una copia y
//! corre el pedazo de Minecraft que cambió algún mod. Lo que un mod hace *después* de un golpe suele
//! tocar a otros, así que espera al final del tic, cuando Horizon ya deja hacer de todo.

use super::*;
use mod_api::world::*;

const LLEGA: u32 = 1 << 20;
const DUELE: u32 = 1 << 21;
const EMPUJA: u32 = 1 << 22;
const HERIDO: u32 = 1 << 23;
const SUELTA: u32 = 1 << 24;
const EXPERIENCIA: u32 = 1 << 25;
const MUERE_UN_JUGADOR: u32 = 1 << 26;

/// Cómo se llama cada clase de criatura. A mitad de un golpe ya no se puede preguntar.
static CLASES: OnceLock<HashMap<EntityTypeKey, String>> = OnceLock::new();
pub fn aprender_clases(h: &dyn ServerHost) { CLASES.get_or_init(|| h.entity_type_keys().into_iter().map(|k| (k, k.id(h).to_string())).collect()); }

/// Uno de los dos, como lo entiende Golpes.copia.
fn describir(v: &LivingView<'_>, clase: &str, p: [f64; 3]) -> String {
    let a = |cual| v.attribute_value(cual).unwrap_or(0.0) as f32;
    format!("{},{clase},{},{},{},{},{},{},{},{}", v.id(), p[0], p[1], p[2], v.health().unwrap_or(20.0), v.max_health().unwrap_or(20.0), v.absorption().unwrap_or(0.0), a("minecraft:armor"), a("minecraft:armor_toughness"))
}

/// El último golpe que llegó: a quién, dónde estaba y cómo se describió. Al empujarla, Horizon ya solo dice su número.
struct Ultimo { id: i32, p: [f64; 3], q: String, t: String }
static ULTIMO: Mutex<Option<Ultimo>> = Mutex::new(None);

/// Los dos, y con qué fue. `None` si no se sabe quién es el herido.
fn quienes(h: &dyn LevelRandomHost, id: i32, clase: &str, s: &HurtSource<'_>, donde: Option<[f64; 3]>) -> Option<(String, String)> {
    let mut ultimo = ULTIMO.lock().unwrap();
    let antes = ultimo.as_ref().filter(|u| u.id == id);
    if h.hit().is_none_or(|x| x.victim().is_none()) { return antes.map(|u| (u.q.clone(), u.t.clone())); }
    let hit = h.hit()?;
    let v = hit.victim()?;
    let p = donde.or(antes.map(|u| u.p)).or_else(|| h.hit_entity().map(|e| e.position)).or(s.position).unwrap_or_default();
    let mut q = describir(&v, clase, p) + "|";
    // Si se hirió solo, no hay nadie más.
    if let Some(c) = hit.causing().filter(|c| c.id() != v.id()) && let Some(clase) = c.kind().and_then(|k| CLASES.get()?.get(&k)) { q += &describir(&c, clase, s.position.unwrap_or(p)); }
    let t = format!("{},{}", s.damage_type, s.direct);
    *ultimo = Some(Ultimo { id, p, q: q.clone(), t: t.clone() });
    Some((q, t))
}

/// Java solo tiene la superficie. Aquí no se puede preguntar en qué dimensión pasa esto, pero sí hasta dónde llega: el Nether y el End empiezan en 0.
fn aqui_arriba(h: &dyn LevelRandomHost) -> bool { (h.min_y(), h.height()) == (-64, 384) }

/// Le pregunta a Java a mitad del golpe.
fn preguntar<T>(h: &mut dyn LevelRandomHost, id: i32, clase: &str, s: &HurtSource<'_>, donde: Option<[f64; 3]>, f: impl FnOnce(&Java, jvalue, jvalue, i64) -> Result<T>) -> Option<T> {
    if !aqui_arriba(h) { return None; }
    let (q, t) = quienes(h, id, clase, s, donde)?;
    entrar(mano_azar(h), false, |j, hora| { let (q, t) = (cadena(j, &q)?, cadena(j, &t)?); f(j, obj(&q), obj(&t), hora) })
}

/// `Hooks::living_incoming_damage`: antes del escudo, la armadura y todo lo demás.
pub fn llega(h: &mut dyn LevelRandomHost, e: &mut LivingIncomingDamageEvent<'_>) -> Flow {
    if sin_golpe(e) == Flow::Cancel { return Flow::Cancel; }
    if !escuchan(LLEGA) {
        if escuchan(DUELE) || escuchan(EMPUJA) { quienes(h, e.entity, e.kind, e.source, Some(e.victim.position)); }
        return Flow::Continue;
    }
    let iba = e.container.new_damage();
    match preguntar(h, e.entity, e.kind, e.source, Some(e.victim.position), |j, q, t, hora| Ok(j.llamar(M::Llega, Primitive::Float, &[q, t, f(iba), l(hora)])?.f()?)) {
        Some(n) if n < 0.0 => Flow::Cancel,
        Some(n) => { if n != iba { e.container.set_new_damage(n); } Flow::Continue }
        None => Flow::Continue,
    }
}

/// `Hooks::living_damage_pre`: después de la armadura y la magia, antes de los corazones dorados.
pub fn duele(h: &mut dyn LevelRandomHost, e: &mut LivingDamagePreEvent<'_>) {
    if !escuchan(DUELE) { return; }
    let c = &*e.container;
    let queda = c.new_damage();
    // Lo que una bruja resiste por ser bruja lo vuelve a restar Minecraft, así que se le suma.
    let magia = queda + c.reduction(Reduction::InnateResistance);
    let armadura = magia + c.reduction(Reduction::Enchantments) + c.reduction(Reduction::MobEffects);
    let iba = armadura + c.reduction(Reduction::Armor);
    let r = preguntar(h, e.entity, e.kind, e.source, None, |j, q, t, hora| Ok(j.llamar(M::Duele, Primitive::Float, &[q, t, f(iba), f(armadura), f(magia), l(hora)])?.f()?));
    if let Some(n) = r && (n - queda).abs() > 1e-4 { e.container.set_new_damage(n); }
}

/// `Hooks::living_knockback`, antes de que la criatura resista el empujón.
pub fn empuja(h: &mut dyn LevelRandomHost, e: &mut LivingKnockbackEvent<'_>) -> Flow {
    if !escuchan(EMPUJA) { return Flow::Continue; }
    let (corto, fuerza, x, w) = (e.entry == KnockbackEntry::Short, e.strength, e.x, e.z);
    let r = preguntar(h, e.entity, e.kind, e.source, None, |j, q, t, hora| {
        let r = jni::objects::JDoubleArray::from(j.llamar_(M::Empuja, ReturnType::Array, &[q, t, z(corto), d(fuerza), d(x), d(w), l(hora)])?.l()?);
        let env = jvm::entrar(j.vm)?;
        let mut v = vec![0.0; env.get_array_length(&r)? as usize];
        env.get_double_array_region(&r, 0, &mut v)?;
        Ok(v)
    });
    match r.as_deref() {
        Some([]) => return Flow::Cancel,
        Some(&[f, x, w]) => (e.strength, e.x, e.z) = (f, x, w),
        _ => {}
    }
    Flow::Continue
}

// ---- Cuando ya se puede todo ----

/// Los que recibieron un golpe en este tic.
struct Herido { id: u32, sigue: bool, tipo: String, directo: i32, quien: i32, cuanto: f32, quito: f32 }
static HERIDOS: Mutex<Vec<Herido>> = Mutex::new(Vec::new());

/// `Hooks::living_damage_post`
pub fn ya_paso(h: &mut dyn LevelRandomHost, e: &LivingDamagePostEvent<'_>) {
    if !escuchan(HERIDO) || !aqui_arriba(h) { return; }
    let sigue = h.hit().and_then(|x| x.victim()?.health()).is_none_or(|v| v > 0.0);
    HERIDOS.lock().unwrap().push(Herido { id: e.entity as u32, sigue, tipo: e.source.damage_type.into(), directo: e.source.direct, quien: e.source.causing, cuanto: e.container.original(), quito: e.container.health_damage() });
}

pub(super) fn fin_del_tic(h: &mut dyn ServerHost, nivel: LevelRef) {
    let con_turno = crate::con_turno();
    for x in std::mem::take(&mut *HERIDOS.lock().unwrap()) {
        if h.entity(x.id).is_some_and(|c| c.level(&*h) != Some(nivel)) { continue; }
        // Si la mueve Java, corre al empezar su próximo turno. Pero ya no lo tendrá si el golpe la mató, ni una con rienda o sin inteligencia.
        let mueve = x.sigue && con_turno.contains(&x.id);
        con_todos(h, nivel, M::Herido, x.id, &x.tipo, x.directo, x.quien, &[f(x.cuanto), f(x.quito), z(mueve)]);
    }
}

/// Le presenta a Java los jugadores que haya en esto, y corre. Quien muere va de último, porque es el que se lleva los cambios.
fn con_todos(h: &mut dyn ServerHost, nivel: LevelRef, que: M, id: u32, tipo: &str, directo: i32, quien: i32, resto: &[jvalue]) -> Option<i32> {
    let (atacante, victima) = (if quien > 0 { jugador_con(h, nivel, quien as u32) } else { None }, jugador_con(h, nivel, id));
    let quien = if quien == id as i32 { 0 } else { quien };
    let m = mano_todo(h, nivel);
    mover(m, |j, hora, azar| {
        for p in [atacante, victima].into_iter().flatten() { presentar(j, h_de(m), p)?; }
        let t = cadena(j, tipo)?;
        let mut con = vec![i(id as i32), obj(&t), i(directo), i(quien)];
        con.extend_from_slice(resto);
        con.extend([l(hora), l(azar)]);
        j.largo(que, &con)
    })
}

/// ¿Algún mod cambió la muerte de esa clase?
fn importa_su_muerte(clase: &str) -> bool { if clase == "minecraft:player" { escuchan(MUERE_UN_JUGADOR) } else { crate::tiene_momento(clase, "muere") } }

/// `Hooks::living_death`: se quedó sin vida, y todavía no ha soltado nada.
pub fn muriendo(h: &mut dyn ServerHost, e: &LivingDeathEvent<'_>) -> Flow {
    let Some(nivel) = h.level(SUPERFICIE) else { return Flow::Continue };
    if !importa_su_muerte(e.kind) || h.entity(e.entity).is_none_or(|c| c.level(&*h) != Some(nivel)) { return Flow::Continue; }
    if con_todos(h, nivel, M::Muriendo, e.entity, e.source.damage_type, e.source.direct, e.source.causing, &[]) == Some(1) { Flow::Cancel } else { Flow::Continue }
}

/// `Hooks::living_death_post`: ya soltó todo.
pub fn muere(h: &mut dyn ServerHost, e: &LivingDeathPostEvent<'_>) {
    let Some(nivel) = h.level(SUPERFICIE) else { return };
    let Some(c) = h.entity(e.entity) else { return };
    if c.level(&*h) != Some(nivel) || !c.kind(&*h).is_some_and(|k| importa_su_muerte(&k.id(&*h).to_string())) { return; }
    con_todos(h, nivel, M::Muere, e.entity, e.damage_type, e.attacker as i32, e.attacker as i32, &[]);
}

/// `Hooks::living_drops`: lo que va a soltar, ya sorteado.
pub fn suelta(h: &mut dyn ServerHost, e: &mut LivingDropsEvent<'_>) -> Flow {
    let Some(nivel) = h.level(SUPERFICIE) else { return Flow::Continue };
    if !escuchan(SUELTA) || h.entity(e.entity).is_some_and(|c| c.level(&*h) != Some(nivel)) { return Flow::Continue; }
    let (atacante, victima) = (if e.source.causing > 0 { jugador_con(h, nivel, e.source.causing as u32) } else { None }, e.player);
    let m = mano_todo(h, nivel);
    let r = entrar(m, true, |j, hora| {
        let h = h_de(m);
        for p in [atacante, victima].into_iter().flatten() { presentar(j, h, p)?; }
        let mut cosas = Vec::new();
        for x in e.drops.iter() {
            let b = x.stack.to_nbt(&*h).and_then(|t| a_bytes(&t)).context("un botín que Java no entiende")?;
            cosas.extend((b.len() as i32).to_be_bytes());
            cosas.extend(b);
            for n in x.position.into_iter().chain(x.velocity).chain([x.pickup_delay as f64]) { cosas.extend(n.to_be_bytes()); }
        }
        let (clase, tipo, cosas) = (cadena(j, e.kind)?, cadena(j, e.source.damage_type)?, bytes(j.vm, Some(&cosas))?);
        j.bytes(M::Suelta, &[i(e.entity as i32), obj(&clase), obj(&tipo), i(e.source.direct), i(e.source.causing), obj(&cosas), l(hora)])
    });
    let Some(Some(r)) = r else { return Flow::Continue };
    let (mut b, mut v) = (&r[..], Vec::new());
    while let Some((cual, stack, n)) = una_cosa(&mut b) {
        let Some(stack) = de_bytes(stack).and_then(|c| ItemStack::from_nbt(&*h_de(m), &c)) else { continue };
        // La que ya iba a salir conserva todo lo demás: quién la puede recoger, cuánto dura.
        v.push(match e.drops.get(cual as usize) {
            Some(x) if cual >= 0 => { let mut x = x.clone(); x.stack = stack; x.velocity = [n[3], n[4], n[5]]; x }
            _ => ItemDrop::new(stack, [n[0], n[1], n[2]], [n[3], n[4], n[5]], n[6].max(0.0) as u32),
        });
    }
    *e.drops = v;
    Flow::Continue
}
fn una_cosa<'a>(b: &mut &'a [u8]) -> Option<(i32, &'a [u8], [f64; 7])> {
    let mut tomar = |n: usize| { let (a, r) = b.split_at_checked(n)?; *b = r; Some(a) };
    let cual = i32::from_be_bytes(tomar(4)?.try_into().ok()?);
    let largo = i32::from_be_bytes(tomar(4)?.try_into().ok()?);
    let stack = tomar(largo as usize)?;
    let mut n = [0.0; 7];
    for x in &mut n { *x = f64::from_be_bytes(tomar(8)?.try_into().ok()?); }
    Some((cual, stack, n))
}

/// `Hooks::living_experience_drop`
pub fn experiencia(h: &mut dyn ServerHost, e: &mut LivingExperienceDropEvent<'_>) -> Flow {
    let Some(nivel) = h.level(SUPERFICIE) else { return Flow::Continue };
    if !escuchan(EXPERIENCIA) || h.entity(e.entity).is_some_and(|c| c.level(&*h) != Some(nivel)) { return Flow::Continue; }
    let r = entrar(mano_todo(h, nivel), true, |j, hora| { let clase = cadena(j, e.kind)?; j.entero(M::Experiencias, &[i(e.entity as i32), obj(&clase), i(e.amount), l(hora)]) });
    if let Some(n) = r { e.amount = n; }
    Flow::Continue
}
