#!/usr/bin/env python3
"""Revisa que Rust y Java digan lo mismo, sin abrir el juego.

Rust nombra cada función de Java con un texto: su nombre y su firma, como «"tic", "(IIIIJJ)J"». El compilador
no los revisa, y un error se nota recién cuando arranca el juego. Aquí se busca cada texto en los jars ya compilados:

  - que la función exista, con esa firma, y que sea estática, porque así se las llama a todas;
  - que esté en la clase correcta, cuando el código de Rust la dice en el mismo lugar;
  - que las nativas de Salidas sean las mismas de los dos lados: ni una de más, ni una de menos.

No revisa que los datos que se pasan sean los de la firma, ni las llamadas cuyo nombre se arma mientras corre: esas las cuenta aparte.

  python3 -I mod/firmas.py [carpeta con capa-runtime.jar y prueba.jar] [carpeta con el código de Rust]
"""
import re
import subprocess
import sys
import zipfile
from pathlib import Path

AQUI = Path(__file__).resolve().parent
JARS = Path(sys.argv[1]) if len(sys.argv) > 1 else AQUI / "build/java"
RUST = Path(sys.argv[2]) if len(sys.argv) > 2 else AQUI / "rush/src"
PAR = r'"([\w$<>]+)"\s*,\s*"(\([^"\s]*\)[^"\s]+)"'


def de_java():
    """Cada clase con sus funciones: {clase: {(nombre, firma): palabras de la declaración}}."""
    jars = [JARS / "capa-runtime.jar", JARS / "prueba.jar"]
    nombres = sorted({n[:-6].replace("/", ".") for j in jars for n in zipfile.ZipFile(j).namelist()
                      if n.endswith(".class") and n.startswith("horizon/")})
    r = subprocess.run(["javap", "-s", "-p", "-cp", ":".join(map(str, jars)), *nombres], capture_output=True, text=True)
    if r.returncode:
        sys.exit(f"javap falló:\n{r.stderr[-2000:]}")
    clases, clase, metodo = {}, None, None
    for linea in r.stdout.splitlines():
        if m := re.match(r"\S.*?\b(?:class|interface) ([\w.$]+)", linea):
            clase = clases.setdefault(m[1], {})
        elif m := re.match(r"  (\S.*?)([\w$.]+)\(.*\).*;$", linea):
            metodo = (m[2], m[1].split())
        elif (m := re.match(r"    descriptor: (\(.*)$", linea)) and metodo:
            clase[metodo[0], m[1]] = metodo[1]
            metodo = None
    return clases


def sin_comentarios(texto):
    """Los borra sin mover los renglones. Lo que va entre comillas se queda, aunque tenga dos barras."""
    return re.sub(r'"(?:\\.|[^"\\])*"|//[^\n]*', lambda m: m[0] if m[0][0] == '"' else "", texto)


