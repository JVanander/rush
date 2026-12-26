# Los mods de la fase 13

Las versiones exactas que probamos. Cada enlace lleva a la página oficial del mod en Modrinth: aquí no se guarda ninguno.

Para bajar los cuatro que funcionan y sus dos librerías, unos 4 MB, y comprobar que sean los mismos:

```bash
bash fase-13/descargar.sh mis-mods
```

| Mod | Versión | Estado |
|---|---|---|
| [AppleSkin](https://modrinth.com/mod/appleskin/version/isur8gjV) | 3.0.10+mc26.4 | ✅ Funciona |
| [Better Copper Golem](https://modrinth.com/mod/better-copper-golem/version/7DguR9PD) | 2.8.2+fabric-26.4.1 | 🟡 Carga, sin probar |
| [Cool Rain](https://modrinth.com/mod/coolrain/version/1fieGVZY) | 1.4.0-26.4 | 🟡 Carga, sin probar |
| [Elytra Wind Brake](https://modrinth.com/mod/elytra-wind-brake/version/IMkTefot) | 1.1.0 | ❌ No admite Minecraft 26.4.1 |
| [FallingTree](https://modrinth.com/mod/fallingtree/version/PSRv4vFM) | 26.4.1-26.4.1.2 | ✅ Funciona |
| [Faster Copper Golem](https://modrinth.com/mod/faster-copper-golem/version/8nTRykdd) | 1.0.2 | 🟡 Carga, sin probar |
| [Inventory Essentials](https://modrinth.com/mod/inventory-essentials/version/X6p1Jr3a) | 26.4.0.1+fabric-26.4 | 🟡 Carga, sin probar |
| [KleeSlabs](https://modrinth.com/mod/kleeslabs/version/8p2CWg76) | 26.4.0.1+fabric-26.4 | ✅ Funciona |
| [Map Distance Fix](https://modrinth.com/mod/map-distance-fix/version/k3WesQFa) | 1.1.3+mc26 | 🟡 Carga, sin probar |
| [Natural Temperature](https://modrinth.com/mod/natural-temperature/version/QzEQPtBM) | 1.2.6 | 🟡 Carga, sin probar |
| [NetherPortalFix](https://modrinth.com/mod/netherportalfix/version/o3JZ1Lyk) | 26.4.0.1+fabric-26.4 | 🟡 Carga, sin probar |
| [OverpoweredMending](https://modrinth.com/mod/overpoweredmending/version/cBDFgsIV) | 26.4.1-26.4.1.1 | ✅ Funciona |
| [Room For Two](https://modrinth.com/mod/room-for-two/version/YnYlkznQ) | 0.3.2 | 🟡 Carga, sin probar |
| [Stretchy Leash](https://modrinth.com/mod/stretchy-leash/version/NN4JaQyS) | 3.0.1+26.4 | 🟡 Carga, sin probar |
| [Tax Free Levels](https://modrinth.com/mod/tax-free-levels/version/PMSQlD46) | 1.5.5 | 🟡 Carga, sin probar |
| [Fabric API](https://modrinth.com/mod/fabric-api/version/PBs6hru1) | 0.170.1+26.4.1 | 📦 Librería que otros necesitan |
| [Balm](https://modrinth.com/mod/balm/version/B4Tv0yfy) | 26.4.0.3+fabric-26.4 | 📦 Librería que otros necesitan |

La lista que lee el script es [`mods.txt`](mods.txt): una huella y un enlace por renglón, en el orden en que se cargan. Los de la fase anterior están en [su propia lista](../fase-12/mods.md).
