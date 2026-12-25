#!/usr/bin/env python3
"""Resume las mediciones de build/datos/ en resultados.json, que sí va al repositorio.

Las listas completas se quedan en build/. Aquí solo salen conteos y los
métodos y campos más usados.
"""
import json
import random
from collections import Counter
from pathlib import Path

AQUI = Path(__file__).parent

# Reemplazan el motor del juego o lo aceleran. El plan los deja fuera a propósito:
# Horizon ya hace ese trabajo en Rust.
RENDIMIENTO = set("""sodium embeddium rubidium iris oculus lithium radium canary c2me modernfix ferritecore
starlight scalablelux krypton entityculling immediatelyfast badoptimizations asyncparticles sodiumextra
embeddiumextra sodiumdynamiclights reesessodiumoptions moreculling cullleaves cullless_leaves enhancedblockentities
noisium vmp servercore saturn memoryleakfix alltheleaks indium nvidium threadtweak dynamicfps dynamic_fps
smoothboot clumps ksyxis distanthorizons euphoria_patcher sodiumoptionsapi sodium_extra sodiumoptionsmodcompat
fastbench fastsuite fastfurnace fastipping cull_leaves lmft exordium gpumemleakfix betterbiomeblend continuity
lambdynlights entity_texture_features entity_model_features reeses_sodium_options ebe zume flerovium
redirected redirector enhancedblockentities asyncpathfinding structure_layout_optimizer letmedespawn
fpsreducer packetfixer xlpackets connectivity spark sodium_dynamic_lights chloride""".split())


def es_cliente(x):
    return x.startswith(("net/minecraft/client/", "com/mojang/blaze3d", "com/mojang/renderpearl",
                         "com/mojang/realms", "net/minecraft/realms"))


def comunes(l):
    return {x for x in l if not es_cliente(x)}


def union(mods, *claves):
    r = set()
    for m in mods:
        for k in claves:
            r |= m[k]
    return r


def tipo(campo):
    d = campo.rsplit("|", 1)[1]
    if d in "ZBSCIJFD":
        return "numero"
    if d in ("Ljava/lang/String;", "Ljava/util/UUID;") or d.startswith("Lnet/minecraft/world/phys/Vec") or d == "Lnet/minecraft/core/BlockPos;":
        return "valor"
    return "objeto"


def corto(x):
    c, m, _ = x.split("|")
    return c.rsplit("/", 1)[1].replace("$", ".") + "." + m


def mas_usados(cuenta):
    """De más a menos usado; los empates, por nombre, para que el archivo no cambie en cada corrida."""
    return sorted(cuenta.items(), key=lambda t: (-t[1], t[0]))


def crecimiento(mods, claves, puntos=12, vueltas=200):
    """Cuántos elementos distintos hacen falta con 1, 2, 3... mods, en promedio de órdenes al azar."""
    azar = random.Random(1)
    suma = [0.0] * (len(mods) + 1)
    for _ in range(vueltas):
        vistos = set()
        for i, m in enumerate(azar.sample(mods, len(mods)), 1):
            for k in claves:
                vistos |= m[k]
            suma[i] += len(vistos)
    n = len(mods)
    xs = sorted({round(n * i / puntos) for i in range(puntos + 1)})
    return [[x, round(suma[x] / vueltas)] for x in xs]


