//! Un mod nativo de Horizon que solo trae los datos de un mod de Java. Es para probar esta carpeta sola.
mod datos;

#[derive(Default)]
struct Mod;

#[mod_api::horizon_mod]
impl mod_api::Hooks for Mod {
    fn register(&self, r: &mut dyn mod_api::Registrar, _: &mod_api::RegistrationContext) {
        datos::registrar(r, |r, formato| r.register_raw_recipe_serializer(formato, "minecraft:crafting")); // aquí no hay Java que conteste
    }

    fn loot_table_load(&self, _: &dyn mod_api::DataLoadContext, e: &mut mod_api::LootTableLoadEvent<'_>) {
        datos::tabla_de_botin(e);
    }
}
