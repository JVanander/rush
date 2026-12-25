package horizon.capa.mixin;

import org.spongepowered.asm.service.IGlobalPropertyService;
import org.spongepowered.asm.service.IPropertyKey;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mixin guarda algunos datos "globales" (por ejemplo, la lista de configs).
 * En Fabric se guardan en un mapa así de simple; aquí igual.
 */
public class PropiedadesGlobales implements IGlobalPropertyService {
    record Clave(String nombre) implements IPropertyKey { }

    private final Map<IPropertyKey, Object> valores = new ConcurrentHashMap<>();

    @Override public IPropertyKey resolveKey(String name) { return new Clave(name); }

    @SuppressWarnings("unchecked")
    @Override public <T> T getProperty(IPropertyKey key) { return (T) valores.get(key); }

    @Override public void setProperty(IPropertyKey key, Object value) { valores.put(key, value); }

    @SuppressWarnings("unchecked")
    @Override public <T> T getProperty(IPropertyKey key, T defaultValue) {
        return (T) valores.getOrDefault(key, defaultValue);
    }

    @Override public String getPropertyString(IPropertyKey key, String defaultValue) {
        Object v = valores.get(key);
        return v != null ? v.toString() : defaultValue;
    }
}
