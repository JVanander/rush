#!/usr/bin/env bash
# Todas las pruebas que se juegan dentro de Horizon, en una sola ronda: el juego se arma una vez, con todos los mods juntos.
#
#   bash probar.sh                 todas
#   bash probar.sh 13 16           solo las de esas fases
#   bash probar.sh 13:losas,arbol  solo esas escenas
#   ARMAR=lista.txt bash probar.sh ...   antes arma el juego con los mods de esa lista (un jar por renglón)
#
# Van dos partidas a la vez, o una si hay poca memoria. Cada una ocupa unos 3 GB.
set -uo pipefail
cd "$(dirname "$0")"; R=$PWD; S=${SALIDA:-$R/local/ronda}; mkdir -p "$S"; antes=$SECONDS
if [ -n "${ARMAR:-}" ]; then
  echo "Armando el juego con $(wc -l < "$ARMAR") mods"
  xargs -a "$ARMAR" nice bash mod/build.sh > "$S/armar.txt" 2>&1 || { tail -15 "$S/armar.txt"; exit 1; }
  echo "Listo en $((SECONDS - antes)) s"
fi

# Las más largas primero, para que ninguna quede sola al final.
PARTIDAS=(
  "15 mods      golem calamar arana conejo manada aldeano"
  "13 mensajes  cartero arbol losas experiencia tablero"
  "11 cocina    criaturas olla carteles guardar"
  "11 campo     mesa huerta vaca dibujos"
  "15 todas     especies"
  "12 datos     datos paquetes objetos mesa"
  "16 bloques   lluvia arbusto farol cercas plantas"
  "12 muebles   beautify campanas llave mas_cocina"
)

jugar() { # jugar FASE NOMBRE escena...
  local fase=$1 nombre=$2 t=$SECONDS; shift 2
  export ESCENAS=$R/fase-$fase/escenas SALIDA=$S/$fase-$nombre VENTANA=
  case $fase-$nombre in
    11-campo) VENTANA=$1 ;; # esta abre la ventana de verdad, en una pantalla que no se ve
    13-*) export AJUSTES=$R/fase-13/ajustes ;;
    15-*) export TURNOS=1 ;;
  esac
  rm -rf "$SALIDA"; mkdir -p "$SALIDA"
  bash fase-11/probar.sh "$@" > "$S/$fase-$nombre.log" 2>&1
  echo "fase $fase, $nombre: $(grep -c '^  bien' "$S/$fase-$nombre.log") bien, $(grep -c '^  FALLÓ' "$S/$fase-$nombre.log") fallos, $((SECONDS - t)) s"
}
libre() { awk '/MemAvailable/ {print int($2 / 1024)}' /proc/meminfo; }

lista=()
if [ $# -eq 0 ]; then lista=("${PARTIDAS[@]}")
else
  for p in "$@"; do
    if [[ $p == *:* ]]; then lista+=("${p%%:*} sueltas ${p#*:}")
    else for l in "${PARTIDAS[@]}"; do [ "${l%% *}" != "$p" ] || lista+=("$l"); done; fi
  done
fi
[ ${#lista[@]} -gt 0 ] || { sed -n '2,9p' "$0"; exit 1; }

for l in "${lista[@]}"; do
  while [ "$(jobs -rp | wc -l)" -ge "${A_LA_VEZ:-2}" ]; do wait -n; done
  # La anterior tarda en ocupar lo suyo. Si no cabe otra, se espera a que termine.
  if [ -n "$(jobs -rp)" ]; then sleep 15; while [ -n "$(jobs -rp)" ] && [ "$(libre)" -lt 3800 ]; do sleep 2; done; fi
  read -ra partes <<< "${l//,/ }"
  jugar "${partes[@]}" &
  nombres+=("${partes[0]}-${partes[1]}")
done
wait
echo; mal=0
for n in "${nombres[@]}"; do
  grep -hE -A1 '^  FALLÓ' "$S/$n.log" | sed "s/^/$n /" | cut -c1-300
  grep -hE '^ÁRBITRO' "$S/$n.log" | sed "s/^/$n /"
  grep -q '^  FALLÓ' "$S/$n.log" && mal=1
  grep -qE '^[0-9]+ bien' "$S/$n.log" || { echo "$n no terminó"; mal=1; }
done
t=$(for n in "${nombres[@]}"; do cat "$S/$n.log"; done)
echo; echo "$(grep -c '^  bien' <<< "$t") bien, $(grep -c '^  FALLÓ' <<< "$t") fallos, en $((SECONDS - antes)) s"
exit $mal
