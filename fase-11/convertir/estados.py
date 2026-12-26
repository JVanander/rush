"""¿Horizon tiene exactamente los mismos estados de bloque que Java?

    estados.py contenido.json DATOS_CON_MOD DATOS_SIN_MOD

La capa empareja los estados uno a uno por su nombre (`id[prop=valor,...]`): si falta o sobra
uno solo, no arranca. DATOS_CON_MOD son los datos que Horizon arma al cargar el paquete (no lo
que el paquete declara), y DATOS_SIN_MOD los de Minecraft solo.
"""
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path


def clave(nombre, props):
    return f"{nombre}[{','.join(sorted(f'{k}={v}' for k, v in props.items()))}]"


def de_horizon(carpeta):
    filas = json.loads((Path(carpeta) / "facts.json").read_text())["states"]
    return [clave(f[0], f[4].get("properties", {})) for f in filas]


def main():
    contenido = json.loads(Path(sys.argv[1]).read_text())
    java = [clave(b["id"], {k: str(v).lower() if isinstance(v, bool) else v for k, v in e["valores"].items()}) for b in contenido["bloques"] for e in b["estados"]]
    con, sin = de_horizon(sys.argv[2]), de_horizon(sys.argv[3])
    mal = 0
    if con[: len(sin)] != sin:
        mal += 1
        print("MAL: los estados de Minecraft cambiaron de número o de nombre")
    suyos = con[len(sin):]
    repetidos = [k for k, n in Counter(con).items() if n > 1]
    por_bloque = defaultdict(lambda: [0, 0])
    for k in set(java) - set(suyos):
        por_bloque[k.split("[")[0]][0] += 1
    for k in set(suyos) - set(java):
        por_bloque[k.split("[")[0]][1] += 1
    for b, (faltan, sobran) in sorted(por_bloque.items()):
        print(f"MAL: {b}: a Horizon le faltan {faltan} y le sobran {sobran}")
    if repetidos:
        print(f"MAL: repetidos: {repetidos[:5]}")
    bien = len(set(java) & set(suyos))
    print(f"estados: {len(sin)} de Minecraft sin cambios de lugar, {bien} de {len(java)} del mod emparejados, {len(suyos) - bien} de más")
    sys.exit(1 if mal or por_bloque or repetidos or len(java) != len(suyos) else 0)


if __name__ == "__main__":
    main()
