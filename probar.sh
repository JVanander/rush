#!/usr/bin/env bash
# Todas las pruebas que se juegan dentro de Horizon, en una sola ronda: el juego se arma una vez, con todos los mods juntos.
#
#   bash probar.sh                 todas
#   bash probar.sh 13 16           solo las de esas fases
#   bash probar.sh 13:losas,arbol  solo esas escenas
#   bash probar.sh fallos          solo las escenas que fallaron la última vez
#   ARMAR=lista.txt bash probar.sh ...   antes arma el juego con los mods de esa lista (un jar por renglón)
#   ARMAR=igual bash probar.sh ...       lo arma con los mismos mods de la última vez
#
# Si cambiaste el código de Java, lo compila antes de empezar (5 s). El de Rust y los extractores necesitan ARMAR.
#
# Van tres partidas a la vez, o las que quepan en la memoria. Cada una ocupa unos 3 GB. A_LA_VEZ=2 pone otro tope.
set -uo pipefail
cd "$(dirname "$0")" || exit 1
R=$PWD; S=${SALIDA:-$R/local/ronda}; mkdir -p "$S" || exit 1
S=$(realpath "$S") || exit 1
exec 9<"$S" || exit 1
flock -n 9 || { echo "Ya hay una ronda en $S. Usa otra carpeta con SALIDA."; exit 1; }
antes=$SECONDS
if [ -n "${ARMAR:-}" ]; then
  [ "$ARMAR" != igual ] || { cp mod/build/mods.txt "$S/mods.txt"; ARMAR=$S/mods.txt; }
  echo "Armando el juego con $(wc -l < "$ARMAR") mods"
  xargs -a "$ARMAR" nice bash mod/build.sh > "$S/armar.txt" 2>&1 || { tail -15 "$S/armar.txt"; exit 1; }
  echo "Listo en $((SECONDS - antes)) s"
else
  nuevo() { local a=$1; shift; [ -n "$(find "$@" -type f -newer "$a" -not -path '*/build/*' -not -path '*/__pycache__/*' -print -quit)" ]; }
  if nuevo mod/build/java/prueba.jar capa fase-7/java mod/java.sh; then echo "Cambió el código de Java: lo compilo"; bash mod/java.sh > "$S/java.txt" 2>&1 || { cat "$S/java.txt"; exit 1; }; fi
  ! nuevo mod/build/compilado mod/rush fase-11/{java,convertir,datos} || echo "Ojo: cambió código que va dentro del juego (Rust o extractores). Para probarlo: ARMAR=igual bash probar.sh ..."
fi

# Las más largas primero, para que ninguna quede sola al final.
PARTIDAS=(
  "15 criaturas golem calamar arana conejo manada aldeano especies"
  "11 cocina    criaturas olla carteles guardar"
  "12 datos     datos paquetes objetos mesa beautify campanas llave mas_cocina"
  "13 mensajes  cartero arbol losas experiencia tablero"
  "11 campo     mesa huerta vaca dibujos"
  "18 golpes    golpes muertes manada"
  "19 mapas     mapas"
  "20 jugador   mesas cuerpo momentos clima"
  "16 bloques   lluvia arbusto farol cercas plantas"
  "21 avisos    avisos aldeanos peso nombres"
  "22 vista     cuerpos repartir puertas vista"
  "22 pantallas pantallas"
  "22 encantos  encantos"
)

jugar() { # jugar FASE NOMBRE escena...
  local fase=$1 nombre=$2 t=$SECONDS; shift 2
  export ESCENAS=$R/fase-$fase/escenas SALIDA=$S/$fase-$nombre VENTANA= AL_CERRAR=$S/$fase-$nombre.cerrada
  local prueba=(bash fase-11/probar.sh "$@")
  case $fase-$nombre in
    11-campo) VENTANA=$1 ;; # esta abre la ventana de verdad, en una pantalla que no se ve
    13-*) export AJUSTES=$R/fase-13/ajustes ;;
    15-*) export TURNOS=1 ;;
    21-*) export RUSH_OYE=1 ;;
    22-pantallas|22-encantos) prueba=(bash "fase-22/$nombre/probar.sh") ;; # con la ventana grande, para hacer clic
    22-*) export RUSH_OYE=1 MAS_MODS=$S/$fase-$nombre.mods; ls "$R/fase-22/mod-mirador/build/mirador.jar" > "$MAS_MODS" ;;
    20-*) export TECLAS="key.rush.key.crawl:key.keyboard.c" RUSH_OYE=1 ;;
  esac
  rm -rf "$SALIDA"; mkdir -p "$SALIDA"
  local log=$S/$fase-$nombre.log estado=0
  "${prueba[@]}" > "$log" 2>&1 || estado=$?
  if ! grep -q '^  FALLÓ' "$log"; then
    if [ "$estado" -ne 0 ]; then echo "  FALLÓ  la partida terminó con código $estado" >> "$log"; fi
    # Una escena que se interrumpe puede dejar un resumen válido de las anteriores.
    local escena
    for escena in "$@"; do
      if ! awk -v nombre="$escena" '/^== / {activa = ($2 == nombre)} activa && /^  bien/ {bien = 1} END {exit !bien}' "$log"; then
        printf '== %s\n  FALLÓ  la escena quedó sin comprobaciones\n' "$escena" >> "$log"
      fi
    done
  fi
  echo "fase $fase, $nombre: $(grep -c '^  bien' "$log") bien, $(grep -c '^  FALLÓ' "$log") fallos, $((SECONDS - t)) s"
}
libre() { awk '/MemAvailable/ {print int($2 / 1024)}' /proc/meminfo; }

