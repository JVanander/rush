#!/usr/bin/env python3
"""Dibuja las gráficas de los README a partir de los datos medidos.

Para actualizarlas: cambia los números de abajo y corre
    python3 docs/graficas/generar.py
No necesita ninguna librería. Hace una versión clara y una oscura de cada una.
"""
import json
from pathlib import Path

AQUI = Path(__file__).parent
TEMAS = {
    "claro": dict(fondo="#ffffff", tinta="#191919", suave="#666666", reja="#e7e7e7", eje="#c2c2c2", azul="#257de0", gris="#a3a3a3", naranja="#f47230", verde="#00b894"),
    "oscuro": dict(fondo="#191919", tinta="#efefef", suave="#9c9c9c", reja="#303030", eje="#474747", azul="#338ced", gris="#7a7a7a", naranja="#e76624", verde="#00a888"),
}

# ---- Datos (Ryzen 7 4700U, Linux, OpenJDK 25) ----
# fase-2: bash run.sh  y  bash run.sh --sin-mods, línea "vida de #0 en cada tick"
VIDA_CON_MOD = [6.0, 5.5, 5.0, 4.5, 4.0, 3.5, 3.0, 2.5, 2.0]
VIDA_SIN_MOD = [6.0] * 9

# fase-7: el ejemplo de  bash run.sh  y  bash run.sh --sin-mods, columna "distancia a la vaca"
VACA_CON_MOD = [4.0, 5.0, 6.9, 12.1, 16.4, 18.5, 18.9]
VACA_SIN_MOD = [4.0, 4.0, 5.9, 7.8, 9.9, 12.1, 12.9]

# fase-10: mod/run.sh --jugador, distancia entre la vaca y el jugador cada 10 ticks, hasta antes de la caída
TRIGO = [8.0, 7.49, 6.69, 5.38, 4.04, 2.72, 2.32, 2.32, 2.32, 2.55, 3.4, 4.18, 4.94, 5.71, 6.24, 4.95, 3.62, 2.31, 2.16, 2.16, 2.16, 2.16, 2.16,
         2.16, 2.26, 4.23, 6.27, 6.41, 6.41, 6.41, 6.41, 2.86, 4.68, 6.6, 3.76, 3.96, 4.21, 4.21, 4.62, 5.49]
# Los momentos, en ticks: qué hace el jugador
TRIGO_PASOS = [(16, "saca", "trigo"), (88, "se", "aleja"), (219, "guarda el", "trigo y se va"), (309, "la", "golpea")]

# fase-3: lo escribe fase-3/medir.sh
FASE3 = {p["pack"]: p for p in json.loads((AQUI / "../../fase-3/resultados.json").read_text())["packs"]}
C = FASE3["Create+"]


def por_ciento(n, total):
    return f"{100 * n / total:.0f} %"


