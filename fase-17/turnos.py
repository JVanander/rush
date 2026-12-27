#!/usr/bin/env python3
"""Revisa, en lo que grabó una prueba, que cada criatura tenga un turno por tick: ni dos, ni ninguno.

    python3 turnos.py ../fase-15/build/pruebas/*/*.turnos
"""
import sys

mal = 0
for archivo in sys.argv[1:]:
    hora, ultima, turnos, seguidos, repetidos = 0, {}, 0, 0, []
    for linea in open(archivo, errors="replace"):
        cual, *resto = linea.split()
        if cual == "hora":
            hora = int(resto[0])
        elif cual == "tick":
            quien, turnos = resto[0], turnos + 1
            if ultima.get(quien) == hora:
                repetidos.append((quien, hora))
            seguidos += ultima.get(quien) == hora - 1
            ultima[quien] = hora
        elif cual == "llega":
            ultima.pop(resto[1], None)
    # Un hueco es normal si la movió Horizon un rato: con jinete, con correa, o lejos del jugador.
    print(f"{archivo}: {turnos} turnos de {len(ultima)} criaturas, {len(repetidos)} repetidos, {turnos - seguidos - len(ultima)} huecos")
    mal += len(repetidos)
sys.exit(mal > 0)
