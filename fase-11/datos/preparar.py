#!/usr/bin/env python3
"""Prepara los datos de uno o varios mods de Fabric (recetas, botines, plantas...) para Horizon.

    python3 -I preparar.py mod.jar [otro.jar...] --cosecha cosecha.json --salida carpeta [--fabric-api fabric-api.jar] [--sobre paquete]

Horizon lee la carpeta data/ de los jars originales tal como está. Este programa busca lo que
Horizon no entendería y escribe SOLO esos archivos, ya adaptados, más los que faltan porque
el mod hace ese cambio con código (eso lo averigua cosechar.sh). Escribe:

    carpeta/paquete/data/...   lo que se copia encima del paquete de Horizon
    carpeta/nativo.json        lo que no cabe en archivos y le toca al mod nativo (nativo.rs es lo mismo, para Rust)
    carpeta/informe.md         archivo por archivo, qué pasa con cada uno

Con --sobre, además copia todo encima de un paquete ya hecho (el de fase-11/convertir).

Un mod puede traer adentro paquetes de recursos que el jugador activa si quiere (resourcepacks/NOMBRE/).
Ninguno se usa si no se pide, con --recursos o con la variable RUSH_RECURSOS:

    RUSH_RECURSOS=clientsort:clientsort-dark-mode,otro_mod:otro     id del mod, dos puntos y la carpeta

Si dos cambian lo mismo gana el último, y todos ganan sobre los mods.
"""
import argparse, collections, hashlib, io, json, os, pathlib, re, shutil, zipfile

# Condiciones de carga de Fabric que Horizon ya sabe contestar.
CONDICIONES = {'fabric:' + x for x in ('true false not and or all_mods_loaded any_mod_loaded any_mods_loaded '
                                       'features_enabled registry_contains tags_populated item_tags_populated').split()}
# Tipos de botín de NeoForge que Horizon trae hechos. Un mod que copió uno con su propio nombre
# (muchos mods salen para los dos cargadores) funciona igual si se le devuelve el nombre original.
BOTIN_DE_HORIZON = {'can_item_perform_ability', 'loot_table_id'}
# Ingredientes de Fabric y cómo se llaman en Horizon.
INGREDIENTES = {'fabric:any': ('neoforge:compound', {'ingredients': 'children'}),
                'fabric:all': ('neoforge:intersection', {'ingredients': 'children'}),
                'fabric:difference': ('neoforge:difference', {})}
CARPETAS = set('''
    advancement banner_pattern block_sound_set block_transformer cat_sound_variant cat_variant chat_type
    chicken_sound_variant chicken_variant context_float_provider context_int_provider cow_sound_variant cow_variant
    damage_type datapacks decorated_pot_pattern dialog dimension dimension_type dispense_behavior enchantment
    enchantment_provider frog_variant function instrument item_modifier jukebox_song loot_table painting_variant
    pig_sound_variant pig_variant predicate recipe structure sulfur_cube_archetype tags test_environment test_instance
    timeline trade_set trial_spawner trim_material trim_pattern villager_trade wolf_sound_variant wolf_variant
    world_clock worldgen zombie_nautilus_variant
'''.split())
# Listas que Horizon arma al abrir el mundo. Las lee también antes, cuando todavía no sabe lo que agrega
# el mod, y ahí una etiqueta que lo nombre daría error: hay que decirle que ese nombre puede faltar.
TARDIAS = {'damage_type', 'point_of_interest_type', 'dialog', 'enchantment', 'banner_pattern', 'painting_variant', 'instrument', 'trim_material', 'trim_pattern', 'jukebox_song'}
PASOS = ('raw_generation lakes local_modifications underground_structures surface_structures strongholds underground_ores '
         'underground_decoration fluid_springs vegetal_decoration top_layer_modification').split()


# ---- Plantas con código propio ----------------------------------------------------------------
# Lo único de este archivo que nombra a un mod. Una planta con código propio no se puede traducir
# sola: alguien tiene que leer ese código una vez. Un tipo que no esté aquí se informa como rechazado.
def en_orden(d, _):
    """Pone todas las plantas de la lista, aunque alguna no quepa: es el «overlay» de Minecraft."""
    return dict(d, type='minecraft:overlay')


def arroz_silvestre(d, _):
    """Dos bloques: la mitad de abajo dentro del agua y la de arriba al aire. El lugar ya lo revisó quien la llama."""
    def mitad(cual, agua, alto):
        estado = {'id': 'farmersdelight:wild_rice', 'properties': {'half': cual, 'waterlogged': agua}}
        return {'feature': {'type': 'minecraft:simple_block', 'to_place': {'type': 'minecraft:simple', 'state': estado}},
                'placement': [{'type': 'minecraft:offset', 'x': 0, 'y': alto, 'z': 0}] if alto else []}
    return {'type': 'minecraft:overlay', 'features': [mitad('lower', 'true', 0), mitad('upper', 'false', 1)]}


PLANTAS = {'farmersdelight:in_order': en_orden, 'farmersdelight:wild_rice': arroz_silvestre}
# Filtros «solo en biomas con esta etiqueta»: sobran si la planta ya se agrega únicamente a biomas que la tienen.
FILTROS_DE_BIOMA = {'farmersdelight:biome_tag'}
# -----------------------------------------------------------------------------------------------


def propio(tipo):
    return isinstance(tipo, str) and ':' in tipo and not tipo.startswith('minecraft:')


