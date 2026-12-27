#!/bin/sh
# Deja el modelo en src/main/assets, sacado del APK publicado, y comprueba que es el esperado (huellas.sha256).
set -e
cd "$(dirname "$0")/.."
mkdir -p src/main/assets
cd src/main/assets
sha256sum -c --quiet ../../../modelo/huellas.sha256 2>/dev/null && exit 0
apk=$(ls ../../../Luma-Busqueda-*.apk 2>/dev/null | tail -1)
[ -n "$apk" ] || { echo "Falta el APK publicado en android/busqueda; o crea el modelo con modelo/hacer.py" >&2; exit 1; }
unzip -oqj "$apk" 'assets/*.modelo'
sha256sum -c ../../../modelo/huellas.sha256