# (archivo, título, subtítulo, [(etiqueta, valor, texto del valor, resaltar)])
BARRAS = [
    ("fase-2-costo", "Leer la vida cuesta unas 3 veces más, pero sigue siendo muy poco",
     "Nanosegundos por getHealth(). Punto medio de varias corridas; menos es mejor.",
     [("Minecraft puro", 3.2, "3,2 ns", False), ("Vida en Rust", 10.4, "10,4 ns", True)]),
    ("fase-4-costo", "Leer un ítem de un inventario en Rust tarda entre 2 y 3 veces más",
     "Nanosegundos por getItem(i).getCount(). Punto medio de cinco corridas; menos es mejor.",
     [("Minecraft puro", 2.2, "2,2 ns", False), ("Con la capa, en Java", 2.8, "2,8 ns", False), ("Con la capa, en Rust", 5.7, "5,7 ns", True)]),
    ("fase-5-costo", "Prestar los datos cuesta mucho menos que ejecutar el código",
     "Nanosegundos por criatura en cada tick. Punto medio de cinco corridas; menos es mejor.",
     [("Prestar y recoger 5 datos", 78, "78 ns", True), ("Copiar 100 datos más", 190, "190 ns", True), ("El tick() de Minecraft", 4000, "4000 ns", False)]),
    ("fase-6-costo", "Con el mundo en Rust, una criatura tarda más o menos lo mismo",
     "Microsegundos por criatura en cada tick. Punto medio de cinco corridas, que varían más que esta diferencia.",
     [("Minecraft puro", 14.3, "14,3 µs", False), ("Con el mundo en Rust", 14.1, "14,1 µs", True)]),
    ("fase-7-costo", "Pensar cuesta más o menos lo mismo con los datos en Rust o en Java",
     "Microsegundos por criatura en cada tick. Punto medio de cinco corridas, que varían más que esta diferencia.",
     [("Minecraft puro", 24.6, "24,6 µs", False), ("Con datos en Rust", 23.5, "23,5 µs", True)]),
    ("fase-1-lote", "Llamar a Java una sola vez para todos es unas 10 veces más barato",
     "Nanosegundos por horno, tick() con un Mixin. Una corrida; menos es mejor.",
     [("Una llamada por horno", 92.8, "93 ns", False), ("Una llamada para todos", 9.46, "9,5 ns", True)]),
    ("ruta-piezas", "Cada mod nuevo pide menos piezas que no tengamos",
     "Piezas nuevas que pide cada mod, en promedio. Los 153 mods de contenido de Society, en 300 órdenes al azar.",
     [("Los 10 primeros", 2.05, "2,05", True), ("Del 11 al 20", 0.63, "0,63", True), ("Del 21 al 30", 0.32, "0,32", True), ("Del 101 al 110", 0.03, "0,03", True)]),
    # local/sensible/medir.py, sobre los 135 mods de Sensible MC. Cada barra suma las piezas de las anteriores.
    ("ruta-grupos", "Con cada grupo de piezas, más mods del modpack las tienen todas",
     "De los 135 mods de Sensible MC, cuántos encuentran hecha cada pieza que piden. No dice cuántos funcionan.",
     [("Hoy", 84, "84", True), ("+ archivos de datos", 95, "95", False), ("+ avisos de criaturas", 104, "104", False), ("+ mundo, barcos y ropa", 118, "118", False),
      ("+ colores y edificios", 125, "125", False), ("+ criaturas", 127, "127", False), ("+ lo demás", 135, "135", False)]),
    # fase-14/resultados.md, sobre los 83 mods.
    ("fase-14-mods", "Qué hace cada mod en Horizon, comparado con Minecraft",
     "83 mods cargados a la vez, con la misma partida en los dos juegos.",
     [("Corre todo", 9, "9", True), ("Corre una parte", 19, "19", False), ("Sus cambios no corren", 14, "14", False),
      ("Solo agrega cosas", 14, "14", False), ("Solo datos", 25, "25", False), ("Falta provocarlo", 2, "2", False)]),
    # Los resultados.md de cada fase: la suma de «Cambios».
    ("fase-20-avance", "Dos de cada tres cambios de los mods ya corren en Horizon",
     "De cada 100 cambios que los mods le hacen a Minecraft, cuántos corren, según la prueba automática.",
     [("Fase 14", 31.7, "32 %", False), ("Fase 15: criaturas", 36.9, "37 %", False), ("Fase 16: bloques", 41.0, "41 %", False), ("Fase 18: golpes", 44.1, "44 %", False),
      ("Fase 19: mapas", 46.6, "47 %", False), ("Fase 20: el jugador", 66.0, "66 %", True)]),
    # fase-17/medir.sh, con 97 mods. Promedio de tres partidas de cada una, alternadas.
    ("fase-17-tick", "Los animales de los mods cuestan ahora la mitad",
     "Milisegundos por tick en un mundo recién creado, con los mismos 97 mods. Minecraft tiene 50 para cada tick.",
     [("Antes", 29.7, "29,7 ms", False), ("Ahora", 22.7, "22,7 ms", True), ("Sin animales en Java", 15.4, "15,4 ms", False)]),
    ("fase-1-memoria", "Compartir memoria es unas 12 veces más rápido que preguntar dato por dato",
     "Nanosegundos para leer 200 campos que viven en Rust. Una corrida; menos es mejor.",
     [("Una llamada por campo", 1469, "1469 ns", False), ("Memoria compartida", 126.7, "127 ns", True)]),
    ("fase-3-tamano", "Los mods cambian pocos métodos, pero esos métodos usan muchos otros",
     "Parte de la lógica de Minecraft que hace falta para los Mixins de Create+",
     [(nombre, 100 * n / t, por_ciento(n, t), nombre == "Métodos cambiados") for nombre, n, t in (
         ("Métodos cambiados", C["ganchos"]["logica"], C["minecraft"]["metodos"]),
         ("Métodos que llaman", C["llamadasDeVuelta"], C["minecraft"]["metodos"]),
         ("Campos que usan", C["campos"]["tabla"], C["minecraft"]["campos"]),
         ("Si todo queda en Java", C["siTodoCorreEnJava"]["metodos"], C["minecraft"]["metodos"]))]),
]


