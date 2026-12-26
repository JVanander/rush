"""Pone el contenido de los mods de Java dentro de la ficha de rush: sus nombres y sus jars originales.

    python3 unir.py paquete/horizon-mod.toml rush/horizon-mod.toml

Horizon solo deja registrar recetas y tipos de bloque con un nombre propio (`farmersdelight:…`),
y dos mods no pueden compartirlo. Por eso el contenido no va en un mod aparte.
"""
import re, sys

paquete, rush = (open(p, encoding="utf-8").read() for p in sys.argv[1:3])
nombres = re.search(r"^namespaces = \[(.*)\]", paquete, re.M)[1]
tabla = re.search(r"^\[", rush, re.M).start()  # lo suelto va antes de la primera tabla
antes = rush[:tabla].rstrip()
if antes.splitlines()[-1].startswith("#"):  # el comentario es de la tabla
    corte = antes.rindex("\n\n") + 2
    antes, tabla = antes[:corte].rstrip(), corte
rush = f"{antes}\nnamespaces = [{nombres}]\n\n{rush[tabla:].strip()}\n\n{paquete[paquete.index('[[jar]]'):]}"
open(sys.argv[2], "w", encoding="utf-8").write(rush)
