#!/usr/bin/env bash
# El lanzador oficial de Horizon, con todos sus datos en local/nativo.
# No toca tu Horizon, si ya lo tienes instalado.
D=$(cd "$(dirname "$0")/.." && pwd)/local/nativo
mkdir -p "$D/x"
export HORIZON_HOME=$D/x HORIZON_LAUNCHER_HOME=$D/casa XDG_DATA_HOME=$D/x XDG_CONFIG_HOME=$D/x HORIZON_LAUNCHER_NO_SELF_UPDATE=1 HORIZON_NO_AUDIO=1
exec "$D/lanzador/horizon-launcher" "$@"
