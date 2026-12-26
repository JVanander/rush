"""Copia una grabación de Horizon y le cambia una sola cosa a cinco entradas distintas: lo que guarda un bloque,
un bloque, el azar, un sonido y una casilla de la mochila. Sirve para confirmar que el árbitro las encuentra.
Lo usa mentir.sh.   python3 mentir.py original.guion mentira.guion"""
import re, sys
bloques, actual, cabeza = [], None, []
for l in open(sys.argv[1]):
    if l.startswith("entra "): actual = []
    if actual is None: cabeza.append(l); continue
    actual.append(l)
    if l == "fin\n": bloques.append(actual); actual = None
def despues(b): return next(i for i, l in enumerate(b) if l.startswith("sale "))
def mentir(que, f):
    for n, b in enumerate(bloques):
        if n in hechas: continue
        k = despues(b)
        for i in range(k, len(b)):
            r = f(b[i], i == k)
            if r and r != b[i]: b[i] = r; hechas[n] = que; print(que, "->", b[0][:70].strip()); return
    print("no hubo dónde:", que)
hechas = {}
def caja(l, _):
    if l.startswith("caja "):
        p = l.split(" "); m = len(p) // 2; a, v = p[m].split("*"); p[m] = f"{int(a) + 1}*{v}"; return " ".join(p)
# En NBT, la cantidad de un objeto es la palabra "count" y cuatro bytes.
CUENTA = re.compile("(05636f756e74000000)(..)")
def otra(l): return CUENTA.sub(lambda m: m[1] + f"{int(m[2], 16) + 1:02x}", l, count=1)

mentir("lo guardado", lambda l, _: otra(l) if l.startswith("entidad ") else None)
mentir("un bloque", caja)
mentir("el azar", lambda l, s: "sale %s %d\n" % (l.split()[1], int(l.split()[2]) + 1) if s else None)
mentir("un sonido", lambda l, _: l.replace("suena ", "suena otro_", 1) if l.startswith("hizo suena") else None)
mentir("la mochila", lambda l, _: otra(l) if l.startswith("casilla ") else None)
with open(sys.argv[2], "w") as f:
    f.writelines(cabeza)
    for b in bloques: f.writelines(b)
