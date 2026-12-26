"""Mira una foto del juego, para las pruebas de lo que se dibuja.

    python3 mirar.py cambio antes.png despues.png x0 y0 x1 y1     cuánto cambió ese rectángulo, de 0 a 100
    python3 mirar.py rojo foto.png x0 y0 x1 y1                    cuánto de él es rojo carne cruda

El rectángulo va en partes de la foto: 0.4 0.4 0.6 0.6 es el centro. Lee los PNG sin instalar nada."""
import struct, sys, zlib


def leer(archivo):
    b = open(archivo, "rb").read()
    p, datos = 8, b""
    while p < len(b):
        n, tipo = struct.unpack(">I4s", b[p:p + 8])
        if tipo == b"IHDR":
            ancho, alto, bits, color = struct.unpack(">IIBB", b[p + 8:p + 18])
        elif tipo == b"IDAT":
            datos += b[p + 8:p + 8 + n]
        p += n + 12
    if bits != 8 or color not in (2, 6):
        sys.exit("solo fotos de 8 bits en color")
    c = 3 if color == 2 else 4
    crudo, paso, arriba, filas = zlib.decompress(datos), ancho * c, bytearray(ancho * c), []
    for y in range(alto):
        filtro, f = crudo[y * (paso + 1)], bytearray(crudo[y * (paso + 1) + 1:(y + 1) * (paso + 1)])
        for i in range(paso if filtro else 0):
            a, u, d = f[i - c] if i >= c else 0, arriba[i], arriba[i - c] if i >= c else 0
            if filtro == 4:
                q = a + u - d
                pa, pu, pd = abs(q - a), abs(q - u), abs(q - d)
                m = a if pa <= pu and pa <= pd else u if pu <= pd else d
            else:
                m = (0, a, u, (a + u) // 2)[filtro]
            f[i] = f[i] + m & 255
        filas.append(f)
        arriba = f
    return ancho, alto, c, filas


def puntos(archivo, caja):
    ancho, alto, c, filas = leer(archivo)
    x0, y0, x1, y1 = caja
    for y in range(int(y0 * alto), int(y1 * alto)):
        for x in range(int(x0 * ancho), int(x1 * ancho)):
            yield filas[y][x * c:x * c + 3]


que, *resto = sys.argv[1:]
caja = [float(x) for x in resto[-4:]]
if que == "cambio":
    v = [max(abs(m - n) for m, n in zip(a, b)) > 24 for a, b in zip(puntos(resto[0], caja), puntos(resto[1], caja), strict=True)]
else:
    v = [r > 120 and r > 1.9 * g and r > 1.9 * b for r, g, b in puntos(resto[0], caja)]
print(round(100 * sum(v) / len(v)))