def main():
    java = de_java()
    fallas, sueltas, vistas, nativas, pares = [], [], set(), {}, 0
    # El código de Rust nombra las clases sin su paquete. El nombre entero está donde las pide: «globos: clase("horizon.pantalla.Globos")».
    todo = "".join(sin_comentarios(a.read_text()) for a in sorted(RUST.rglob("*.rs")))
    enteras = {n.rsplit(".", 1)[1]: n for n in re.findall(r'"(horizon\.[\w.$]+)"', todo)}
    enteras |= {campo.capitalize(): n for campo, n in re.findall(r'\b(\w+): clase\("(horizon\.[\w.$]+)"\)', todo)}
    cuenta = {"METODOS": 0, "cliente": 0, "nativas": 0, "otras": 0}

    def revisar(donde, nombre, firma, clase=None):
        if clase and clase not in java:
            fallas.append(f"{donde}: no existe la clase {clase}")
            return
        hay = [c[nombre, firma] for c in ([java[clase]] if clase else java.values()) if (nombre, firma) in c]
        if not hay:
            otras = sorted({f"{k.rsplit('.', 1)[1]}.{n}{f}" for k, c in java.items() if not clase or k == clase for n, f in c if n == nombre})
            fallas.append(f"{donde}: Java no tiene {clase.rsplit('.', 1)[1] + '.' if clase else ''}{nombre}{firma}"
                          + (f". Tiene {', '.join(otras[:4])}" if otras else ""))
        elif not any("static" in palabras for palabras in hay):
            fallas.append(f"{donde}: {nombre}{firma} no es estática en Java")

    for archivo in sorted(RUST.rglob("*.rs")):
        texto = sin_comentarios(archivo.read_text())
        # Una firma larga se escribe con el texto repetido en una variable: format!("({s}{s}J)V"), con s arriba.
        for v, valor in re.findall(r'let (\w+) = "([^"]*)";', texto):
            texto = texto.replace("{" + v + "}", valor)
        texto = re.sub(r'format!\("(\([^"\s{}]*\)[^"\s{}]+)"\)', r'"\1"', texto)

        def donde(pos, archivo=archivo, texto=texto):
            return f"{archivo.relative_to(RUST)}:{texto.count(chr(10), 0, pos) + 1}"

        de_quien = {}  # en qué lugar del archivo empieza cada par que dice su clase
        if m := re.search(r"const METODOS:[^=]*= \[(.*?)\n\];", texto, re.S):
            lista = list(re.finditer(PAR, m[1]))
            orden = re.findall(r"\b[A-Z]\w*", re.search(r"enum M \{(.*?)\}", texto, re.S)[1])
            if len(orden) != len(lista):
                fallas.append(f"{donde(m.start())}: M tiene {len(orden)} nombres y METODOS tiene {len(lista)} funciones")
            topes = [(orden.index(v), c.capitalize()) for c, v in re.findall(r"const DE_(\w+): usize = M::(\w+) as usize", texto)]
            for k, p in enumerate(lista):
                de_quien[m.start(1) + p.start()] = ("METODOS", next((c for tope, c in topes if k < tope), "Momentos"))
        for p in re.finditer(r"\bcliente\(\s*De::(\w+)\s*,\s*(?=(\S))", texto):
            if p[2] == '"':
                de_quien[p.end()] = ("cliente", p[1])
            else:
                sueltas.append(donde(p.start()))
        for p in re.finditer(PAR + r'\)\s*\.context\("falta (\w+)\.', texto):
            de_quien[p.start()] = ("otras", p[3])
        for p in re.finditer(r"\bn\(\s*(?=" + PAR + ")", texto):
            de_quien[p.end()] = ("nativas", None)

        for p in re.finditer(PAR, texto):
            grupo, clase = de_quien.pop(p.start(), ("otras", None))
            cuenta[grupo] += 1
            pares += 1
            if grupo != "nativas":
                revisar(donde(p.start()), p[1], p[2], enteras.get(clase, clase) if clase else None)
            elif (p[1], p[2]) in nativas:
                fallas.append(f"{donde(p.start())}: {p[1]}{p[2]} está dos veces")
            else:
                nativas[p[1], p[2]] = donde(p.start())
        for pos in de_quien:
            fallas.append(f"{donde(pos)}: no pude leer el nombre y la firma")
        for p in re.finditer(r'"(horizon[./][\w./$]+)"', texto):
            clase = p[1].replace("/", ".")
            vistas.add(clase)
            if clase not in java:
                fallas.append(f"{donde(p.start())}: no existe la clase {clase}")

    en_java = {par for par, palabras in java.get("horizon.juego.Salidas", {}).items() if "native" in palabras}
    fallas += [f"{d}: Salidas no tiene la nativa {n}{f}" for (n, f), d in nativas.items() if (n, f) not in en_java]
    fallas += [f"Salidas.java: a la nativa {n}{f} no la registra Rust" for n, f in sorted(en_java - nativas.keys())]
    # Si alguien cambia la forma de escribirlas, este programa dejaría de verlas sin avisar.
    fallas += [f"No encontré ninguna firma de «{g}». Cambió la forma de escribirlas: hay que poner al día firmas.py"
               for g, n in cuenta.items() if not n]

    print("\n".join(fallas + [""] if fallas else []), end="")
    print(f"{pares} firmas y {len(vistas)} clases: {len(fallas)} fallas. Con la clase sabida: {cuenta['METODOS'] + cuenta['cliente'] + cuenta['nativas']}")
    if sueltas:
        print(f"Sin revisar, porque el nombre no está escrito ahí: {', '.join(sueltas)}")
    return 1 if fallas else 0


if __name__ == "__main__":
    sys.exit(main())
