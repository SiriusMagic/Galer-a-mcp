# Galería MCP · Luma

**Luma** es una galería Android local, privada y sin publicidad. La meta del proyecto es que una IA (Claude,
ChatGPT…) pueda **buscar y ordenar tus fotos sin verlas**, a través de Arka, igual que Stone ofrece su música por MCP.

## Estado (1.0.0)

- **Organizar:** fotos por día, meses y años (con portada por año), selección múltiple, álbumes del sistema (Cámara,
  Videos, Capturas, Favoritos, Grabaciones, Descargas, Bluetooth, Collages, Escaneos) y los tuyos: renombrar, fusionar,
  eliminar, ordenar, portada y «Otros álbumes». Ráfagas, Lugares (GPS de la foto, sin internet), Memorias, Bóveda con el
  bloqueo del teléfono y Eliminado recientemente con los días que quedan.
- **Buscar por frase** en el teléfono: «capturas del mes pasado», «videos de verano de 2023», más nombre y álbum.
- **Editar:** recortar, ajustes, 22 filtros, dibujar, texto, mosaico, marca de agua, quitar objetos, HD ×2 (escalado
  y nitidez) y Retoque automático (histograma y matrices de color, sin modelos); guardar como copia o reemplazar el original (con confirmación de Android).
- **Crear:** collage, presentación con música, escáner de documentos (imágenes o PDF), recortar video, GIF y video de
  las fotos en movimiento. Widget «Foto destacada».
- **Herramientas para Arka (IPC firmado):** tu IA busca y crea en tus fotos sin verlas (`gallery_*`), solo a través
  de Arka.
- Permisos: **leer fotos y videos** y **ubicación de las fotos** (solo para Lugares). Sin permiso de internet. Sin
  anuncios.

APK: [`android/Luma-1.0.0.apk`](android/Luma-1.0.0.apk) (`app.luma.gallery`, 64 bits, firmado como Stone y Gateway Hub).

## Compilar y probar

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

Las capturas de las pantallas quedan en `android/app/build/screenshots/`.

## Siguiente

Ver [ROADMAP.md](ROADMAP.md): lo que queda fuera y por qué.
