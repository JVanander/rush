# Lo usan build.sh y jugar.sh: dónde están los datos que Horizon saca de tu Minecraft. Se puede cambiar con DATOS.
# Si ya corriste la fase 8, son los suyos. Si no, los prepara datos.sh.
if [ -z "${DATOS:-}" ]; then
  _local=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/local
  DATOS=$_local/horizon/.local/horizon-client/$MC_VERSION
  [ -f "$DATOS/horizon-prepare.json" ] || DATOS=$_local/datos/$MC_VERSION
fi
