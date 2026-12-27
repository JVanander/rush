# Registro de cambios

Lo pequeño que va cambiando entre una fase y otra. Las entregas grandes tienen su propia página, y están en el [README](../README.md).

## Diciembre de 2026

### Instalar con una sola orden

[`instalar.sh`](../instalar.sh) busca tu Minecraft, baja los mods probados y arma el juego. Después, [`mod/jugar.sh`](../mod/jugar.sh) lo abre con el lanzador oficial de Horizon, que pide una cuenta con Minecraft. Quien desarrolla puede saltarse ese paso con `--directo`.

### Todas las pruebas en una sola ronda

Cada fase tenía sus pruebas y pedía armar el juego con sus propios mods. Ahora se arma una vez, con todos juntos, y [`probar.sh`](../probar.sh) corre las de las fases 11, 12, 13, 15 y 16 en unos diez minutos. Antes eran unos veinticinco.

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
