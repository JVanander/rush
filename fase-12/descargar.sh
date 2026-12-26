#!/usr/bin/env bash
# Descarga de Modrinth los mods de esta fase (mods.txt) y comprueba la huella de cada uno.
#   bash descargar.sh CARPETA
# Lo que ya está bien no se vuelve a bajar. Al final queda CARPETA/lista.txt, que se usa así:
#   xargs -a CARPETA/lista.txt bash mod/build.sh
set -euo pipefail
[ $# -eq 1 ] || { sed -n '2,5p' "$0"; exit 1; }
mkdir -p "$1"; C=$(realpath "$1"); cd "$(dirname "$0")"; : > "$C/lista.txt"
while read -r huella enlace; do
  f=$(basename "$enlace"); f=$C/$(printf '%b' "${f//%/\\x}") # %2B es un signo más
  bien() { [ -f "$f" ] && echo "$huella  $f" | sha512sum -c --status; }
  bien || { echo "$(basename "$f")"; curl -fsSL -o "$f" "$enlace"; bien || { echo "No es el archivo esperado: $f"; exit 1; }; }
  echo "$f" >> "$C/lista.txt"
done < "${LISTA:-mods.txt}" # otra fase puede traer su propia lista
echo "$(wc -l < "$C/lista.txt") archivos listos en $C"
