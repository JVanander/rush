"""Resume lo que Horizon dejó fuera del mod, según su registro."""
import re
import sys
from collections import Counter, defaultdict

casos, ejemplos = Counter(), defaultdict(list)
for linea in set(open(sys.argv[1], errors="replace")):
    m = re.search(r"invalid data file (\S+) skipped: (?:recipe )?(?:\S+: )*(.*)", linea)
    otro = re.search(r"(not loaded|refused|left out|missing texture|missing model|Couldn't load tag|unknown item model).*", linea)
    if m:
        que, archivo = re.sub(r"\S+:\S+", "…", m[2]), m[1]
        clave = f"{'/'.join(archivo.split('/')[2:3])}: {que}"
    elif otro and "unknown load conditions" not in linea:
        clave, archivo = re.sub(r"[a-z_]+:[a-z_/#]+", "…", otro[0])[:100], linea.strip()[:200]
    else:
        continue
    casos[clave] += 1
    ejemplos[clave].append(archivo)
for clave, n in casos.most_common():
    print(f"{n:4}  {clave.strip()}   (por ejemplo: {sorted(ejemplos[clave])[0]})")
print("Horizon no rechazó nada." if not casos else f"{sum(casos.values())} avisos en total")
