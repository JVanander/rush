# Todos los bloques del paquete en filas de once, sobre una plataforma en el aire.
filas=$(python3 -I - "$PAQUETE" "${JARES[@]}" <<'P'
import json, pathlib, re, sys, zipfile
raiz = pathlib.Path(sys.argv[1])
dentro = {n: j for j in map(zipfile.ZipFile, sys.argv[2:]) for n in j.namelist() if "/blockstates/" in n}
bloques = []
for f in raiz.glob("data/*/horizon/block/**/*.json"):
    ns = f.relative_to(raiz).parts[1]
    nombre = str(f.relative_to(raiz / "data" / ns / "horizon/block"))[:-5]
    n = f"assets/{ns}/blockstates/{nombre}.json"
    try:  # los cultivos, ya crecidos
        edades = re.findall(r"\bage=(\d+)", dentro[n].read(n).decode())
    except KeyError:
        edades = []
    estado = f"[age={max(map(int, edades))}]" if edades else ""
    bloques.append((json.loads(f.read_text())["template"], f"{ns}:{nombre}{estado}"))
for i, (_, b) in enumerate(sorted(bloques)):
    print(i % 11, i // 11, b)
P
)
total=$(echo "$filas" | awk '{print $2}' | sort -n | tail -1)
orden "fill -12 200 -8 12 200 $((total * 2 + 6)) smooth_stone"
orden "gamemode spectator"  # sin mano ni barra delante
va=-1
echo "$filas" | while read -r x fila b; do
  [ "$fila" = "$va" ] || { va=$fila; ctl tp 0 206 $((fila * 2 - 4)) > /dev/null < /dev/null; } # que esa parte del mundo esté cargada
  ctl command "setblock $((x * 2 - 10)) 201 $((fila * 2)) $b" < /dev/null > "$T/orden"; grep -q Changed "$T/orden" || echo "no se pudo poner $b: $(cat "$T/orden")"
done
for fila in $(seq 0 3 "$total"); do
  ctl tp 0 206 $((fila * 2 - 4)) > /dev/null; ctl look-at 0.5 201 $((fila * 2 + 2)) > /dev/null; foto "muestrario-$((fila / 3 + 1))" 2
done
orden "gamemode creative"; camara 0 206 -4 0 201 2
# La pestaña del mod en el inventario creativo: es la primera de la segunda página.
ctl open-inventory > /dev/null; sleep 0.5; ctl click-at 301 12 > /dev/null; sleep 0.3; ctl click-at 129 41 > /dev/null; ctl mouse-move 0 0 > /dev/null 2>&1 || true
n=1; antes=
while [ $n -le 12 ]; do
  sleep 0.4; ahora=$(ctl ui | python3 -I -c 'import json, sys; print(*[w["stack"]["item"] for w in json.load(sys.stdin)["widgets"] if w.get("stack")])')
  [ "$ahora" = "$antes" ] && break
  foto "pestana-$n" 0.2; echo "$ahora" | tr ' ' '\n' >> "$T/vistos"; antes=$ahora; n=$((n + 1))
  for _ in 1 2 3 4 5; do ctl scroll-at 200 100 -1 > /dev/null; done
done
ctl close > /dev/null
echo "objetos distintos vistos en la pestaña: $(sort -u "$T/vistos" | wc -l)"
