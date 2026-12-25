package mod.turbo;

/**
 * Interfaz que el mod "inyecta" en FurnaceBlockEntity con su Mixin.
 * Sirve para que otros (aquí, el host de Rust) lean el campo @Unique del mod.
 */
public interface TurboAccess {
    int turbo$getTurboTicks();
}
