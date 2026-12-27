# Los mods de la fase 16

Las versiones exactas que probamos. Cada enlace lleva a la página oficial del mod en Modrinth: aquí no se guarda ninguno.

Para bajarlos todos, unos 8 MB, y comprobar que sean los mismos:

```bash
bash fase-16/descargar.sh mis-mods
```

| Mod | Versión | Qué revisamos en Horizon |
|---|---|---|
| [Crops Love Rain](https://modrinth.com/mod/crops-love-rain/version/KpDyn3n3) | 3.2.3+26.4-fabric | Un campo bajo la lluvia crece más que otro igual con techo |
| [Thorny Bush Protection](https://modrinth.com/mod/thorny-bush-protection/version/SgdeX7ml) | 26.4.1-1.7-fabric+forge+neo | Con pantalones, un arbusto de bayas no pincha |
| [Lanterns Belong on Walls](https://modrinth.com/mod/lanterns-bow/version/hC1vTKvW) | 3.6.0+26.4-fabric | Un farol se cuelga de una pared |
| [Farmer's Delight](https://modrinth.com/mod/farmers-delight-refabricated/version/TdhT3zvl) | 26.4-3.6.32 | Una cerca de madera no se une a la de cuerda |
| [Fabric API](https://modrinth.com/mod/fabric-api/version/PBs6hru1) | 0.170.1+26.4.1 | 📦 Librería que otros necesitan |
| [Collective](https://modrinth.com/mod/collective/version/UpLICQcr) | 26.4.1-9.8-fabric+forge+neo | 📦 Librería que otros necesitan |
| [Forge Config API Port](https://modrinth.com/mod/forge-config-api-port/version/m3XFVcWH) | 26.4.4 | 📦 Librería que otros necesitan |

La lista que lee el script es [`mods.txt`](mods.txt): una huella y un enlace por renglón, en el orden en que se cargan.
