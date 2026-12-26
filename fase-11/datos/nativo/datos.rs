//! Lo que los datos de un mod de Java necesitan de Rust. Sale de nativo.rs, que escribe
//! fase-11/datos/preparar.py (hay que ponerlo junto a este archivo): aquí no se nombra a ningún mod.
//!
//! - Los tipos de receta propios (la olla, la tabla de cortar). Horizon guarda el JSON entero y
//!   lo entrega con `recipes_of_type("mod:cooking")`; quien decide si una receta sirve es el mod.
//! - Los botines en los que el mod cambia un premio que ya existía.
use mod_api::serde_json::{self, Value};
use mod_api::{LootTableLoadEvent, Registrar};
use std::sync::LazyLock;

static NATIVO: LazyLock<Value> = LazyLock::new(|| serde_json::from_str(include!("nativo.rs")).expect("nativo.rs está mal escrito"));

/// Se llama desde `register`. El paquete tiene que ser dueño del nombre del mod (`namespaces` en su ficha).
/// `de_mesa` recibe los formatos que se fabrican en la mesa de trabajo: ahí el mod decide con código qué sale.
pub fn registrar(r: &mut dyn Registrar, de_mesa: impl Fn(&mut dyn Registrar, &str)) {
    for (formato, tipo) in NATIVO["recetas"].as_object().into_iter().flatten() {
        let tipo = tipo.as_str().unwrap_or(formato);
        if tipo == "minecraft:crafting" {
            de_mesa(r, formato);
            continue;
        }
        if !tipo.starts_with("minecraft:") {
            r.register_recipe_type(tipo);
        }
        r.register_raw_recipe_serializer(formato, tipo);
    }
}

/// Se llama desde `loot_table_load`, una vez por tabla.
pub fn tabla_de_botin(e: &mut LootTableLoadEvent<'_>) {
    if let Some(t) = NATIVO["botin"]["tablas"].get(e.id) {
        *e.table = t.clone();
    }
}
