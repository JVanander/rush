package vanilla.simulado;

/**
 * IMITACIÓN de una clase "vanilla" de Minecraft Java.
 *
 * En la capa real, esta clase saldría del jar de Minecraft que el jugador ya
 * tiene instalado (nunca la escribimos ni la distribuimos nosotros). Aquí la
 * escribimos a mano, con nombres parecidos a los de Mojang, para tener algo
 * que se comporte igual sin tocar código de Mojang.
 *
 * Fíjate en que es código Java normal: campos normales y un tick() normal.
 * Esta clase NO sabe nada de Rust. El "cascarón" (GeneradorCascaron) es quien
 * la reescribe al cargarla para que sus campos vivan en la memoria de Rust.
 */
public class FurnaceBlockEntity {
    // Estos cuatro campos tienen su gemelo en Rust (struct HornoEstado).
    private int litTime;            // ticks de combustible que quedan
    private int cookingProgress;    // progreso del ítem que se está cocinando
    private int cookingTotalTime = 200; // ticks que tarda un ítem
    private int itemsCooked;        // ítems terminados en total

    public void tick() {
        if (this.litTime > 0) {
            this.litTime--;
            this.cookingProgress += this.getCookSpeed();
            if (this.cookingProgress >= this.cookingTotalTime) {
                this.cookingProgress = 0;
                this.itemsCooked++;
            }
        }
    }

    /** Cuánto avanza la cocción en cada tick. En vanilla siempre es 1. */
    protected int getCookSpeed() {
        return 1;
    }

    public int getItemsCooked() {
        return this.itemsCooked;
    }
}
