# Lo usa build.sh. Guarda lo que hizo cada paso del armado, para no repetirlo si nada de lo que usa cambió.
#
#   guardado PASO "lo que usa" "lo que deja" orden...
#
# «Lo que usa» son archivos y carpetas; «lo que deja», archivos o carpetas dentro de build/. La llave es la huella del
# contenido de todo lo que usa, más la orden. Con la misma llave se copia lo de la otra vez. Quedan los 8 últimos de cada paso.
# REPETIR=1 lo hace todo de nuevo.
GUARDADO=$(cd .. && pwd)/local/guardado

huella() { # huella archivos y carpetas...    de su contenido y sus nombres
  { for f in "$@"; do if [ -d "$f" ]; then find "$f" -type f -not -path '*/build/*' -not -path '*/__pycache__/*' -not -name '*.md' -print0; else printf '%s\0' "$f"; fi; done; } | LC_ALL=C sort -z | xargs -0 sha1sum | sha1sum | cut -c1-20
}

guardado() {
  local paso=$1 usa=$2 deja=$3 c s; shift 3
  c=$GUARDADO/$paso/$(printf '%s\n' "$(huella $usa)" "${MC_VERSION:-}" "$@" | sha1sum | cut -c1-20)
  if [ -z "${REPETIR:-}" ] && [ -d "$c" ]; then
    for s in $deja; do rm -rf "build/$s"; mkdir -p "$(dirname "build/$s")"; [ ! -e "$c/$s" ] || cp -r --reflink=auto "$c/$s" "build/$s"; done
    touch "$c"; echo "    $paso: igual que la otra vez"; return
  fi
  s=$SECONDS; mkdir -p build/registro
  # Aparte y esperándolo: dentro de un «||», bash seguiría de largo aunque fallara una orden de la mitad.
  "$@" > "build/registro/$paso.txt" 2>&1 & wait $! || { tail -20 "build/registro/$paso.txt"; echo "Falló el paso $paso. Todo lo que dijo: mod/build/registro/$paso.txt"; return 1; }
  rm -rf "$c" "$c.parte"; mkdir -p "$c.parte"
  local d; for d in $deja; do [ ! -e "build/$d" ] || { mkdir -p "$(dirname "$c.parte/$d")"; cp -r --reflink=auto "build/$d" "$c.parte/$d"; }; done
  mv "$c.parte" "$c" # entero o nada: si se corta a la mitad, no cuenta
  ls -dt "$GUARDADO/$paso"/*/ | tail -n +9 | xargs -r -d '\n' rm -rf
  echo "    $paso: $((SECONDS - s)) s"
}
