#!/usr/bin/env bash
# Descarga de Modrinth los mods de esta fase (mods.txt) y comprueba la huella de cada uno.
#   bash descargar.sh CARPETA
set -euo pipefail
[ $# -ge 1 ] || { sed -n '2,3p' "$0"; exit 1; }
LISTA=$(cd "$(dirname "$0")" && pwd)/mods.txt bash "$(dirname "$0")/../fase-12/descargar.sh" "$1"
