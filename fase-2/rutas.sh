# Lo usan build.sh y run.sh: encuentra el Minecraft del usuario. No descarga nada.
# Se puede cambiar con:  MINECRAFT_DIR=/ruta/a/.minecraft  y  MC_VERSION=26.3
: "${MINECRAFT_DIR:=$HOME/.local/share/horizon-launcher/minecraft}"
: "${MC_VERSION:=26.3}"
MC_JAR="$MINECRAFT_DIR/versions/$MC_VERSION/$MC_VERSION.jar"
MC_JSON="$MINECRAFT_DIR/versions/$MC_VERSION/$MC_VERSION.json"
MC_LIBS="$MINECRAFT_DIR/libraries"
for f in "$MC_JAR" "$MC_JSON"; do
  [ -f "$f" ] || { echo "No encuentro $f. Indica tu carpeta con MINECRAFT_DIR y la versión con MC_VERSION."; exit 1; }
done
# Las pocas piezas de la capa que dependen de la versión de Minecraft.
CAPA_VERSION="../capa/java-juego-$MC_VERSION"
