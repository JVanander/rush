# El conversor: del mod de Java a un paquete de Horizon

Toma la lista de lo que uno o varios mods de Java registraron (`contenido.json`) y escribe un paquete de contenido de
Horizon con los mismos nombres. No copia nada de ellos: el paquete le dice a Horizon de qué jar sacar las
texturas, los modelos, los nombres y los sonidos.

```mermaid
flowchart LR
    M["mod.jar"] -->|"arranca en Java"| C["contenido.json"]
    C --> V["convertir.py"]
    D["datos de Minecraft<br/>que Horizon preparó"] -->|plantillas| V
    V --> P["paquete de Horizon"]
    M -->|"texturas, modelos, nombres"| H["Horizon"]
    P --> H
```

## Cómo elige la plantilla

En Horizon un bloque nuevo se declara diciendo a qué bloque de Minecraft se parece y en qué se diferencia.

1. Mira de qué clase de Minecraft hereda el bloque en Java. Si hereda de `CropBlock`, parte del trigo.
2. Si ningún bloque de esa clase encaja, prueba con los de sus clases hijas.
3. Si la clase no dice nada útil, parte de un bloque neutro, sin conducta propia.
4. Lo que la plantilla haga distinto (luz, formas, dureza, sonidos, herramientas) se declara estado por estado.

Una plantilla con propiedades que el bloque de Java no tiene queda descartada: los estados tienen que
coincidir uno a uno. No hay nombres de ningún mod en el código.

## Lo que un archivo no alcanza a decir

El modelo de un objeto a veces nombra código del mod: "¿se está cocinando algo?", o "este dibujo se arma
solo". Horizon no sabe contestar eso. El conversor deja anotado que la respuesta la da Java, y mientras
se juega lo resuelve [`ModeloDeObjeto.java`](../../capa/java-pantalla/horizon/pantalla/ModeloDeObjeto.java).
Así se ve la carne dentro de la sartén que llevas en la mano.

## Archivos

| Archivo | Qué hace |
|---|---|
| `convertir.py` | escribe el paquete y un informe con la plantilla de cada bloque y lo que no pudo traducir |
| `lista.py` | de `contenido.json` saca lo que el mod nativo registra al arrancar, y los objetos de Minecraft que el mod dejó distintos |
| `Menus.java` y `menus.sh` | abren cada menú del mod en Java para contar sus casillas y ver a cuáles llega una tolva |
| `clases_java.py` | lee del jar qué métodos reescribe cada clase del mod |
| `ver.sh` | abre Horizon sin ventana con el paquete y saca fotos |
| `muestrario.sh` | la escena por defecto: todos los bloques en filas y la pestaña creativa |
| `rechazos.py` | resume lo que Horizon dejó fuera |
| `estados.py` | comprueba que los estados de bloque sean los mismos que en Java |

## Uso

```bash
python3 convertir.py contenido.json DATOS paquete mod.jar [otro.jar] --menus menus.json
```

```bash
CONTENIDO=contenido.json bash ver.sh paquete fotos mod.jar [otro.jar]
```

`DATOS` es la carpeta que Horizon prepara a partir de Minecraft. `menus.json` es opcional: dice cuántas
casillas tiene cada menú, algo que solo se sabe al abrirlo en Java.
