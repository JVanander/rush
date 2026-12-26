#!/usr/bin/env bash
# Compila el contador: build/agente.jar, que se enchufa, y build/cuenta.jar, que ven todos los mods.
#   bash build.sh "$CLASSPATH"      hace falta ASM, que ya viene con Fabric
set -euo pipefail
cd "$(dirname "$0")"; CP=$1; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; mkdir -p build "$T"/{todo,cuenta/horizon/contador}
javac -proc:none -cp "$CP" -d "$T/todo" java/horizon/contador/*.java
mv "$T/todo/horizon/contador/Cuenta.class" "$T/cuenta/horizon/contador/"
printf 'Premain-Class: horizon.contador.Agente\n' > "$T/ficha"
jar --create --file build/agente.jar --manifest "$T/ficha" -C "$T/todo" .
jar --create --file build/cuenta.jar -C "$T/cuenta" .
