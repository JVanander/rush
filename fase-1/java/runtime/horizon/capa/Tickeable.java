package horizon.capa;

/**
 * Atajo de la prueba: el GeneradorCascaron se la agrega a las clases cascarón
 * que tienen un método tick(), para poder hacer "tick en lote" desde Java
 * sin reflexión (ver Banco.tickLote).
 */
public interface Tickeable {
    void tick();
}