def texto(x, y, s, color, tam=13, ancla="start", peso=400):
    return (f'<text x="{x:.1f}" y="{y:.1f}" fill="{color}" font-size="{tam}" '
            f'text-anchor="{ancla}" font-weight="{peso}">{s}</text>')


def lienzo(ancho, alto, titulo, subtitulo, t, partes):
    return "\n".join([
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {ancho} {alto}" width="{ancho}" height="{alto}" '
        f'role="img" font-family="system-ui, -apple-system, Segoe UI, Roboto, sans-serif">',
        f"<title>{titulo}</title>",
        f'<rect width="{ancho}" height="{alto}" rx="8" fill="{t["fondo"]}"/>',
        texto(24, 34, titulo, t["tinta"], 16, peso=600),
        texto(24, 56, subtitulo, t["suave"], 13),
        *partes, "</svg>", ""])


def barras(titulo, subtitulo, datos, t):
    x0, largo, y = 200, 420, 84
    maximo = max(d[1] for d in datos)
    p = []
    for etiqueta, valor, escrito, resaltar in datos:
        w = largo * valor / maximo
        color = t["azul"] if resaltar else t["gris"]
        p.append(texto(x0 - 12, y + 16, etiqueta, t["tinta"], 13, "end"))
        # Recta en la base y redondeada en la punta.
        p.append(f'<path d="M{x0} {y}h{w - 4:.1f}a4 4 0 0 1 4 4v14a4 4 0 0 1 -4 4h-{w - 4:.1f}z" fill="{color}"/>')
        p.append(texto(x0 + w + 8, y + 16, escrito, t["tinta"], 13, peso=600))
        y += 36
    p.append(f'<line x1="{x0}" x2="{x0}" y1="76" y2="{y - 6}" stroke="{t["eje"]}"/>')
    return lienzo(720, y + 10, titulo, subtitulo, t, p)


def vida(t):
    x0, y0, w, h = 56, 270, 540, 180
    px = lambda i: x0 + w * i / 8
    py = lambda v: y0 - h * v / 7
    p = []
    for v in range(0, 7, 2):
        p.append(f'<line x1="{x0}" x2="{x0 + w}" y1="{py(v):.1f}" y2="{py(v):.1f}" stroke="{t["eje" if v == 0 else "reja"]}"/>')
        p.append(texto(x0 - 10, py(v) + 4, v, t["suave"], 12, "end"))
    for i in range(9):
        p.append(texto(px(i), y0 + 20, i, t["suave"], 12, "middle"))
    p.append(texto(x0 + w / 2, y0 + 42, "Ticks", t["suave"], 12, "middle"))
    for serie, color, nombre in ((VIDA_SIN_MOD, t["gris"], "Sin el mod: 6"), (VIDA_CON_MOD, t["azul"], "Con el mod: 2")):
        puntos = " ".join(f"{px(i):.1f},{py(v):.1f}" for i, v in enumerate(serie))
        p.append(f'<polyline points="{puntos}" fill="none" stroke="{color}" stroke-width="2" stroke-linejoin="round"/>')
        p.append(f'<circle cx="{px(8):.1f}" cy="{py(serie[8]):.1f}" r="5" fill="{color}" stroke="{t["fondo"]}" stroke-width="2"/>')
        p.append(texto(px(8) + 12, py(serie[8]) + 4, nombre, t["tinta"], 13, peso=600))
    return lienzo(720, 326, "El mod quita medio punto de vida por tick, y Rust lo ve",
                  "Vida de la entidad #0, leída en la memoria de Rust", t, p)


def lineas(titulo, subtitulo, ejex, series, maxx, maxy, pasox, pasoy, t):
    """series: [(nombre, color, puntos, corrimiento de la etiqueta)]"""
    x0, y0, w, h = 60, 290, 510, 200
    px = lambda v: x0 + w * v / maxx
    py = lambda v: y0 - h * v / maxy
    p = []
    for v in range(0, maxy + 1, pasoy):
        p.append(f'<line x1="{x0}" x2="{x0 + w}" y1="{py(v):.1f}" y2="{py(v):.1f}" stroke="{t["eje" if v == 0 else "reja"]}"/>')
        p.append(texto(x0 - 10, py(v) + 4, v, t["suave"], 12, "end"))
    for v in range(0, maxx + 1, pasox):
        p.append(texto(px(v), y0 + 20, v, t["suave"], 12, "middle"))
    p.append(texto(x0 + w / 2, y0 + 42, ejex, t["suave"], 12, "middle"))
    for nombre, color, puntos, dy in series:
        pts = " ".join(f"{px(a):.1f},{py(b):.1f}" for a, b in puntos)
        p.append(f'<polyline points="{pts}" fill="none" stroke="{t[color]}" stroke-width="2" stroke-linejoin="round"/>')
        a, b = puntos[-1]
        p.append(f'<circle cx="{px(a):.1f}" cy="{py(b):.1f}" r="5" fill="{t[color]}" stroke="{t["fondo"]}" stroke-width="2"/>')
        p.append(texto(px(a) + 10, py(b) + 4 + dy, nombre, t["tinta"], 13, peso=600))
    return lienzo(720, 346, titulo, subtitulo, t, p)


