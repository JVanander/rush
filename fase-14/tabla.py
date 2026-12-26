#!/usr/bin/env python3
"""Compara qué código de cada mod corrió en Minecraft y en Horizon, con la misma vuelta.

    python3 tabla.py SALIDA... [--mod id] [--json archivo] [--md archivo]

En cada SALIDA hay cuatro archivos: minecraft.cuenta y horizon.cuenta (del contador), y robot.txt y
horizon.pasos (a qué hora empezó cada paso). Con --mod muestra, método por método, lo que falta de ese mod.
Con --md escribe la tabla de resultados.md, con todos los mods de mod/build/mods.txt.
"""
import bisect, collections, json, os, re, sys, zipfile

AQUI = os.path.dirname(os.path.abspath(__file__))


def leer(cuenta, pasos):
    """método -> [veces, en qué paso corrió por primera vez]"""
    horas, nombres = [], []
    for l in open(pasos):
        t = l.rstrip("\n").split(" ", 2)
        if len(t) > 2 and t[1] == "paso": horas.append(int(t[0])); nombres.append(t[2])
    clave, r = {}, {}
    for l in open(cuenta, errors="replace"):
        if l[:2] == "= ":
            _, n, k = l.rstrip("\n").split(" ", 2); clave[n] = k; r.setdefault(k, [0, None])
        elif l[:2] == "@ ":
            t = l.split(); i = bisect.bisect_right(horas, int(t[1])) - 1
            for x in t[2:]:
                n, v = x.split(":")
                if n in clave:
                    d = r[clave[n]]; d[0] += int(v)
                    if d[1] is None: d[1] = nombres[i] if i >= 0 else "al arrancar"
    return r


def comparar(salidas):
    """mod -> tipo -> método -> [veces en Minecraft, veces en Horizon, paso]"""
    m = collections.defaultdict(lambda: {"cambio": {}, "propio": {}})
    for s in salidas:
        for lado, (c, p) in enumerate((("minecraft.cuenta", "robot.txt"), ("horizon.cuenta", "horizon.pasos"))):
            for k, (veces, paso) in leer(f"{s}/{c}", f"{s}/{p}").items():
                mod, tipo, clase, metodo, mixin = k.split("|")
                metodo = re.sub(r"\$md\$[0-9a-f]{6}\$\d+", "", metodo)  # más letras de Mixin que cambian en cada arranque
                d = m[mod][tipo].setdefault((clase, metodo, mixin), [0, 0, None])
                d[lado] += veces
                if lado == 0 and d[2] is None: d[2] = paso
    return m


def es_cambio(metodo):
    """Mixin también copia métodos de ayuda, que no cambian nada por sí solos."""
    return metodo.split("(")[0].split("$")[0] in ("handler", "redirect", "modify", "localvar", "constant", "args", "wrapOperation", "wrapWithCondition", "wrapMethod", "modifyReturnValue", "modifyExpressionValue", "modifyReceiver")


def resumen(m):
    filas = {}
    for mod, d in m.items():
        f = {}
        for tipo in ("cambio", "propio"):
            x = {k: v for k, v in d[tipo].items() if tipo == "propio" or es_cambio(k[1])}
            en_mc = [k for k, v in x.items() if v[0]]
            f[tipo] = (len([k for k in en_mc if x[k][1]]), len(en_mc), len(x))
        filas[mod] = f
    return filas


GRUPOS = [("✅ Corre todo", "Todo lo que el mod cambió y corrió en Minecraft corrió también en Horizon."),
          ("🟡 Corre una parte", "Unos cambios corren y otros no."),
          ("❌ Sus cambios no corren", "Carga sin errores, pero Horizon nunca pasa por donde el mod cambió algo."),
          ("🧱 Solo agrega cosas", "No toca el código de Minecraft: agrega bloques, objetos, comandos o avisos. Se cuenta su propio código."),
          ("❔ Falta provocarlo", "La vuelta no pasó por lo que cambia este mod, ni en Minecraft."),
          ("📦 Solo datos", "No trae código: recetas, botines o dibujos. Los revisa la fase 12.")]


def grupo(f):
    if not f: return 5
    (h, mc, todos), (ph, pmc, _) = f["cambio"], f["propio"]
    if not todos: return 3 if pmc else 5
    return 4 if not mc else 2 if not h else 0 if h == mc else 1


