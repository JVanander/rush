"""Cuenta en pocas líneas lo que pasó en un guion: por dónde anduvo la vaca."""
import struct
import sys

d = lambda h: struct.unpack(">d", bytes.fromhex(h.zfill(16)))[0]
tick, hora0, retoques, vaca, recorrido, antes = 0, None, 0, None, 0.0, None
otras, tipos, filas, terreno = {}, {}, [], 0
for linea in open(sys.argv[1]):
    t = linea.split()
    if t[0] == "bloque": terreno += 1
    elif t[0] == "llega": tipos[t[2]] = t[1]; otras[t[2]] = [d(x) for x in t[4:7]]
    elif t[0] == "quita": otras.pop(t[1], None)
    elif t[0] == "presta":
        otras[t[1]] = [d(x) for x in t[14:17]]
        if tipos.get(t[1]) == "minecraft:cow" and tick: retoques += 1
    elif t[0] == "tick": tick += 1; vaca = t[1]
    elif t[0] == "criatura":
        p = [d(x) for x in t[14:17]]
        if antes: recorrido += sum((a - b) ** 2 for a, b in zip(p, antes)) ** 0.5
        antes = p
        z = [sum((a - b) ** 2 for a, b in zip(p, q)) ** 0.5 for i, q in otras.items() if tipos[i] == "minecraft:zombie"]
        filas.append((tick, p, d(t[2]), min(z) if z else None))
print(f"terreno copiado: {terreno} bloques; {tick} turnos; Horizon retocó a la vaca antes de {retoques}")
print(f"la vaca anduvo {recorrido:.1f} bloques")
print("  tick | posición de la vaca        | vida | distancia al zombi")
for n, p, v, z in filas[:: max(1, len(filas) // 10)]:
    print(f"  {n:<4} | {p[0]:8.2f} {p[1]:7.2f} {p[2]:8.2f} | {v:<4} | {'-' if z is None else f'{z:.1f}'}")
