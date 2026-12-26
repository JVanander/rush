//! Los comandos que agregan los mods.
//!
//! Horizon arma su árbol de comandos antes de que Java esté listo, así que la lista
//! la escribe Java al compilar (`horizon.juego.Comandos.lista`). De cada uno solo se
//! registra dónde empieza: lo que sigue es un texto libre que lee, completa y corre
//! el código del mod.

use super::*;

/// `comando|tarea|0|1|1`: el camino, qué permiso pide, si vale escribirlo solo y si puede llevar algo detrás.
struct Comando { cliente: bool, camino: String, nivel: u8, solo: bool, sigue: bool }
static LISTA: OnceLock<Vec<Comando>> = OnceLock::new();

impl Comando {
    fn leer(linea: &str) -> Option<Self> {
        let p: Vec<&str> = linea.trim().split('|').collect();
        let &[clase @ ("comando" | "comandoCliente"), camino, nivel, solo, sigue] = &p[..] else { return None };
        // Horizon solo admite estas letras. Un mod puede llamar a su comando "mod:algo".
        if !camino.split(' ').all(|t| t.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'_' || c == b'-') && !t.is_empty()) {
            eprintln!("[rush] Horizon no admite un comando que se llame /{camino}");
            return None;
        }
        Some(Comando { cliente: clase != "comando", camino: camino.to_string(), nivel: nivel.parse().ok()?, solo: solo == "1", sigue: sigue == "1" })
    }
    /// Cómo se le dice a Horizon.
    fn formas(&self, n: usize) -> impl Iterator<Item = Command> {
        let resto = format!("{} <args:{}>", self.camino, tipo(n));
        [self.solo.then(|| self.camino.clone()), self.sigue.then_some(resto)].into_iter().flatten().map(|u| Command::op(&u, self.nivel))
    }
}

fn tipo(n: usize) -> String { format!("rush:comando_{n}") }

pub fn registrar(r: &mut dyn Registrar, lista: &str) {
    let v: Vec<_> = lista.lines().filter_map(Comando::leer).collect();
    // Al completar, Horizon no dice de qué comando se trata. Con un tipo por comando no hace falta.
    for (n, _) in v.iter().enumerate().filter(|(_, c)| c.sigue) { r.register_command_argument(&tipo(n), Resto(n)); }
    let _ = LISTA.set(v);
}

pub fn agregar(cliente: bool, a: &mut Vec<Command>) {
    for (n, c) in LISTA.get().into_iter().flatten().enumerate().filter(|(_, c)| c.cliente == cliente) { a.extend(c.formas(n)); }
}

/// Todo lo que va detrás del nombre de un comando.
struct Resto(usize);
impl CommandArgumentType for Resto {
    fn kind(&self) -> CommandArgumentKind { CommandArgumentKind::Greedy }
    /// Aquí no se sabe quién lo escribe, y de eso puede depender si vale. Lo revisa el mod al correrlo.
    fn parse(&self, texto: &str) -> Result<String, CommandArgumentError> { Ok(texto.to_string()) }
    fn suggest(&self, quien: Option<&CommandSender>, escrito: &str) -> Vec<CommandSuggestion> {
        let Some(c) = LISTA.get().and_then(|v| v.get(self.0)) else { return Vec::new() };
        let todo = format!("{} {escrito}", c.camino);
        let r = if c.cliente {
            cliente(De::Sesion, "completar", "(Ljava/lang/String;)Ljava/lang/String;", |j, f| a_texto(j, f(&[obj(&cadena(j, &todo)?)])?.l()?))
        } else {
            let Some(q) = quien.map(CommandSender::uuid) else { return Vec::new() };
            cliente(De::Comandos, "completar", "(JJLjava/lang/String;)Ljava/lang/String;", |j, f| a_texto(j, f(&[l((q >> 64) as i64), l(q as i64), obj(&cadena(j, &todo)?)])?.l()?))
        };
        r.flatten().unwrap_or_default().lines().filter_map(|l| opcion(l, c.camino.len() + 1, escrito)).collect()
    }
}

/// "12\trojo\tel color rojo". Java cuenta desde el comienzo del comando y de a letras de 16 bits; Horizon, desde lo escrito y en bytes.
fn opcion(linea: &str, antes: usize, escrito: &str) -> Option<CommandSuggestion> {
    let mut p = linea.splitn(3, '\t');
    let desde = p.next()?.parse::<usize>().ok()?.checked_sub(antes)?;
    let mut van = 0;
    let desde = escrito.char_indices().find_map(|(b, c)| { let aqui = van == desde; van += c.len_utf16(); aqui.then_some(b) }).or((van == desde).then_some(escrito.len()))?;
    let (texto, ayuda) = (p.next()?, p.next().unwrap_or(""));
    Some(if ayuda.is_empty() { CommandSuggestion::new(texto) } else { CommandSuggestion::with_tooltip(texto, ayuda) }.replacing_from(desde))
}

