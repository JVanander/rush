# Hacia un modpack que cualquiera pueda probar

La [fase 11](../fase-11/README.md) mostró que un mod conocido puede funcionar. La meta ahora es un modpack de verdad: muchos mods distintos, juntos, que se pueda descargar y jugar.

**En esta página:** [qué modpack](#qué-modpack) · [versiones congeladas](#versiones-congeladas) · [¿cada mod cuesta menos?](#cada-mod-cuesta-menos) · [la ruta](#la-ruta) · [qué vamos a publicar](#qué-vamos-a-publicar) · [qué tan seguro es esto](#qué-tan-seguro-es-esto)

## Qué modpack

**[Sensible MC](https://modrinth.com/modpack/sensible-modpack)**, para Fabric. Son 158 archivos: 135 mods y 23 librerías que esos mods necesitan. Lo elegimos por tres razones:

1. **Tiene de todo.** Muebles, cocina, construcciones, criaturas, mapas, chat de voz y muchos cambios pequeños al juego.
2. **Está al día.** Todos tienen versión para Minecraft 26.4, la que reproduce Horizon.
3. **La gente lo usa.** Lleva unas 182 000 descargas, y varios de sus mods tienen millones por su cuenta.

| Otros que miramos | Por qué no |
|---|---|
| Society: Sunlit Valley | Usa Forge y Minecraft 1.20.1. Además, sus máquinas y su economía son 304 scripts de una herramienta que no existe para Fabric 26.4 |
| Better MC | Es mucho más usado, pero su versión de Fabric se quedó en la 1.20.1 |
| Better Adventures+ | También más usado. Casi todo lo que agrega es visual, y probaría poco |

### ¿Por qué solo Fabric?

Un mod de Forge no solo se carga distinto: usa otra lista de avisos y otras clases. Haría falta otro cargador y otra capa igual de grande. Preferimos terminar una primero.

## Versiones congeladas

Trabajamos siempre con **Minecraft 26.4.1** y **la misma compilación de Horizon** (`fbf1ec3`, desde el 29 de diciembre de 2026), aunque salgan nuevas. Si las piezas se movieran a mitad del camino, no sabríamos si algo falló por nuestro cambio o por el de otros.

```mermaid
flowchart LR
  C["Versiones<br/>congeladas"] --> G["Un grupo de mods"] --> P["Todas las pruebas"] --> D{"¿Conviene<br/>actualizar?"}
  D -- "no" --> G
  D -- "sí" --> A["Actualizar y repetir<br/>todas las pruebas"] --> G
```

Solo se decide al terminar un grupo, nunca en medio.

**El último cambio.** Al cerrar la [fase 22](../fase-22/README.md) probamos la instalación en una carpeta vacía, y no terminó. Todo se descargaba, pero el lanzador se negaba a compilar: rush cambia el código del juego, y Horizon solo entrega ese código para las versiones de una lista que él firma. La lista guarda las tres más recientes, y la que usábamos (`0342a42`) ya no estaba. Pasamos a `fbf1ec3`, y [repetimos las pruebas](cambios.md#rush-pasa-a-una-versión-más-nueva-de-horizon).

**Va a volver a pasar.** Las versiones salen de la lista en pocos días. Cuando salga esta, una instalación nueva no terminará, aunque a quien ya la tiene le puede seguir funcionando. No buscamos cómo saltarnos la lista, porque es la que garantiza que el código es de Horizon. Quedan dos caminos: cambiar de versión cada tanto, o pedirle a Horizon que conserve alguna.

## ¿Cada mod cuesta menos?

**Sí, en lo que los mods agregan.** Separamos lo que un mod puede necesitar en 53 piezas, como "abrir una pantalla" o "mandar un mensaje". Una pieza se hace una vez y les sirve a todos.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="graficas/ruta-piezas-oscuro.svg">
  <img alt="Gráfica: los primeros diez mods piden 2,05 piezas nuevas cada uno; del 11 al 20, 0,63; del 21 al 30, 0,32; del 101 al 110, 0,03" src="graficas/ruta-piezas-claro.svg">
</picture>

*Esta medición es de Society, el primer pack que miramos. Con Sensible MC lo vimos en la práctica: Farmer's Delight tomó una fase entera, y los 35 mods siguientes entraron en otra.*

**No, en lo que los mods cambian.** Muchos modifican el código de Minecraft con [Mixins](glosario.md#de-los-mods), y ahí casi no hay nada en común. En Sensible MC, 90 de los 135 mods traen al menos uno. Cada función que cambian hay que conectarla con la de Horizon.

## La ruta

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="graficas/ruta-grupos-oscuro.svg">
  <img alt="Gráfica: hoy 84 de 135 mods tienen todas sus piezas; con archivos de datos, 95; con avisos de criaturas, 104; con datos del mundo, barcos y ropa, 118; con colores y edificios, 125; con criaturas, 127; con lo demás, 135" src="graficas/ruta-grupos-claro.svg">
</picture>

*Cómo leerla: tener las piezas es necesario, pero no alcanza. Antes de la [fase 13](../fase-13/README.md) eran 66.*

**¿Y cuántos de esos 84 hacen lo suyo?** Desde la [fase 14](../fase-14/README.md) ya no hay que adivinarlo: una prueba automática los juega en Minecraft y en Horizon, y compara. De los 88 que cargan juntos, 28 corren completos, 18 corren una parte y 1 ninguno de sus cambios. Los demás solo agregan cosas o datos. [La lista, mod por mod](../fase-14/resultados.md).

| Grupo | Estado | Qué hay que construir | Mods de ejemplo |
|---|---|---|---|
| **1 y 2** | ✅ [Fase 12](../fase-12/README.md): 36 mods, 33 funcionando | Varios mods a la vez, paquetes de datos, avisos del jugador | Beautify, Stoneworks, Visual Workbench, Gardener's Dream |
| **3** | ✅ [Fase 13](../fase-13/README.md): 4 mods probados, 10 más cargan | Mensajes entre cliente y servidor, comandos, teclas, dibujos en pantalla | AppleSkin, FallingTree, KleeSlabs |
| **Repaso** | En marcha. Ya están las criaturas ([fase 15](../fase-15/README.md)) y los bloques de siempre ([fase 16](../fase-16/README.md)), los animales cuestan la mitad ([fase 17](../fase-17/README.md)), y los mods cambian los golpes y las muertes ([fase 18](../fase-18/README.md)), los mapas ([fase 19](../fase-19/README.md)), lo que hace el jugador ([fase 20](../fase-20/README.md)) y lo que se ve ([fase 22](../fase-22/README.md)) | Lo que la [prueba automática](../fase-14/README.md#lo-que-falta) encontró en los mods que ya cargan | Crawl, Tax Free Levels |
| **4** | Las piezas ya están: los avisos de criaturas y el saludo ([fase 21](../fase-21/README.md)), y `/reload` y las pantallas ([fase 22](../fase-22/README.md)) | Avisos de criaturas, saludo entre las dos mitades, `/reload`, botones en las pantallas | Villager Names, Animal Weights, Universal Bone Meal, Penchant, ClientSort |
| **5** | | Datos guardados en el mundo, asientos y barcos, ropa | Serene Seasons, Trinkets, Old Cannons |
| **6** | | Colores, líneas en el mundo y construcciones | Simple Voice Chat, Damage Numbers, Not Enough Trials |
| **7** | | Criaturas nuevas | Carry On, Useless Reptile |
| **8** | | Lo que piden muy pocos: internet, sombreadores, líquidos | Enderscape, Lootr, Jade, Xaero's World Map |

El orden puede cambiar. Los Mixins se van conectando en cada grupo, según los mods que entren. Varias de estas piezas ya las resolvió otro proyecto con la misma licencia, y [nos apoyamos en él](horizon.md#qué-aprovechamos-de-su-código).

## Qué vamos a publicar

Sensible MC no permite volver a distribuirlo, así que **no lo vamos a copiar**. Publicaremos nuestra propia lista, con enlaces a la descarga oficial de cada mod, y crecerá con cada grupo que pase las pruebas. Solo entran los mods que funcionan.

Antes falta una instalación fácil: vale más que sumar mods que nadie más puede probar. Existe [una sola orden](../README.md#jugar-con-mods) para instalarlo, desde una terminal y solo en Linux, pero hoy no termina en un equipo nuevo. Lo primero es [pasar a una versión de Horizon que sí se pueda bajar](#versiones-congeladas). Después seguiremos por la pieza que más mods tenga detenidos, casi siempre de dibujo.

## Qué tan seguro es esto

- **Medido:** qué piezas y qué Mixins trae cada archivo, y las versiones y descargas que había en Modrinth el 25 de diciembre de 2026.
- **Probado a mano:** los grupos 1 y 2, cuatro mods del 3, siete que cambian criaturas tres que cambian bloques y cinco que cambian al jugador.
- **Probado con el robot:** 83 mods a la vez. Dice qué código corre, no cómo se ve.
- **Estimado por nosotros:** el orden y la dificultad de lo que sigue. Contar piezas leyendo archivos deja escapar cosas, y ya nos pasó: Armor Statues y Superflat World No Slimes parecían listos, pero lo que les falta está escondido en sus librerías.