lista=()
if [ $# -eq 0 ]; then lista=("${PARTIDAS[@]}")
else
  if [ "$1" = fallos ]; then # cada escena que falló, con las de su fase; si fue el árbitro, la fase entera
    pendientes=$(cd "$S" && xargs -a ultima.txt awk '
      FNR == 1 { escena = ""; fase = FILENAME; sub(/-.*/, "", fase) }
      /^== / { escena = $2 }
      /^  FALLÓ/ {
        if (!escena || escena == "árbitro") completa[fase] = 1
        else if (!vista[fase, escena]++) {
          escenas[fase] = escenas[fase] (escenas[fase] ? "," : "") escena
        }
      }
      END {
        for (f in completa) { print f; delete escenas[f] }
        for (f in escenas) print f ":" escenas[f]
      }' /dev/null) || exit 1
    set -- $pendientes
    [ $# -gt 0 ] || { echo "La última vez no falló ninguna escena."; exit 0; }
    echo "Repito: $*"
  fi
  # Una sola partida «sueltas» por fase. Dos con el mismo nombre se pisan el mundo y el registro.
  declare -A sueltas completas
  for p in "$@"; do
    [[ $p =~ ^[0-9]+(:[[:alnum:]_-]+(,[[:alnum:]_-]+)*)?$ ]] || { echo "Selección inválida: $p"; exit 1; }
    fase=${p%%:*}
    if [[ $p == *:* ]]; then
      IFS=, read -ra escenas <<< "${p#*:}"
      for escena in "${escenas[@]}"; do
        [ -f "fase-$fase/escenas/$escena.sh" ] || { echo "Escena desconocida: $fase:$escena"; exit 1; }
      done
      if [[ -z ${sueltas[$fase]+x} ]]; then
        sueltas[$fase]=${#lista[@]}
        lista+=("$fase sueltas")
      fi
      lista[${sueltas[$fase]}]+=" ${escenas[*]}"
    elif [[ -z ${completas[$fase]+x} ]]; then
      for l in "${PARTIDAS[@]}"; do
        [ "${l%% *}" = "$fase" ] || continue
        lista+=("$l")
        completas[$fase]=1
      done
      [[ -n ${completas[$fase]+x} ]] || { echo "Fase desconocida: $fase"; exit 1; }
    fi
  done
fi
[ ${#lista[@]} -gt 0 ] || { sed -n '2,9p' "$0"; exit 1; }

# Una partida que ya cerró Horizon solo está comparando con Minecraft puro, que ocupa la mitad: no cuenta para el tope.
jugando() { local n c=0; for n in "${!proceso[@]}"; do [ -e "$S/$n.cerrada" ] || ! kill -0 "${proceso[$n]}" 2>/dev/null || c=$((c + 1)); done; echo $c; }
# Lo que falta por ocupar: una partida tarda unos 25 s en pedir toda su memoria.
apartado() { local n c=0; for n in "${!proceso[@]}"; do [ $((SECONDS - ${desde[$n]})) -ge 25 ] || c=$((c + 3000 - 120 * (SECONDS - ${desde[$n]}))); done; echo $c; }
declare -A proceso desde
for l in "${lista[@]}"; do
  read -ra partes <<< "$l"; n=${partes[0]}-${partes[1]}; rm -f "$S/$n.cerrada"
  while [ "$(jugando)" -gt 0 ] && { [ "$(jugando)" -ge "${A_LA_VEZ:-3}" ] || [ $(($(libre) - $(apartado))) -lt 3800 ]; }; do sleep 1; done
  [ "$(jugando)" -eq 0 ] || sleep 4 # que no arranquen todas en el mismo momento
  jugar "${partes[@]}" & proceso[$n]=$!; desde[$n]=$SECONDS
  nombres+=("$n")
done
wait
printf '%s.log\n' "${nombres[@]}" > "$S/ultima.txt" # de aquí sale «probar.sh fallos»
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
