# Registro de cambios

Lo pequeño que va cambiando entre una fase y otra. Las entregas grandes tienen su propia página, y están en el [README](../README.md).

## Diciembre de 2026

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

No se quitó ninguna prueba: son las mismas 278, y el árbitro compara lo mismo. Desde la [fase 20](../fase-20/README.md) son 341, con la [21](../fase-21/README.md) fueron 383, y con la [22](../fase-22/README.md) son 411. Tres fallaban a veces con el equipo ocupado, porque dependían de que algo pasara en un momento exacto. Dos ahora insisten hasta unos segundos, y la otra ya no exige a qué altura está el jugador, que se revisa en otra prueba.

```bash
bash probar.sh fallos               # solo las escenas que fallaron la última vez
ARMAR=igual bash probar.sh 13:losas # arma con los mismos mods de antes, y prueba esa escena
```

Lo que no se pudo bajar: un cambio en el código de Rust cuesta unos 45 segundos. Un tercio es el lanzador de Horizon leyendo el código del juego, y el resto, compilar las funciones que tocamos.

### Instalar con una sola orden

[`instalar.sh`](../instalar.sh) busca tu Minecraft, baja los mods probados y arma el juego. Después, [`mod/jugar.sh`](../mod/jugar.sh) lo abre con el lanzador oficial de Horizon, que pide una cuenta con Minecraft. Quien desarrolla puede saltarse ese paso con `--directo`.

Desde el 29 de diciembre de 2026 no termina en un equipo nuevo: Horizon ya no entrega el código de la versión que usamos. [Qué falta para arreglarlo](ruta.md#versiones-congeladas).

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
