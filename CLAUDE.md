# Luma (Galería MCP): reglas para agentes

- Lee `ARQUITECTURA.md` y abre solo los archivos que necesites.
- Pruebas: `cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease` (debe pasar todo). Si tocas
  `android/busqueda` (el complemento Búsqueda de Galería), también `:busqueda:testDebugUnitTest :busqueda:lintDebug :busqueda:assembleRelease`.
  Nunca desactives ni saltes una prueba. Lint sin avisos nuevos.
- Cada versión: sube `versionCode` y `versionName`, copia el APK a `android/Luma-<versión>.apk` (borra el anterior)
  y anótalo en `CHANGELOG.md`. El complemento lleva su propia versión y su APK en `android/busqueda/`, siempre por debajo de 100 MB.
- Privacidad: solo leer fotos y videos; nada sale del teléfono salvo a Arka por IPC firmado (`familia` › hub, `FAMILIA.md` §3) con el permiso con caducidad que la persona da dentro de Luma, y por `data/Veil`, que tapa códigos y claves; sin permiso de internet.
- Bóveda: nada suyo se escribe sin cifrar, no se registra ni se da por MCP, y el formato (`motor/src/boveda.rs`, age v1) no cambia sin saber abrir lo anterior.
- MCP: lo que cambie algo que ya existe va en `GalleryTools.ASKING` y la persona lo confirma dentro de Luma (`AsksTest`); solo crear archivos nuevos es inmediato.
- Firma: la de depuración del entorno, igual que el resto de la familia.
- Cada función nueva llega con **su herramienta MCP y su intención en Arka** (o el motivo de no tenerla), y se anota en el mapa: `laucher-mcp/MCP-MAPA.md` (`FAMILIA.md` §13; `python3 tools/mcp_map.py`).