def markdown(r, archivo):
    """Las librerías van aparte: son los que otro mod pide para funcionar, y que no agregan ningún bloque."""
    fichas = []
    for jar in open(AQUI + "/../mod/build/mods.txt"):
        with zipfile.ZipFile(jar.strip()) as z: fichas.append(json.loads(z.read("fabric.mod.json").decode("utf-8", "replace"), strict=False))
    con_bloques = {b["id"].split(":")[0] for b in json.load(open(AQUI + "/../mod/build/fabric/contenido.json"))["bloques"]}
    pedidos = {k for d in fichas for k in d.get("depends", {})} - con_bloques
    grupos, librerias = collections.defaultdict(list), []
    for d in fichas:
        fila = (d.get("name", d["id"]).strip(), r.get(d["id"]))
        if pedidos & {d["id"], *d.get("provides", [])}: librerias.append(fila)
        else: grupos[grupo(fila[1])].append(fila)
    orden = lambda filas: sorted(filas, key=lambda t: t[0].lower())
    def tabla(w, filas):
        w.write("| Mod | Cambios | Código propio |\n|---|---|---|\n")
        for m, f in orden(filas):
            (a, b, _), (c, d, _) = f["cambio"], f["propio"]
            w.write(f"| {m} | {f'{a} de {b}' if b else '—'} | {f'{c} de {d}' if d else '—'} |\n")
    with open(archivo, "w") as w:
        w.write("# Qué corre de cada mod\n\nEsta página la escribe [`probar.sh`](probar.sh) con una partida de verdad. No se edita a mano. [Cómo leerla](README.md#cómo-leer-los-resultados).\n\n| Resultado | Mods | Qué quiere decir |\n|---|---|---|\n")
        for i, (n, q) in enumerate(GRUPOS): w.write(f"| {n} | **{len(grupos[i])}** | {q} |\n")
        w.write("\n- **Cambios:** los que el mod le hace al código de Minecraft. «3 de 5» es que en Minecraft corrieron 5, y en Horizon 3 de esos.\n- **Código propio:** lo mismo, con las funciones del mod.\n")
        for i, (n, _) in enumerate(GRUPOS):
            if not grupos[i]: continue
            w.write(f"\n## {n}\n\n")
            if i == 5: w.write(" · ".join(m for m, _ in orden(grupos[i])) + "\n")
            else: tabla(w, grupos[i])
        w.write("\n## Librerías\n\nNo hacen nada por sí solas: otros mods las piden.\n\n")
        tabla(w, [x for x in librerias if x[1]])
    return {GRUPOS[i][0]: len(grupos[i]) for i in range(len(GRUPOS))}


def main():
    a = sys.argv[1:]; md = a.pop(a.index("--md") + 1) if "--md" in a else None; mod = a.pop(a.index("--mod") + 1) if "--mod" in a else None; j = a.pop(a.index("--json") + 1) if "--json" in a else None
    m = comparar([x for x in a if not x.startswith("--")])
    if mod:
        for tipo in ("cambio", "propio"):
            print(f"== {mod}: {tipo}")
            for (c, me, mx), (x, y, paso) in sorted(m[mod][tipo].items(), key=lambda t: (t[1][2] or "~", t[0])):
                if x and not y: print(f"  FALTA {paso:12} {x:7}  {c.split('/')[-1]}.{me.split('(')[0]}")
                elif tipo == "cambio" and es_cambio(me): print(f"  {'bien ' if y and x else 'solo H' if y else '  –  '} {paso or '':12} {x:7} {y:7}  {c.split('/')[-1]}.{me.split('(')[0]}")
        return
    r = resumen(m)
    if md: print(markdown(r, md))
    if j: json.dump(r, open(j, "w"), ensure_ascii=False, indent=1)
    print("mod | cambios a Minecraft que corrieron en Horizon / en Minecraft / todos | código propio, igual")
    for k, f in sorted(r.items(), key=lambda t: (t[1]["cambio"][1] == 0, t[1]["cambio"][0] / max(1, t[1]["cambio"][1]), t[0])):
        c, p = f["cambio"], f["propio"]; print(f"{k:34} {c[0]:3} / {c[1]:3} / {c[2]:3}    {p[0]:5} / {p[1]:5} / {p[2]:5}")
    falta = collections.defaultdict(set)
    for k, d in m.items():
        for (c, me, mx), (x, y, paso) in d["cambio"].items():
            if x and not y and es_cambio(me): falta[c.split("/")[-1]].add(k)
    print("\nclases donde más mods se quedan sin correr:"); [print(f"  {len(v):3}  {c}: {', '.join(sorted(v))[:150]}") for c, v in sorted(falta.items(), key=lambda t: -len(t[1]))[:25]]


if __name__ == "__main__": main()