salida = []
por_pack = {}
for ruta in sorted((AQUI / "build/datos").glob("*.json"), key=lambda p: int(p.stem)):
    d = json.loads(ruta.read_text())
    listas = ["ganchos", "camposMixin", "camposCuerpo", "llamadasMixin", "llamadasCuerpo", "camposCodigo", "llamadasCodigo", "reemplazos"]
    todos = [m for m in d["mods"] if m["clases"]]
    for m in todos:
        for k in listas:
            m[k + "Todo"] = set(m[k])
            m[k] = comunes(m[k])
    mods = [m for m in todos if m["id"].lower().replace("-", "_") not in RENDIMIENTO]
    mc_campos, mc_metodos = comunes(d["minecraftCampos"]), comunes(d["minecraftMetodos"])

    ganchos = union(mods, "ganchos")
    tabla = union(mods, "camposMixin", "camposCuerpo")
    tabla_y_codigo = tabla | union(mods, "camposCodigo")
    llamadas = union(mods, "llamadasMixin", "llamadasCuerpo")
    uso_ganchos = Counter(x for m in mods for x in m["ganchos"])
    uso_campos = Counter(x for m in mods for x in m["camposMixin"] | m["camposCuerpo"])

    # ¿Cuántos mods quedan cubiertos enteros si solo se conectan los N campos más usados?
    con_mixin = [m for m in mods if m["ganchos"] or m["camposMixin"]]
    orden = [c for c, _ in mas_usados(uso_campos)]
    cobertura = []
    for n in (0, 50, 100, 200, 400, 800, 1200, 1600, 2000, 3000):
        if n > len(orden) and n > 0 and cobertura and cobertura[-1][0] == len(orden):
            break
        n = min(n, len(orden))
        listos = set(orden[:n])
        cobertura.append([n, sum((m["camposMixin"] | m["camposCuerpo"]) <= listos for m in con_mixin)])

    curva_g = crecimiento(mods, ["ganchos"])
    curva_c = crecimiento(mods, ["camposMixin", "camposCuerpo"])
    r = {
        "pack": d["pack"],
        "mods": {
            "analizados": len(d["mods"]), "saltados": len(d["saltados"]), "conCodigo": len(todos),
            "deRendimiento": len(todos) - len(mods), "medidos": len(mods),
            "sinMixins": sum(m["mixins"] == 0 for m in mods),
            "soloCliente": sum(m["mixins"] > 0 and not m["ganchos"] and not m["camposMixin"] for m in mods),
            "tocanLaLogica": len(con_mixin),
            "necesitanObjetos": sum(any(tipo(x) != "numero" for x in m["camposMixin"] | m["camposCuerpo"]) for m in con_mixin),
        },
        "selectores": {"total": sum(m["selectores"] for m in todos), "sinResolver": sum(m["sinResolver"] for m in todos)},
        "minecraft": {"metodos": len(mc_metodos), "campos": len(mc_campos)},
        "ganchos": {"logica": len(ganchos), "conRendimiento": len(union(todos, "ganchos")),
                    "cliente": len({x for x in union(mods, "ganchosTodo") if es_cliente(x)}),
                    "deUnSoloMod": sum(v == 1 for v in uso_ganchos.values())},
        "campos": {"tabla": len(tabla), "pedidosPorMixins": len(union(mods, "camposMixin")),
                   "conCodigoNormal": len(tabla_y_codigo),
                   "porTipo": dict(sorted(Counter(tipo(x) for x in tabla).items())), "clases": len({x.split("|")[0] for x in tabla})},
        "llamadasDeVuelta": len(llamadas),
        "llamadasDeVueltaConCodigo": len(llamadas | union(mods, "llamadasCodigo")),
        "siTodoCorreEnJava": {"metodos": len(comunes(d["alcanceMetodos"]) & mc_metodos), "campos": len(comunes(d["alcanceCampos"]))},
        "crecimiento": {"ganchos": curva_g, "campos": curva_c},
        "cobertura": cobertura,
        "topGanchos": [[corto(x), n] for x, n in mas_usados(uso_ganchos) if "<" not in x][:12],
        "topCampos": [[corto(x), n] for x, n in mas_usados(uso_campos)[:12]],
    }
    por_pack[d["pack"]] = (ganchos, tabla, mc_campos)
    salida.append(r)

# ¿Se repite lo mismo entre packs? Solo se comparan packs de más de 100 mods.
grandes = [r["pack"] for r in salida if r["mods"]["medidos"] > 100]
cruces = []
for a in grandes:
    otros = set().union(*[por_pack[b][1] for b in grandes if b != a]) if len(grandes) > 1 else set()
    t = por_pack[a][1]
    cruces.append({"pack": a, "campos": len(t), "yaEnLosOtros": len(t & otros)})

(AQUI / "resultados.json").write_text(json.dumps({"packs": salida, "camposRepetidos": cruces}, ensure_ascii=False, indent=1) + "\n")
for r in salida:
    print(json.dumps({k: v for k, v in r.items()}, ensure_ascii=False))
print(json.dumps(cruces, ensure_ascii=False))
