#!/usr/bin/env python3
"""Cuenta qué parte de un pedazo de una foto es de un color.  mirar.py foto.png rojo|verde|azul|negro x0 y0 x1 y1 (en fracciones) -> por mil"""
import struct, sys, zlib


def leer(ruta):
    d = open(ruta, "rb").read()
    n, datos, ancho, alto, canales = 8, b"", 0, 0, 0
    while n < len(d):
        largo, tipo = struct.unpack(">I4s", d[n:n + 8])
        c = d[n + 8:n + 8 + largo]
        if tipo == b"IHDR":
            ancho, alto, _, color = struct.unpack(">IIBB", c[:10])
            canales = {2: 3, 6: 4}[color]
        elif tipo == b"IDAT":
            datos += c
        n += 12 + largo
    crudo, fila, filas, p = zlib.decompress(datos), bytearray(ancho * canales), [], 0
    for _ in range(alto):
        f, act = crudo[p], bytearray(crudo[p + 1:p + 1 + ancho * canales])
        p += 1 + ancho * canales
        for i in range(len(act)):
            a = act[i - canales] if i >= canales else 0
            b, c = fila[i], fila[i - canales] if i >= canales else 0
            if f == 1: act[i] = (act[i] + a) & 255
            elif f == 2: act[i] = (act[i] + b) & 255
            elif f == 3: act[i] = (act[i] + (a + b) // 2) & 255
            elif f == 4:
                q = a + b - c
                pa, pb, pc = abs(q - a), abs(q - b), abs(q - c)
                act[i] = (act[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        fila = act
        filas.append(act)
    return ancho, alto, canales, filas


COLORES = {
    "rojo": lambda r, g, b: r > 150 and g < 60 and b < 60,
    "verde": lambda r, g, b: g > 90 and g > r * 1.6 and g > b * 1.2,
    "azul": lambda r, g, b: b > 80 and b > r * 1.8 and b > g * 1.3,
    "negro": lambda r, g, b: r < 110 and g < 110 and b < 110,
}
ancho, alto, canales, filas = leer(sys.argv[1])
es = COLORES[sys.argv[2]]
x0, y0, x1, y1 = [float(v) for v in sys.argv[3:7]]
si = total = 0
for y in range(int(y0 * alto), int(y1 * alto)):
    for x in range(int(x0 * ancho), int(x1 * ancho)):
        si += es(*filas[y][x * canales:x * canales + 3])
        total += 1
print(si * 1000 // max(total, 1))