def trigo(t):
    x0, y0, w, h = 60, 316, 620, 200
    px = lambda tick: x0 + w * tick / 400
    py = lambda v: y0 - h * v / 8
    p = []
    for v in range(0, 9, 2):
        p.append(f'<line x1="{x0}" x2="{x0 + w}" y1="{py(v):.1f}" y2="{py(v):.1f}" stroke="{t["eje" if v == 0 else "reja"]}"/>')
        p.append(texto(x0 - 10, py(v) + 4, v, t["suave"], 12, "end"))
    for seg in range(0, 21, 4):
        p.append(texto(px(seg * 20), y0 + 20, seg, t["suave"], 12, "middle"))
    p.append(texto(x0 + w / 2, y0 + 42, "Segundos", t["suave"], 12, "middle"))
    for tick, uno, dos in TRIGO_PASOS:
        p.append(f'<line x1="{px(tick):.1f}" x2="{px(tick):.1f}" y1="80" y2="{y0}" stroke="{t["eje"]}" stroke-dasharray="3 4"/>')
        p.append(texto(px(tick) + 6, 90, uno, t["tinta"], 12))
        p.append(texto(px(tick) + 6, 105, dos, t["tinta"], 12))
    pts = " ".join(f"{px(10 * i):.1f},{py(v):.1f}" for i, v in enumerate(TRIGO))
    p.append(f'<polyline points="{pts}" fill="none" stroke="{t["azul"]}" stroke-width="2" stroke-linejoin="round"/>')
    return lienzo(720, 372, "La vaca te sigue mientras llevas trigo, y huye si la golpeas",
                  "Bloques entre la vaca y el jugador. Arriba, lo que hace el jugador en cada momento", t, p)


def crecimiento(t):
    return lineas("Cada mod nuevo pide menos campos nuevos que el anterior",
                  "Campos distintos de Minecraft que usan los Mixins, según cuántos mods haya",
                  "Mods en el pack", [(n, c, FASE3[n]["crecimiento"]["campos"], dy) for n, c, dy in
                                      (("Create+", "azul", -10), ("Society", "naranja", 0), ("Cobbleverse", "verde", 14))],
                  350, 1600, 50, 400, t)


def cobertura(t):
    total = C["mods"]["tocanLaLogica"]
    return lineas("Hay que conectar casi todos los campos para completar los mods",
                  f"Mods de Create+ con todos sus campos listos, de {total} cuyos Mixins tocan la lógica del juego",
                  "Campos conectados, empezando por los más usados",
                  [(f"{total} mods", "azul", C["cobertura"], 0)], 1500, 80, 250, 20, t)


def vaca(t):
    puntos = lambda v: [(20 * i, d) for i, d in enumerate(v)]
    return lineas("Con el mod, la vaca sale corriendo", "Bloques entre la vaca y el zombi, leídos en la memoria de Rust", "Ticks",
                  [("Sin el mod: 12,9", "gris", puntos(VACA_SIN_MOD), 0), ("Con el mod: 18,9", "azul", puntos(VACA_CON_MOD), 0)], 120, 20, 20, 5, t)


for tema, t in TEMAS.items():
    (AQUI / f"fase-2-vida-{tema}.svg").write_text(vida(t), encoding="utf-8")
    (AQUI / f"fase-7-vaca-{tema}.svg").write_text(vaca(t), encoding="utf-8")
    (AQUI / f"fase-10-trigo-{tema}.svg").write_text(trigo(t), encoding="utf-8")
    (AQUI / f"fase-3-crecimiento-{tema}.svg").write_text(crecimiento(t), encoding="utf-8")
    (AQUI / f"fase-3-cobertura-{tema}.svg").write_text(cobertura(t), encoding="utf-8")
    for archivo, titulo, sub, datos in BARRAS:
        (AQUI / f"{archivo}-{tema}.svg").write_text(barras(titulo, sub, datos, t), encoding="utf-8")
print("Gráficas listas en", AQUI)
