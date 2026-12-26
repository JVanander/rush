#!/usr/bin/env python3
"""Convierte lo que uno o varios mods de Java registraron en un paquete de contenido de Horizon.

    convertir.py contenido.json DATOS SALIDA mod.jar [otro.jar...] [--menus menus.json] [--lanzables lanzables.json] [--carteles carteles.json] [--tomar assets/,data/]

- contenido.json  lo que los mods dijeron que agregan, al correr su arranque en Java
- mod.jar         los mods originales: de ahí Horizon toma texturas, modelos y nombres. Si dos traen
                  el mismo archivo, gana el último
- DATOS           los datos de Minecraft que Horizon ya preparó (de ahí salen las plantillas)
- SALIDA          la carpeta del paquete; se borra y se vuelve a escribir
- --menus         cuántas casillas tiene cada menú, que solo se sabe al abrirlo en Java:
                  [{"id", "bloques": [...], "ranuras", "numeros", "resultados": [...]}]
- --lanzables     lo que vuela como una bola de nieve, y con qué objeto se ve: {"mod:tomate": "mod:tomate"}
- --carteles      el fondo del editor de cada cartel y el color con que empieza su letra:
                  {"mod:cartel": {"wood_type": "mod:roble", "sign_text_color": "white"}}
- --tomar         qué carpetas del jar usar; si no se dice, todo

En Horizon, un bloque nuevo se declara diciendo a qué bloque de Minecraft se parece (su
"plantilla") y en qué se diferencia. La plantilla la decide el código del mod: si su clase
hereda de CropBlock, se parte del trigo; si hereda de una valla, de una valla. Aquí no hay
ningún nombre de ningún mod.
"""
import argparse
import json
import re
import shutil
import sys
from collections import Counter, defaultdict
from pathlib import Path

from clases_java import Jares

# Cuando la clase del mod solo hereda de una clase base sin conducta, se busca una plantilla
# neutra: una que no haga nada por su cuenta y que al colocarla ya mire hacia donde debe.
NEUTRAS = ["Block", "RotatedPillarBlock", "GlazedTerracottaBlock"]
INERTE = "minecraft:stick"
# De estas clases heredan cosas demasiado distintas para sacar algo en claro.
SIN_CONDUCTA = {"Block", "BaseEntityBlock"}
# Si el mod escribe uno de estos métodos, decide él dónde vive su planta.
DONDE_VIVE = {"canSurvive", "mayPlaceOn"}


def casi(a, b):
    """Iguales, sin contar que Java escribe 2.4 como 2.4000000953674316."""
    if isinstance(a, bool) or isinstance(b, bool):
        return a is b
    if isinstance(a, (int, float)) and isinstance(b, (int, float)):
        return abs(a - b) <= 1e-5 * max(1, abs(a), abs(b))
    if isinstance(a, dict) and isinstance(b, dict):
        return a.keys() == b.keys() and all(casi(a[k], b[k]) for k in a)
    if isinstance(a, list) and isinstance(b, list):
        return len(a) == len(b) and all(casi(x, y) for x, y in zip(a, b))
    return a == b


def sonido(s):
    """Un juego de sonidos de bloque como una tupla que se puede comparar."""
    if not s:
        return None
    de = lambda es, en: (s.get(es) or s.get(en) or "")
    ids = [de(*p) for p in (("romper", "break"), ("pisar", "step"), ("poner", "place"), ("golpear", "hit"), ("caer", "fall"))]
    ids = [i.get("id") if isinstance(i, dict) else i for i in ids]
    return (*ids, round(s.get("volumen", s.get("volume", 1)), 3), round(s.get("tono", s.get("pitch", 1)), 3))


