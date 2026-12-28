#!/usr/bin/env python3
"""Prepara una vuelta para que la jueguen los dos: la escrita a mano, o la que sale de lo que agrega cada mod.

    python3 vuelta.py general                               la de vuelta/general.txt
    python3 vuelta.py contenido.json [mod...] [--cuantos 12]  usa los bloques y objetos de cada mod

Escribe los renglones en la salida. "limpia" y "mano" son atajos, y aquí se cambian por comandos.
"""
import json, os, sys

AQUI = os.path.dirname(os.path.abspath(__file__))
LIMPIA = ["/tp @s 0.5 200 0.5", "/kill @e[type=!player]", "/fill -8 200 -8 8 206 8 air", "/fill -8 197 -8 8 199 8 stone", "/clear @s", "/kill @e[type=item]"]
INICIO = ["paso preparar", "/gamerule random_tick_speed 0", "/gamerule spawn_mobs false", "/gamerule advance_time false", "/gamerule advance_weather false",
          "/time set noon", "/weather clear", "/fill -8 197 -8 8 199 8 stone", *LIMPIA, "espera 1"]


def abrir(renglones):
    for l in renglones:
        l = l.strip()
        if l == "limpia": yield from LIMPIA
        elif l.startswith("mano "): yield "/item replace entity @s weapon.mainhand with " + l[5:]
        elif l and not l.startswith("#"): yield l


def contenido(c, solo, cuantos):
    """Un bloque y un objeto por cada clase distinta: los demás corren el mismo código."""
    objetos = {o["id"] for o in c["objetos"]}
    for m in c["mods"]:
        if solo and m["id"] not in solo: continue
        esp = tuple(e + ":" for e in m["espacios"])
        vistos, bloques, sueltos = set(), [], []
        for b in c["bloques"]:
            k = (b["clases"][0], tuple(sorted(b.get("cambia", []))))
            if b["id"].startswith(esp) and k not in vistos: vistos.add(k); bloques.append(b["id"])
        for o in c["objetos"]:
            k = o["clases"][0]
            if o["id"].startswith(esp) and "net.minecraft.world.item.BlockItem" not in o["clases"] and k not in vistos: vistos.add(k); sueltos.append(o["id"])
        if not bloques and not sueltos: continue
        yield f"paso {m['id']}"
        yield "limpia"
        for b in bloques[:cuantos]:
            yield "/setblock 0 200 3 air"
            if b in objetos:
                # Al colocar un cartel se abre su editor. Cerrarlo antes de intentar usar el bloque.
                yield from (f"mano {b}", "apunta 0.5 200 3.5", "usa", "mano air", "espera 0.15", "cierra")
            else: yield f"/setblock 0 200 3 {b}"
            yield from ("espera 0.1", "apunta 0.5 200.3 3.5", "usa", "espera 0.15", "cierra", "pega 0.2", "/setblock 0 200 3 air destroy")
        if sueltos: yield from ("limpia", "/summon cow 0.5 200 2.5 {NoAI:1b}", "/setblock 2 200 2 dirt")
        for o in sueltos[:cuantos]:
            yield from (f"mano {o}", "mira 180 -20", "usa 0.3", "cierra", "apunta 2.5 200.9 2.3", "usa", "apunta 0.5 200.8 2.5", "usa", "pega", "espera 0.1")


def main():
    a = sys.argv[1:]
    cuantos = int(a.pop(a.index("--cuantos") + 1)) if "--cuantos" in a else 12
    a = [x for x in a if x != "--cuantos"]
    r = open(f"{AQUI}/vuelta/{a[0]}.txt") if not a[0].endswith(".json") else contenido(json.load(open(a[0])), a[1:], cuantos)
    print("\n".join([*INICIO, *abrir(r), "paso fin", "espera 0.3"]))


if __name__ == "__main__": main()
