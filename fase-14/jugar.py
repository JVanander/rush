#!/usr/bin/env python3
"""Juega en Horizon los renglones de una vuelta, con los mismos botones que el robot en Minecraft.

    python3 jugar.py canal.sock vuelta.txt pasos.txt

En pasos.txt anota a qué hora empezó cada paso, igual que el robot.
"""
import json, socket, sys, time


class Juego:
    def __init__(self, canal):
        self.s = socket.socket(socket.AF_UNIX); self.s.settimeout(60); self.s.connect(canal); self.f = self.s.makefile("rw")

    def pide(self, orden):
        self.f.write(orden + "\n"); self.f.flush()
        r = self.f.readline()
        if not r: raise SystemExit("  FALLÓ  el juego se cerró a mitad de la vuelta, en: " + orden)
        return json.loads(r)


def main(canal, vuelta, pasos):
    j, quejas = Juego(canal), {}
    casilla = lambda n: j.pide(f"select {n}")
    with open(pasos, "w") as w:
        def anotar(que): w.write(f"{int(time.time() * 1000)} {que}\n"); w.flush()
        paso = ""
        for l in open(vuelta):
            l = l.strip()
            if not l or l.startswith("#"): continue
            t = l.split(" "); n = float(t[-1]) if len(t) > 1 and t[-1].replace(".", "").replace("-", "").isdigit() else 0
            r = {}
            # Este lo escribe quien juega en el chat, como todos en Minecraft. Los demás van por la consola, que dice si uno falló.
            if l.startswith("/advancement"): r = j.pide("chat " + l)
            elif l[0] == "/": r = j.pide("command " + l[1:])
            elif t[0] == "paso": paso = l[5:]; anotar(l); time.sleep(0.05)
            elif t[0] == "espera": time.sleep(n)
            elif t[0] == "mira": r = j.pide(f"look {t[1]} {t[2]}"); time.sleep(0.1)
            elif t[0] == "apunta":
                donde = " ".join(t[1:])
                if donde[0] == "@":
                    e = j.pide(f"entities 12 {donde[1:]}").get("entities") or []
                    if not e: continue
                    donde = f"entity {e[0]['id']}"
                r = j.pide("look-at " + donde); time.sleep(0.1)
            elif t[0] in ("usa", "pega"):
                boton = "right" if t[0] == "usa" else "left"
                r = j.pide(f"mouse {boton} down"); time.sleep(max(0.05, n)); j.pide(f"mouse {boton} up")
            elif t[0] in ("camina", "salta"):
                tecla = "w" if t[0] == "camina" else "space"
                r = j.pide(f"key {tecla} down"); time.sleep(max(0.05, n)); j.pide(f"key {tecla} up")
            elif t[0] == "agachado": r = j.pide("key shift " + ("down" if t[1] == "si" else "up")); time.sleep(0.1)
            elif t[0] == "tira": r = j.pide("key q tap"); time.sleep(0.05)
            elif t[0] == "casilla": r = casilla(int(n))
            elif t[0] == "inventario": r = j.pide("open-inventory"); time.sleep(0.3)
            elif t[0] == "toca": r = j.pide("click-gui " + " ".join(t[1:])); time.sleep(0.15)
            elif t[0] == "revive": r = j.pide("respawn"); time.sleep(0.5)
            elif t[0] == "cierra": r = j.pide("close"); r = {}; time.sleep(0.1)  # si no había nada abierto, no importa
            else: raise SystemExit("no se entiende: " + l)
            if isinstance(r, dict) and r.get("error"): quejas.setdefault(f"{l[:90]} → {str(r['error'])[:160]}", paso)
        anotar("fin")
    for q, p in quejas.items(): print(f"  ojo ({p}) {q}")


if __name__ == "__main__": main(*sys.argv[1:4])
