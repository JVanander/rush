#!/usr/bin/env bash
# Mide los packs que estén en packs.local y resume los resultados.
# Requisitos: JDK 25 o más nuevo, Python 3 y la fase 2 compilada (de ahí salen ASM y Gson).
# Solo lee los jars: no los ejecuta ni los cambia.
set -euo pipefail
cd "$(dirname "$0")"
[ -f packs.local ] || { echo "Falta packs.local. Copia packs.ejemplo y pon tus rutas."; exit 1; }
[ -f ../fase-2/build/classpath.txt ] || { echo "Primero compila la fase 2: bash ../fase-2/build.sh"; exit 1; }
CP="$(cat ../fase-2/build/classpath.txt)"
rm -rf build/datos; mkdir -p build/clases build/datos
javac -Xlint:-deprecation -proc:none -cp "$CP" -d build/clases java/horizon/medir/*.java

ruta() { # abre ~ y *, y deja intactos los espacios y corchetes
  local r="${1/#\~/$HOME}"
  if [ -e "$r" ] || [ "$r" = "-" ]; then printf '%s' "$r"; else local IFS=; compgen -G "$r" | head -1; fi
}
n=0; pids=()
while IFS='|' read -r nombre cargador mods mc parches mojang mapa; do
  case "$nombre" in ''|\#*) continue ;; esac
  n=$((n + 1))
  java -Xmx3g -cp "build/clases:$CP" horizon.medir.Medidor "$nombre" "$cargador" "$(ruta "$mods")" "build/datos/$n.json" \
    "$(ruta "$mc")" "$(ruta "$parches")" "$(ruta "$mojang")" "$(ruta "$mapa")" & pids+=($!)
  if [ ${#pids[@]} -ge 3 ]; then wait "${pids[0]}"; pids=("${pids[@]:1}"); fi # tres a la vez, para no llenar la memoria
done < packs.local
for p in "${pids[@]}"; do wait "$p"; done
python3 resumir.py