def recorrer(o, hacer):
    """Cambia un JSON de adentro hacia afuera: hacer(diccionario) devuelve el nuevo, o None para quitarlo."""
    if isinstance(o, dict):
        n = {}
        for k, v in o.items():
            v = recorrer(v, hacer)
            if v is not None or o[k] is None:
                n[k] = v
        return hacer(n)
    if isinstance(o, list):
        return [x for x in (recorrer(v, hacer) for v in o) if x is not None]
    return o


# Dónde hay nombres de cosas del juego, según la carpeta. Lo que va dentro de AJENAS no son nombres, aunque lo parezcan.
DE_LOGROS = {'trigger', 'condition', 'function', 'type', 'items', 'blocks'}
CON_NOMBRES = {'tags': {'values', 'id'}, 'recipe': {'ingredient', 'ingredients', 'key', 'item', 'tag', 'id', 'result', 'base', 'addition', 'template', 'input', 'material'},
               'advancement': DE_LOGROS, 'predicate': DE_LOGROS, 'loot_table': DE_LOGROS, 'item_modifier': DE_LOGROS}
AJENAS = {'properties', 'state', 'display', 'components'}
CORTO = re.compile(r'(#?)([a-z0-9_./-]+)')


def completar(o, claves, aqui=False):
    """Escribe «minecraft:piedra» donde dice «piedra». Para Minecraft es lo mismo; Horizon no siempre lo encuentra."""
    if isinstance(o, dict):
        return {k: v if k in AJENAS else completar(v, claves, k in claves or aqui and isinstance(v, str) and len(k) == 1) for k, v in o.items()}
    if isinstance(o, list):
        return [completar(v, claves, aqui) for v in o]
    m = CORTO.fullmatch(o) if aqui and isinstance(o, str) else None
    return f'{m[1]}minecraft:{m[2]}' if m else o


def capas(jar, formato):
    """Las carpetas del jar que valen para esta versión del juego, la más importante al final.

    Un mod que sirve para varias versiones trae la carpeta de siempre y otras que la corrigen, cada una
    con su rango. Minecraft elige solo; Horizon, de un jar, únicamente lee la de siempre.
    """
    if 'pack.mcmeta' not in jar.namelist():
        return ['']
    numero = lambda x: x[0] if isinstance(x, list) else x

    def vale(c):
        f = c.get('formats')
        if 'min_format' in c or 'max_format' in c:
            desde, hasta = numero(c.get('min_format', 0)), numero(c.get('max_format', formato))
        elif isinstance(f, dict):
            desde, hasta = f['min_inclusive'], f['max_inclusive']
        else:
            desde, hasta = f if isinstance(f, list) else (f, f)
        return desde <= formato <= hasta
    ficha = json.loads(jar.read('pack.mcmeta'), strict=False)
    return [''] + [c['directory'] + '/' for c in ficha.get('overlays', {}).get('entries', []) if vale(c)]


def archivos_de(jar, carpeta, formato):
    """ruta que ve el juego -> archivo del jar, para data/ o assets/ y esta versión."""
    r = {}
    for capa in capas(jar, formato):
        r.update({n[len(capa):]: n for n in jar.namelist() if n.startswith(f'{capa}{carpeta}/') and not n.endswith('/')})
    return r


# ---- Paquetes de recursos que un mod trae adentro ----
DIBUJOS_ACEPTADOS = re.compile(r'assets/(?!minecraft/)|assets/minecraft/(atlases|items)/')  # lo demás de Minecraft no se deja tocar
RUTA_DE_DIBUJO = re.compile(r'assets/[a-z0-9_-][a-z0-9_.-]*(?<!\.)/[a-z0-9_./-]+')
RESERVADOS = {'rush', 'rush_contenido', 'horizon', 'neoforge', 'c'}  # nombres que no son de ningún mod de Fabric
SE_SUMAN = re.compile(r'assets/[^/]+/(lang|atlases)/.+\.json')  # Minecraft junta los de todos los paquetes
SIN_SUMAR = re.compile(r'assets/[^/]+/(sounds\.json|font/.+\.json)')  # estos también, pero aquí no se sabe hacerlo


def segura(ruta):
    """¿Ningún pedazo de la ruta está vacío ni sube de carpeta?"""
    return not {'', '.', '..'} & set(ruta.split('/'))


def pedidos(texto):
    """Los paquetes que nombra RUSH_RECURSOS, en orden."""
    lista = [x.strip() for x in texto.split(',') if x.strip()]
    for x in lista:
        if not re.fullmatch(r'[a-z0-9_-]+:[a-z0-9_./-]+', x) or not segura(x.split(':')[1]):
            raise SystemExit(f'RUSH_RECURSOS: «{x}» no tiene la forma mod:paquete')
        if lista.count(x) > 1:
            raise SystemExit(f'RUSH_RECURSOS: «{x}» está repetido')
    return lista


class Incorporado:
    """Una carpeta de un jar, que se lee como si fuera otro jar."""

    def __init__(self, jar, raiz):
        self.jar, self.raiz = jar, raiz
        self.nombres = [n[len(raiz):] for n in jar.namelist() if n.startswith(raiz)]

    def namelist(self):
        return self.nombres

    def read(self, n):
        return self.jar.read(self.raiz + n)


def con_codigo(o):
    """¿Este dibujo de objeto pide una pieza que no es de Minecraft?"""
    if isinstance(o, dict):
        return propio(o.get('type')) or propio(o.get('property')) or any(map(con_codigo, o.values()))
    return isinstance(o, list) and any(map(con_codigo, o))


def sumar(ruta, textos):
    """Un solo archivo con lo de todos; el más importante va al final."""
    partes = [json.loads(t, strict=False) for t in textos]
    if '/lang/' in ruta:
        d = {k: v for p in partes for k, v in p.items()}
    else:
        fuentes = []
        for p in partes:
            fuentes += [s for s in p.get('sources', []) if s not in fuentes]
        d = {'sources': fuentes}
    return (json.dumps(d, indent=2, ensure_ascii=False) + '\n').encode()


