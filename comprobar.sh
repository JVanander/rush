#!/usr/bin/env bash
# Lo que se puede revisar sin abrir el juego: los scripts, el código de Python y las firmas entre Rust y Java.
# Tarda unos segundos. No reemplaza a probar.sh: aquí no se juega nada.
#
#   bash comprobar.sh
#
# Necesita shellcheck, ruff, un JDK y lo mismo que mod/java.sh. Si falta algo, falla: nunca se salta una revisión.
# Si cambiaste el código de Java, lo compila aparte (5 s) y no toca los jars con los que se juega.
#
# De shellcheck y ruff solo cuentan los avisos que suelen ser fallas de verdad, no los de estilo.
set -uo pipefail
cd "$(dirname "$0")" || exit 1
T=$(mktemp -d) || exit 1; trap 'rm -rf "$T"' EXIT

# Avisos que ya estaban y se revisaron: archivo, código y cuántos. Uno más en el mismo archivo ya es una falla.
cat > "$T/conocidos" <<'FIN'
fase-14/minecraft.sh SC2337 1
fase-14/probar.sh SC2337 1
mod/jugar.sh SC2337 1
mod/run.sh SC2337 1
fase-15/fotos.sh SC2115 1
fase-18/fotos.sh SC2115 1
fase-11/datos/preparar.py B023 2
fase-8/resumen.py B023 1
FIN

archivos() { # archivos '*.sh'    deja en LISTA los del repositorio y los nuevos, sin los que se borraron
  local a; LISTA=()
  git ls-files -co --exclude-standard -z -- "$1" > "$T/lista$1" || return 1
  while IFS= read -r -d '' a; do [ ! -f "$a" ] || LISTA+=("$a"); done < "$T/lista$1"
  [ ${#LISTA[@]} -gt 0 ] || { echo "No encontré ningún $1"; return 1; }
}

nuevos() { # nuevos AVISOS    cada renglón es «archivo:línea:columna: CÓDIGO texto». Muestra los que no son conocidos
  awk 'NR == FNR { deja[$1 " " $2] = $3; next }
    { a = $1; sub(/:[0-9]+:[0-9]+:$/, "", a); k = a " " $2; n[k]++; texto[k] = texto[k] $0 "\n" }
    END { for (k in n) { if (n[k] > deja[k]) { printf "%s", texto[k]; mal = 1 } else c += n[k] }
      print c + 0 " avisos ya conocidos"; exit mal }' "$T/conocidos" "$1"
}

guiones() { # Todos se leen como bash: las escenas no lo dicen en su primer renglón, porque otro script las carga.
  local r=0; archivos '*.sh' || return 1
  shellcheck --norc -s bash -S warning -f json1 -- "${LISTA[@]}" > "$T/guiones.json" || r=$?
  [ $r -le 1 ] || { echo "shellcheck no pudo correr ($r)"; return 1; }
  python3 -I - "$T/guiones.json" > "$T/guiones.txt" <<'FIN' || return 1
import json, sys
# SC2337: con pipefail, «algo | grep -q» puede decir que no encontró lo que sí estaba. SC2115: un rm -rf que puede acabar en /.
for c in json.load(open(sys.argv[1]))["comments"]:
    if c["level"] == "error" or c["code"] in (2337, 2115):
        print(f'{c["file"]}:{c["line"]}:{c["column"]}: SC{c["code"]} {c["message"]}')
FIN
  nuevos "$T/guiones.txt"
}

python() { # E9 y F: lo que no se puede leer, o usa nombres que no existen. B: errores comunes. Fuera quedan los que son de estilo.
  local r=0; archivos '*.py' || return 1
  ruff check --isolated --no-cache --quiet --select E9,F,B --ignore B905,B007,F541,F841 --output-format concise -- "${LISTA[@]}" > "$T/python.txt" || r=$?
  [ $r -le 1 ] || { cat "$T/python.txt"; echo "ruff no pudo correr ($r)"; return 1; }
  nuevos "$T/python.txt"
}

firmas() {
  local jars=mod/build/java cambio=si
  if [ -f $jars/prueba.jar ] && [ -f $jars/capa-runtime.jar ]; then
    cambio=$(find capa fase-7/java mod/java.sh -newer $jars/prueba.jar -not -path '*/build/*' -not -path '*/__pycache__/*' -print -quit) || return 1
  fi
  if [ -n "$cambio" ]; then
    jars=$T/java; echo "Cambió el código de Java: lo compilo aparte"
    bash mod/java.sh "$jars" > "$T/java.txt" 2>&1 || { tail -60 "$T/java.txt"; echo "No compiló el código de Java"; return 1; }
  fi
  python3 -I mod/firmas.py "$jars"
}

falta=0
for p in git python3 shellcheck ruff javac javap; do command -v $p > /dev/null || { echo "Falta $p"; falta=1; }; done
[ $falta = 0 ] || exit 1

# Las tres a la vez, y cada una dice lo suyo completo cuando le toca.
declare -A P; mal=0
for c in guiones python firmas; do $c > "$T/$c.sale" 2>&1 & P[$c]=$!; done
for c in guiones python firmas; do
  if wait "${P[$c]}"; then echo "bien   $c"; else echo "FALLÓ  $c"; mal=1; fi
  sed 's/^/       /' "$T/$c.sale"
done
[ $mal = 0 ] && echo "Todo bien, en $SECONDS s" || echo "Hay fallas"
exit $mal
