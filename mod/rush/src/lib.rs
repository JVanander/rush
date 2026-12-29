//! rush como mod nativo de Horizon: las criaturas que cambia un mod ejecutan el código de Minecraft, y los bloques de los mods, el de su mod.

mod bloques; // de la fase 11: lo que hacen los bloques y objetos de los mods
mod capa;
// Estos vienen de otras fases. build.sh los copia aquí antes de compilar.
#[allow(dead_code)]
mod criaturas;
mod datos; // de la fase 11: recetas y botines de los mods
mod espejo; // de la fase 22: lo que los mods cambian en las pantallas del juego
mod jvm;
mod pantalla; // de la fase 11: las pantallas de los mods
mod vista; // de la fase 11: lo que los bloques de los mods dibujan y hacen sonar
mod zonas;

pub use bloques::toques::{cuerpo::postura, mapas, puertas::{al_reves, apunta_siempre}, repone};
pub use capa::{Golpe, Hecho, Herida, Jugador, Mundo, Otra, Otras, Trozo, Turno, con_turno, cronometro, empieza_a_medir, encendido, parte, la_mueve_java, solo_medir, tiene_momento, turno};
pub use criaturas::{Prestada, V3};
pub use pantalla::guardar;
pub use bloques::toques::cuerpos::{hay as hay_posturas, postura as enderezar};

use bloques::toques::{self, comandos, cuerpo, golpes, mesas, momentos, presencia, tablero};

#[derive(Default)]
struct Mod;

#[mod_api::horizon_mod]
impl mod_api::Hooks for Mod {
    /// Horizon llama a esto mientras carga, mucho antes de abrir un mundo.
    fn register(&self, r: &mut dyn mod_api::Registrar, _: &mod_api::RegistrationContext) {
        // Un aviso justo antes de cada una, en el orden de Minecraft. Juntos salen más baratos, pero van antes que las demás criaturas.
        if std::env::var_os("RUSH_JUNTAS").is_none() { for e in capa::especies() { r.entity_tick_each(e); } }
        r.entity_tick_each("minecraft:villager"); // para ver su mercancía antes de que la renueve: ver mixins/repuso.rs
        datos::registrar(r, |r, formato| r.register_crafting_recipe_serializer_v2(formato, toques::RecetaDeJava(formato.to_string())));
        // Los bloques, objetos y pantallas de los mods. Va antes de arrancar Java.
        if capa::encendido() && !capa::solo_medir() && std::env::var_os("RUSH_MODS").is_some() {
            bloques::registrar(r, include!("contenido.rs"));
            pantalla::registrar(r);
            comandos::registrar(r, include!("contenido.rs"));
            cuerpo::registrar(r, include!("contenido.rs"));
        }
        capa::arrancar();
    }

    /// Los datos propios que un mod le cuelga a un objeto (el guiso que lleva una olla). Sin declararlos, al jugador no le llegan.
    fn component_types(&self, _: &mod_api::RegistrationContext, e: &mut mod_api::ComponentTypesEvent<'_>) {
        if capa::encendido() && std::env::var_os("RUSH_MODS").is_some() { e.types.extend(include!("contenido.rs").lines().filter_map(|l| l.strip_prefix("componente|")).map(String::from)); }
    }

    /// Los objetos de Minecraft que un mod deja distintos: una sopa que ahora se apila y alimenta más.
    fn modify_default_components(&self, _: &dyn mod_api::DataLoadContext, e: &mut mod_api::ModifyDefaultComponentsEvent<'_>) {
        if capa::encendido() && std::env::var_os("RUSH_MODS").is_some() { bloques::cambiar_objeto(include!("contenido.rs"), e.item, e.components); }
    }

    /// Lo que los mods agregan a las pestañas creativas de Minecraft.
    fn edit_creative_mode_tab_contents(&self, h: &dyn mod_api::Host, e: &mut mod_api::EditCreativeModeTabContentsEvent<'_>) {
        if capa::encendido() && std::env::var_os("RUSH_MODS").is_some() { bloques::pestana(include!("contenido.rs"), h, e); }
    }

