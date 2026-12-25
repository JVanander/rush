#!/usr/bin/env bash
# Descarga el código de Horizon en local/horizon y le hace los dos cambios que
# necesita la fase 8. Esa carpeta nunca se sube a este repositorio.
set -euo pipefail
cd "$(dirname "$0")/.."
COMMIT=7e84340fbd62e40d68b1c541e8a94ff15d5a1719
H=local/horizon
if [ ! -d "$H" ]; then
  git init -q "$H"
  git -C "$H" fetch -q --depth 1 https://github.com/horizon-rust/horizon $COMMIT
  git -C "$H" checkout -q FETCH_HEAD
fi
[ "$(git -C "$H" rev-parse HEAD)" = $COMMIT ] || { echo "local/horizon no está en el commit $COMMIT"; exit 1; }

python3 -I - "$H" <<'PY'
import sys
h = sys.argv[1]
def cambiar(archivo, marca, viejo, nuevo):
    ruta = f"{h}/{archivo}"; s = open(ruta).read()
    if marca in s: return
    assert s.count(viejo) == 1, f"{archivo} cambió: no encuentro dónde poner el gancho"
    open(ruta, "w").write(s.replace(viejo, nuevo))

# 1. El gancho, al principio de la función: si hay algo registrado, decide si hace el turno.
ruta = f"{h}/crates/horizon-client/src/mobs.rs"; s = open(ruta).read()
if "GANCHO_RUSH" not in s:
    i = s.index("pub fn tick_until_consumption(")
    i = s.index("{\n", i) + 2
    open(ruta, "w").write(s[:i] + """        if let Some(gancho) = GANCHO_RUSH.get()
            && let Some(hecho) = gancho(self, w, level, events)
        {
            return hecho;
        }
""" + s[i:])
with open(f"{h}/crates/horizon-client/src/mobs.rs", "r+") as f:
    if "static GANCHO_RUSH" not in f.read():
        f.write("""
/// rush: quien quiera hacer el turno de una criatura en lugar de Horizon.
pub type GanchoRush = fn(&mut Mob, &MobWorld, &mut DamageLevel<'_>, &mut Vec<MobEvent>) -> Option<ai::TickProgress>;
pub static GANCHO_RUSH: std::sync::OnceLock<GanchoRush> = std::sync::OnceLock::new();
""")

# 2. Nuestro programa se compila junto con Horizon, con sus mismas dependencias.
cambiar("Cargo.toml", "fase-8/anfitrion", "members = [\n", 'members = [\n    "../../fase-8/anfitrion",\n')
PY
echo "Horizon está listo en $H"