LARGO = 128                                                 # Horizon no lee comandos con más palabras que estas
GUARDAR = re.compile(r'store (result|success) score (\S+) (\S+) ')


def acortar(linea):
    """Parte en dos un comando que guarda su resultado en demasiados marcadores. Devuelve None si no sabe cómo."""
    if linea.count(' ') < LARGO:
        return [linea]
    if not linea.startswith('execute '):
        return None
    guarda, i = [], len('execute ')
    while m := GUARDAR.match(linea, i):
        guarda.append(m)
        i = m.end()
    if not linea.startswith('run ', i) or {m[1] for m in guarda} != {'result'}:
        return None
    # Los primeros guardan el resultado de verdad; los demás copian el primer marcador, que ya vale lo mismo.
    mitad = len(guarda) // 2
    todos = lambda g: ''.join(m[0] for m in g)
    primera = f'execute {todos(guarda[:mitad])}{linea[i:]}'
    segunda = f'execute {todos(guarda[mitad:])}run scoreboard players get {guarda[0][2]} {guarda[0][3]}'
    a, b = acortar(primera), acortar(segunda)
    return a + b if a and b else None


# Horizon no le ve a un jugador lo que lleva puesto cuando se lo pregunta un predicado; un comando, sí.
LUGARES = {'mainhand': 'weapon.mainhand', 'offhand': 'weapon.offhand', 'head': 'armor.head', 'chest': 'armor.chest',
           'legs': 'armor.legs', 'feet': 'armor.feet', 'body': 'armor.body'}
SI_PREDICADO = re.compile(r'\b(if|unless) predicate ([a-z0-9_.-]+:[a-z0-9_./-]+)')


def tipo_de(d):
    return (d.get('type') or d.get('condition') or '').removeprefix('minecraft:')


def mira_equipo(d):
    """¿Este predicado pregunta qué lleva puesto quien ejecuta?"""
    if isinstance(d, list):
        return any(map(mira_equipo, d))
    if not isinstance(d, dict):
        return False
    propia = tipo_de(d) == 'entity_properties' and d.get('entity') == 'this' and 'equipment' in d.get('predicate', {})
    return propia or mira_equipo(d.get('terms')) or mira_equipo(d.get('term'))


class EnComandos:
    """Un predicado escrito como funciones, que devuelven 1 si se cumple."""

    def __init__(self, ident, d):
        self.ns, self.nombre = ident.split(':')
        self.funciones = []
        self.principal = self.alguna([self.todas(d)])

    def alguna(self, pruebas):
        self.funciones.append(''.join(f'execute {p} run return 1\n' for p in pruebas) + 'return fail\n')
        return f'{self.ns}:rush/{self.nombre}/{len(self.funciones)}'

    def todas(self, d):
        """Las condiciones, una tras otra, como las lleva «execute»."""
        if isinstance(d, list):
            return ' '.join(map(self.todas, d))
        if not mira_equipo(d):
            return 'if predicate ' + json.dumps(d, separators=(',', ':'))
        tipo = tipo_de(d)
        if tipo == 'all_of':
            return self.todas(d['terms'])
        if tipo == 'any_of':
            return 'if function ' + self.alguna([self.todas(t) for t in d['terms']])
        if tipo == 'inverted':
            return 'unless function ' + self.alguna([self.todas(d['term'])])
        lleva = [self.lleva(LUGARES[k], v) for k, v in d['predicate']['equipment'].items()]
        resto = {k: v for k, v in d['predicate'].items() if k != 'equipment'}
        return ' '.join(lleva + ([self.todas(dict(d, predicate=resto))] if resto else []))

    def lleva(self, lugar, v):
        if set(v) != {'items'}:
            raise KeyError('mira más que el nombre del objeto')
        cuales = [v['items']] if isinstance(v['items'], str) else v['items']
        pruebas = [f'if items entity @s {lugar} {i}' for i in cuales]
        return pruebas[0] if len(pruebas) == 1 else 'if function ' + self.alguna(pruebas)


