#!/usr/bin/env python3
"""Compara el informe con lo que de verdad dijo Horizon al cargar.

    python3 -I comprobar.py carpeta registro.txt

carpeta es la que escribió preparar.py; registro.txt, lo que Horizon escribió en la terminal.
Marca como «falló» cada archivo del que Horizon se quejó, y termina con error si hay alguno.
"""
import json, pathlib, re, sys
sys.dont_write_bytecode = True
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from preparar import informe

carpeta, registro = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]).read_text(errors='replace')
QUEJA = re.compile(r"skipped|invalid|not registered|unknown|couldn't|not loaded|not read|unresolved|missing|left out|refus|failed", re.I)
quejas = [l for l in re.sub(r'\x1b\[[0-9;]*m', '', registro).splitlines() if QUEJA.search(l)]
datos = json.loads((carpeta / 'informe.json').read_text())
usadas = set()
for ruta, x in datos.items():
    if x['estado'] in ('sin uso', 'apagado') or not ruta.startswith('data/'):
        continue
    _, ns, *resto = ruta.removesuffix('.json').split('/')
    # Horizon nombra el archivo por su ruta o por su id, y el id no dice la carpeta: se busca también qué clase de cosa es.
    ident = f'{ns}:{"/".join(resto[2:] if resto[0] in ("tags", "worldgen") else resto[1:])}'
    clase = {'loot_table': 'loot', 'tags': 'tag'}.get(resto[0], resto[0])
    for l in quejas:
        if ruta in l or (clase in l.lower() and re.search(re.escape(ident) + r'(?![\w/])', l)):
            x.update(estado='falló', detalle=l.strip())
            usadas.add(l)
    if x['estado'] == 'espera' and ruta.split('/')[2] == 'recipe':
        x.update(estado='con el mod nativo')
for ruta, x in datos.items():
    if x['estado'] == 'espera' and ruta.startswith('(código) botín'):
        x.update(estado='con el mod nativo')
(carpeta / 'informe.json').write_text(json.dumps(datos, indent=1, ensure_ascii=False) + '\n')
for estado, n in informe(carpeta).items():
    print(f'{n:5} {estado}')
nombres = {r.split('/')[1] for r in datos if r.startswith('data/') and datos[r]['estado'] != 'sin uso'} - {'minecraft', 'c'}
# "rush:dibujo" es la pieza que dibuja lo que un mod pinta con código. La trae nuestro mod completo; el de esta prueba, no.
sueltas = [l for l in quejas if l not in usadas and 'type rush:dibujo' not in l and any(n + ':' in l or f'data/{n}/' in l for n in nombres)]
for l in sueltas:
    print('  sin dueño:', l.strip()[:200])
sys.exit(1 if usadas or sueltas else 0)
