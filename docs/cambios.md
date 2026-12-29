# Registro de cambios

Lo pequeño que va cambiando entre una fase y otra. Las entregas grandes tienen su propia página, y están en el [README](../README.md).

## Diciembre de 2026

### Rush pasa a una versión más nueva de Horizon

El 29 de diciembre rush pasó de `0342a42` a `fbf1ec3`, siempre con Minecraft 26.4.1. La versión de antes salió de la lista de Horizon, y [ya no se podía instalar desde cero](ruta.md#versiones-congeladas). El cambio de versión está en [`horizon-mod.toml`](../mod/rush/horizon-mod.toml) y en [`mod/build.sh`](../mod/build.sh).

Repetimos las pruebas con la versión nueva:

| Qué | Resultado |
|---|---|
| Instalar en una carpeta vacía | Termina en unos 7 minutos, y el juego abre un mundo |
| [La ronda completa](#todas-las-pruebas-en-una-sola-ronda), con 104 mods a la vez | 410 comprobaciones bien, ninguna mal. Todo lo que decidió Java salió igual que en Minecraft puro |
| [Los cambios que los mods le hacen a Minecraft](../fase-14/README.md) | Corren 443 de 629. Antes eran 444 de 628. Siete mods varían en uno o dos cambios, unos para arriba y otros para abajo, y no buscamos la causa de cada uno |
| Los controles de la [fase 22](../fase-22/README.md) | Los cinco notan cuando se quita su cambio. Corrieron antes del arreglo de la olla, que está abajo |

La medición de los cambios volvió a dar ocho errores, los mismos ocho de antes: Better Copper Golem y Faster Copper Golem chocan entre sí, también en Minecraft puro.

En el camino aparecieron los dos errores que siguen. Ya están arreglados.

**Si reinicias el equipo.** Horizon anota cada juego que arma con el número que el sistema le da al disco. En algunos equipos, como el nuestro, que usa btrfs, ese número puede cambiar al reiniciar. Entonces el juego ya armado no abre con `mod/jugar.sh --directo` ni en las pruebas, y dice `isn't registered in … run-leases`. Pasa con las dos versiones de Horizon. No hemos probado si abrirlo con el lanzador, sin `--directo`, lo vuelve a anotar.

### Dos hilos ya no se pisan al abrir una pantalla

A veces, al preparar la pantalla de un horno o de un cofre, un mod fallaba con un error que decía que no había mundo. No pasaba siempre, y por eso costó encontrarlo.

En la capa de Java hay un solo «cliente» de Minecraft, y lo usan dos hilos. Uno lo hace avanzar: le pone el mundo un momento, y después se lo quita. El otro arma la pantalla. Si coincidían, un mod preguntaba si había mundo, le decían que sí, y cuando iba a usarlo ya no estaba. Ahora el primero espera a que la pantalla termine. El arreglo está en [`Pantallas.java`](../capa/java-pantalla/horizon/pantalla/Pantallas.java) y sirve para cualquier mod.

La prueba no espera a que coincidan por suerte: a mitad de armar un horno, hace que el otro hilo intente entrar. Sin el arreglo entra, y la prueba falla. Corre sin abrir el juego, con `bash fase-22/pantallas/sin-juego.sh`.

### La olla vacía y el comando que se perdía

Al pasar a la versión nueva de Horizon, la olla de Farmer's Delight dejó de aceptar la comida que le ponía un comando (`/data merge`). No era cosa de ese mod: le pasaba a cualquier bloque que guarda objetos por su cuenta.

Cuando un comando cambia un bloque así, rush mira qué cambió: las casillas que ve Horizon, o lo que guarda el mod. Antes, una olla vacía no traía lista de casillas. Ahora trae una lista vacía. Rush veía aparecer esa lista, creía que las casillas también habían cambiado, y ponía las de Horizon, vacías, encima de la comida. Ahora sabe que «sin lista» y «lista vacía» son lo mismo. Está en `que_cambio`, en [`bloques.rs`](../mod/rush/src/bloques.rs).

El control es la escena de la olla, `bash probar.sh 11:olla`: sin el arreglo, falla siempre.

También cambiamos cómo empiezan las escenas de la fase 11. Con el equipo ocupado, una vez se perdieron los primeros comandos, porque ese pedazo del mundo todavía no había cargado. Ahora la prueba repite el primer comando hasta que Horizon deja de contestar que ese lugar no está cargado.

**Lo que todavía falla.** Si el comando llega apenas se coloca la olla, antes de que Java la mire por primera vez, la comida se pierde. Lo probamos tres veces en cada versión de Horizon, y falló siempre en las dos: no viene del cambio de versión. Si Java ya la vio, el comando funciona.

### Revisar sin abrir el juego

[`comprobar.sh`](../comprobar.sh) revisa en unos 6 segundos lo que antes se notaba recién al jugar, o no se notaba:

- **Las firmas entre Rust y Java.** Rust nombra cada función de Java con un texto que el compilador no revisa. [`mod/firmas.py`](../mod/firmas.py) busca las 197 en los jars, y compara las 41 funciones que Java le pide a Rust. Una se escribe de otra forma y queda sin revisar: el programa dice cuál.
- **Los scripts y el código de Python**, con `shellcheck` y `ruff`. Solo cuentan los avisos que suelen ser fallas. Los 9 que ya estaban van en una lista, y uno más en el mismo archivo ya es una falla.

No reemplaza a `probar.sh`: aquí no se juega nada.

### Armar y probar tarda menos

Medimos cada orden del armado y de las pruebas, con 98 mods, para ver en qué se iba el tiempo.

| Qué | Antes | Ahora |
|---|---:|---:|
| Armar sin haber cambiado nada | 127 s | 4 s |
| Armar todo desde cero | 127 s | 100 s |
| Preparar un cambio en el código de Java | 5 s, a mano | 5 s, y `probar.sh` lo hace solo |
| La ronda completa de pruebas | 556 s | 377 s |

- **Lo que ya se hizo no se repite.** [`mod/build.sh`](../mod/build.sh) guarda lo que sale de cada paso junto con la huella de todo lo que usó. Si nada de eso cambió, lo copia. `REPETIR=1` lo hace todo de nuevo: lo comparamos, y el mod queda idéntico.
- **Lo que no depende de nada va a la vez.** Eran cinco programas, varios en fila, y uno compilaba lo mismo por segunda vez.
- **Los extractores escriben siempre en el mismo orden.** Antes cambiaba en cada corrida, y eso obligaba a compilar el juego sin motivo.
- **El juego adelanta el reloj.** Una prueba que esperaba 15 segundos a que las criaturas vivieran un rato ahora le pide al juego que haga esos 300 ticks tan rápido como pueda. Las criaturas viven lo mismo.
- **Se abre el juego 6 veces en vez de 8**, y la siguiente partida empieza mientras el árbitro revisa la anterior.

No se quitó ninguna prueba: son las mismas 278, y el árbitro compara lo mismo. Desde la [fase 20](../fase-20/README.md) son 341, con la [21](../fase-21/README.md) fueron 383, y con la [22](../fase-22/README.md) son 410. En esa página dice 411 porque se contó también un aviso de error, que solo se escribe cuando algo falla. Tres fallaban a veces con el equipo ocupado, porque dependían de que algo pasara en un momento exacto. Dos ahora insisten hasta unos segundos, y la otra ya no exige a qué altura está el jugador, que se revisa en otra prueba.

```bash
bash probar.sh fallos               # solo las escenas que fallaron la última vez
ARMAR=igual bash probar.sh 13:losas # arma con los mismos mods de antes, y prueba esa escena
```

Lo que no se pudo bajar: un cambio en el código de Rust cuesta unos 45 segundos. Un tercio es el lanzador de Horizon leyendo el código del juego, y el resto, compilar las funciones que tocamos.

### Instalar con una sola orden

[`instalar.sh`](../instalar.sh) busca tu Minecraft, baja los mods probados y arma el juego. Después, [`mod/jugar.sh`](../mod/jugar.sh) lo abre con el lanzador oficial de Horizon, que pide una cuenta con Minecraft. Quien desarrolla puede saltarse ese paso con `--directo`.

Horizon retira sus versiones en pocos días, y cuando sale la que usa rush, una instalación nueva no termina. [Por qué pasa](ruta.md#versiones-congeladas).

### Todas las pruebas en una sola ronda

Cada fase tenía sus pruebas y pedía armar el juego con sus propios mods. Ahora se arma una vez, con todos juntos, y [`probar.sh`](../probar.sh) corre las de las fases 11, 12, 13, 15, 16, 18, 19, 20, 21 y 22. Al principio tardaba unos diez minutos, y luego bajó a poco más de seis. Con las fases 20 a 22, y una sola partida a la vez para no llenar la memoria, son 26 minutos. Con cada fase por su lado eran unos veinticinco.

```bash
bash probar.sh               # todas
bash probar.sh 13 16         # solo las de esas fases
bash probar.sh 13:losas      # solo una escena
```

También es una prueba más dura: cada mod corre con otros 97 al lado, como en un modpack. El arreglo de abajo salió de la primera ronda.

### Ya no hay que compilar Horizon entero

Para jugar con mods había que compilar Horizon completo una vez, más de media hora, solo para obtener el programa que saca los datos de tu Minecraft. Ahora [`mod/datos.sh`](../mod/datos.sh) compila nada más ese programa. Tarda menos de un minuto, y `mod/build.sh` lo llama solo. Las pruebas sí siguen necesitando la [fase 8](../fase-8/README.md), porque de ahí sale el programa que maneja el juego desde afuera.

### Los mods ya saben en qué hilo están

Con Roughly Enough Items puesto, ningún mod se enteraba de las teclas. REI pregunta primero si está en el hilo que dibuja, y Minecraft contestaba que no, porque aquí la ventana la abre Horizon. Ahora contesta bien, para cualquier mod que lo pregunte.
