# rush: capa de compatibilidad de mods de Java para Horizon

Proyecto para correr mods de Java (Fabric, Quilt, NeoForge) sobre [Horizon](https://github.com/horizon-rust/horizon), la reimplementación de Minecraft Java Edition en Rust.

**Estado (25 dic 2026):** la [fase 2](fase-2/README.md) funciona: un Mixin cambia la vida de una entidad **real** de Minecraft 26.3 y Rust lo ve en su propia memoria. Todavía no está conectado a Horizon.

## La idea

Una JVM real (HotSpot) corre dentro del proceso de Horizon, con un *cascarón vanilla* generado en la computadora del usuario a partir de su propio jar. Los Mixins se aplican sobre ese cascarón. Rust solo pasa por Java en los métodos que algún mod parchea.

## Planes

| Documento | Qué cubre | Original |
| --- | --- | --- |
| [Capa de traducción (JVM)](docs/planes/01-capa-de-traduccion-jvm.md) | **Plan principal**: arquitectura, Mixins, rendimiento, fases y riesgos | [Doc](https://claude.ai/artifact/XAUnXq1ajjCwiZXc2uGiDA) |
| [Create en Horizon](docs/planes/02-create-en-horizon.md) | Portar Create como mod nativo en Rust | [Doc](https://claude.ai/artifact/5XTF1JDMRPWpjRNvsBcgyt) |
| [Portador universal](docs/planes/03-portador-universal.md) | Plan de noviembre: traducir mods a Rust, sin JVM | [Doc](https://claude.ai/artifact/LuhQAG62UTCddGSsQY4MvN) |

Los archivos son copias exportadas el 25 de diciembre de 2026. Si se edita un Doc original, la copia no se actualiza sola.

### Los planes no coinciden en todo

- El plan principal embebe una JVM. El portador universal (sección 4.3) descarta ejecutar jars, y el de Create califica la capa con JVM de viabilidad "muy baja".
- El plan principal responde a esa objeción con el cascarón vanilla: usar las clases reales de Minecraft en vez de reimplementarlas. Las fases 1 a 3 sirven para comprobar si eso se sostiene.

## Próximos pasos

Del plan principal, sección "Fases para construirlo":

- [x] **Fase 1, puente mínimo:** arrancar HotSpot desde Rust, llamar en las dos direcciones y medir los tiempos. Incluye además un Mixin real y campos en memoria de Rust, sobre un horno simulado.
- [x] **Fase 2, un campo en sombra:** la vida de `LivingEntity` y cuatro campos más viven en Rust; un Mixin de prueba en `tick()` cambia la vida.
- [ ] **Fase 3, medir la cobertura real:** listar los métodos y campos vanilla que tocan los Mixins de un pack como ATM10. Decide si la idea escala.

## Reglas

- Nunca subir jars de Minecraft o de mods, clases descompiladas ni jars transformados. Todo eso se genera en local.
- Los porcentajes de cobertura y varios tiempos de los planes son estimaciones hasta que las fases 1 y 3 den mediciones.