    /// Los oficios de aldeano que agregan los mods.
    fn register_villager_professions(&self, _: &mod_api::RegistrationContext, e: &mut mod_api::RegisterVillagerProfessionsEvent<'_>) {
        if capa::encendido() && std::env::var_os("RUSH_MODS").is_some() { bloques::oficios(include!("contenido.rs"), e); }
    }

    fn level_tick_post(&self, h: mod_api::HostSide, e: &mut mod_api::LevelTickPostEvent) {
        if let mod_api::HostSide::Server(h) = h {
            if h.level("minecraft:overworld") == Some(e.level) { toques::momento(h, 2); }
            bloques::fin_del_tick(h, e.level);
        }
    }
    fn level_tick_pre(&self, h: mod_api::HostSide, e: &mut mod_api::LevelTickPreEvent) {
        if let mod_api::HostSide::Server(h) = h && h.level("minecraft:overworld") == Some(e.level) { toques::empieza_el_tic(h); }
    }
    fn play_sound(&self, _: &dyn mod_api::LoopContext, e: &mut mod_api::PlaySoundEvent<'_>) { toques::lluvia::al_sonar(e); toques::mirada::suena(e); }
    fn client_tick_post(&self, h: &mut dyn mod_api::ClientHost, _: &mut mod_api::ClientTickPostEvent) { toques::tic_del_cliente(h); espejo::tic(h); }

    // Lo que los mods cambian en las pantallas del juego: src/espejo.rs.
    fn screen_render_post(&self, h: &dyn mod_api::ClientHost, e: &mut mod_api::ScreenRenderPostEvent<'_>) { espejo::dibujar(h, &mut *e.draw, e.screen); }
    fn screen_mouse_button_pressed_pre(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::ScreenMouseButtonPressedPreEvent<'_>) -> mod_api::Flow { espejo::clic(e.screen, e.button, e.modifiers) }
    fn screen_key_pressed_pre(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::ScreenKeyPressedPreEvent<'_>) -> mod_api::Flow { espejo::tecla(e.screen, e.key, e.modifiers) }
    fn screen_closing(&self, _: &dyn mod_api::ClientHost, _: &mut mod_api::ScreenClosingEvent<'_>) { espejo::cerrar(); }
    fn server_tick(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ServerTickEvent<'_>) {
        let empieza = matches!(e.phase, mod_api::ServerTickPhase::ServerTickStart { .. });
        toques::momento(h, if empieza { 0 } else { 3 });
        if !empieza { toques::cuerpos::tic(h); }
    }

    fn item_model_property(&self, h: &dyn mod_api::ClientHost, e: &mut mod_api::ItemModelPropertyEvent<'_>) { toques::pregunta(h, e); }
    fn register_special_model_renderer(&self, _: &mod_api::RegistrationContext, e: &mut mod_api::RegisterSpecialModelRendererEvent<'_>) { e.renderers.register(toques::MODELO_DE_JAVA.into(), std::sync::Arc::new(toques::ModeloDeJava)); }
    fn block_animate_tick(&self, h: &mut dyn mod_api::ClientHost, e: &mut mod_api::BlockAnimateTickEvent<'_>) { vista::adorno(h, e); }

    fn use_item_on_block(&self, h: mod_api::HostSide, e: &mut mod_api::UseItemOnBlockEvent<'_>) -> mod_api::Flow { bloques::al_usar(h, e) }
    fn living_entity_use_item_finish(&self, h: mod_api::HostSide, e: &mut mod_api::LivingEntityUseItemFinishEvent<'_>) {
        let mut h = h;
        bloques::al_terminar(h.reborrow(), e);
        momentos::termina_uso(h, e);
    }
    fn consume_effect(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ConsumeEffectEvent<'_>) { bloques::al_comer(h, e); }

    // Lo que un mod escucha o cambia en cualquier parte del juego: src/toques.rs.
    fn right_click_block(&self, h: mod_api::HostSide, e: &mut mod_api::RightClickBlockEvent<'_>) -> mod_api::Flow { toques::clic_en_bloque(h, e) }
    fn entity_interact(&self, h: mod_api::HostSide, e: &mut mod_api::EntityInteractEvent<'_>) -> Option<mod_api::InteractionResult> {
        if e.dimension == "minecraft:overworld" { toques::clic_en_criatura(h, 0, e.hand, e.entity, e.stack) } else { None }
    }
    // Los golpes y las muertes, en el orden en que pasan: src/golpes.rs.
    fn living_incoming_damage(&self, h: &mut dyn mod_api::LevelRandomHost, e: &mut mod_api::LivingIncomingDamageEvent<'_>) -> mod_api::Flow { golpes::llega(h, e) }
    fn living_damage_pre(&self, h: &mut dyn mod_api::LevelRandomHost, e: &mut mod_api::LivingDamagePreEvent<'_>) { golpes::duele(h, e); }
    fn living_knockback(&self, h: &mut dyn mod_api::LevelRandomHost, e: &mut mod_api::LivingKnockbackEvent<'_>) -> mod_api::Flow { golpes::empuja(h, e) }
    fn living_damage_post(&self, h: &mut dyn mod_api::LevelRandomHost, e: &mut mod_api::LivingDamagePostEvent<'_>) { golpes::ya_paso(h, e); }
    fn living_death(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::LivingDeathEvent<'_>) -> mod_api::Flow { golpes::muriendo(h, e) }
    fn living_drops(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::LivingDropsEvent<'_>) -> mod_api::Flow { golpes::suelta(h, e) }
    fn living_experience_drop(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::LivingExperienceDropEvent<'_>) -> mod_api::Flow { golpes::experiencia(h, e) }
    fn living_death_post(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::LivingDeathPostEvent<'_>) { golpes::muere(h, e); }

    // Las mesas, los orbes y lo que se lanza: src/mesas.rs.
    fn anvil_update(&self, h: mod_api::HostSide, e: &mut mod_api::AnvilUpdateEvent<'_>) -> mod_api::Flow { mesas::yunque(h, e) }
    fn anvil_craft_post(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::AnvilCraftPostEvent<'_>) { mesas::saca(h, e); }
    fn prepare_item_enchant(&self, _: &mut dyn mod_api::ServerHost, e: &mut mod_api::PrepareItemEnchantEvent<'_>) { mesas::opciones(e); }
    fn enchant_item(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::EnchantItemEvent<'_>) { mesas::encanta(h, e); }
    fn experience_orb_can_merge(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ExperienceOrbCanMergeEvent<'_>) { mesas::se_juntan(h, e); }
    fn experience_orb_merge(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ExperienceOrbMergeEvent<'_>) -> mod_api::Flow { mesas::junta(h, e) }
    fn item_toss(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ItemTossEvent) -> mod_api::Flow { mesas::lanza(h, e) }

    fn render_living_tint(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::RenderLivingTintEvent<'_>) {
        let t = toques::cuerpos::tinte(e.entity.id);
        if t != u32::MAX { e.tint = t; }
    }

    fn movement_input(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::MovementInputEvent) { cuerpo::moverse(e); }

    fn right_click_item(&self, h: mod_api::HostSide, e: &mut mod_api::RightClickItemEvent<'_>) -> mod_api::Flow {
        let mut h = h;
        let r = toques::clic_con_objeto(h.reborrow(), e);
        if r == mod_api::Flow::Continue { momentos::uso_de_minecraft(h, e); }
        r
    }
    fn break_block(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::BreakBlockEvent<'_>) -> mod_api::Flow { if momentos::rompe(h, e) == mod_api::Flow::Cancel { mod_api::Flow::Cancel } else { toques::antes_de_romper(h, e) } }
    fn player_destroyed_block(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerDestroyedBlockEvent) { toques::roto(h, e); }
    fn left_click_block(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::LeftClickBlockEvent) -> mod_api::Flow { toques::golpe_a_bloque(h, e) }
    fn attack_entity(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::AttackEntityEvent<'_>) -> mod_api::Flow { toques::golpe_a_criatura(h, e) }
    fn player_logged_in(&self, _: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerLoggedInEvent<'_>) { toques::entra(e.player); }
    fn player_logged_out(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerLoggedOutEvent<'_>) { toques::sale(h, e.player); }
    fn register_commands(&self, _: &mut dyn mod_api::ServerHost, e: &mut mod_api::RegisterCommandsEvent<'_>) { comandos::agregar(false, e.commands); }
    fn run_mod_command(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::RunModCommandEvent<'_>) -> mod_api::Flow { comandos::correr(h, e) }
    fn register_client_commands(&self, _: &mut dyn mod_api::ClientHost, e: &mut mod_api::RegisterClientCommandsEvent<'_>) { comandos::agregar(true, e.commands); }
    fn command(&self, h: &mut dyn mod_api::ClientHost, e: &mut mod_api::CommandEvent<'_>) -> mod_api::Flow { comandos::del_cliente(h, e) }
    fn neighbor_notify(&self, h: &dyn mod_api::LevelHost, e: &mut mod_api::NeighborNotifyEvent) -> mod_api::Flow { toques::avisa_vecinos(h, e); mod_api::Flow::Continue }
    fn player_break_speed(&self, h: mod_api::HostSide, e: &mut mod_api::PlayerBreakSpeedEvent) -> mod_api::Flow { toques::velocidad(h, e); mod_api::Flow::Continue }
    // Lo que los mods dibujan encima del juego: src/tablero.rs.
    fn render_gui_pre(&self, _: &dyn mod_api::ClientHost, _: &mut mod_api::RenderGuiPreEvent) -> mod_api::Flow { tablero::empieza(); mod_api::Flow::Continue }
    fn health_hud(&self, h: &mut dyn mod_api::ClientHost, e: &mut mod_api::HealthHudEvent<'_>) -> Option<Vec<mod_api::client::hud_layout::GuiDraw>> { tablero::salud(h, e.inputs, e.wi, e.hi); None }
    fn gui_layer_pre(&self, h: &dyn mod_api::ClientHost, e: &mut mod_api::GuiLayerPreEvent<'_>) -> mod_api::Flow { tablero::antes(h, e) }
    fn gui_layer_post(&self, h: &dyn mod_api::ClientHost, e: &mut mod_api::GuiLayerPostEvent<'_>) { tablero::despues(h, e); }
    fn render_gui_post(&self, h: &dyn mod_api::ClientHost, e: &mut mod_api::RenderGuiPostEvent<'_>) { tablero::termina(h, e); }

    fn input_key(&self, _: &mut dyn mod_api::ClientHost, e: &mut mod_api::InputKeyEvent<'_>) { if e.action != mod_api::KeyAction::Repeat { toques::aprieta(Some(e.key), 0, e.action == mod_api::KeyAction::Press); } }
    fn mouse_button_post(&self, _: &mut dyn mod_api::ClientHost, e: &mut mod_api::MouseButtonPostEvent) { toques::aprieta(None, e.button, e.pressed); }
    // Lo mismo del lado de quien juega: src/avisos.rs.
    fn left_click_empty(&self, _: &mut dyn mod_api::ClientHost, _: &mut mod_api::LeftClickEmptyEvent) { toques::avisos::pega_al_aire(); }
    fn right_click_empty(&self, _: &mut dyn mod_api::ClientHost, e: &mut mod_api::RightClickEmptyEvent) { toques::avisos::usa_al_aire(e); }
    fn client_player_clone(&self, _: &mut dyn mod_api::ClientHost, _: &mut mod_api::ClientPlayerCloneEvent) { toques::avisos::reaparece(); }
    fn recipes_received(&self, _: &mut dyn mod_api::ClientHost, _: &mut mod_api::RecipesReceivedEvent<'_>) { toques::avisos::recetas(); }
    fn client_chat_received(&self, _: &mut dyn mod_api::ClientHost, e: &mut mod_api::ClientChatReceivedEvent<'_>) -> mod_api::Flow { toques::avisos::chat(e) }
    fn camera_pose(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::CameraPoseEvent<'_>) { toques::avisos::camara(e); }
    fn compute_fov_modifier(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::ComputeFovModifierEvent<'_>) { toques::avisos::vista_del_jugador(e); }
    fn compute_fov(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::ComputeFovEvent) { toques::avisos::grados(e); }
    // Lo que se ve y se oye fuera de las pantallas: src/mirada.rs.
    fn camera_roll(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::CameraRollEvent) { toques::avisos::ladeo(e); }
    fn render_fog(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::RenderFogEvent<'_>) { toques::mirada::niebla(e); }
    fn render_hand(&self, h: &dyn mod_api::ClientHost, e: &mut mod_api::RenderHandEvent<'_, '_>) -> mod_api::Flow { toques::mirada::mano(h, e) }
    fn block_highlight(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::BlockHighlightEvent) -> mod_api::Flow { toques::mirada::contorno(e.pos) }
    fn play_level_sound_at_position(&self, h: mod_api::HostSide, e: &mut mod_api::PlayLevelSoundAtPositionEvent) -> mod_api::Flow {
        if matches!(h, mod_api::HostSide::Client(_)) { toques::mirada::suena_en_el_mundo(e) } else { mod_api::Flow::Continue }
    }
    fn client_player_logging_out(&self, _: &mut dyn mod_api::ClientHost, _: &mut mod_api::ClientPlayerLoggingOutEvent) { toques::mirada::sale(); }
    fn client_mining_predict(&self, _: &dyn mod_api::ClientHost, e: &mut mod_api::ClientMiningPredictEvent) -> mod_api::Flow { toques::mirada::pica(&e.prediction) }
    // Los momentos que hace Horizon y de los que un mod se quiere enterar.
    fn living_entity_use_item_start(&self, h: mod_api::HostSide, e: &mut mod_api::LivingEntityUseItemStartEvent<'_>) -> mod_api::Flow { momentos::empieza_uso(h, e) }
    fn living_entity_use_item_tick(&self, h: mod_api::HostSide, e: &mut mod_api::LivingEntityUseItemTickEvent<'_>) -> mod_api::Flow { momentos::sigue_uso(h, e) }
    fn living_entity_use_item_stop(&self, h: mod_api::HostSide, e: &mut mod_api::LivingEntityUseItemStopEvent<'_>) -> mod_api::Flow { momentos::suelta_uso(h, e) }
    fn living_get_projectile(&self, h: mod_api::HostSide, e: &mut mod_api::LivingGetProjectileEvent<'_>) { momentos::municion(h, e); }
    fn arrow_nock(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ArrowNockEvent<'_>) -> mod_api::Flow { momentos::tensa(h, e) }
    fn arrow_loose(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ArrowLooseEvent<'_>) -> mod_api::Flow { momentos::dispara(h, e) }
    fn mob_effect_remove(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::MobEffectRemoveEvent) -> mod_api::Flow { momentos::pierde_efecto(h, e) }
    fn entity_mount(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::EntityMountEvent<'_>) -> mod_api::Flow { momentos::monta(h, e) }
    fn player_bed_enter(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerBedEnterEvent<'_>) -> mod_api::Flow { momentos::se_acuesta(h, e); mod_api::Flow::Continue }
    fn player_bed_leave(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerBedLeaveEvent<'_>) { momentos::se_levanta(h, e); }
    fn player_clone(&self, _: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerCloneEvent<'_>) { momentos::revive(e); }
    fn player_changed_dimension(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerChangedDimensionEvent<'_>) { momentos::vuelve(h, e); }
    fn player_container_open(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerContainerOpenEvent<'_>) { momentos::abre(h, e); }
    fn item_picked_up(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ItemPickedUpEvent<'_>) { momentos::va_a_recoger(h, e); }
    fn item_picked_up_post(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ItemPickedUpPostEvent<'_>) { momentos::recogio(h, e); }
    fn entity_place(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::EntityPlaceEvent) -> mod_api::Flow { momentos::pone(h, e) }
    fn explosion_start(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ExplosionStartEvent<'_>) -> mod_api::Flow { momentos::explota(h, e) }
    fn explosion_detonate(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ExplosionDetonateEvent<'_>) { momentos::detona(h, e); }
    fn player_advancement_progress(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerAdvancementProgressEvent<'_>) { momentos::avanza_logro(h, e); }
    fn player_advancement_done(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerAdvancementDoneEvent<'_>) { momentos::logro(h, e); }
    fn entity_join_level(&self, _: &mut dyn mod_api::ServerHost, e: &mut mod_api::EntityJoinLevelEvent<'_>) -> mod_api::Flow { presencia::llega(e); mod_api::Flow::Continue }
    fn entity_leave_level(&self, _: &mut dyn mod_api::ServerHost, e: &mut mod_api::EntityLeaveLevelEvent<'_>) { presencia::se_va(e); }
    fn level_save(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::LevelSaveEvent<'_>) { momentos::guarda(h, e); }
    fn player_command(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerCommandEvent<'_>) -> mod_api::Flow { momentos::comando(h, e) }
    fn piston_pre(&self, h: &dyn mod_api::LevelHost, e: &mut mod_api::PistonPreEvent<'_>) -> mod_api::Flow { momentos::piston(h, false, &e.dimension, e.piston, e.direction, e.extending) }
    fn piston_post(&self, h: &dyn mod_api::LevelHost, e: &mut mod_api::PistonPostEvent<'_>) { momentos::piston(h, true, &e.dimension, e.piston, e.direction, e.extending); }
    fn pickup_xp(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PickupXpEvent<'_>) -> mod_api::Flow { toques::orbe(h, e) }
    fn block_step_on(&self, e: &mut mod_api::BlockStepOnEvent<'_>) { toques::pisar(e); }
    fn dispenser_acts(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::DispenserActsEvent<'_>) -> Option<mod_api::Dispensed> { toques::dispensador(h, e) }
    fn loot_drops(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::LootDropsEvent<'_>) { toques::botin(h, e); }
    fn hears_projectile_impacts(&self, _: &dyn mod_api::Host, e: &mut mod_api::HearsProjectileImpactsEvent) { toques::escuchar_proyectiles(e); }
    fn projectile_impact(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::ProjectileImpactEvent<'_>) -> mod_api::Flow { toques::impacto(h, e); mod_api::Flow::Continue }
    fn should_apply_effect_tick_this_tick(&self, h: &dyn mod_api::Host, e: &mut mod_api::ShouldApplyEffectTickThisTickEvent) { toques::efecto_toca(h, e); }
    fn apply_effect_tick(&self, h: &dyn mod_api::Host, e: &mut mod_api::ApplyEffectTickEvent<'_>) { toques::efecto_tic(h, e); }
    fn can_eat_with_player(&self, h: &dyn mod_api::Host, e: &mut mod_api::CanEatWithPlayerEvent<'_>) -> Option<bool> { toques::puede_comer(h, e) }
    fn tags_updated(&self, _: mod_api::HostSide, e: &mut mod_api::TagsUpdatedEvent) { momentos::recarga(e); }
    fn item_tooltip(&self, h: &dyn mod_api::ClientHost, e: &mut mod_api::ItemTooltipEvent<'_>) { toques::retocar_globo(h, e); }
    fn render_tooltip_gather_components(&self, h: &dyn mod_api::ClientHost, e: &mut mod_api::RenderTooltipGatherComponentsEvent<'_>) -> mod_api::Flow { toques::armar_globo(h, e); mod_api::Flow::Continue }

    fn player_container_close(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::PlayerContainerCloseEvent<'_>) { bloques::al_cerrar(h, e); }

    fn loot_table_load(&self, _: &dyn mod_api::DataLoadContext, e: &mut mod_api::LootTableLoadEvent<'_>) {
        datos::tabla_de_botin(e);
    }

    /// Pide los avisos. Quien responde es src/mixins/turno.rs.
    fn entity_tick_listened(&self, h: &mut dyn mod_api::ServerHost, e: &mut mod_api::EntityTickListenedEvent) {
        e.listened |= capa::encendido();
        toques::aprender_nombres(&*h);
    }
}
