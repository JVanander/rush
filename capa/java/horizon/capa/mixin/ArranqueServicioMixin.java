package horizon.capa.mixin;

import org.spongepowered.asm.service.IMixinServiceBootstrap;

/** Le dice a Mixin cuál es la clase de nuestro servicio. */
public class ArranqueServicioMixin implements IMixinServiceBootstrap {
    @Override public String getName() { return "Horizon"; }
    @Override public String getServiceClassName() { return "horizon.capa.mixin.ServicioMixinHorizon"; }
    @Override public void bootstrap() { }
}