class Preparador:
    def __init__(self, a):
        self.jares = {pathlib.Path(j): zipfile.ZipFile(j) for j in a.jares}
        self.formato, self.formato_dibujos = a.formatos
        self.propios = set()                                # los nombres con que los mods registran cosas
        self.nombres = set()                                # y todos los que usan sus datos
        for jar in self.jares.values():
            nombre = json.loads(jar.read('fabric.mod.json'), strict=False)['id'].replace('-', '_')
            # Un mod puede guardar sus cosas con otro nombre además del suyo: vale todo el que tenga bloques u objetos.
            self.propios |= {n.split('/')[1] for n in jar.namelist() if re.match(r'assets/[^/]+/(blockstates|items)/.+\.json', n)}
            self.propios |= {ns for n in jar.namelist() if n.startswith('data/') and (ns := n.split('/')[1]).replace('-', '_') == nombre} | {nombre}
            self.nombres |= {n.split('/')[1] for n in archivos_de(jar, 'data', self.formato)}
        self.propios -= {'minecraft', 'c'}
        self.nombres = (self.nombres | self.propios) - {'minecraft', 'c'}
        # Lo que se escribe nuevo necesita un nombre propio: el del primer mod.
        self.id = json.loads(next(iter(self.jares.values())).read('fabric.mod.json'), strict=False)['id'].replace('-', '_')
        self.cosecha = json.load(open(a.cosecha))
        self.api = a.fabric_api
        self.salida = pathlib.Path(a.salida)
        self.archivos = {}                                  # ruta -> JSON que se escribe
        self.informe = {}                                   # ruta -> (estado, explicación)
        self.origen = {}                                    # ruta -> (jar, archivo de ese jar)
        self.tablas = set()                                 # tablas de botín que ya llevan lo que el mod agrega con código
        self.esconder = set()                               # (jar, archivo) que Horizon no debe leer
        self.nativo = {'recetas': {}, 'botin': {}, 'botin_mientras_se_juega': self.cosecha['escuchan_el_botin'],
                       'logros': {}, 'ingredientes': []}

    # ---- archivos del jar ----
    def revisar(self):
        self.predicados = {}
        for dentro in self.jares.values():
            for ruta, n in archivos_de(dentro, 'data', self.formato).items():
                if re.match(r'data/[^/]+/predicate/.+\.json$', ruta):
                    self.predicados[self.id_de(ruta, 'predicate')] = completar(json.loads(dentro.read(n)), CON_NOMBRES['predicate'])
        for jar, dentro in self.jares.items():
            self.jar, self.condicion = jar, self.cosecha['condiciones'].get(jar.name, {})
            self.revisar_jar(dentro)

    def revisar_jar(self, jar):
        for ruta, dentro in sorted(archivos_de(jar, 'data', self.formato).items()):
            if ruta.count('/') < 3:
                continue
            resto = ruta.split('/')[2:]
            if ruta in self.archivos and resto[0] != 'tags':  # otro mod traía el mismo archivo: gana este
                del self.archivos[ruta]
            self.origen[ruta] = (jar, dentro)
            if resto[0] not in CARPETAS:
                self.anotar(ruta, 'sin uso', f'Minecraft no lee la carpeta «{resto[0]}»')
            elif ruta.endswith('.json'):
                self.revisar_json(ruta, resto, json.loads(jar.read(dentro)))
            elif ruta.endswith('.mcfunction'):
                self.revisar_funcion(ruta, jar.read(dentro).decode())
            else:
                self.cerrar(ruta, None, None, [])
        for ruta, dentro in archivos_de(jar, 'assets', self.formato_dibujos).items():
            if ruta != dentro and DIBUJOS_ACEPTADOS.match(ruta):
                self.archivos[ruta] = jar.read(dentro)

    def revisar_funcion(self, ruta, original):
        """Una lista de comandos. Los renglones que empiezan con $ se completan mientras se juega."""
        lineas, notas = [], []
        for l in re.sub(r'\\\n\s*', '', original).splitlines():  # una barra al final sigue en el renglón de abajo
            cortas = [l] if l.startswith(('$', '#')) else acortar(l)
            if cortas is None:
                return self.anotar(ruta, 'rechazado', f'tiene un comando de más de {LARGO} palabras, que Horizon no lee')
            if len(cortas) > 1:
                notas.append('un comando demasiado largo para Horizon se partió en varios')
            lineas += [SI_PREDICADO.sub(lambda m: self.con_comandos(m, notas), x) for x in cortas]
        notas = list(dict.fromkeys(notas))
        self.cerrar(ruta, original, '\n'.join(lineas) + '\n' if notas else original, notas)

    def con_comandos(self, m, notas):
        """Cambia «if predicate x» por una función que pregunta lo mismo, si el predicado mira lo que lleva puesto."""
        d = self.predicados.get(m[2])
        if not mira_equipo(d):
            return m[0]
        try:
            e = EnComandos(m[2], d)
        except KeyError:
            notas.append(f'«{m[2]}» mira el equipo con un detalle que no sabemos escribir como comando')
            return m[0]
        for i, f in enumerate(e.funciones, 1):
            self.agregar(f'data/{e.ns}/function/rush/{e.nombre}/{i}.mcfunction', f, f'pregunta lo mismo que el predicado «{m[2]}», con comandos')
        notas.append(f'«{m[2]}» mira lo que lleva puesto un jugador, y Horizon solo lo contesta con comandos')
        return f'{m[1]} function {e.principal}'

    def cerrar(self, ruta, original, d, notas, espera=''):
        """Anota cómo quedó un archivo, y si hace falta deja una copia que gane sobre la del jar."""
        jar, dentro = self.origen[ruta]
        if d == original and ruta == dentro:
            return self.anotar(ruta, 'espera' if espera else 'igual', '; '.join(notas + [espera] if espera else notas))
        if ruta != dentro:
            notas = [f'el mod trae otro para esta versión del juego, en «{dentro.removesuffix("/" + ruta)}»'] + notas
            if ruta in jar.namelist() and ruta.split('/')[2] == 'tags':  # las etiquetas se suman: la de siempre no debe contar
                self.esconder.add((self.jar, ruta))
        if ruta.startswith('data/minecraft/') and ruta.split('/')[2] != 'tags':
            return self.anotar(ruta, 'rechazado', '; '.join(notas + ['cambia algo de Minecraft y necesita adaptarse, y eso Horizon no lo deja']))
        antes = self.archivos.get(ruta)                     # solo queda algo si es una etiqueta de otro mod, y esas se suman
        if isinstance(antes, dict) and isinstance(d, dict):
            d = dict(d, values=(antes['values'] if not d.get('replace') else []) + [v for v in d['values'] if v not in antes['values']])
        self.archivos[ruta] = jar.read(dentro) if d is None else d
        self.anotar(ruta, 'espera' if espera else 'adaptado', '; '.join(notas + [espera] if espera else notas))

    def anotar(self, ruta, estado, porque):
        self.informe[ruta] = (estado, porque)

    def revisar_json(self, ruta, resto, original):
        notas, d = [], original
        if isinstance(d, dict) and 'fabric:load_conditions' in d:
            contesta = self.condicion.get(ruta)
            if contesta is False:
                return self.anotar(ruta, 'apagado', 'su condición no se cumple; en Fabric tampoco cargaría')
            if self.condiciones(d['fabric:load_conditions']) - CONDICIONES:
                if contesta is None:
                    return self.anotar(ruta, 'rechazado', 'nadie supo contestar su condición de carga')
                d = {k: v for k, v in d.items() if k != 'fabric:load_conditions'}
                notas.append('su condición es del mod: la contestó el mod (sí) y se quitó')
        largo = completar(d, CON_NOMBRES.get(resto[0], ()))
        if resto[0] == 'recipe' and CORTO.fullmatch(d.get('type', '')):
            largo['type'] = 'minecraft:' + d['type']
        if largo != d:
            d = largo
            notas.append('nombres escritos completos: «minecraft:piedra» en lugar de «piedra»')
            if resto[0] == 'tags':
                self.esconder.add((self.jar, ruta))
        d, mas, espera = getattr(self, 'de_' + resto[0], lambda *x: (x[2], [], ''))(ruta, resto, d)
        notas += mas
        if d is None:
            return self.anotar(ruta, 'rechazado', '; '.join(notas))
        self.cerrar(ruta, original, d, notas, espera)

    def condiciones(self, c):
        """Los nombres de todas las condiciones, también las que van dentro de «y», «o» y «no»."""
        if isinstance(c, list):
            return set().union(*map(self.condiciones, c)) if c else set()
        if isinstance(c, dict):
            return ({c['condition']} if 'condition' in c else set()).union(*(self.condiciones(v) for v in c.values() if isinstance(v, (list, dict))))
        return set()

    def de_recipe(self, ruta, resto, d):
        tipo = d.get('type', '')
        if propio(tipo):
            clase = self.cosecha['formatos_de_receta'].get(tipo, tipo)
            self.nativo['recetas'][tipo] = clase
            return d, [], f'receta de tipo «{tipo}»: carga cuando el mod nativo registra ese tipo'
        notas = []

        def cambiar(o):
            t = o.get('fabric:type')
            if t in INGREDIENTES:
                nombre, claves = INGREDIENTES[t]
                notas.append(f'ingrediente «{t}» con su nombre en Horizon')
                return {'type': nombre, **{claves.get(k, k): v for k, v in o.items() if k != 'fabric:type'}}
            if t:
                self.nativo['ingredientes'] = sorted({*self.nativo['ingredientes'], t})
                notas.append(f'ingrediente propio «{t}»: lo decide el mod nativo')
                return {'type': t, **{k: v for k, v in o.items() if k != 'fabric:type'}}
            return o
        return recorrer(d, cambiar), notas, ''

    def de_tags(self, ruta, resto, d):
        """Las etiquetas del jar y las del paquete se suman; para cambiar una hay que esconder la del jar."""
        if resto[1] not in TARDIAS:
            return d, [], ''
        valores = [{'id': v, 'required': False} if isinstance(v, str) and v.lstrip('#').split(':')[0] in self.nombres else v
                   for v in d.get('values', [])]
        if valores == d.get('values', []):
            return d, [], ''
        self.esconder.add((self.jar, ruta))
        return dict(d, values=valores), ['nombra cosas del mod que Horizon todavía no conoce la primera vez que la lee: se marcaron como «puede faltar»'], ''

    def botin(self, d, notas):
        def cambiar(o):
            for clave in ('type', 'condition', 'function'):
                t = o.get(clave)
                if not propio(t) or t.split(':')[0] not in self.propios:
                    continue
                if t.split(':')[1] in BOTIN_DE_HORIZON:
                    notas.append(f'«{t}» con su nombre original de NeoForge')
                    return dict(o, **{clave: 'neoforge:' + t.split(':')[1]})
                self.nativo['botin'].setdefault('piezas_propias', [])
                self.nativo['botin']['piezas_propias'] = sorted({*self.nativo['botin']['piezas_propias'], t})
                notas.append(f'se quitó «{t}», que es código del mod: el objeto cae sin ese detalle')
                return None
            return o
        return recorrer(d, cambiar)

    def de_loot_table(self, ruta, resto, d):
        notas = []
        d = self.botin(d, notas)
        # Los premios que el mod agrega con código a sus propias tablas se escriben en la misma tabla.
        tabla = self.id_de(ruta, 'loot_table')
        c = self.cosecha['botin'].get(tabla)
        if c and not c['otro']:
            self.tablas.add(tabla)
            d = dict(d, pools=d.get('pools', []) + self.botin(c['agregado'], notas))
            notas.append(f'{len(c["agregado"])} premios que el mod agrega con código')
        return d, list(dict.fromkeys(notas)), ''

    def de_advancement(self, ruta, resto, d):
        notas, criterios = [], {}
        for nombre, c in d.get('criteria', {}).items():
            if propio(c.get('trigger')):
                notas.append(f'«{nombre}» lo cuenta el código del mod («{c["trigger"]}»): el logro existe y lo entrega el mod nativo')
                self.nativo['logros'].setdefault(c['trigger'], []).append({'logro': self.id_de(ruta, 'advancement'), 'criterio': nombre})
                c = {'trigger': 'minecraft:impossible'}
            criterios[nombre] = c
        return (dict(d, criteria=criterios) if notas else d), notas, ''

    def de_worldgen(self, ruta, resto, d):
        notas, malos = [], []
        yo = self.id_de(ruta, 'worldgen/' + resto[1])
        biomas = {b for b, c in self.cosecha['biomas'].items() for p in c.get('features', {}).get('despues', []) if yo in p}

        def cambiar(o):
            t = o.get('type')
            if not propio(t):
                return o
            if t in FILTROS_DE_BIOMA:
                if biomas and biomas <= set(self.cosecha['etiquetas_de_bioma'].get(o['tag'], ())):
                    notas.append(f'se quitó «{t}»: ya solo se agrega a biomas que lo cumplen')
                    return None
            elif t in PLANTAS:
                notas.append(f'«{t}» escrito con piezas de Minecraft')
                return PLANTAS[t](o, self)
            malos.append(t)
            return o
        d = recorrer(d, cambiar)
        if malos:
            return None, ['usa código propio sin traducción: ' + ', '.join(sorted(set(malos)))], ''
        return d, list(dict.fromkeys(notas)), ''

    def id_de(self, ruta, carpeta):
        ns = ruta.split('/')[1]
        return ns + ':' + ruta[len(f'data/{ns}/{carpeta}/'):].removesuffix('.json')

    # ---- lo que el mod hace con código ----
    def agregar(self, ruta, d, porque):
        self.archivos[ruta] = d
        self.anotar(ruta, 'nuevo', porque)

    def del_codigo(self):
        plantas, bichos = collections.OrderedDict(), collections.OrderedDict()
        for bioma, cambios in self.cosecha['biomas'].items():
            for campo, c in cambios.items():
                if campo == 'features':
                    for i, paso in enumerate(c['despues']):
                        antes = c['antes'][i] if c['antes'] and i < len(c['antes']) else []
                        for p in paso if isinstance(paso, list) else []:
                            if p not in antes and isinstance(p, str):
                                plantas.setdefault((PASOS[i], p), []).append(bioma)
                elif campo == 'spawners':
                    for grupo, lista in c['despues'].items():
                        for b in lista:
                            if b not in (c['antes'] or {}).get(grupo, []):
                                bichos.setdefault(json.dumps(b, sort_keys=True), []).append(bioma)
                else:
                    self.anotar(f'(código) bioma {bioma}: {campo}', 'rechazado', 'cambio de bioma que este programa todavía no escribe')
        base = f'data/{self.id}'
        for n, ((paso, p), biomas) in enumerate(plantas.items()):
            nombre = p.split(':')[1].replace('/', '_')
            self.agregar(f'{base}/neoforge/biome_modifier/rush_{n:03}_{nombre}.json',
                         {'type': 'neoforge:add_features', 'biomes': biomas, 'features': p, 'step': paso},
                         f'planta agregada con código a {len(biomas)} biomas')
        for n, (b, biomas) in enumerate(bichos.items()):
            b = json.loads(b)
            cantidad = b.pop('count', None)
            if isinstance(cantidad, int):
                b.update(minCount=cantidad, maxCount=cantidad)
            elif isinstance(cantidad, dict):
                b.update(minCount=cantidad.get('min_inclusive', 1), maxCount=cantidad.get('max_inclusive', 1))
            self.agregar(f'{base}/neoforge/biome_modifier/rush_bicho_{n:03}.json',
                         {'type': 'neoforge:add_spawns', 'biomes': biomas, 'spawners': b}, f'criatura agregada con código a {len(biomas)} biomas')

        for clave, carpeta, campo, que in (('piezas_de_aldea', 'template_pool', 'elements', 'casa agregada'),
                                           ('procesadores', 'processor_list', 'processors', 'cambio de bloques agregado')):
            for quien, c in self.cosecha[clave].items():
                if c['otro']:
                    self.anotar(f'(código) {quien}', 'rechazado', 'el mod cambia algo más que agregar al final')
                if c['agregado']:
                    self.agregar(f'{base}/worldgen/{carpeta}/rush/{quien.replace(":", "/")}.json',
                                 {'horizon:add_to': quien, campo: c['agregado']}, f'{que} con código a «{quien}»')

        for tabla, c in self.cosecha['botin'].items():
            if tabla in self.tablas:
                continue  # ya se escribió en su propia tabla
            if c['otro']:
                # Cambia un premio que ya existía: con archivos solo se puede agregar.
                self.nativo['botin'].setdefault('tablas', {})[tabla] = c['completo']
                self.anotar(f'(código) botín {tabla}', 'espera', 'el mod cambia un premio existente: la tabla completa va en nativo.json')
                continue
            notas, nombre = [], tabla.replace(':', '/')
            self.agregar(f'{base}/loot_table/rush/{nombre}.json',
                         {'type': c['completo'].get('type', 'minecraft:generic'), 'pools': self.botin(c['agregado'], notas)},
                         f'premios agregados con código a «{tabla}»' + ''.join('; ' + x for x in notas))
            self.agregar(f'{base}/loot_modifiers/rush/{nombre}.json',
                         {'type': 'neoforge:add_table', 'condition': {'type': 'neoforge:loot_table_id', 'loot_table_id': tabla},
                          'table': f'{self.id}:rush/{nombre}'}, f'conecta esos premios con «{tabla}»')

    # ---- etiquetas comunes ----
    def etiquetas_comunes(self):
        """Las etiquetas c:... que usan los datos del mod y que en Fabric trae Fabric API."""
        if not self.api:
            return
        api = zipfile.ZipFile(self.api)
        dentro = [n for n in api.namelist() if re.search(r'fabric-convention-tags-v2[^/]*\.jar$', n)]
        fuente = zipfile.ZipFile(io.BytesIO(api.read(dentro[0]))) if dentro else api
        de_fabric = {}
        for n in fuente.namelist():
            m = re.match(r'data/c/tags/((?:worldgen/)?[^/]+)/(.+)\.json$', n)
            if m:
                de_fabric.setdefault('c:' + m[2], []).append((n, m[1]))
        pendientes, vistas, menciones = [], set(), collections.Counter()

        def buscar(o):
            if isinstance(o, dict):
                for k, v in o.items():
                    buscar(v)
                    if k in ('tag', 'id') and isinstance(v, str) and v.startswith('c:'):
                        pendientes.append(v)
            elif isinstance(o, list):
                for v in o:
                    buscar(v)
            elif isinstance(o, str) and o.startswith('#c:'):
                pendientes.append(o[1:])
        for ruta, (estado, _) in list(self.informe.items()):
            if estado in ('sin uso', 'apagado', 'rechazado') or not ruta.endswith('.json'):
                continue
            buscar(self.archivos.get(ruta) or json.loads(self.origen[ruta][0].read(self.origen[ruta][1])))
        while pendientes:
            t = pendientes.pop()
            menciones[t] += 1
            if t in vistas:
                continue
            vistas.add(t)
            for n, _ in de_fabric.get(t, ()):
                d = json.loads(fuente.read(n))
                buscar(d)
                self.agregar(n, d, f'etiqueta común que en Fabric trae Fabric API')

    # ---- paquetes de recursos incorporados ----
    def recursos(self, lista):
        """Pone los dibujos de los paquetes pedidos como archivos propios, que ganan sobre los de cualquier jar."""
        if not lista:
            return
        hay = collections.defaultdict(list)                 # mod:paquete -> jares que lo traen
        for jar in self.jares.values():
            mod = json.loads(jar.read('fabric.mod.json'), strict=False)['id']
            for nombre in {m[1] for n in jar.namelist() if (m := re.fullmatch(r'resourcepacks/(.+)/pack\.mcmeta', n))}:
                hay[f'{mod}:{nombre}'].append(jar)
        for pedido in lista:
            if len(hay.get(pedido, ())) != 1:
                porque = 'lo traen varios jars' if pedido in hay else 'ningún mod lo trae'
                raise SystemExit(f'RUSH_RECURSOS: «{pedido}»: {porque}. Hay: {", ".join(sorted(hay)) or "ninguno"}')
        debajo = [(jar, archivos_de(jar, 'assets', self.formato_dibujos)) for jar in self.jares.values()]
        puestos = set()
        for pedido in lista:
            pack = Incorporado(hay[pedido][0], f'resourcepacks/{pedido.split(":")[1]}/')
            suyos = archivos_de(pack, 'assets', self.formato_dibujos)
            nuevos = 0
            if 'filter' in json.loads(pack.read('pack.mcmeta'), strict=False):
                self.anotar(f'({pedido}) pack.mcmeta', 'rechazado', 'pide esconder archivos de otros paquetes, y eso no se hace')
            if any(n.startswith('data/') and not n.endswith('/') for n in pack.namelist()):
                self.anotar(f'({pedido}) data/', 'rechazado', 'de un paquete de recursos solo se usa assets/')
            for ruta, dentro in sorted(suyos.items()):
                if not RUTA_DE_DIBUJO.fullmatch(ruta) or not segura(ruta):
                    self.anotar(f'({pedido}) {ruta}', 'sin uso', 'Minecraft no lee archivos con ese nombre')
                    continue
                contenido = pack.read(dentro)
                antes = [self.archivos[ruta]] if ruta in puestos else [jar.read(de[ruta]) for jar, de in debajo if ruta in de]
                porque = self.no_se_puede(ruta, contenido, antes)
                if porque:
                    self.anotar(f'({pedido}) {ruta}', 'rechazado', porque)
                    continue
                if antes and SE_SUMAN.fullmatch(ruta):
                    contenido = sumar(ruta, antes + [contenido])
                self.archivos[ruta] = contenido
                self.anotar(ruta, 'recurso', f'de «{pedido}»')
                puestos.add(ruta)
                nuevos += 1
                # Para Minecraft, el .mcmeta de una imagen tapada no cuenta para la que la tapa. Uno vacío dice lo mismo.
                ficha = ruta + '.mcmeta'
                if ruta.endswith('.png') and ficha not in suyos and (ficha in self.archivos or any(ficha in de for _, de in debajo)):
                    self.archivos[ficha] = b'{}\n'
                    self.anotar(ficha, 'recurso', f'vacío: «{pedido}» cambia la imagen y no trae este archivo')
                    puestos.add(ficha)
            if not nuevos:
                raise SystemExit(f'RUSH_RECURSOS: «{pedido}» no trae nada que se pueda usar en Horizon')
            print(f'{nuevos:5} archivos de {pedido}')

    def no_se_puede(self, ruta, contenido, antes):
        """Por qué no se puede usar ese archivo, o None."""
        if not DIBUJOS_ACEPTADOS.match(ruta):
            return 'cambia un dibujo de Minecraft, y eso Horizon no lo deja'
        if ruta.split('/')[1] in RESERVADOS:
            return 'usa un nombre reservado'
        if antes and SIN_SUMAR.fullmatch(ruta):
            return 'habría que juntarlo con el que ya existe, y este programa todavía no lo hace'
        if re.fullmatch(r'assets/[^/]+/items/.+\.json', ruta) and con_codigo(json.loads(contenido, strict=False)):
            return 'es un dibujo de objeto que usa código del mod'

    # ---- resultado ----
    def tomar(self, jar):
        """Horizon no deja excluir archivos de un jar, solo decir cuáles sí: todas las carpetas menos lo escondido."""
        esconder = {ruta for j, ruta in self.esconder if j == jar}
        if not esconder:
            return None
        arbol = {}
        for n in self.jares[jar].namelist():
            if n.startswith(('assets/', 'data/')) and not n.endswith('/'):
                rama = arbol
                for parte in n.split('/'):
                    rama = rama.setdefault(parte, {})

        def bajar(ruta, rama):
            if ruta in esconder:
                return []
            if ruta.count('/') and not any(e.startswith(ruta + '/') for e in esconder):
                return [ruta]
            return [x for parte, r in sorted(rama.items()) for x in bajar(f'{ruta}/{parte}' if ruta else parte, r)]
        return bajar('', arbol)

    def poner_sobre(self, paquete):
        """Copia lo escrito encima de un paquete de Horizon y anota en su ficha qué se toma de cada jar."""
        paquete = pathlib.Path(paquete)
        ficha = paquete / 'horizon-mod.toml'
        texto = ficha.read_text()
        shutil.copytree(self.salida / 'paquete', paquete, dirs_exist_ok=True)
        # Una copia adaptada solo vale en una carpeta con un nombre que nuestro mod diga que es suyo.
        suyos = json.loads(re.search(r'^namespaces = (\[.*\])$', texto, re.M)[1])
        suyos += sorted({r.split('/')[1] for r in self.archivos} - {*suyos, 'minecraft', 'c'})
        texto = re.sub(r'^namespaces = .*$', lambda _: f'namespaces = {json.dumps(suyos)}', texto, count=1, flags=re.M)
        for jar in self.jares:
            toma = self.tomar(jar)
            if not toma:
                continue
            sha = f'sha512 = "{hashlib.sha512(jar.read_bytes()).hexdigest()}"\n'
            if sha not in texto:
                raise SystemExit(f'{ficha} no usa {jar.name}')
            texto = re.sub(re.escape(sha) + r'(take = .*\n)?', lambda _: sha + f'take = {json.dumps(toma)}\n', texto)
        ficha.write_text(texto)

    def escribir(self):
        shutil.rmtree(self.salida / 'paquete', ignore_errors=True)
        (self.salida / 'paquete').mkdir(parents=True)
        for ruta, d in self.archivos.items():
            f = self.salida / 'paquete' / ruta
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_bytes(d if isinstance(d, bytes) else (d if isinstance(d, str) else json.dumps(d, indent=2, ensure_ascii=False) + '\n').encode())
        nativo = json.dumps(self.nativo, indent=2, ensure_ascii=False)
        (self.salida / 'nativo.json').write_text(nativo + '\n')
        # El mismo texto como cadena de Rust: al compilar un mod, Horizon solo copia los archivos .rs.
        (self.salida / 'nativo.rs').write_text(f'r####"{nativo}"####\n')
        (self.salida / 'informe.json').write_text(json.dumps({r: {'estado': e, 'detalle': p} for r, (e, p) in self.informe.items()},
                                                            indent=1, ensure_ascii=False) + '\n')


