#!/usr/bin/env bash
# Descarga de Modrinth los mods de esta fase (mods.txt) y comprueba la huella de cada uno.
#   bash descargar.sh CARPETA           los cuatro de esta fase y sus librerías
#   bash descargar.sh CARPETA todos     también los de la fase 12
set -euo pipefail
[ $# -ge 1 ] || { sed -n '2,4p' "$0"; exit 1; }
F=$(cd "$(dirname "$0")" && pwd); LISTA=$(mktemp); trap 'rm -f "$LISTA"' EXIT; export LISTA
{ [ "${2:-}" != todos ] || cat "$F/../fase-12/mods.txt"; cat "$F/mods.txt"; } | awk '!visto[$0]++' > "$LISTA"
bash "$F/../fase-12/descargar.sh" "$1"