/// Alguien corrió un comando de un mod. Lo que conteste sale por `contestar`, y Horizon decide a quién mostrárselo.
pub fn correr(h: &mut dyn ServerHost, e: &RunModCommandEvent<'_>) -> Flow {
    let es = |c: &Comando| !c.cliente && c.camino.split(' ').eq(e.command.literals.iter().map(String::as_str));
    if !LISTA.get().is_some_and(|v| v.iter().any(es)) { return Flow::Continue; }
    let Some(linea) = h.mod_command_raw() else { return Flow::Continue };
    let mal = |h: &mut dyn ServerHost, que: &str| { let _ = h.mod_command_fail(Text::literal(que)); Flow::Cancel };
    if JAVA.get().is_none_or(Option::is_none) { return mal(h, "rush: Java todavía no está listo"); }
    let Some(nivel) = h.level(SUPERFICIE).filter(|_| e.command.dimension == DimensionKey::OVERWORLD) else { return mal(h, "rush: por ahora los comandos de los mods solo corren en la superficie") };
    let (permiso, [x, y, w], [giro, inclinacion]) = (e.source.permission() as i32, e.command.position, e.command.rotation);
    // Con "execute as" lo hace otro. Si es un jugador, es como si lo hubiera escrito él, con el permiso de quien lo mandó.
    let como = e.command.entity;
    let del_jugador = match (e.source, como) {
        (_, Some(c)) => nivel.online_players(&*h).into_iter().flatten().find(|p| p.entity() == c).map(|p| p.uuid()),
        (CommandSource::Player { player, .. }, None) => Some(player.uuid()),
        _ => None,
    };
    let lugar = |j: &Java, resto: &[jvalue], m: M, hora, azar| {
        let texto = cadena(j, &linea)?;
        let mut a = vec![obj(&texto), i(permiso)];
        a.extend_from_slice(resto);
        a.extend([d(x), d(y), d(w), f(giro), f(inclinacion), l(hora), l(azar)]);
        j.largo(m, &a)
    };
    let r = match del_jugador {
        Some(q) => por(h, nivel, q, |j, hora, azar| lugar(j, &[], M::Comando, hora, azar)),
        None => mover(mano_todo(h, nivel), |j, hora, azar| lugar(j, &[i(como.map_or(0, |c| c.id() as i32))], M::ComandoDeNadie, hora, azar)),
    };
    if r.is_none() { return mal(h, "rush: el comando falló; el registro del juego dice por qué"); }
    Flow::Cancel
}

pub extern "system" fn contestar(mut env: JNIEnv, _: JClass, json: JString, falla: jboolean) {
    let (json, Some((h, _))) = (texto(&mut env, &json), super::todo()) else { return };
    let t = texto_de(&json);
    if falla != 0 { let _ = h.mod_command_fail(t); } else { let _ = h.commands().feedback(t); }
}

// ---- En el cliente ----

/// Quien juega escribió un comando. Puede ser de un mod que lo contesta sin preguntarle al servidor.
pub fn del_cliente(h: &mut dyn ClientHost, e: &CommandEvent<'_>) -> Flow {
    if !LISTA.get().is_some_and(|v| v.iter().any(|c| c.cliente)) || JAVA.get().is_none_or(Option::is_none) { return Flow::Continue; }
    let r = cliente(De::Sesion, "comando", "(Ljava/lang/String;)Ljava/lang/String;", |j, f| a_texto(j, f(&[obj(&cadena(j, e.command)?)])?.l()?));
    let Some(Some(dicho)) = r else { return Flow::Continue };
    decir(h, &dicho);
    Flow::Cancel
}

/// Lo que los mods del cliente le dicen a quien juega (0 en el chat, 1 sobre la barra) o mandan en su nombre (2). Ver `Sesion.sacar`.
pub fn decir(h: &mut dyn ClientHost, dicho: &str) {
    for linea in dicho.lines() {
        let Some((que, resto)) = linea.split_at_checked(1) else { continue };
        match que {
            "0" => drop(h.chat_line(texto_de(resto))),
            "1" => drop(h.show_action_bar(texto_de(resto))),
            _ => if let Err(x) = h.send_chat(resto) { eprintln!("[rush] un mod quiso mandar \"{resto}\" y no se pudo: {x}"); },
        }
    }
}

#[cfg(test)]
mod pruebas {
    use super::*;

    #[test]
    fn lee_la_lista() {
        let c = Comando::leer("comando|tarea lista|2|1|1").unwrap();
        assert_eq!(c.formas(3).map(|u| (u.usage, u.level)).collect::<Vec<_>>(), [("tarea lista".to_string(), 2), ("tarea lista <args:rush:comando_3>".to_string(), 2)]);
        assert!(Comando::leer("comandoCliente|mapa|0|1|0").unwrap().cliente);
        assert!(Comando::leer("comando|mod:algo|0|1|0").is_none());
        assert!(Comando::leer("objeto|minecraft:mapa").is_none());
    }

    #[test]
    fn cuenta_las_letras() {
        // "tarea " son 6. La "ñ" es una letra de Java y dos bytes; la cara, dos letras y cuatro bytes.
        let desde = |linea: &str, escrito: &str| opcion(linea, 6, escrito).map(|o| (o.replace_start.unwrap(), o.text));
        assert_eq!(desde("6\tlista\t", "li"), Some((0, "lista".into())));
        assert_eq!(desde("11\tana\tuna jugadora", "año a"), Some((6, "ana".into()))); // justo al final
        assert_eq!(desde("12\tana\tuna jugadora", "año a"), None);
        assert_eq!(desde("10\tana\tuna jugadora", "año a"), Some((5, "ana".into())));
        assert_eq!(desde("9\tana\t", "🙂 "), Some((5, "ana".into())));
        assert_eq!(desde("3\tana\t", "a"), None);
    }
}