class Minecraft:
    """Los bloques y objetos de Minecraft, según los datos que Horizon preparó."""

    def __init__(self, datos):
        leer = lambda f: json.loads((datos / f).read_text())
        self.dibujos = datos / "assets"
        hechos, juego, conductas = leer("facts.json"), leer("gameplay-facts.json")["states"], leer("block-behaviours.json")
        self.objetos = leer("items.json")
        # Lo que trae todo objeto si nadie dice otra cosa (pila de 64, rareza común…): está en todos,
        # y su valor normal es el más repetido.
        comunes = set.intersection(*(set(o) for o in self.objetos.values())) - {"minecraft:item_model", "minecraft:item_name"}
        self.normal = {k: json.loads(Counter(json.dumps(o[k], sort_keys=True) for o in self.objetos.values()).most_common(1)[0][0]) for k in comunes}
        filas = defaultdict(list)
        for i, fila in enumerate(hechos["states"]):
            filas[fila[0]].append(i)
        self.bloques = {}
        for b in conductas["blocks"]:
            nombre = b["name"]
            props = defaultdict(list)
            estados = {}
            for i in filas[nombre]:
                valores = hechos["states"][i][4].get("properties", {})
                for k, v in valores.items():
                    if v not in props[k]:
                        props[k].append(v)
                estados[tuple(sorted(valores.items()))] = juego[i]
            d = hechos["defaults"][nombre]
            self.bloques[nombre] = {
                "clases": b["class"], "props": dict(props), "estados": estados, "base": juego[d],
                "agua": all(hechos["states"][i][2] for i in filas[nombre]) and not juego[d]["liquid"],
                "inicial": hechos["states"][d][4].get("properties", {}), "forma_cambia": b["dynamic_shape"],
            }
        self.por_clase = defaultdict(list)
        for nombre, b in self.bloques.items():
            self.por_clase[b["clases"][0]].append(nombre)
        self.por_sonido = {}
        for nombre, b in self.bloques.items():
            self.por_sonido.setdefault(sonido(b["base"]["sound"]), nombre)


