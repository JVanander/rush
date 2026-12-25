#!/usr/bin/env python3
"""Dibuja las gráficas de los README a partir de los datos medidos.

Para actualizarlas: cambia los números de abajo y corre
    python3 docs/graficas/generar.py
No necesita ninguna librería. Hace una versión clara y una oscura de cada una.
"""
from pathlib import Path

AQUI = Path(__file__).parent
TEMAS = {
    "claro": dict(fondo="#ffffff", tinta="#191919", suave="#666666", reja="#e7e7e7", eje="#c2c2c2", azul="#257de0", gris="#a3a3a3"),
    "oscuro": dict(fondo="#191919", tinta="#efefef", suave="#9c9c9c", reja="#303030", eje="#474747", azul="#338ced", gris="#7a7a7a"),
}

# ---- Datos (Ryzen 7 4700U, Linux, OpenJDK 25) ----
# fase-2: bash run.sh  y  bash run.sh --sin-mods, línea "vida de #0 en cada tick"
VIDA_CON_MOD = [6.0, 5.5, 5.0, 4.5, 4.0, 3.5, 3.0, 2.5, 2.0]
VIDA_SIN_MOD = [6.0] * 9

# (archivo, título, subtítulo, [(etiqueta, valor, texto del valor, resaltar)])
BARRAS = [
    ("fase-2-costo", "Leer la vida cuesta unas 3 veces más, pero sigue siendo muy poco",
     "Nanosegundos por getHealth(). Punto medio de varias corridas; menos es mejor.",
     [("Minecraft puro", 3.2, "3,2 ns", False), ("Vida en Rust", 10.4, "10,4 ns", True)]),
    ("fase-1-lote", "Llamar a Java una sola vez para todos es unas 10 veces más barato",
     "Nanosegundos por horno, tick() con un Mixin. Una corrida; menos es mejor.",
     [("Una llamada por horno", 92.8, "93 ns", False), ("Una llamada para todos", 9.46, "9,5 ns", True)]),
    ("fase-1-memoria", "Compartir memoria es unas 12 veces más rápido que preguntar dato por dato",
     "Nanosegundos para leer 200 campos que viven en Rust. Una corrida; menos es mejor.",
     [("Una llamada por campo", 1469, "1469 ns", False), ("Memoria compartida", 126.7, "127 ns", True)]),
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


for tema, t in TEMAS.items():
    (AQUI / f"fase-2-vida-{tema}.svg").write_text(vida(t), encoding="utf-8")
    for archivo, titulo, sub, datos in BARRAS:
        (AQUI / f"{archivo}-{tema}.svg").write_text(barras(titulo, sub, datos, t), encoding="utf-8")
print("Gráficas listas en", AQUI)
