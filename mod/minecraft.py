#!/usr/bin/env python3
"""Reúne en una carpeta el Minecraft que necesita rush, sin tocar el tuyo.

    python3 minecraft.py CARPETA 26.4.1

El juego sale de tu propia copia: la del launcher oficial, la de Horizon, la de Modrinth App o la que diga MINECRAFT_DIR.
Lo que falte de sus librerías y sonidos se baja de Mojang, y el cargador de mods, de Fabric. Todo se comprueba con su huella.
"""
import concurrent.futures as cf, hashlib, json, os, pathlib, shutil, sys, urllib.request

CARGADOR = "0.20.1"  # la versión de Fabric Loader con la que se prueba rush
carpeta, version = pathlib.Path(sys.argv[1]).resolve(), sys.argv[2]
casa = pathlib.Path.home()
lugares = [pathlib.Path(p) for p in [os.environ.get("MINECRAFT_DIR", "")] if p] + [
    casa / ".minecraft",
    casa / ".local/share/horizon-launcher/minecraft",
    casa / ".local/share/ModrinthApp/meta",
    casa / ".var/app/com.modrinth.ModrinthApp/data/ModrinthApp/meta",
    casa / ".var/app/com.mojang.Minecraft/.minecraft",
]


def huella(ruta):
    with open(ruta, "rb") as f:
        return hashlib.file_digest(f, "sha1").hexdigest()


def poner(rel, sha1, url, otros=()):
    """Deja CARPETA/rel: enlazado a tu copia si ya lo tienes, y si no, descargado. Dice si hubo que bajarlo."""
    destino = carpeta / rel
    if destino.is_file() and (not sha1 or huella(destino) == sha1):
        return False
    destino.parent.mkdir(parents=True, exist_ok=True)
    destino.unlink(missing_ok=True)
    for l in [l / o for l in lugares for o in (rel, *otros)]:
        if l.is_file() and l.resolve() != destino and (not sha1 or huella(l) == sha1):
            destino.symlink_to(l.resolve())
            return False
    parcial = destino.with_name(destino.name + ".parte")
    with urllib.request.urlopen(url, timeout=60) as r, open(parcial, "wb") as f:
        shutil.copyfileobj(r, f)
    if sha1 and huella(parcial) != sha1:
        parcial.unlink()
        sys.exit(f"Lo que llegó de {url} no es el archivo esperado. Vuelve a intentarlo.")
    parcial.rename(destino)
    return True


def varios(que, lista):
    with cf.ThreadPoolExecutor(12) as grupo:
        bajados = sum(grupo.map(lambda a: poner(*a), lista))
    print(f"    {que}: {len(lista)}" + (f" ({bajados} descargados)" if bajados else ""), flush=True)


# El juego en sí nunca se descarga: tiene que ser el tuyo.
jar = f"versions/{version}/{version}.jar"
origen = next((l for l in [carpeta, *lugares] if (l / jar).is_file() and (l / jar).with_suffix(".json").is_file()), None)
if not origen:
    sys.exit(f"No encuentro Minecraft {version} en este equipo.\n"
             f"Ábrelo una vez con esa versión en el launcher oficial y vuelve a correr esto.\n"
             f"Si lo tienes en otra carpeta: MINECRAFT_DIR=/ruta/a/.minecraft")
datos = json.loads((origen / jar).with_suffix(".json").read_text())
if origen != carpeta:
    print(f"    Minecraft {version}, el de {origen}")
poner(jar, datos["downloads"]["client"]["sha1"], datos["downloads"]["client"]["url"])
json_ = (carpeta / jar).with_suffix(".json")
if not json_.is_file():
    shutil.copyfile((origen / jar).with_suffix(".json"), json_)


def en_linux(lib):
    reglas = lib.get("rules")
    if not reglas:
        return True
    va = False
    for r in reglas:
        if r.get("os", {}).get("name", "linux") == "linux":
            va = r["action"] == "allow"
    return va


libs = [l["downloads"]["artifact"] for l in datos["libraries"] if "artifact" in l.get("downloads", {}) and en_linux(l)]
varios("librerías", [("libraries/" + a["path"], a["sha1"], a["url"]) for a in libs])

servidor = datos["downloads"]["server"]
varios("programa del servidor", [(f"server-{version}.jar", servidor["sha1"], servidor["url"], (f"../server-jars/{version}.jar",))])

perfil = json.load(urllib.request.urlopen(f"https://meta.fabricmc.net/v2/versions/loader/{version}/{CARGADOR}/profile/json", timeout=60)) if not (carpeta / "fabric.json").is_file() \
    else json.loads((carpeta / "fabric.json").read_text())
piezas = []
for l in perfil["libraries"]:
    grupo, nombre, v = l["name"].split(":")[:3]
    ruta = f"{grupo.replace('.', '/')}/{nombre}/{v}/{nombre}-{v}.jar"
    piezas.append(("libraries/" + ruta, l.get("sha1"), l["url"].rstrip("/") + "/" + ruta))
varios("Fabric", piezas)
(carpeta / "fabric.json").write_text(json.dumps(perfil))

indice = datos["assetIndex"]
poner(f"assets/indexes/{indice['id']}.json", indice["sha1"], indice["url"])
objetos = json.loads((carpeta / f"assets/indexes/{indice['id']}.json").read_text())["objects"]
huellas = sorted({o["hash"] for o in objetos.values()})
varios("sonidos, letras e idiomas", [(f"assets/objects/{h[:2]}/{h}", h, f"https://resources.download.minecraft.net/{h[:2]}/{h}") for h in huellas])
