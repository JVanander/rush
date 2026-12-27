# Los mods de la fase 15

Las versiones exactas que probamos. Cada enlace lleva a la página oficial del mod en Modrinth: aquí no se guarda ninguno.

Para bajarlos todos, unos 7 MB, y comprobar que sean los mismos:

```bash
bash fase-15/descargar.sh mis-mods
```

| Mod | Versión | Qué revisamos en Horizon |
|---|---|---|
| [Droppable Villager Trades](https://modrinth.com/mod/droppable-villager-trades/version/HR2MyIvc) | 1.0.1 | Un aldeano suelta al morir algo de lo que vendía |
| [GolemsKillCreepers](https://modrinth.com/mod/golemskillcreepers/version/gz80eOy5) | 1.102.0+26.1.2 | Un gólem de hierro mata a un creeper |
| [Herd Mentality](https://modrinth.com/mod/herd-mentality/version/2mutJfUj) | 26.4.1.1 | Al golpear a una vaca huyen las demás |
| [No Animal Tempt Delay](https://modrinth.com/mod/no-animal-tempt-delay/version/JZxdLsjx) | 26.4.1-1.3-fabric+forge+neo | Lo que cambia de las vacas y demás animales corre entero, según la [prueba automática](../fase-14/resultados.md) |
| [Rabbit Pathfinding Fixed](https://modrinth.com/mod/rabbit-pathfinding-fix/version/qEej7sr7) | 1.6.0 | Un conejo llega a las zanahorias y las muerde |
| [Shifting Wares](https://modrinth.com/mod/shifting-wares/version/Jd8hbWLn) | 4.0.0+26.4 | Al día siguiente, el aldeano trae otra mercancía |
| [SquidNoGlitch](https://modrinth.com/mod/squid-no-glitch/version/IiAi65g3) | 26.4.1-fabric | Un calamar con caída lenta baja despacio también fuera del agua |
| [Stormie's Spiders](https://modrinth.com/mod/stormies-spiders/version/xd8YniQd) | 3.3.3-fabric | Una araña camina cabeza abajo por un techo para llegar al jugador |
| [Fabric API](https://modrinth.com/mod/fabric-api/version/PBs6hru1) | 0.170.1+26.4.1 | 📦 Librería que otros necesitan |
| [Collective](https://modrinth.com/mod/collective/version/UpLICQcr) | 26.4.1-9.8-fabric+forge+neo | 📦 Librería que otros necesitan |
| [Bookshelf](https://modrinth.com/mod/bookshelf-lib/version/O8Da0JkT) | 26.4.1.1 | 📦 Librería que otros necesitan |
| [Prickle](https://modrinth.com/mod/prickle/version/lsOzwrs6) | 26.4.1.1 | 📦 Librería que otros necesitan |

La lista que lee el script es [`mods.txt`](mods.txt): una huella y un enlace por renglón, en el orden en que se cargan.
