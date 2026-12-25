"""Cuenta en pocas líneas lo que pasó en un guion: por dónde anduvo la vaca y qué le pasó."""
import struct
import sys
from collections import Counter

d = lambda h: struct.unpack(">d", bytes.fromhex(h.zfill(16)))[0]
lejos = lambda p, q: sum((a - b) ** 2 for a, b in zip(p, q)) ** 0.5
tick, retoques, recorrido, antes, terreno = 0, 0, 0.0, None, 0
otras, tipos, filas, sucesos, sonidos = {}, {}, [], [], Counter()
for linea in open(sys.argv[1]):
    t = linea.split()
    if t[0] == "bloque": terreno += 1
    elif t[0] == "llega": tipos[t[2]] = t[1]; otras[t[2]] = [d(x) for x in t[4:7]]
    elif t[0] == "entra": tipos[t[2]] = "jugador"; otras[t[2]] = [d(x) for x in t[3:6]]
    elif t[0] == "jugador": sucesos.append((tick + 1, f"el jugador está en {t[2]}, {t[3]}, con {t[7]} en la mano"))
    elif t[0] == "golpe": sucesos.append((tick + 1, f"la golpean: {t[2]}, daño {d(t[9]):g}"))
    elif t[0] == "suena": sonidos[t[1]] += 1; sucesos.append((tick, f"suena {t[1]}"))
    elif t[0] == "hiere": sucesos.append((tick, f"se hiere sola: {t[1]}, daño {d(t[3]):g}"))
    elif t[0] == "quita": otras.pop(t[1], None)
    elif t[0] == "presta":
        otras[t[1]] = [d(x) for x in t[14:17]]
        if tipos.get(t[1]) == "minecraft:cow" and tick: retoques += 1
    elif t[0] == "tick": tick += 1
    elif t[0] == "criatura":
        p = [d(x) for x in t[14:17]]
        if antes: recorrido += lejos(p, antes)
        antes = p
        cerca = lambda que: min((lejos(p, q) for i, q in otras.items() if tipos.get(i) == que), default=None)
        filas.append((tick, p, d(t[2]), cerca("minecraft:zombie"), cerca("jugador")))
num = lambda x: "-" if x is None else f"{x:.1f}"
print(f"terreno copiado: {terreno} bloques; {tick} turnos; Horizon retocó a la vaca antes de {retoques}")
print(f"la vaca anduvo {recorrido:.1f} bloques")
print("  tick | posición de la vaca        | vida | al zombi | al jugador")
for n, p, v, z, j in filas[:: max(1, len(filas) // 12)]:
    print(f"  {n:<4} | {p[0]:8.2f} {p[1]:7.2f} {p[2]:8.2f} | {v:<4} | {num(z):<8} | {num(j)}")
if sonidos: print("sonidos:", ", ".join(f"{n} {s}" for s, n in sonidos.most_common()))
for n, s in [x for x in sucesos if not x[1].endswith(".step")][:14]: print(f"  {n:<4} | {s}")