class Conversor:
    def __init__(self, contenido, jar, mc):
        self.c, self.jar, self.mc = contenido, jar, mc
        self.notas = defaultdict(list)  # aviso -> a quiénes les pasa
        self.bloques, self.objetos = {}, {}
        self.items = {o["id"]: o for o in contenido["objetos"]}
        self.ids_bloque = {b["id"] for b in contenido["bloques"]}
        self.paredes = {o["bloque_pared"]: o["id"] for o in contenido["objetos"] if o.get("bloque_pared")}

    def nota(self, aviso, quien):
        self.notas[aviso].append(quien)

    # ---- Bloques -------------------------------------------------------------

    def plantilla(self, b):
        """El bloque de Minecraft del que parte, y por qué."""
        cortas = [c.rsplit(".", 1)[-1].rsplit("$", 1)[-1] for c in b["clases"]]
        propias = [c for c in b["clases"] if not c.startswith("net.minecraft.")]
        cambiado = set().union(*(self.jar.metodos(c) for c in propias)) if propias else set()
        con_objeto = self.tiene_objeto(b)
        neutras = self.caben(b, [n for c in NEUTRAS for n in self.mc.por_clase[c]], con_objeto)
        if all(e.get("fluido") for e in b["estados"]) and "waterlogged" not in b["propiedades"]:
            # Siempre lleva agua dentro, como las algas, y eso solo se hereda de la plantilla.
            con_agua = self.caben(b, [n for n, v in self.mc.bloques.items() if v["agua"]], con_objeto)
            if con_agua:
                return self.mas_parecida(b, con_agua), "agua"
        neutra = self.mas_parecida(b, neutras)
        for corta in cortas[len(propias):]:
            if corta in SIN_CONDUCTA:
                break
            buenas = self.caben(b, self.mc.por_clase.get(corta, []), con_objeto)
            if not buenas:
                # Ningún bloque es exactamente de esa clase, o tienen otras propiedades: sirve uno de
                # una clase hija (la cerca, para CrossCollisionBlock) si aporta más que la neutra.
                minimo = len(self.mc.bloques[neutra]["props"])
                hijas = [n for n, v in self.mc.bloques.items() if corta in v["clases"] and len(v["props"]) > minimo]
                buenas = self.caben(b, hijas, con_objeto)
            if buenas and cambiado & DONDE_VIVE and "VegetationBlock" in cortas:
                self.nota("El mod decide dónde vive esta planta: se usa una plantilla neutra y esa regla queda para Java", b["id"])
                break
            if buenas:
                return self.mas_parecida(b, buenas), corta
        return neutra, "neutra"

    def tiene_objeto(self, b):
        o = self.items.get(b["id"])
        return o is not None and b["id"] not in self.paredes

    def caben(self, b, nombres, con_objeto):
        """Las plantillas cuyas propiedades tiene también el bloque del mod, con los mismos valores."""
        suyas = {k: set(map(str, v["valores"])) for k, v in b["propiedades"].items()}
        return [
            n for n in nombres
            if all(set(v) == suyas.get(k) for k, v in self.mc.bloques[n]["props"].items())
            and not (con_objeto and self.mc.bloques[n]["base"]["item"] in ("minecraft:air", None))
        ]

    def mas_parecida(self, b, nombres):
        s = sonido(b.get("sonidos"))
        inicial = self.estado_inicial(b)

        def puntos(n):
            base, iguales = self.mc.bloques[n]["base"], 0
            iguales += 40 * len(self.mc.bloques[n]["props"])
            iguales += 6 * (base["can_occlude"] == inicial["tapa"])
            iguales += 4 * (sonido(base["sound"]) == s)
            iguales += 2 * casi(base["hardness"], b["dureza"]) + casi(base["explosion_resistance"], b["resistencia"])
            iguales += (base["requires_tool"] == b["herramienta"]) + (base["push"] == b["empuje"])
            iguales += (base["render_shape"] == inicial["dibujo"]) + (base["random_ticks"] == inicial["tics_azar"])
            return iguales

        return max(nombres, key=puntos)  # en un empate gana el primero en el orden de Minecraft

    def estado_inicial(self, b):
        buscado = {k: str(v) for k, v in b["estado_inicial"].items()}
        return next(e for e in b["estados"] if {k: str(v) for k, v in e["valores"].items()} == buscado)

    def tabla(self, b, campo):
        """Un dato que cambia según el estado, con las propiedades justas para distinguirlo."""
        filas = [({k: str(v) for k, v in e["valores"].items()}, e[campo]) for e in b["estados"]]
        usadas = sorted(b["propiedades"])

        def alcanza(props):
            visto = {}
            return all(visto.setdefault(tuple(v[p] for p in props), json.dumps(d)) == json.dumps(d) for v, d in filas)

        for p in list(usadas):
            sin = [q for q in usadas if q != p]
            if alcanza(sin):
                usadas = sin
        valores = {",".join(v[p] for p in usadas): d for v, d in filas}
        comun = json.loads(Counter(json.dumps(d) for d in valores.values()).most_common(1)[0][0])
        if not usadas:
            return {"default": comun}
        return {"properties": usadas, "values": {k: d for k, d in sorted(valores.items()) if d != comun}, "default": comun}

    def bloque(self, b):
        plantilla, por = self.plantilla(b)
        v = self.mc.bloques[plantilla]
        base, inicial = v["base"], self.estado_inicial(b)
        d, p = {"template": plantilla, **self.c.get("carteles", {}).get(b["id"], {})}, {}
        self.origen[b["id"]] = (plantilla, por)

        # Los estados: los de la plantilla, más los que solo tiene el mod.
        nuevas = {k: x for k, x in b["propiedades"].items() if k not in v["props"]}
        if nuevas:
            d["state_properties"] = {
                k: {"type": "boolean"} if x["tipo"] == "bool" else {"type": "enum", "values": [str(y) for y in x["valores"]]}
                for k, x in nuevas.items()
            }
        defecto = {k: str(x) for k, x in b["estado_inicial"].items() if k in nuevas or str(x) != v["inicial"][k]}
        if defecto:
            d["default_state"] = defecto

        def igual(campo, de):  # ¿cada estado es como el de la plantilla?
            for e in b["estados"]:
                suyo = tuple(sorted((k, str(x)) for k, x in e["valores"].items() if k in v["props"]))
                if not casi(e[campo], v["estados"][suyo][de]):
                    return False
            return True

        if not igual("contorno", "outline") or v["forma_cambia"]:
            d["shapes"] = self.tabla(b, "contorno")
        if d.get("shapes") or any(e["colision"] != e["contorno"] for e in b["estados"]):
            if any(e["colision"] != e["contorno"] for e in b["estados"]):
                d["collision_shapes"] = self.tabla(b, "colision")
        if not igual("luz", "emission"):
            t = self.tabla(b, "luz")
            if "properties" in t:
                d["state_light"] = t
            else:
                p["light"] = t["default"]

        # Las propiedades de siempre, solo si son distintas.
        inicial_java = self.estado_inicial(b)
        for campo, de, a in (("dureza", "hardness", "hardness"), ("resistencia", "explosion_resistance", "explosion_resistance"),
                             ("herramienta", "requires_tool", "requires_tool"), ("friccion", "friction", "friction"),
                             ("empuje", "push", "push_reaction"), ("prende_con_lava", "ignited_by_lava", "ignited_by_lava")):
            if campo in b and b[campo] is not None and not casi(b[campo], base[de]):
                p[a] = b[campo]
        reemplazable = inicial_java.get("reemplazable")
        if reemplazable is not None and reemplazable != base["replaceable"]:
            p["replaceable"] = reemplazable
        if inicial_java.get("desplazado", base["offset"]) != base["offset"]:
            self.nota("Horizon no deja declarar si se dibuja un poco corrido al azar, como la hierba", b["id"])
        for campo, de in (("velocidad", "speed_factor"), ("salto", "jump_factor")):
            if not casi(b.get(campo, 1.0), base[de]):
                self.nota(f"Horizon no deja declarar «{de}»", b["id"])
        if b.get("color_mapa") is not None:
            p["map_color"] = b["color_mapa"]
        if b.get("instrumento"):
            p["instrument"] = b["instrumento"]
        s = sonido(b.get("sonidos"))
        if s and s != sonido(base["sound"]):
            otro = self.mc.por_sonido.get(s)
            if otro:
                p["sounds"] = otro
            else:
                parecido = next((n for x, n in self.mc.por_sonido.items() if x and x[:3] == s[:3]), None)
                if parecido:
                    p["sounds"] = parecido
                self.nota("Ningún bloque de Minecraft tiene esos mismos sonidos; queda el más parecido", b["id"])
        tapan = {e["tapa"] for e in b["estados"]}
        if base["can_occlude"] and tapan == {False}:
            p["occludes"] = False
        elif not base["can_occlude"] and True in tapan:
            self.nota("Tapa las caras vecinas en Java, y la plantilla no", b["id"])
        conducen = {e["conduce_redstone"] for e in b["estados"]}
        if len(conducen) == 1:
            p["redstone_conductor"] = conducen.pop()
        dibujos = {e["dibujo"] for e in b["estados"]}
        if dibujos != {base["render_shape"]} and len(dibujos) == 1:
            p["render_shape"] = dibujos.pop()
        tican = [e for e in b["estados"] if e["tics_azar"]]
        if not igual("tics_azar", "random_ticks"):
            self.tics(b, p, tican, set(nuevas))
        if p:
            d["properties"] = p
        self.objeto_del_bloque(b, d, plantilla)
        self.bloques[b["id"]] = d

    def tics(self, b, p, tican, nuevas):
        if len(tican) in (0, len(b["estados"])):
            p["random_ticks"] = bool(tican)
            return
        for k in nuevas:
            si = {str(e["valores"][k]) for e in tican}
            if all(e["tics_azar"] == (str(e["valores"][k]) in si) for e in b["estados"]):
                p["random_ticks"] = {"property": k, "values": [str(x) for x in b["propiedades"][k]["valores"] if str(x) in si]}
                return
        p["random_ticks"] = True
        self.nota("Qué estados crecen al azar depende de más de una propiedad; se activan todos", b["id"])

    def objeto_del_bloque(self, b, d, plantilla):
        o = self.items.get(b["id"])
        if b["id"] in self.paredes or o is None:
            d["item"] = False
            otro = b.get("objeto")
            if otro and otro != "minecraft:air" and b["id"] not in self.paredes:
                d["block_item"] = otro
            return
        if o.get("bloque_pared"):
            d["wall_block"] = o["bloque_pared"]
            if d["template"].endswith("_hanging_sign"):
                d["attachment_direction"] = "up"
        base = self.mc.bloques[plantilla]["base"]["item"]
        cambios, nombre = self.componentes(o, base, "block")
        if nombre == "propio":
            d["use_block_description_prefix"] = False
        if cambios:
            d["components"] = cambios
        if o.get("resto"):
            self.nota("Horizon no deja que el objeto de un bloque devuelva algo al fabricar", b["id"])

    # ---- Objetos -------------------------------------------------------------

    def componentes(self, o, plantilla, clase):
        """Qué cambia en los datos del objeto respecto a su plantilla."""
        suyos, de = {**self.mc.normal, **o["componentes"]}, self.mc.objetos[plantilla]
        cambios, nombre = {}, None
        for k, x in suyos.items():
            if k == "minecraft:item_model" and x == o["id"]:
                continue  # Horizon ya le pone el suyo
            if k == "minecraft:item_name":
                llave = x.get("translate") if isinstance(x, dict) else None
                camino = o["id"].replace(":", ".").replace("/", ".")
                if llave == f"{clase}.{camino}":
                    continue
                if llave == f"item.{camino}":
                    nombre = "propio"
                    continue
            if not k.startswith("minecraft:"):
                self.nota(f"Dato propio del mod que Horizon no conoce: {k}", o["id"])
                continue
            if k not in de or not casi(x, de[k]):
                cambios[k] = x
        for k in de:
            if k not in suyos and k not in ("minecraft:item_model", "minecraft:item_name"):
                cambios["!" + k] = {}
        return cambios, nombre

    def objeto(self, o):
        if o["id"] in self.ids_bloque and o["id"] in self.bloques:
            return  # ya va con su bloque
        cortas = [c.rsplit(".", 1)[-1] for c in o["clases"] if c.startswith("net.minecraft.")]
        # Un palo es el objeto más simple: todo lo que lo distingue son sus datos. Pero si la clase
        # hereda de una con conducta propia (FishingRodItem), se parte de su objeto (fishing_rod).
        plantilla = INERTE
        for corta in cortas:
            nombre = "minecraft:" + re.sub("(?<!^)(?=[A-Z])", "_", corta.removesuffix("Item")).lower()
            if corta not in ("Item", "BlockItem") and nombre in self.mc.objetos:
                plantilla = nombre
                break
        cambios, _ = self.componentes(o, plantilla, "item")
        d = {"template": plantilla}
        for k, a in (("minecraft:max_stack_size", "max_stack_size"), ("minecraft:rarity", "rarity")):
            if k in cambios:
                d[a] = cambios.pop(k)
        if cambios:
            d["components"] = cambios
        if o.get("bloque"):
            d["block"] = o["bloque"]
        if o.get("resto"):
            d["crafting_remainder"] = o["resto"]
        self.origen[o["id"]] = (plantilla, cortas[0] if cortas else "")
        self.objetos[o["id"]] = d

    # ---- Todo junto ----------------------------------------------------------

    def convertir(self):
        self.origen = {}
        for b in self.c["bloques"]:
            self.bloque(b)
        for o in self.c["objetos"]:
            self.objeto(o)
        archivos = {}
        poner = lambda tipo, i, d: archivos.__setitem__("data/{}/horizon/{}/{}.json".format(i.split(":")[0], tipo, i.split(":")[1]), d)
        for i, d in self.bloques.items():
            poner("block", i, d)
        for i, d in self.objetos.items():
            poner("item", i, d)
        for t in self.c.get("pestanas", []):
            if not t.get("propia", True):  # sus objetos van en una pestaña de Minecraft: lo hace el mod nativo (lista.py)
                continue
            pila = lambda x: x if isinstance(x, str) else self.pila(x)
            poner("creative_tab", t["id"], {"title": self.titulo(t["titulo"]), "icon": pila(t["icono"]), "items": [pila(x) for x in t["objetos"]]})
        for e in self.c.get("efectos", []):
            d = {"category": e["categoria"].lower(), "color": e["color"] & 0xFFFFFF}
            if e.get("atributos"):
                d["attribute_modifiers"] = e["atributos"]
            poner("mob_effect", e["id"], d)
        for e in self.c.get("entidades", []):
            if e["id"] in self.c.get("lanzables", {}):  # vuela como una bola de nieve; lo que hace al pegar lo decide el mod
                poner("entity_type", e["id"], {"template": "minecraft:snowball", "item": self.c["lanzables"][e["id"]], "damage": 0})
            else:
                self.nota("Criatura sin pasar", e["id"])
        for m in self.c.get("menus", []):
            if m.get("ranuras"):
                poner("menu", m["id"], {"slots": m["ranuras"], "data_slots": m.get("numeros", 0), "results": m.get("resultados", [])})
                for b in m.get("bloques", []):
                    self.bloques[b]["menu"] = m["id"]
            else:
                self.nota("Menú sin declarar: falta saber cuántas casillas tiene", m["id"])
        self.modelos(archivos)
        return archivos

    def modelos(self, archivos):
        """Los dibujos de objeto que usan piezas del código del mod.

        Un objeto puede pedir un dibujo que solo sabe hacer el mod, como la sartén con la carne
        adentro. Ese pedazo pasa tal cual dentro de un "rush:dibujo": cuando Horizon lo necesita,
        rush corre el código del mod. Lo demás (las manos, el suelo) sale del modelo de adentro.
        Las preguntas de sí o no ("¿se está cocinando?") también las contesta el mod.
        """
        def simple(n):
            if isinstance(n, list):
                return [simple(x) for x in n]
            if not isinstance(n, dict):
                return n
            ajeno = lambda x: isinstance(x, str) and ":" in x and not x.startswith("minecraft:")
            if ajeno(n.get("property")) and n.get("type", "").removeprefix("minecraft:") != "condition":  # escoger entre varios: todavía no
                return simple(n.get("on_false") or n.get("fallback") or {"type": "minecraft:empty"})
            if ajeno(n.get("type")):
                dentro = n.get("model") or n.get("base")
                if isinstance(dentro, str):
                    return {"type": "minecraft:special", "base": dentro, "model": {"type": "rush:dibujo", "original": json.dumps(n)}}
                return simple(dentro) if isinstance(dentro, dict) else {"type": "minecraft:model", "model": dentro} if dentro else {"type": "minecraft:empty"}
            return {k: simple(v) for k, v in n.items()}

        for i in self.bloques:
            archivo = "assets/{}/blockstates/{}.json".format(*i.split(":"))
            if self.jar.texto(archivo) is not None:
                continue
            # Algunos mods arman el dibujo con código. Si el bloque es de los que reemplazan a uno de Minecraft
            # (su objeto es el de siempre), se ve como ese.
            otro = self.mc.dibujos / "{}/blockstates/{}.json".format(*self.bloques[i].get("block_item", ":").split(":"))
            if otro.is_file():
                archivos[archivo] = json.loads(otro.read_text())
                self.nota("Arma su dibujo con código: se ve como el bloque de Minecraft que reemplaza", i)
            else:
                self.nota("El mod no trae el dibujo de este bloque", i)
        for i in {*self.bloques, *self.objetos}:
            ns, camino = i.split(":")
            archivo = f"assets/{ns}/items/{camino}.json"
            texto = self.jar.texto(archivo)
            if texto is None:
                if i in self.objetos or self.bloques[i].get("item", True):
                    self.nota("El mod no trae el dibujo de este objeto", i)
                continue
            original = json.loads(texto)
            if simple(original) != original:
                archivos[archivo] = simple(original)
                self.nota("Su dibujo usa código del mod: " + ("lo hace el mod" if "rush:dibujo" in json.dumps(simple(original)) else "queda el modelo quieto"), i)

    def titulo(self, t):
        """El título de la pestaña: Horizon acepta la clave de idioma, y así sale traducido."""
        if isinstance(t, str):
            return t
        return t.get("translate") or t.get("text") or self.c["mods"][0]["nombre"]

    def pila(self, x):
        datos = {k: v for k, v in (x.get("componentes") or {}).items() if k.startswith("minecraft:")}
        return {"id": x["id"], "components": datos} if datos else x["id"]


