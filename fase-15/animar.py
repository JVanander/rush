"""Junta una carpeta de fotos en una animación. El nombre de cada foto dice cuándo se sacó: 07-1766790000123.png, en milisegundos.
    python3 animar.py CARPETA SALIDA.gif [ANCHO]
"""
import sys
from pathlib import Path
from PIL import Image

fotos = sorted(Path(sys.argv[1]).glob("*.png"))
ancho = int(sys.argv[3]) if len(sys.argv) > 3 else 640
cuando = [int(f.stem.split("-")[1]) for f in fotos]
ims = [Image.open(f).convert("RGB") for f in fotos]
ims = [m.resize((ancho, m.height * ancho // m.width), Image.LANCZOS) for m in ims]
# Los mismos colores para todas: si cada una tuviera los suyos, el pasto parpadearía.
muestra = ims[:: max(1, len(ims) // 20)]
hoja = Image.new("RGB", (ancho, ims[0].height * len(muestra)))
for k, m in enumerate(muestra): hoja.paste(m, (0, k * m.height))
colores = hoja.quantize(256, method=Image.Quantize.FASTOCTREE)
ims = [m.quantize(palette=colores, dither=Image.Dither.NONE) for m in ims]
dura = [max(20, b - a) for a, b in zip(cuando, cuando[1:])] + [1500]  # la última se queda un momento
ims[0].save(sys.argv[2], save_all=True, append_images=ims[1:], duration=dura, loop=0, optimize=True, disposal=1)
print(f"{sys.argv[2]}: {len(ims)} fotos, {sum(dura) / 1000:.1f} s, {Path(sys.argv[2]).stat().st_size / 1e6:.1f} MB")
