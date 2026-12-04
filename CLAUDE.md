# Luma (Galería MCP): reglas para agentes

- Lee `ARQUITECTURA.md` y abre solo los archivos que necesites.
- Pruebas: `cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease` (debe pasar todo).
  Nunca desactives ni saltes una prueba. Lint sin avisos nuevos.
- Cada versión: sube `versionCode` y `versionName`, copia el APK a `android/Luma-<versión>.apk` (borra el anterior)
  y anótalo en `CHANGELOG.md`.
- Privacidad: solo leer fotos y videos; nada sale del teléfono salvo a Arka por IPC firmado (`familia` › hub, `FAMILIA.md` §3) con el interruptor que la persona enciende; sin permiso de internet.
- Firma: la de depuración del entorno, igual que Stone y Gateway Hub (el hub reconoce al mismo desarrollador).
- Cada función nueva llega con **su herramienta MCP y su intención en Arka** (o el motivo de no tenerla), y se anota en el mapa: `laucher-mcp/MCP-MAPA.md` (`FAMILIA.md` §13; `python3 tools/mcp_map.py`).
