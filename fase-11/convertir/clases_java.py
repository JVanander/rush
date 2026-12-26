"""Lee lo mínimo de un archivo .class: quién es el padre y qué métodos escribe la clase.

Con eso el conversor sabe qué conductas cambió el mod (por ejemplo, dónde puede
sembrarse un cultivo) y no le pone a su bloque una regla de Minecraft que no es la suya.
"""
import hashlib
import json
import struct
import zipfile

# Lo que ocupa cada tipo de constante después de su etiqueta (la de texto, 1, es variable).
TAMANO = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}


def leer(datos):
    """(nombre, padre, {métodos}) de los bytes de una clase."""
    n = struct.unpack_from(">H", datos, 8)[0]
    p, i, textos, clases = 10, 1, {}, {}
    while i < n:
        t = datos[p]
        if t == 1:
            largo = struct.unpack_from(">H", datos, p + 1)[0]
            textos[i] = datos[p + 3 : p + 3 + largo].decode("utf-8", "replace")
            p += 3 + largo
        else:
            if t == 7:
                clases[i] = struct.unpack_from(">H", datos, p + 1)[0]
            p += 1 + TAMANO[t]
        i += 2 if t in (5, 6) else 1  # los números largos ocupan dos lugares
    propia, padre, interfaces = struct.unpack_from(">HHH", datos, p + 2)
    p += 8 + 2 * interfaces

    def miembros(p):
        cuantos = struct.unpack_from(">H", datos, p)[0]
        p += 2
        nombres = set()
        for _ in range(cuantos):
            _, nombre, _, atributos = struct.unpack_from(">HHHH", datos, p)
            nombres.add(textos[nombre])
            p += 8
            for _ in range(atributos):
                p += 6 + struct.unpack_from(">I", datos, p + 2)[0]
        return nombres, p

    _, p = miembros(p)  # los campos no interesan
    metodos, _ = miembros(p)
    nombre = lambda x: textos[clases[x]].replace("/", ".") if x else None
    return nombre(propia), nombre(padre), metodos


class Jares:
    """Varios mods juntos. Si dos traen el mismo archivo gana el último, como en Horizon."""

    def __init__(self, rutas):
        self.jares = [Jar(r) for r in rutas]

    def texto(self, archivo):
        return next((t for j in reversed(self.jares) if (t := j.texto(archivo)) is not None), None)

    def metodos(self, clase):
        return next((m for j in self.jares if (m := j.metodos(clase))), set())


class Jar:
    """Un mod original, abierto solo para leer."""

    def __init__(self, ruta):
        self.ruta = ruta
        self.zip = zipfile.ZipFile(ruta)
        self.archivos = set(self.zip.namelist())
        self.id = json.loads(self.zip.read("fabric.mod.json"), strict=False)["id"] if "fabric.mod.json" in self.archivos else None

    def sha512(self):
        with open(self.ruta, "rb") as f:
            return hashlib.file_digest(f, "sha512").hexdigest()

    def texto(self, archivo):
        return self.zip.read(archivo).decode("utf-8") if archivo in self.archivos else None

    def metodos(self, clase):
        archivo = clase.replace(".", "/") + ".class"
        return leer(self.zip.read(archivo))[2] if archivo in self.archivos else set()