def manifiesto(contenido, jares, toma):
    mods = {m["id"]: m for m in contenido["mods"]}
    m = contenido["mods"][0]
    cita = lambda s: json.dumps(str(s), ensure_ascii=False)
    nombres = sorted({e for x in mods.values() for e in x["espacios"] if re.fullmatch(r"[a-z0-9_-][a-z0-9_.-]*(?<!\.)", e)})
    todos = ", ".join(f"{x['nombre']} {x['version']}" for x in mods.values())
    lineas = [
        "# Lo escribió fase-11/convertir. Las texturas, los modelos y los nombres salen del mod original.",
        'id = "rush_contenido"',  # propio: Horizon rechaza una ficha que nombre dos veces al mismo mod
        f"name = {cita(m['nombre'])}",
        'version = "1.0.0"',
        f"description = {cita(f'Contenido de {todos}, traducido por rush'[:400])}",
        "authors = []",
        'api = "0.2"',
        'side = "both"',
        'capabilities = ["registries"]',
        f"namespaces = {json.dumps(nombres)}",
    ]
    for j in jares:
        lineas += ["", "[[jar]]", f"id = {cita(j.id)}", f"version = {cita(mods[j.id]['version'])}", f'sha512 = "{j.sha512()}"']
        if toma:
            lineas.append(f"take = {json.dumps(toma)}")
    return "\n".join(lineas) + "\n"


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    for x in ("contenido", "datos", "salida"):
        ap.add_argument(x, type=Path)
    ap.add_argument("jares", type=Path, nargs="+")
    ap.add_argument("--menus", type=Path)
    ap.add_argument("--lanzables", type=Path)
    ap.add_argument("--carteles", type=Path)
    ap.add_argument("--tomar", type=lambda t: t.split(","))
    a = ap.parse_args()
    contenido, datos, salida, toma = json.loads(a.contenido.read_text()), a.datos, a.salida, a.tomar
    if a.lanzables:
        contenido["lanzables"] = json.loads(a.lanzables.read_text())
    if a.carteles:
        contenido["carteles"] = json.loads(a.carteles.read_text())
    if a.menus:
        medidas = {m["id"]: m for m in json.loads(a.menus.read_text())}
        contenido["menus"] = [{**m, **medidas.get(m["id"], {})} for m in contenido.get("menus", [])]
    jares = Jares(a.jares)
    c = Conversor(contenido, jares, Minecraft(datos))
    archivos = c.convertir()
    if salida.exists():
        if not (salida / "horizon-mod.toml").exists():
            sys.exit(f"{salida} existe y no es un paquete: no la toco")
        shutil.rmtree(salida)
    for nombre, d in archivos.items():
        (salida / nombre).parent.mkdir(parents=True, exist_ok=True)
        (salida / nombre).write_text(json.dumps(d, ensure_ascii=False, indent=1) + "\n")
    salida.mkdir(parents=True, exist_ok=True)  # un mod puede no traer ningún archivo
    (salida / "horizon-mod.toml").write_text(manifiesto(contenido, jares.jares, toma))
    informe = {"plantillas": {k: list(v) for k, v in c.origen.items()}, "notas": c.notas}
    salida.with_name(salida.name + "-informe.json").write_text(json.dumps(informe, ensure_ascii=False, indent=1))
    tipos = Counter(n.split("/")[3] for n in archivos if n.startswith("data/"))
    print(", ".join(f"{v} {k}" for k, v in tipos.items()))
    for aviso, quienes in c.notas.items():
        print(f"- {aviso} ({len(quienes)}): {', '.join(quienes[:4])}{'…' if len(quienes) > 4 else ''}")


if __name__ == "__main__":
    main()
