"""De contenido.json, lo que el mod nativo necesita saber al registrarse: una línea por cosa.

    python3 lista.py contenido.json [lanzables.json]      ->  bloque|mod:olla, objeto|mod:cuchillo, ...
"""
import json, sys

c = json.load(open(sys.argv[1], encoding="utf-8"))
nombre = lambda x: x if isinstance(x, str) else x["id"]
for clase, clave in ("bloque", "bloques"), ("objeto", "objetos"), ("particula", "particulas"):
    for x in c[clave]:
        print(f"{clase}|{nombre(x)}")
for e in c["entidades_bloque"]:
    if e["bloques"]:  # las que un mod pone sobre bloques de Minecraft todavía no se conectan
        print(f"entidad|{e['id']}|{','.join(e['bloques'])}")
for i in c.get("tipos_componente", []):
    print(f"componente|{i}")
for x in c.get("cambios_a_minecraft", []):  # los objetos de siempre que el mod dejó distintos, como una sopa que ahora se apila
    print(f"cambio|{x['id']}|{json.dumps(x['componentes'])}")
for x in c.get("reemplazos", []):  # los objetos de siempre que ahora ponen el bloque de un mod
    print(f"reemplazo|{x['objeto']}|{x['bloque']}")
for t in c.get("pestanas", []):  # lo que un mod mete en una pestaña de Minecraft, y detrás de qué
    for x in [] if t.get("propia", True) else t["objetos"]:
        print(f"pestana|{t['id']}|{x['id']}|{x['despues_de']}")
for o in c.get("oficios", []):  # oficio|id|lugar=bloque[estado];...|conserva|busca|recoge|mira|sonido|nivel=ventas,...
    puestos = ";".join(f"{p['lugar']}={p['bloque']}[{'&'.join(f'{k}={v}' for k, v in p['estado'].items())}]" for p in o["puestos"])
    print("|".join(["oficio", o["id"], puestos, *(",".join(o[k]) for k in ("conserva", "busca", "recoge", "mira")), o.get("sonido", ""),
                    ",".join(f"{n}={v}" for n, v in o["ventas"].items())]))
for i in json.load(open(sys.argv[2], encoding="utf-8")) if len(sys.argv) > 2 else []:
    print(f"proyectil|{i}")