ESTADOS = {'igual': 'Horizon lo lee del jar tal como está', 'adaptado': 'se escribió una copia cambiada que gana sobre la del jar',
           'nuevo': 'no estaba en el jar: el mod lo hace con código o lo trae Fabric API',
           'recurso': 'sale de un paquete de recursos pedido con RUSH_RECURSOS',
           'con el mod nativo': 'cargó porque el mod nativo registró lo que necesitaba',
           'espera': 'está bien, pero necesita que el mod nativo registre algo', 'apagado': 'el propio mod pide no cargarlo',
           'sin uso': 'Minecraft tampoco lo lee', 'rechazado': 'no se pudo adaptar', 'falló': 'Horizon se quejó al cargarlo'}


def informe(carpeta):
    """Escribe informe.md a partir de informe.json."""
    carpeta = pathlib.Path(carpeta)
    datos = json.loads((carpeta / 'informe.json').read_text())
    grupos = collections.defaultdict(list)
    for ruta, x in datos.items():
        grupos[x['estado']].append((ruta, x['detalle']))
    t = ['# Datos del mod en Horizon, archivo por archivo', '', '| Estado | Archivos | Qué quiere decir |', '|---|---:|---|']
    t += [f'| {e} | {len(grupos[e])} | {q} |' for e, q in ESTADOS.items() if grupos[e]]
    for e in ESTADOS:
        if grupos[e]:
            t += ['', f'## {e.capitalize()} ({len(grupos[e])})', '']
            t += [f'- `{r}`' + (f': {p}' if p else '') for r, p in sorted(grupos[e])]
    (carpeta / 'informe.md').write_text('\n'.join(t) + '\n')
    return {e: len(g) for e, g in grupos.items()}


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('jares', nargs='+')
    p.add_argument('--cosecha', required=True, help='lo que escribió cosechar.sh')
    p.add_argument('--fabric-api', help='jar de Fabric API, para las etiquetas comunes')
    p.add_argument('--formatos', nargs=2, type=int, required=True, help='los números de versión de los datos y de los dibujos de este Minecraft')
    p.add_argument('--salida', required=True)
    p.add_argument('--sobre', help='paquete de Horizon al que se le agrega todo')
    p.add_argument('--recursos', default=os.environ.get('RUSH_RECURSOS', ''), help='paquetes de recursos incorporados que se activan: mod:paquete,mod:paquete')
    a = p.parse_args()
    elegidos = pedidos(a.recursos)
    x = Preparador(a)
    x.revisar()
    x.del_codigo()
    x.etiquetas_comunes()
    x.recursos(elegidos)
    x.escribir()
    if a.sobre:
        x.poner_sobre(a.sobre)
    for estado, n in informe(a.salida).items():
        print(f'{n:5} {estado}')
